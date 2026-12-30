package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.repository.SecureApiAccountRepository
import com.ahmedbadr.myai.gemini.ChatFeatureFlags
import com.ahmedbadr.myai.gemini.AcquiredApiKeyLease
import com.ahmedbadr.myai.gemini.GeminiApiException
import com.ahmedbadr.myai.gemini.GeminiErrorExplainer
import com.ahmedbadr.myai.gemini.GeminiGenerateContentClient
import com.ahmedbadr.myai.gemini.GeminiGenerateDetailedResult
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.GeminiOperation
import com.ahmedbadr.myai.gemini.GeminiStreamEvent
import com.ahmedbadr.myai.gemini.GeminiTranscriptionException
import com.ahmedbadr.myai.gemini.GeminiTtsException
import com.ahmedbadr.myai.gemini.GeminiTurn
import com.ahmedbadr.myai.gemini.GroundingSource
import com.ahmedbadr.myai.gemini.GroundingSourceKind
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.ModelUsageTracker
import com.ahmedbadr.myai.gemini.PoolReservePolicy
import com.ahmedbadr.myai.gemini.SmartApiPool
import com.ahmedbadr.myai.gemini.isInvalidApiKeyError
import com.ahmedbadr.myai.gemini.isRecoverableApiKeyReadFailure
import com.ahmedbadr.myai.gemini.isSafeGeminiFailover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal interface SwarmRuntimeGateway {
    suspend fun readApiKey(accountId: String): ByteArray
    fun usageSnapshots(accountIds: List<String>, modelId: String): Map<String, ModelUsageSnapshot>
    fun recordRequest(accountId: String, modelId: String)
    fun recordTokenUsage(accountId: String, modelId: String, totalTokens: Int)
    suspend fun generateDetailed(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?,
        onTokenUsage: ((Int) -> Unit)?,
        featureFlags: ChatFeatureFlags,
        responseMimeType: String?
    ): GeminiGenerateDetailedResult
    fun stream(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?,
        featureFlags: ChatFeatureFlags
    ): Flow<GeminiStreamEvent>
}

internal class DefaultSwarmRuntimeGateway(
    private val accountRepository: SecureApiAccountRepository,
    private val usageTracker: ModelUsageTracker,
    private val client: GeminiGenerateContentClient = GeminiGenerateContentClient()
) : SwarmRuntimeGateway {
    override suspend fun readApiKey(accountId: String): ByteArray =
        accountRepository.readApiKey(accountId)

    override fun usageSnapshots(
        accountIds: List<String>,
        modelId: String
    ): Map<String, ModelUsageSnapshot> = accountIds.distinct().associateWith { accountId ->
        usageTracker.snapshot(accountId, modelId)
    }

    override fun recordRequest(accountId: String, modelId: String) {
        usageTracker.recordRequest(accountId, modelId)
    }

    override fun recordTokenUsage(accountId: String, modelId: String, totalTokens: Int) {
        usageTracker.recordTokenUsage(accountId, modelId, totalTokens)
    }

    override suspend fun generateDetailed(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?,
        onTokenUsage: ((Int) -> Unit)?,
        featureFlags: ChatFeatureFlags,
        responseMimeType: String?
    ): GeminiGenerateDetailedResult = client.generateDetailed(
        modelId, apiKey, turns, settings, onRequestAccepted, onTokenUsage, featureFlags, responseMimeType
    )

    override fun stream(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?,
        featureFlags: ChatFeatureFlags
    ): Flow<GeminiStreamEvent> =
        client.stream(modelId, apiKey, turns, settings, onRequestAccepted, featureFlags)
}

internal data class SwarmWorkerResult(
    val laneId: String,
    val text: String,
    val grounding: List<SwarmGroundingSource> = emptyList(),
    val status: SwarmLaneStatus = SwarmLaneStatus.COMPLETED
)

internal data class SwarmRequestFailure(
    val status: Int?,
    val retryAfterSeconds: Long?,
    val errorReason: String?,
    val errorService: String?,
    val isDailyQuotaExceeded: Boolean
)

private fun formatLaneAccountLabel(account: ApiAccountEntity): String {
    val acc = account.accountLabel.trim()
    val proj = account.projectLabel.trim()
    return if (proj.isNotBlank() && !proj.equals(acc, ignoreCase = true)) {
        if (acc.isBlank()) proj else "$acc · $proj"
    } else {
        acc
    }
}

internal class SwarmPlanCancelledException : CancellationException("Swarm plan cancelled by user")

internal class ZunoSwarmEngine(
    private val pool: SmartApiPool,
    private val gateway: SwarmRuntimeGateway,
    private val blackBoxStore: SwarmBlackBoxStore? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val staggerDelayMillis: Long = DEFAULT_STAGGER_DELAY_MILLIS,
    private val networkRetryDelayMillis: Long = 750L,
    private val leaseWaitRetryDelayMillis: Long = 200L,
    private val maxLeaseWaitAttempts: Int = 8,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val hedgeDelayOverrideMillis: Long? = null
) {
    private val _state = MutableStateFlow(SwarmExecutionState())
    internal val state: StateFlow<SwarmExecutionState> = _state.asStateFlow()
    private val activeLaneJobs = ConcurrentHashMap<String, Job>()
    private val skippedLaneIds = Collections.synchronizedSet(mutableSetOf<String>())
    private val stateLock = Any()
    private val reservedCalls = AtomicInteger(0)
    private val acceptedCalls = AtomicInteger(0)
    private val totalTokens = AtomicInteger(0)
    private val completedWorkerDurations = mutableListOf<Long>()
    private val hedgedWins = AtomicInteger(0)
    private val groundingLock = Any()
    private val allGroundingSources = mutableListOf<SwarmGroundingSource>()
    private val pendingPlanApproval = AtomicReference<CompletableDeferred<List<SwarmSubTask>?>?>(null)

    internal fun approvePendingPlan(approvedAngles: List<SwarmSubTask>): Boolean {
        val sanitized = approvedAngles
            .filter { it.title.isNotBlank() || it.prompt.isNotBlank() }
            .take(6)
            .mapIndexed { index, task ->
                val title = task.title.ifBlank { "Angle ${index + 1}" }
                task.copy(
                    id = task.id.ifBlank { "angle-${index + 1}" },
                    title = title,
                    prompt = task.prompt.ifBlank { title }
                )
            }
        if (sanitized.isEmpty()) return false
        val deferred = pendingPlanApproval.getAndSet(null) ?: return false
        return deferred.complete(sanitized)
    }

    internal fun cancelPendingPlan(): Boolean {
        val deferred = pendingPlanApproval.getAndSet(null) ?: return false
        return deferred.complete(null)
    }

    internal fun skipLane(laneId: String): Boolean {
        skippedLaneIds.add(laneId)
        val job = activeLaneJobs[laneId] ?: return false
        job.cancel(CancellationException("Lane skipped by user"))
        return true
    }

    internal fun resetState() {
        synchronized(stateLock) {
            if (!_state.value.isRunning) _state.value = SwarmExecutionState()
        }
    }

    private fun updateState(transform: (SwarmExecutionState) -> SwarmExecutionState) {
        synchronized(stateLock) { _state.value = transform(_state.value) }
    }

    private fun updateLane(lane: SwarmLaneTrace) {
        updateState { current ->
            val index = current.lanes.indexOfFirst { it.laneId == lane.laneId }
            val next = current.lanes.toMutableList()
            if (index >= 0) next[index] = lane else next += lane
            current.copy(lanes = next)
        }
    }

    private fun currentLane(laneId: String): SwarmLaneTrace? =
        _state.value.lanes.firstOrNull { it.laneId == laneId }

    private fun appendGrounding(sources: List<SwarmGroundingSource>) {
        if (sources.isEmpty()) return
        synchronized(groundingLock) { allGroundingSources.addAll(sources) }
    }

    private fun groundingSnapshot(): List<SwarmGroundingSource> =
        synchronized(groundingLock) { allGroundingSources.toList() }

    private fun recordCompletedWorkerDuration(durationMillis: Long) {
        if (durationMillis > 0L) {
            synchronized(completedWorkerDurations) { completedWorkerDurations += durationMillis }
        }
    }

    private fun resolveHedgeDelayMillis(preset: SwarmPreset): Long {
        hedgeDelayOverrideMillis?.let { return it.coerceAtLeast(1L) }
        val snapshot = synchronized(completedWorkerDurations) { completedWorkerDurations.toList() }
        return computeAdaptiveHedgeDelayMillis(preset, snapshot)
    }

    private fun reservePolicy(config: SwarmConfig): PoolReservePolicy =
        when (config.reserveMode) {
            SwarmReserveMode.SOFT -> PoolReservePolicy.SOFT
            SwarmReserveMode.STRICT -> PoolReservePolicy.STRICT
        }

    private fun buildSettingsForRole(
        role: SwarmAgentRole,
        model: SwarmModelDescriptor,
        config: SwarmConfig,
        effectiveSafetySettings: List<ModelSafetySetting>,
        chatSystemInstruction: String,
        temperatureOverride: Double? = null
    ): ModelGenerationSettings {
        val capability = ModelCapabilityRegistry.find(model.id)
        val base = capability?.let { ModelCapabilityRegistry.defaultSettings(model.id) }
            ?: ModelGenerationSettings(
                thinkingLevel = model.thinkingLevels.firstOrNull().orEmpty(),
                maxOutputTokens = model.maxOutputTokens
            )
        val resolvedThinking = resolveSwarmThinking(
            model,
            if (role == SwarmAgentRole.JUDGE) config.judgeThinkingTier else config.workerThinkingTier,
            config.preset,
            isJudge = role == SwarmAgentRole.JUDGE
        )
        val isJudge = role == SwarmAgentRole.JUDGE
        return base.copy(
            thinkingLevel = resolvedThinking.thinkingLevel ?: base.thinkingLevel,
            thinkingBudget = resolvedThinking.thinkingBudget,
            maxOutputTokens = workerMaxOutputTokensForRole(role, model.maxOutputTokens),
            temperature = if (capability?.supportsSampling == true) temperatureOverride ?: workerTemperatureForRole(role) else base.temperature,
            includeThoughts = false,
            systemInstruction = if (isJudge && model.supportsSystemInstruction) {
                resolveJudgeSystemInstruction(config, chatSystemInstruction)
            } else "",
            stopSequences = emptyList(),
            seed = null,
            presencePenalty = null,
            frequencyPenalty = null,
            safetySettings = if (shouldApplySafetySettings(model)) effectiveSafetySettings else emptyList()
        )
    }

    private fun tryReserveCallSlot(
        reservedCalls: AtomicInteger,
        maxCalls: Int,
        reserveTailForJudge: Int
    ): Boolean {
        while (true) {
            val current = reservedCalls.get()
            if (current >= (maxCalls - reserveTailForJudge).coerceAtLeast(1)) return false
            if (reservedCalls.compareAndSet(current, current + 1)) return true
        }
    }

    private fun usageSnapshotFor(
        accounts: List<ApiAccountEntity>,
        modelId: String
    ): Map<String, ModelUsageSnapshot> =
        gateway.usageSnapshots(accounts.map { it.id }, modelId)

    private fun acquireLease(
        request: SwarmRunRequest,
        modelId: String,
        laneId: String,
        excludedAccountIds: Set<String>
    ) = pool.acquireFairShareLease(
        accounts = request.accounts,
        modelId = modelId,
        agentId = laneId,
        runId = request.runId,
        preferredAccountId = request.preferredAccountId,
        usageByAccountId = usageSnapshotFor(request.accounts, modelId),
        excludedAccountIds = excludedAccountIds,
        reservePolicy = reservePolicy(request.config),
        reserveFraction = request.config.reserveFraction,
        dailyLimit = ModelCapabilityRegistry.find(modelId)?.requestsPerDay,
        rpmLimit = ModelCapabilityRegistry.find(modelId)?.requestsPerMinute,
        tpmLimit = ModelCapabilityRegistry.find(modelId)?.tokensPerMinute
    )

    private fun requestFailure(error: Exception): SwarmRequestFailure = when (error) {
        is GeminiApiException -> SwarmRequestFailure(
            error.httpStatus, error.retryAfterSeconds, error.errorReason, error.errorService, error.isDailyQuotaExceeded
        )
        is GeminiTranscriptionException -> SwarmRequestFailure(
            error.httpStatus, error.retryAfterSeconds, error.errorReason, error.errorService, error.isDailyQuotaExceeded
        )
        is GeminiTtsException -> SwarmRequestFailure(
            error.httpStatus, error.retryAfterSeconds, error.errorReason, error.errorService, error.isDailyQuotaExceeded
        )
        else -> SwarmRequestFailure(null, null, null, null, false)
    }

    private fun explainedMessage(error: Exception): String =
        GeminiErrorExplainer.explain(error, GeminiOperation.CHAT).message

    private fun acquireHedgeLease(
        request: SwarmRunRequest,
        modelId: String,
        laneId: String,
        excludedAccountIds: Set<String>
    ): AcquiredApiKeyLease? = pool.acquireHedgeSpareLease(
        accounts = request.accounts,
        modelId = modelId,
        agentId = "$laneId#hedge",
        runId = request.runId,
        preferredAccountId = request.preferredAccountId,
        usageByAccountId = usageSnapshotFor(request.accounts, modelId),
        excludedAccountIds = excludedAccountIds,
        reserveFraction = request.config.reserveFraction,
        dailyLimit = ModelCapabilityRegistry.find(modelId)?.requestsPerDay,
        rpmLimit = ModelCapabilityRegistry.find(modelId)?.requestsPerMinute,
        tpmLimit = ModelCapabilityRegistry.find(modelId)?.tokensPerMinute
    )

    private data class HedgeAttemptOutcome(
        val result: SwarmWorkerResult,
        val accountLabel: String,
        val totalTokens: Int,
        val errorNote: String?,
        val isHedge: Boolean
    )

    private suspend fun runHedgedWorkerLane(
        request: SwarmRunRequest,
        laneId: String,
        model: SwarmModelDescriptor,
        prompt: String,
        lane: SwarmLaneTrace,
        started: Long,
        settings: ModelGenerationSettings,
        effectiveFlags: ChatFeatureFlags,
        responseMimeType: String?
    ): SwarmWorkerResult {
        val winning = coroutineScope {
            val winner = CompletableDeferred<HedgeAttemptOutcome>()
            val raceLock = Any()
            var primaryFinished = false
            var hedgeStarted = false
            var hedgeFinished = false
            var primaryFallbackOutcome: HedgeAttemptOutcome? = null
            val activePrimaryAccountId = AtomicReference<String?>(null)
            val excludedForHedge = Collections.synchronizedSet(mutableSetOf<String>())

            fun maybeResolveFallbackLocked() {
                if (!winner.isCompleted && primaryFinished && (!hedgeStarted || hedgeFinished)) {
                    winner.complete(
                        primaryFallbackOutcome ?: HedgeAttemptOutcome(
                            SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED),
                            "",
                            0,
                            "Worker failed",
                            isHedge = false
                        )
                    )
                }
            }

            val primaryJob = launch {
                var primaryAcceptedByServer = false
                var lastAccountLabel = lane.accountLabel
                val excludedAccountIds = mutableSetOf<String>()
                var leaseWaits = 0
                var networkRetries = 0
                try {
                    leaseLoop@ while (true) {
                        currentCoroutineContext().ensureActive()
                        val acquired = acquireLease(request, model.id, laneId, excludedAccountIds)
                        if (acquired == null) {
                            if (pool.activeLeaseCount(model.id) > 0 && leaseWaits < maxLeaseWaitAttempts) {
                                leaseWaits++
                                delay(leaseWaitRetryDelayMillis)
                                continue@leaseLoop
                            }
                            synchronized(raceLock) {
                                primaryFallbackOutcome = HedgeAttemptOutcome(
                                    SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED),
                                    lastAccountLabel,
                                    0,
                                    "No available API key for ${model.id}",
                                    isHedge = false
                                )
                            }
                            return@launch
                        }
                        activePrimaryAccountId.set(acquired.account.id)
                        excludedForHedge.add(acquired.account.id)
                        lastAccountLabel = formatLaneAccountLabel(acquired.account)
                        if (!winner.isCompleted) {
                            updateLane(lane.copy(accountLabel = lastAccountLabel, status = SwarmLaneStatus.RUNNING))
                        }
                        try {
                            val apiKey = try {
                                gateway.readApiKey(acquired.account.id)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                if (!isRecoverableApiKeyReadFailure(error)) throw error
                                pool.recordCredentialError(acquired.account.id)
                                excludedAccountIds.add(acquired.account.id)
                                continue@leaseLoop
                            }
                            try {
                                while (true) {
                                    var requestAcceptedForAttempt = false
                                    try {
                                        val result = gateway.generateDetailed(
                                            modelId = model.id,
                                            apiKey = apiKey,
                                            turns = listOf(GeminiTurn("user", prompt)),
                                            settings = settings,
                                            onRequestAccepted = {
                                                if (!requestAcceptedForAttempt) {
                                                    requestAcceptedForAttempt = true
                                                    primaryAcceptedByServer = true
                                                    gateway.recordRequest(acquired.account.id, model.id)
                                                    acceptedCalls.incrementAndGet()
                                                    updateState { it.copy(totalCalls = acceptedCalls.get()) }
                                                }
                                            },
                                            onTokenUsage = { tokens ->
                                                if (tokens > 0) {
                                                    gateway.recordTokenUsage(acquired.account.id, model.id, tokens)
                                                    totalTokens.addAndGet(tokens)
                                                    updateState { it.copy(totalTokens = totalTokens.get()) }
                                                }
                                            },
                                            featureFlags = effectiveFlags,
                                            responseMimeType = responseMimeType
                                        )
                                        pool.recordSuccess(acquired.account.id, model.id)
                                        if (result.blockedBySafety) {
                                            winner.complete(
                                                HedgeAttemptOutcome(
                                                    SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FILTERED_SAFETY),
                                                    lastAccountLabel,
                                                    result.totalTokens ?: 0,
                                                    "Filtered by safety (${result.finishReason ?: "SAFETY"})",
                                                    isHedge = false
                                                )
                                            )
                                            return@launch
                                        }
                                        val sources = result.grounding?.sources.orEmpty().map { source ->
                                            SwarmGroundingSource(
                                                title = source.title,
                                                url = source.uri,
                                                domain = extractDomain(source.uri).ifBlank { null }
                                            )
                                        }
                                        winner.complete(
                                            HedgeAttemptOutcome(
                                                SwarmWorkerResult(laneId, result.text, sources),
                                                lastAccountLabel,
                                                result.totalTokens ?: 0,
                                                null,
                                                isHedge = false
                                            )
                                        )
                                        return@launch
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        val failure = requestFailure(error)
                                        val status = failure.status
                                        if (status != null) {
                                            if (isSafeGeminiFailover(status, failure.errorReason, failure.errorService)) {
                                                pool.recordFailure(
                                                    acquired.account.id, model.id, status, failure.retryAfterSeconds,
                                                    isInvalidApiKey = isInvalidApiKeyError(status, failure.errorReason, failure.errorService),
                                                    isDailyQuotaExceeded = failure.isDailyQuotaExceeded
                                                )
                                                excludedAccountIds.add(acquired.account.id)
                                                continue@leaseLoop
                                            }
                                            synchronized(raceLock) {
                                                primaryFallbackOutcome = HedgeAttemptOutcome(
                                                    SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED),
                                                    lastAccountLabel,
                                                    0,
                                                    explainedMessage(error),
                                                    isHedge = false
                                                )
                                            }
                                            return@launch
                                        }
                                        if (error is IOException && networkRetries < 1) {
                                            networkRetries++
                                            delay(networkRetryDelayMillis)
                                            continue
                                        }
                                        synchronized(raceLock) {
                                            primaryFallbackOutcome = HedgeAttemptOutcome(
                                                SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED),
                                                lastAccountLabel,
                                                0,
                                                explainedMessage(error),
                                                isHedge = false
                                            )
                                        }
                                        return@launch
                                    }
                                }
                            } finally {
                                apiKey.fill(0)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            synchronized(raceLock) {
                                primaryFallbackOutcome = HedgeAttemptOutcome(
                                    SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED),
                                    lastAccountLabel,
                                    0,
                                    explainedMessage(error),
                                    isHedge = false
                                )
                            }
                            return@launch
                        } finally {
                            pool.releaseLease(acquired.lease.leaseId)
                        }
                    }
                } finally {
                    if (!primaryAcceptedByServer) reservedCalls.decrementAndGet()
                    activePrimaryAccountId.set(null)
                    synchronized(raceLock) {
                        primaryFinished = true
                        maybeResolveFallbackLocked()
                    }
                }
            }

            val hedgeJob = launch {
                delay(resolveHedgeDelayMillis(request.config.preset))
                synchronized(raceLock) {
                    if (winner.isCompleted || primaryFinished) return@launch
                    hedgeStarted = true
                }
                try {
                    if (!tryReserveCallSlot(
                            reservedCalls,
                            request.config.maxCallsPerRun,
                            reserveTailForJudge = 1
                        )
                    ) return@launch

                    var hedgeAcceptedByServer = false
                    var hedgeLease: AcquiredApiKeyLease? = null
                    try {
                        val excluded = synchronized(excludedForHedge) {
                            excludedForHedge.toSet()
                        } + listOfNotNull(activePrimaryAccountId.get())
                        val acquiredHedgeLease = acquireHedgeLease(request, model.id, laneId, excluded)
                            ?: return@launch
                        hedgeLease = acquiredHedgeLease
                        val apiKey = try {
                            gateway.readApiKey(acquiredHedgeLease.account.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            if (!isRecoverableApiKeyReadFailure(error)) throw error
                            pool.recordCredentialError(acquiredHedgeLease.account.id)
                            return@launch
                        }
                        try {
                            var requestAcceptedForAttempt = false
                            val result = gateway.generateDetailed(
                                modelId = model.id,
                                apiKey = apiKey,
                                turns = listOf(GeminiTurn("user", prompt)),
                                settings = settings,
                                onRequestAccepted = {
                                    if (!requestAcceptedForAttempt) {
                                        requestAcceptedForAttempt = true
                                        hedgeAcceptedByServer = true
                                        gateway.recordRequest(acquiredHedgeLease.account.id, model.id)
                                        acceptedCalls.incrementAndGet()
                                        updateState { it.copy(totalCalls = acceptedCalls.get()) }
                                    }
                                },
                                onTokenUsage = { tokens ->
                                    if (tokens > 0) {
                                        gateway.recordTokenUsage(acquiredHedgeLease.account.id, model.id, tokens)
                                        totalTokens.addAndGet(tokens)
                                        updateState { it.copy(totalTokens = totalTokens.get()) }
                                    }
                                },
                                featureFlags = effectiveFlags,
                                responseMimeType = responseMimeType
                            )
                            pool.recordSuccess(acquiredHedgeLease.account.id, model.id)
                            if (!result.blockedBySafety && result.text.isNotBlank()) {
                                val sources = result.grounding?.sources.orEmpty().map { source ->
                                    SwarmGroundingSource(
                                        title = source.title,
                                        url = source.uri,
                                        domain = extractDomain(source.uri).ifBlank { null }
                                    )
                                }
                                winner.complete(
                                    HedgeAttemptOutcome(
                                        SwarmWorkerResult(laneId, result.text, sources),
                                        formatLaneAccountLabel(acquiredHedgeLease.account),
                                        result.totalTokens ?: 0,
                                        null,
                                        isHedge = true
                                    )
                                )
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            val failure = requestFailure(error)
                            val status = failure.status
                            if (status != null && isSafeGeminiFailover(
                                    status, failure.errorReason, failure.errorService
                                )
                            ) {
                                pool.recordFailure(
                                    acquiredHedgeLease.account.id, model.id, status, failure.retryAfterSeconds,
                                    isInvalidApiKey = isInvalidApiKeyError(status, failure.errorReason, failure.errorService),
                                    isDailyQuotaExceeded = failure.isDailyQuotaExceeded
                                )
                            }
                        } finally {
                            apiKey.fill(0)
                        }
                    } finally {
                        hedgeLease?.let { pool.releaseLease(it.lease.leaseId) }
                        if (!hedgeAcceptedByServer) reservedCalls.decrementAndGet()
                    }
                } finally {
                    synchronized(raceLock) {
                        hedgeFinished = true
                        maybeResolveFallbackLocked()
                    }
                }
            }

            val selected = winner.await()
            if (selected.isHedge) {
                primaryJob.cancel(CancellationException("Hedge winner selected"))
            } else {
                hedgeJob.cancel(CancellationException("Primary winner selected"))
            }
            selected
        }

        val duration = clock() - started
        if (winning.result.status == SwarmLaneStatus.COMPLETED) {
            recordCompletedWorkerDuration(duration)
            appendGrounding(winning.result.grounding)
            if (winning.isHedge) {
                val wins = hedgedWins.incrementAndGet()
                updateState { it.copy(hedgedWinCount = wins) }
            }
            updateLane(
                lane.copy(
                    accountLabel = winning.accountLabel.ifBlank { lane.accountLabel },
                    status = SwarmLaneStatus.COMPLETED,
                    outputText = winning.result.text,
                    durationMillis = duration,
                    totalTokens = winning.totalTokens,
                    sourcesCount = winning.result.grounding.size,
                    hedgedWin = winning.isHedge
                )
            )
        } else {
            updateLane(
                lane.copy(
                    accountLabel = winning.accountLabel.ifBlank { lane.accountLabel },
                    status = winning.result.status,
                    errorNote = winning.errorNote,
                    durationMillis = duration,
                    totalTokens = winning.totalTokens,
                    hedgedWin = false
                )
            )
        }
        return winning.result
    }

    private suspend fun runPooledWorkerLane(
        request: SwarmRunRequest,
        laneId: String,
        waveIndex: Int,
        role: SwarmAgentRole,
        title: String,
        model: SwarmModelDescriptor,
        prompt: String,
        wantJson: Boolean,
        featureFlags: ChatFeatureFlags,
        effectiveSafetySettings: List<ModelSafetySetting>,
        chatSystemInstruction: String,
        temperatureOverride: Double? = null
    ): SwarmWorkerResult {
        val started = clock()
        var lane = SwarmLaneTrace(
            laneId, waveIndex, role, title, model.id, "", SwarmLaneStatus.QUEUED
        )
        updateLane(lane)
        var acceptedByServer = false
        var reserved = false
        try {
            if (!tryReserveCallSlot(reservedCalls, request.config.maxCallsPerRun, reserveTailForJudge = 1)) {
                lane = lane.copy(status = SwarmLaneStatus.SKIPPED, errorNote = "Skipped: run call budget reached")
                updateLane(lane)
                return SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.SKIPPED)
            }
            reserved = true
            lane = lane.copy(status = SwarmLaneStatus.RUNNING)
            updateLane(lane)
            val settings = buildSettingsForRole(role, model, request.config, effectiveSafetySettings, chatSystemInstruction, temperatureOverride)
            val effectiveFlags = ModelCapabilityRegistry.sanitizeFeatureFlags(model.id, featureFlags)
            val responseMimeType = if (
                wantJson && shouldUseJsonResponseMimeType(
                    model.id, effectiveFlags.googleSearchEnabled, effectiveFlags.urlContextEnabled
                )
            ) "application/json" else null
            if (request.config.turboHedgeEnabled && isRoleEligibleForTurboHedge(role)) {
                reserved = false
                return runHedgedWorkerLane(
                    request = request,
                    laneId = laneId,
                    model = model,
                    prompt = prompt,
                    lane = lane,
                    started = started,
                    settings = settings,
                    effectiveFlags = effectiveFlags,
                    responseMimeType = responseMimeType
                )
            }
            val excludedAccountIds = mutableSetOf<String>()
            var leaseWaits = 0
            var networkRetries = 0
            leaseLoop@ while (true) {
                currentCoroutineContext().ensureActive()
                val acquired = acquireLease(request, model.id, laneId, excludedAccountIds)
                if (acquired == null) {
                    if (pool.activeLeaseCount(model.id) > 0 && leaseWaits < maxLeaseWaitAttempts) {
                        leaseWaits++
                        delay(leaseWaitRetryDelayMillis)
                        continue@leaseLoop
                    }
                    lane = lane.copy(
                        status = SwarmLaneStatus.FAILED,
                        errorNote = "No available API key for ${model.id}",
                        durationMillis = clock() - started
                    )
                    updateLane(lane)
                    return SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED)
                }
                try {
                    val apiKey = try {
                        gateway.readApiKey(acquired.account.id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (!isRecoverableApiKeyReadFailure(error)) throw error
                        pool.recordCredentialError(acquired.account.id)
                        excludedAccountIds.add(acquired.account.id)
                        continue@leaseLoop
                    }
                    try {
                        lane = lane.copy(accountLabel = formatLaneAccountLabel(acquired.account), status = SwarmLaneStatus.RUNNING)
                        updateLane(lane)
                        while (true) {
                            try {
                                val result = gateway.generateDetailed(
                                    modelId = model.id,
                                    apiKey = apiKey,
                                    turns = listOf(GeminiTurn("user", prompt)),
                                    settings = settings,
                                    onRequestAccepted = {
                                        if (!acceptedByServer) {
                                            acceptedByServer = true
                                            gateway.recordRequest(acquired.account.id, model.id)
                                            acceptedCalls.incrementAndGet()
                                            updateState { it.copy(totalCalls = acceptedCalls.get()) }
                                        }
                                    },
                                    onTokenUsage = { tokens ->
                                        if (tokens > 0) {
                                            gateway.recordTokenUsage(acquired.account.id, model.id, tokens)
                                            totalTokens.addAndGet(tokens)
                                            updateState { it.copy(totalTokens = totalTokens.get()) }
                                        }
                                    },
                                    featureFlags = effectiveFlags,
                                    responseMimeType = responseMimeType
                                )
                                pool.recordSuccess(acquired.account.id, model.id)
                                if (result.blockedBySafety) {
                                    lane = lane.copy(
                                        status = SwarmLaneStatus.FILTERED_SAFETY,
                                        errorNote = "Filtered by safety (${result.finishReason ?: "SAFETY"})",
                                        durationMillis = clock() - started,
                                        totalTokens = result.totalTokens ?: 0
                                    )
                                    updateLane(lane)
                                    return SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FILTERED_SAFETY)
                                }
                                val sources = result.grounding?.sources.orEmpty().map { source ->
                                    SwarmGroundingSource(
                                        title = source.title,
                                        url = source.uri,
                                        domain = extractDomain(source.uri).ifBlank { null }
                                    )
                                }
                                recordCompletedWorkerDuration(clock() - started)
                                appendGrounding(sources)
                                lane = lane.copy(
                                    status = SwarmLaneStatus.COMPLETED,
                                    outputText = result.text,
                                    durationMillis = clock() - started,
                                    totalTokens = result.totalTokens ?: 0,
                                    sourcesCount = sources.size
                                )
                                updateLane(lane)
                                return SwarmWorkerResult(laneId, result.text, sources)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                val failure = requestFailure(error)
                                val status = failure.status
                                if (status != null) {
                                    if (isSafeGeminiFailover(status, failure.errorReason, failure.errorService)) {
                                        pool.recordFailure(
                                            acquired.account.id, model.id, status, failure.retryAfterSeconds,
                                            isInvalidApiKey = isInvalidApiKeyError(status, failure.errorReason, failure.errorService),
                                            isDailyQuotaExceeded = failure.isDailyQuotaExceeded
                                        )
                                        excludedAccountIds.add(acquired.account.id)
                                        continue@leaseLoop
                                    }
                                    lane = lane.copy(
                                        status = SwarmLaneStatus.FAILED,
                                        errorNote = explainedMessage(error),
                                        durationMillis = clock() - started
                                    )
                                    updateLane(lane)
                                    return SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED)
                                }
                                if (error is IOException && networkRetries < 1) {
                                    networkRetries++
                                    delay(networkRetryDelayMillis)
                                    continue
                                }
                                lane = lane.copy(
                                    status = SwarmLaneStatus.FAILED,
                                    errorNote = explainedMessage(error),
                                    durationMillis = clock() - started
                                )
                                updateLane(lane)
                                return SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED)
                            }
                        }
                    } finally {
                        apiKey.fill(0)
                    }
                } finally {
                    pool.releaseLease(acquired.lease.leaseId)
                }
            }
        } finally {
            if (reserved && !acceptedByServer) reservedCalls.decrementAndGet()
        }
    }

    private suspend fun runLaneWave(
        request: SwarmRunRequest,
        tasks: List<SwarmSubTask>,
        concurrency: Int,
        waveIndex: Int,
        role: SwarmAgentRole,
        model: SwarmModelDescriptor,
        wantJson: Boolean = false,
        featureFlags: (SwarmSubTask) -> ChatFeatureFlags = { ChatFeatureFlags() },
        temperatureOverride: (SwarmSubTask) -> Double? = { null },
        effectiveSafetySettings: List<ModelSafetySetting>,
        chatSystemInstruction: String
    ): List<SwarmWorkerResult> {
        val parentRunJob = currentCoroutineContext().job
        val semaphore = Semaphore(concurrency.coerceAtLeast(1))
        return supervisorScope {
            tasks.mapIndexed { index, task ->
                async {
                    val laneId = task.id
                    var laneResult: SwarmWorkerResult? = null
                    val workerJob = launch(start = CoroutineStart.LAZY) {
                        if (concurrency > 1 && staggerDelayMillis > 0L && index > 0) {
                            delay(minOf(index, concurrency) * staggerDelayMillis)
                        }
                        semaphore.withPermit {
                            if (laneId !in skippedLaneIds) {
                                laneResult = runPooledWorkerLane(
                                    request, laneId, waveIndex, role, task.title, model,
                                    task.prompt, wantJson, featureFlags(task),
                                    effectiveSafetySettings, chatSystemInstruction,
                                    temperatureOverride(task)
                                )
                            }
                        }
                    }
                    activeLaneJobs[laneId] = workerJob
                    if (laneId in skippedLaneIds) {
                        workerJob.cancel(CancellationException("Lane skipped by user"))
                    } else {
                        workerJob.start()
                    }
                    try {
                        workerJob.join()
                    } finally {
                        activeLaneJobs.remove(laneId)
                    }
                    if (!parentRunJob.isActive) {
                        currentCoroutineContext().ensureActive()
                    }
                    if (laneId in skippedLaneIds) {
                        val old = currentLane(laneId)
                        updateLane((old ?: SwarmLaneTrace(
                            laneId, waveIndex, role, task.title, model.id, "", SwarmLaneStatus.SKIPPED
                        )).copy(status = SwarmLaneStatus.SKIPPED, errorNote = "Skipped by user"))
                        SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.SKIPPED)
                    } else {
                        laneResult ?: SwarmWorkerResult(laneId, "", status = SwarmLaneStatus.FAILED)
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun runPooledStreamingJudge(
        request: SwarmRunRequest,
        model: SwarmModelDescriptor,
        prompt: String,
        waveIndex: Int,
        effectiveSafetySettings: List<ModelSafetySetting>,
        onJudgeTextChunk: ((String) -> Unit)?
    ): Pair<String, GeminiGroundingMetadata?> {
        val laneId = "judge"
        val started = clock()
        var lane = SwarmLaneTrace(
            laneId, waveIndex, SwarmAgentRole.JUDGE, "Final Judge", model.id, "", SwarmLaneStatus.QUEUED
        )
        updateLane(lane)
        if (!tryReserveCallSlot(reservedCalls, request.config.maxCallsPerRun, reserveTailForJudge = 0)) {
            lane = lane.copy(status = SwarmLaneStatus.FAILED, errorNote = "Run call budget exhausted before Final Judge")
            updateLane(lane)
            throw IllegalStateException("The run call budget was exhausted before final synthesis.")
        }
        var acceptedByServer = false
        var textStarted = false
        var reserved = true
        val excludedAccountIds = mutableSetOf<String>()
        var leaseWaits = 0
        var networkRetries = 0
        try {
            lane = lane.copy(status = SwarmLaneStatus.RUNNING)
            updateLane(lane)
            val settings = buildSettingsForRole(
                SwarmAgentRole.JUDGE, model, request.config,
                effectiveSafetySettings, request.chatSystemInstruction
            )
            leaseLoop@ while (true) {
                currentCoroutineContext().ensureActive()
                val acquired = acquireLease(request, model.id, laneId, excludedAccountIds)
                if (acquired == null) {
                    if (pool.activeLeaseCount(model.id) > 0 && leaseWaits < maxLeaseWaitAttempts) {
                        leaseWaits++
                        delay(leaseWaitRetryDelayMillis)
                        continue@leaseLoop
                    }
                    throw IllegalStateException("No available API key for ${model.id}")
                }
                try {
                    val apiKey = try {
                        gateway.readApiKey(acquired.account.id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (!isRecoverableApiKeyReadFailure(error)) throw error
                        pool.recordCredentialError(acquired.account.id)
                        excludedAccountIds.add(acquired.account.id)
                        continue@leaseLoop
                    }
                    try {
                        lane = lane.copy(accountLabel = formatLaneAccountLabel(acquired.account))
                        updateLane(lane)
                        val text = StringBuilder()
                        var maxTokensReported = 0
                        var grounding: GeminiGroundingMetadata? = null
                        var acceptedRecorded = false
                        try {
                            gateway.stream(
                                modelId = model.id,
                                apiKey = apiKey,
                                turns = listOf(GeminiTurn("user", prompt)),
                                settings = settings,
                                onRequestAccepted = {
                                    if (!acceptedRecorded) {
                                        acceptedRecorded = true
                                        acceptedByServer = true
                                        gateway.recordRequest(acquired.account.id, model.id)
                                        acceptedCalls.incrementAndGet()
                                        updateState { it.copy(totalCalls = acceptedCalls.get()) }
                                    }
                                },
                                featureFlags = ChatFeatureFlags()
                            ).collect { event ->
                                if (event.text.isNotEmpty()) {
                                    textStarted = true
                                    text.append(event.text)
                                    updateState { it.copy(streamingJudgeText = text.toString()) }
                                    onJudgeTextChunk?.invoke(event.text)
                                }
                                event.usage?.totalTokenCount?.let { count ->
                                    if (count > maxTokensReported) maxTokensReported = count
                                }
                                event.grounding?.let { grounding = grounding?.merge(it) ?: it }
                            }
                            if (text.isBlank()) throw IllegalStateException("Final judge returned an empty response.")
                            pool.recordSuccess(acquired.account.id, model.id)
                            val sources = grounding?.sources.orEmpty().map { source ->
                                SwarmGroundingSource(
                                    source.title, source.uri, extractDomain(source.uri).ifBlank { null }
                                )
                            }
                            appendGrounding(sources)
                            lane = lane.copy(
                                status = SwarmLaneStatus.COMPLETED,
                                outputText = text.toString(),
                                durationMillis = clock() - started,
                                totalTokens = maxTokensReported,
                                sourcesCount = sources.size
                            )
                            updateLane(lane)
                            return text.toString() to grounding
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            val failure = requestFailure(error)
                            val status = failure.status
                            if (status != null &&
                                isSafeGeminiFailover(status, failure.errorReason, failure.errorService) &&
                                !textStarted
                            ) {
                                pool.recordFailure(
                                    acquired.account.id, model.id, status, failure.retryAfterSeconds,
                                    isInvalidApiKey = isInvalidApiKeyError(status, failure.errorReason, failure.errorService),
                                    isDailyQuotaExceeded = failure.isDailyQuotaExceeded
                                )
                                excludedAccountIds.add(acquired.account.id)
                                continue@leaseLoop
                            }
                            if (status == null && error is IOException && networkRetries < 1 && !textStarted) {
                                networkRetries++
                                delay(networkRetryDelayMillis)
                                continue
                            }
                            lane = lane.copy(
                                status = SwarmLaneStatus.FAILED,
                                errorNote = explainedMessage(error),
                                outputText = text.toString(),
                                durationMillis = clock() - started,
                                totalTokens = maxTokensReported
                            )
                            updateLane(lane)
                            throw error
                        } finally {
                            if (maxTokensReported > 0) {
                                gateway.recordTokenUsage(acquired.account.id, model.id, maxTokensReported)
                                totalTokens.addAndGet(maxTokensReported)
                                updateState { it.copy(totalTokens = totalTokens.get()) }
                            }
                        }
                    } finally {
                        apiKey.fill(0)
                    }
                } finally {
                    pool.releaseLease(acquired.lease.leaseId)
                }
            }
        } finally {
            if (reserved && !acceptedByServer) reservedCalls.decrementAndGet()
        }
    }

    internal suspend fun execute(
        request: SwarmRunRequest,
        onJudgeTextChunk: ((String) -> Unit)? = null
    ): SwarmRunOutcome {
        reservedCalls.set(0)
        acceptedCalls.set(0)
        totalTokens.set(0)
        hedgedWins.set(0)
        synchronized(completedWorkerDurations) { completedWorkerDurations.clear() }
        synchronized(groundingLock) { allGroundingSources.clear() }
        val activeCustomSquad = if (request.config.recipe == SwarmRecipe.CUSTOM_SQUAD) {
            request.customSquad?.takeIf { it.members.isNotEmpty() }?.let {
                sanitizeCustomSquad(it, forceUserOwned = !it.isBuiltIn)
            } ?: builtInCustomSquads().first()
        } else {
            null
        }
        val startedAt = clock()
        updateState {
            SwarmExecutionState(
                runId = request.runId,
                conversationId = request.conversationId,
                recipe = request.config.recipe,
                preset = request.config.preset,
                query = request.query,
                phase = SwarmExecutionPhase.PLANNING,
                statusLabel = "Preparing agents",
                startedAtMillis = startedAt,
                customSquadName = activeCustomSquad?.name,
                hedgedWinCount = hedgedWins.get(),
                documentSummaryLabel = formatAgentDocumentSummaryLabel(request.attachedDocuments)
            )
        }
        try {
            val resolved = resolveSwarmModels(request.config, request.availableModels, request.activeChatModelId)
            val workerModel = request.availableModels.firstOrNull { it.id == resolved.nonSearchWorkerModelId }
                ?: throw IllegalStateException("No compatible worker model is available.")
            val judgeModel = request.availableModels.firstOrNull { it.id == resolved.judgeModelId }
                ?: throw IllegalStateException("No compatible judge model is available.")
            val effectiveSafetySettings = when (request.config.safetyMode) {
                SwarmSafetyMode.MATCH_CHAT -> request.chatSafetySettings
                SwarmSafetyMode.CUSTOM -> request.customAgentSafetySettings
            }
            val usageBeforePool = usageSnapshotFor(request.accounts, workerModel.id)
            val readyKeysCount = pool.countReadyAccountsForSwarm(
                accounts = request.accounts,
                modelId = workerModel.id,
                preferredAccountId = request.preferredAccountId,
                usageByAccountId = usageBeforePool,
                reservePolicy = reservePolicy(request.config),
                reserveFraction = request.config.reserveFraction,
                dailyLimit = ModelCapabilityRegistry.find(workerModel.id)?.requestsPerDay,
                rpmLimit = ModelCapabilityRegistry.find(workerModel.id)?.requestsPerMinute,
                tpmLimit = ModelCapabilityRegistry.find(workerModel.id)?.tokensPerMinute
            )
            val contextBrief = buildPlannerContextBrief(request.recentChatTurns)
            val plannedLaneCount = when (request.config.recipe) {
                SwarmRecipe.BEST_OF_N -> computeTournamentContestantCount(
                    readyKeysCount, request.config.preset, request.config.maxCallsPerRun
                )
                SwarmRecipe.WAR_ROOM -> 3
                SwarmRecipe.DEEP_RESEARCH -> computeAutoAngleCount(
                    readyKeysCount, request.config.preset, request.config.maxCallsPerRun
                )
                SwarmRecipe.CUSTOM_SQUAD -> activeCustomSquad?.let {
                    val count = it.members.size.coerceIn(MIN_CUSTOM_SQUAD_MEMBERS, MAX_CUSTOM_SQUAD_MEMBERS)
                    if (it.pattern == CustomSquadPattern.LEAD_AND_CRITICS) {
                        (count - 1).coerceAtLeast(1)
                    } else {
                        count
                    }
                } ?: MIN_CUSTOM_SQUAD_MEMBERS
                SwarmRecipe.MAP_REDUCE -> planMapReduceExecution(
                    documents = request.attachedDocuments,
                    preset = request.config.preset,
                    readyKeyCount = readyKeysCount,
                    maxCallsPerRun = request.config.maxCallsPerRun,
                    manualConcurrencyCap = request.config.manualConcurrencyCap
                ).chunks.size.coerceAtLeast(1)
            }
            var concurrency = if (request.config.recipe == SwarmRecipe.MAP_REDUCE) {
                planMapReduceExecution(
                    documents = request.attachedDocuments,
                    preset = request.config.preset,
                    readyKeyCount = readyKeysCount,
                    maxCallsPerRun = request.config.maxCallsPerRun,
                    manualConcurrencyCap = request.config.manualConcurrencyCap
                ).plannedConcurrency.coerceAtLeast(1)
            } else {
                computeAdaptiveConcurrency(readyKeysCount, plannedLaneCount, request.config.manualConcurrencyCap)
            }
            updateState {
                it.copy(
                    searchCapabilityWarning = resolved.searchCapabilityWarning,
                    readyKeysCount = readyKeysCount,
                    plannedConcurrency = concurrency,
                    statusLabel = "Agents ready"
                )
            }

            var skippedFollowUpWave = false
            var partialSynthesis = false
            val failedNotes = mutableListOf<String>()
            val workerOutputs = mutableListOf<Pair<String, String>>()
            val contestantOutputs = mutableListOf<Pair<String, String>>()
            val verifierOutputs = mutableListOf<Pair<String, String>>()
            var architectOutput = ""
            var mapReduceFinalJudgeWaveIndex = 2
            var customSquadLeadOutput: Pair<String, String>? = null
            val customSquadMemberOutputs = mutableListOf<Pair<String, String>>()

            when (request.config.recipe) {
                SwarmRecipe.DEEP_RESEARCH -> {
                    updateState { it.copy(phase = SwarmExecutionPhase.PLANNING, statusLabel = "Planning analysis angles") }
                    val planner = runPooledWorkerLane(
                        request, "planner", 1, SwarmAgentRole.PLANNER, "Research Planner",
                        workerModel,
                        buildDeepResearchPlannerPrompt(
                            request.query, contextBrief,
                            computeAutoAngleCount(readyKeysCount, request.config.preset, request.config.maxCallsPerRun)
                        ),
                        wantJson = true,
                        featureFlags = ChatFeatureFlags(),
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    val angleCount = computeAutoAngleCount(
                        readyKeysCount, request.config.preset, request.config.maxCallsPerRun
                    )
                    var tasks = parsePlannerSubTasks(planner.text, request.query, angleCount)
                    if (request.config.requirePlanApproval) {
                        val gate = CompletableDeferred<List<SwarmSubTask>?>()
                        pendingPlanApproval.set(gate)
                        updateState {
                            it.copy(
                                phase = SwarmExecutionPhase.AWAITING_PLAN_APPROVAL,
                                statusLabel = "Review & approve analysis plan",
                                pendingPlanAngles = tasks
                            )
                        }
                        val approved = try {
                            gate.await()
                        } finally {
                            pendingPlanApproval.compareAndSet(gate, null)
                            updateState { it.copy(pendingPlanAngles = emptyList()) }
                        }
                        if (approved == null || approved.isEmpty()) throw SwarmPlanCancelledException()
                        tasks = approved
                        concurrency = computeAdaptiveConcurrency(
                            readyKeysCount, tasks.size, request.config.manualConcurrencyCap
                        )
                        updateState { it.copy(plannedConcurrency = concurrency) }
                    }
                    if (planner.status != SwarmLaneStatus.COMPLETED) {
                        failedNotes += "Planner did not return usable output; deterministic research angles were used."
                    }

                    updateState { it.copy(phase = SwarmExecutionPhase.RESEARCHING, statusLabel = "Running deep analysis lanes") }
                    val workerTasks = tasks.map {
                        it.copy(prompt = buildDeepResearchWorkerPrompt(request.query, it))
                    }
                    val searchResults = runLaneWave(
                        request, workerTasks, concurrency, 2, SwarmAgentRole.WEB_SEARCHER, workerModel,
                        featureFlags = { ChatFeatureFlags() },
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    workerOutputs += searchResults.filter { it.status == SwarmLaneStatus.COMPLETED }
                        .mapNotNull { result ->
                            val title = tasks.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                            result.text.takeIf { it.isNotBlank() }?.let { title to it }
                        }
                    searchResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                        failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                    }
                    if (!canProceedWithPartialSynthesis(workerOutputs.size, tasks.size)) {
                        throw IllegalStateException("No analysis lane completed successfully; there are no findings to synthesize.")
                    }
                    partialSynthesis = searchResults.any { it.status != SwarmLaneStatus.COMPLETED }

                    if (reservedCalls.get() < request.config.maxCallsPerRun - 1) {
                        updateState { it.copy(phase = SwarmExecutionPhase.DETECTING_GAPS, statusLabel = "Checking analysis gaps") }
                        val gap = runPooledWorkerLane(
                            request, "gap_detector", 3, SwarmAgentRole.GAP_DETECTOR, "Gap Detector",
                            workerModel,
                            buildDeepResearchGapPrompt(request.query, workerOutputs),
                            wantJson = true,
                            featureFlags = ChatFeatureFlags(),
                            effectiveSafetySettings = effectiveSafetySettings,
                            chatSystemInstruction = request.chatSystemInstruction
                        )
                        val gapAnalysis = parseGapAnalysis(gap.text)
                        if (gap.status != SwarmLaneStatus.COMPLETED) {
                            failedNotes += "Gap analysis unavailable; follow-up verification was skipped."
                        }
                        val followUps = gapAnalysis.followUpQuestions
                        if (gapAnalysis.shouldSkipFollowUpWave ||
                            reservedCalls.get() >= request.config.maxCallsPerRun - 1
                        ) {
                            skippedFollowUpWave = true
                        } else {
                            updateState { it.copy(phase = SwarmExecutionPhase.VERIFYING, statusLabel = "Verifying flagged gaps") }
                            val verifierTasks = followUps.map {
                                it.copy(prompt = buildDeepResearchVerifierPrompt(
                                    request.query, it, gapAnalysis.summaryOfGaps
                                ))
                            }
                            val verifierResults = runLaneWave(
                                request, verifierTasks, minOf(concurrency, 2), 4,
                                SwarmAgentRole.VERIFIER, workerModel,
                                featureFlags = { ChatFeatureFlags() },
                                effectiveSafetySettings = effectiveSafetySettings,
                                chatSystemInstruction = request.chatSystemInstruction
                            )
                            verifierOutputs += verifierResults.filter { it.status == SwarmLaneStatus.COMPLETED }
                                .mapNotNull { result ->
                                    val title = followUps.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                                    result.text.takeIf { it.isNotBlank() }?.let { title to it }
                                }
                            verifierResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                                failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                            }
                            if (verifierResults.any { it.status != SwarmLaneStatus.COMPLETED }) partialSynthesis = true
                        }
                    } else {
                        skippedFollowUpWave = true
                    }
                }

                SwarmRecipe.MAP_REDUCE -> {
                    val mapReducePlan = planMapReduceExecution(
                        documents = request.attachedDocuments,
                        preset = request.config.preset,
                        readyKeyCount = readyKeysCount,
                        maxCallsPerRun = request.config.maxCallsPerRun,
                        manualConcurrencyCap = request.config.manualConcurrencyCap
                    )
                    require(request.attachedDocuments.isNotEmpty() && mapReducePlan.chunks.isNotEmpty()) {
                        "Attach at least one readable document to run Parallel Map-Reduce."
                    }
                    concurrency = mapReducePlan.plannedConcurrency.coerceAtLeast(1)
                    val effectiveQuery = request.query.trim().ifBlank { MAP_REDUCE_DEFAULT_QUERY }
                    updateState {
                        it.copy(
                            phase = SwarmExecutionPhase.MAPPING,
                            statusLabel = "Wave 1 · Mapping ${mapReducePlan.chunks.size} chunks across ${concurrency}x lanes",
                            plannedConcurrency = concurrency
                        )
                    }
                    val mapTasks = mapReducePlan.chunks.map { chunk ->
                        SwarmSubTask(
                            id = "map-${chunk.index}",
                            title = "Chunk ${chunk.index}/${chunk.totalChunks} · ${chunk.sourceLabel}",
                            prompt = buildMapChunkPrompt(effectiveQuery, chunk)
                        )
                    }
                    val mapResults = runLaneWave(
                        request = request, tasks = mapTasks, concurrency = concurrency, waveIndex = 1,
                        role = SwarmAgentRole.MAPPER, model = workerModel,
                        featureFlags = { ChatFeatureFlags() },
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    var currentFindings: List<Pair<String, String>> = mapResults.mapNotNull { result ->
                        val chunk = mapReducePlan.chunks.firstOrNull { "map-${it.index}" == result.laneId }
                        val output = result.text.trim()
                        if (result.status == SwarmLaneStatus.COMPLETED && chunk != null && output.isNotBlank()) {
                            "Chunk ${chunk.index}/${chunk.totalChunks} (${chunk.sourceLabel})" to output
                        } else null
                    }
                    val completedMapChunks = currentFindings.size
                    if (completedMapChunks < mapReducePlan.chunks.size || mapReducePlan.wasBudgetTruncated) {
                        partialSynthesis = true
                    }
                    mapResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                        failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                    }
                    if (currentFindings.isEmpty()) {
                        throw IllegalStateException("All Map-Reduce chunk workers failed before producing findings.")
                    }

                    var reduceLevel = 1
                    var waveIndex = 2
                    while (currentFindings.size > mapReducePlan.reduceFanIn) {
                        currentCoroutineContext().ensureActive()
                        val remainingCalls = (request.config.maxCallsPerRun - reservedCalls.get()).coerceAtLeast(0)
                        if (remainingCalls <= 1) {
                            partialSynthesis = true
                            break
                        }
                        val groupedIndices = groupForTreeReduce(
                            currentFindings.indices.map { it.toString() }, mapReducePlan.reduceFanIn
                        )
                        val groups = groupedIndices.map { indices ->
                            indices.mapNotNull { it.toIntOrNull()?.let(currentFindings::getOrNull) }
                        }.filter { it.isNotEmpty() }
                        if (groups.size > remainingCalls - 1) {
                            partialSynthesis = true
                            break
                        }
                        updateState {
                            it.copy(
                                phase = SwarmExecutionPhase.REDUCING,
                                statusLabel = "Wave ${waveIndex} · Tree Reduce L${reduceLevel} (${groups.size} groups)"
                            )
                        }
                        val reduceTasks = groups.mapIndexed { groupIndex, group ->
                            SwarmSubTask(
                                id = "reduce-L${reduceLevel}-G${groupIndex + 1}",
                                title = "Reduce L${reduceLevel} · Group ${groupIndex + 1}/${groups.size}",
                                prompt = buildTreeReducePrompt(
                                    effectiveQuery, reduceLevel, groupIndex + 1, groups.size, group
                                )
                            )
                        }
                        val reduceResults = runLaneWave(
                            request = request, tasks = reduceTasks,
                            concurrency = minOf(concurrency, reduceTasks.size), waveIndex = waveIndex,
                            role = SwarmAgentRole.REDUCER, model = workerModel,
                            featureFlags = { ChatFeatureFlags() },
                            effectiveSafetySettings = effectiveSafetySettings,
                            chatSystemInstruction = request.chatSystemInstruction
                        )
                        val nextFindings = reduceResults.mapNotNull { result ->
                            val groupIndex = reduceTasks.indexOfFirst { it.id == result.laneId }
                            val output = result.text.trim()
                            if (result.status == SwarmLaneStatus.COMPLETED && groupIndex >= 0 && output.isNotBlank()) {
                                "Reduce L${reduceLevel} · Group ${groupIndex + 1}" to output
                            } else null
                        }
                        reduceResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                            failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                        }
                        if (nextFindings.isEmpty()) {
                            partialSynthesis = true
                            break
                        }
                        if (nextFindings.size < groups.size) partialSynthesis = true
                        currentFindings = nextFindings
                        reduceLevel++
                        waveIndex++
                    }
                    mapReduceFinalJudgeWaveIndex = waveIndex
                    updateState {
                        it.copy(
                            phase = SwarmExecutionPhase.SYNTHESIZING,
                            statusLabel = "Synthesizing final document analysis",
                            partialSynthesis = partialSynthesis
                        )
                    }
                    val judgeFindings = if (partialSynthesis) {
                        val perItemBudget = (56_000 / currentFindings.size.coerceAtLeast(1)).coerceAtLeast(1)
                        currentFindings.map { (label, summary) ->
                            label to summary.take((perItemBudget - label.length).coerceAtLeast(1))
                        }
                    } else currentFindings
                    val mapReduceJudgePrompt = buildMapReduceJudgePrompt(
                        userQuery = effectiveQuery,
                        documentSummaryLabel = formatAgentDocumentSummaryLabel(request.attachedDocuments).orEmpty(),
                        reducedFindings = judgeFindings,
                        wasBudgetTruncated = mapReducePlan.wasBudgetTruncated,
                        totalChunks = mapReducePlan.chunks.size,
                        completedChunks = completedMapChunks,
                        customStyleInstruction = resolveJudgeSystemInstruction(request.config, request.chatSystemInstruction)
                    )
                    val (finalText, judgeGrounding) = runPooledStreamingJudge(
                        request = request, model = judgeModel, prompt = mapReduceJudgePrompt,
                        waveIndex = mapReduceFinalJudgeWaveIndex,
                        effectiveSafetySettings = effectiveSafetySettings,
                        onJudgeTextChunk = onJudgeTextChunk
                    )
                    val finalSources = deduplicateAndNumberSources(
                        groundingSnapshot() + judgeGrounding?.sources.orEmpty().map {
                            SwarmGroundingSource(it.title, it.uri, extractDomain(it.uri).ifBlank { null })
                        }
                    )
                    val completedAt = clock()
                    val trace = SwarmRunTrace(
                        runId = request.runId, conversationId = request.conversationId,
                        recipe = request.config.recipe, preset = request.config.preset, query = effectiveQuery,
                        startedAtMillis = startedAt, completedAtMillis = completedAt,
                        skippedFollowUpWave = skippedFollowUpWave, partialSynthesis = partialSynthesis,
                        totalCalls = acceptedCalls.get(), totalTokens = totalTokens.get(),
                        lanes = _state.value.lanes, verifiedSources = finalSources,
                        customSquadName = activeCustomSquad?.name,
                        hedgedWinCount = hedgedWins.get(),
                        documentSummaryLabel = formatAgentDocumentSummaryLabel(request.attachedDocuments)
                    )
                    val groundingMetadata = finalSources.takeIf { it.isNotEmpty() }?.let { sources ->
                        GeminiGroundingMetadata(
                            sources = sources.map {
                                GroundingSource(title = it.title, uri = it.url, kind = GroundingSourceKind.WEB_SEARCH)
                            }
                        )
                    }
                    updateState {
                        it.copy(
                            phase = SwarmExecutionPhase.COMPLETED, statusLabel = "Completed",
                            verifiedSources = finalSources, totalCalls = acceptedCalls.get(),
                            totalTokens = totalTokens.get(), completedAtMillis = completedAt,
                            completedTrace = trace, partialSynthesis = partialSynthesis,
                            hedgedWinCount = hedgedWins.get()
                        )
                    }
                    runCatching { withContext(ioDispatcher) { blackBoxStore?.saveTrace(trace) } }
                    return SwarmRunOutcome(
                        finalText = finalText, trace = trace, groundingMetadata = groundingMetadata,
                        judgeModelId = judgeModel.id, partialSynthesis = partialSynthesis,
                        skippedFollowUpWave = skippedFollowUpWave
                    )
                }

                SwarmRecipe.BEST_OF_N -> {
                    val contestantCount = computeTournamentContestantCount(
                        readyKeysCount, request.config.preset, request.config.maxCallsPerRun
                    )
                    val profiles = tournamentContestantProfiles(contestantCount)
                    updateState {
                        it.copy(
                            phase = SwarmExecutionPhase.SOLVING,
                            statusLabel = "Running Best-of-$contestantCount tournament"
                        )
                    }
                    val contestants = profiles.mapIndexed { index, profile ->
                        SwarmSubTask(
                            id = "contestant-${index + 1}",
                            title = "Solver ${index + 1}: ${profile.label}",
                            prompt = buildBestOfNContestantPrompt(
                                request.query, contextBrief, profile, index + 1, profiles.size
                            )
                        )
                    }
                    val temperaturesByLaneId = profiles.mapIndexed { index, profile ->
                        "contestant-${index + 1}" to profile.temperature
                    }.toMap()
                    val results = runLaneWave(
                        request, contestants, minOf(concurrency, contestants.size), 1,
                        SwarmAgentRole.CONTESTANT, workerModel,
                        featureFlags = { ChatFeatureFlags() },
                        temperatureOverride = { task -> temperaturesByLaneId[task.id] },
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    contestantOutputs += results.filter { it.status == SwarmLaneStatus.COMPLETED }
                        .mapNotNull { result ->
                            val title = contestants.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                            result.text.takeIf { it.isNotBlank() }?.let { title to it }
                        }
                    results.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                        failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                    }
                    partialSynthesis = results.any { it.status != SwarmLaneStatus.COMPLETED }
                    if (contestantOutputs.isEmpty()) {
                        throw IllegalStateException("No Best-of-N contestant completed successfully; there are no solutions to judge.")
                    }
                }

                SwarmRecipe.WAR_ROOM -> {
                    updateState { it.copy(phase = SwarmExecutionPhase.ARCHITECTING, statusLabel = "Building baseline architecture") }
                    val architect = runPooledWorkerLane(
                        request, "architect", 1, SwarmAgentRole.ARCHITECT, "Architect",
                        workerModel, buildWarRoomArchitectPrompt(request.query, contextBrief),
                        wantJson = false, featureFlags = ChatFeatureFlags(),
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    if (architect.status != SwarmLaneStatus.COMPLETED || architect.text.isBlank()) {
                        throw IllegalStateException(
                            currentLane("architect")?.errorNote ?: "The Architect lane failed; no baseline solution is available."
                        )
                    }
                    architectOutput = architect.text
                    updateState { it.copy(phase = SwarmExecutionPhase.CRITIQUING, statusLabel = "Running three independent critics") }
                    val critics = buildWarRoomCritics(request.query, architectOutput)
                    val criticResults = runLaneWave(
                        request, critics, minOf(concurrency, critics.size), 2,
                        SwarmAgentRole.CRITIC, workerModel,
                        featureFlags = { ChatFeatureFlags() },
                        effectiveSafetySettings = effectiveSafetySettings,
                        chatSystemInstruction = request.chatSystemInstruction
                    )
                    workerOutputs += criticResults.filter { it.status == SwarmLaneStatus.COMPLETED }
                        .mapNotNull { result ->
                            val title = critics.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                            result.text.takeIf { it.isNotBlank() }?.let { title to it }
                        }
                    criticResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                        failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                    }
                    partialSynthesis = criticResults.any { it.status != SwarmLaneStatus.COMPLETED }
                }

                SwarmRecipe.CUSTOM_SQUAD -> {
                    val squad = activeCustomSquad ?: builtInCustomSquads().first()
                    val members = squad.members.take(MAX_CUSTOM_SQUAD_MEMBERS)
                    when (squad.pattern) {
                        CustomSquadPattern.PARALLEL_SPECIALISTS -> {
                            updateState {
                                it.copy(
                                    phase = SwarmExecutionPhase.SOLVING,
                                    statusLabel = "Running ${squad.name} (${members.size} specialists)"
                                )
                            }
                            val tasks = members.mapIndexed { index, member ->
                                SwarmSubTask(
                                    id = "squad-specialist-${index + 1}-${member.id}",
                                    title = member.name,
                                    prompt = buildCustomSquadSpecialistPrompt(
                                        request.query, contextBrief, squad, member, index + 1, members.size
                                    )
                                )
                            }
                            val temperaturesByTaskId = members.mapIndexed { index, member ->
                                "squad-specialist-${index + 1}-${member.id}" to member.temperature
                            }.toMap()
                            val results = runLaneWave(
                                request,
                                tasks,
                                minOf(concurrency, tasks.size),
                                waveIndex = 1,
                                role = SwarmAgentRole.SPECIALIST,
                                model = workerModel,
                                wantJson = false,
                                featureFlags = { ChatFeatureFlags() },
                                temperatureOverride = { task -> temperaturesByTaskId[task.id] },
                                effectiveSafetySettings = effectiveSafetySettings,
                                chatSystemInstruction = request.chatSystemInstruction
                            )
                            customSquadMemberOutputs += results
                                .filter { it.status == SwarmLaneStatus.COMPLETED }
                                .mapNotNull { result ->
                                    val title = tasks.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                                    result.text.takeIf { it.isNotBlank() }?.let { title to it }
                                }
                            results.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                                failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                            }
                            partialSynthesis = results.any { it.status != SwarmLaneStatus.COMPLETED }
                        }

                        CustomSquadPattern.LEAD_AND_CRITICS -> {
                            val lead = members.first()
                            val critics = members.drop(1)
                            updateState {
                                it.copy(
                                    phase = SwarmExecutionPhase.ARCHITECTING,
                                    statusLabel = "${squad.name}: ${lead.name}"
                                )
                            }
                            val leadResult = runPooledWorkerLane(
                                request,
                                laneId = "squad-lead",
                                waveIndex = 1,
                                role = SwarmAgentRole.ARCHITECT,
                                title = lead.name,
                                model = workerModel,
                                prompt = buildCustomSquadLeadPrompt(request.query, contextBrief, squad, lead),
                                wantJson = false,
                                featureFlags = ChatFeatureFlags(),
                                effectiveSafetySettings = effectiveSafetySettings,
                                chatSystemInstruction = request.chatSystemInstruction,
                                temperatureOverride = lead.temperature
                            )
                            if (leadResult.status == SwarmLaneStatus.COMPLETED && leadResult.text.isNotBlank()) {
                                customSquadLeadOutput = lead.name to leadResult.text
                            } else {
                                failedNotes += "squad-lead: ${currentLane("squad-lead")?.errorNote ?: leadResult.status.name}"
                                partialSynthesis = true
                            }

                            if (critics.isNotEmpty()) {
                                updateState {
                                    it.copy(
                                        phase = SwarmExecutionPhase.CRITIQUING,
                                        statusLabel = "${squad.name}: ${critics.size} reviewers"
                                    )
                                }
                                val leadDraftForCritics = leadResult.text.ifBlank {
                                    "(Lead did not return a draft; address the user's question directly from your role.)"
                                }
                                val criticTasks = critics.mapIndexed { index, critic ->
                                    SwarmSubTask(
                                        id = "squad-critic-${index + 1}-${critic.id}",
                                        title = critic.name,
                                        prompt = buildCustomSquadCriticPrompt(
                                            request.query, contextBrief, squad, lead.name, leadDraftForCritics, critic
                                        )
                                    )
                                }
                                val temperaturesByTaskId = critics.mapIndexed { index, critic ->
                                    "squad-critic-${index + 1}-${critic.id}" to critic.temperature
                                }.toMap()
                                val criticResults = runLaneWave(
                                    request,
                                    criticTasks,
                                    minOf(concurrency, criticTasks.size),
                                    waveIndex = 2,
                                    role = SwarmAgentRole.CRITIC,
                                    model = workerModel,
                                    wantJson = false,
                                    featureFlags = { ChatFeatureFlags() },
                                    temperatureOverride = { task -> temperaturesByTaskId[task.id] },
                                    effectiveSafetySettings = effectiveSafetySettings,
                                    chatSystemInstruction = request.chatSystemInstruction
                                )
                                customSquadMemberOutputs += criticResults
                                    .filter { it.status == SwarmLaneStatus.COMPLETED }
                                    .mapNotNull { result ->
                                        val title = criticTasks.firstOrNull { it.id == result.laneId }?.title ?: result.laneId
                                        result.text.takeIf { it.isNotBlank() }?.let { title to it }
                                    }
                                criticResults.filter { it.status != SwarmLaneStatus.COMPLETED }.forEach {
                                    failedNotes += "${it.laneId}: ${currentLane(it.laneId)?.errorNote ?: it.status.name}"
                                }
                                if (criticResults.any { it.status != SwarmLaneStatus.COMPLETED }) {
                                    partialSynthesis = true
                                }
                            }
                        }
                    }
                    if (customSquadLeadOutput == null && customSquadMemberOutputs.isEmpty()) {
                        throw IllegalStateException("No Custom Squad member completed successfully; there are no findings to judge.")
                    }
                }
            }

            updateState {
                it.copy(
                    phase = SwarmExecutionPhase.SYNTHESIZING,
                    statusLabel = "Synthesizing final answer",
                    partialSynthesis = partialSynthesis,
                    skippedFollowUpWave = skippedFollowUpWave
                )
            }
            val verifiedSources = deduplicateAndNumberSources(groundingSnapshot())
            updateState { it.copy(verifiedSources = verifiedSources) }
            val failedLaneNotes = failedNotes + _state.value.lanes
                .filter { it.status == SwarmLaneStatus.FAILED || it.status == SwarmLaneStatus.SKIPPED || it.status == SwarmLaneStatus.FILTERED_SAFETY }
                .map { "${it.title}: ${it.errorNote ?: it.status.name}" }
            val judgePrompt = when (request.config.recipe) {
                SwarmRecipe.MAP_REDUCE -> error("Map-Reduce returns after its dedicated streaming Judge pipeline.")
                SwarmRecipe.DEEP_RESEARCH -> buildDeepResearchJudgePrompt(
                    request.query, workerOutputs, verifierOutputs, verifiedSources, failedLaneNotes.distinct()
                )
                SwarmRecipe.WAR_ROOM -> buildWarRoomJudgePrompt(
                    request.query, architectOutput, workerOutputs, failedLaneNotes.distinct()
                )
                SwarmRecipe.BEST_OF_N -> buildBestOfNJudgePrompt(
                    request.query, contextBrief, contestantOutputs, failedLaneNotes.distinct()
                )
                SwarmRecipe.CUSTOM_SQUAD -> buildCustomSquadJudgePrompt(
                    request.query,
                    contextBrief,
                    activeCustomSquad ?: builtInCustomSquads().first(),
                    customSquadLeadOutput,
                    customSquadMemberOutputs,
                    failedLaneNotes.distinct()
                )
            }
            val (finalText, judgeGrounding) = runPooledStreamingJudge(
                request = request,
                model = judgeModel,
                prompt = judgePrompt,
                waveIndex = when (request.config.recipe) {
                    SwarmRecipe.BEST_OF_N -> 2
                    SwarmRecipe.WAR_ROOM -> 3
                    SwarmRecipe.DEEP_RESEARCH -> 5
                    SwarmRecipe.CUSTOM_SQUAD -> if (
                        activeCustomSquad?.pattern == CustomSquadPattern.LEAD_AND_CRITICS
                    ) 3 else 2
                    SwarmRecipe.MAP_REDUCE -> mapReduceFinalJudgeWaveIndex
                },
                effectiveSafetySettings = effectiveSafetySettings,
                onJudgeTextChunk = onJudgeTextChunk
            )
            val finalSources = deduplicateAndNumberSources(groundingSnapshot() + judgeGrounding?.sources.orEmpty().map {
                SwarmGroundingSource(it.title, it.uri, extractDomain(it.uri).ifBlank { null })
            })
            val completedAt = clock()
            val trace = SwarmRunTrace(
                runId = request.runId,
                conversationId = request.conversationId,
                recipe = request.config.recipe,
                preset = request.config.preset,
                query = request.query,
                startedAtMillis = startedAt,
                completedAtMillis = completedAt,
                skippedFollowUpWave = skippedFollowUpWave,
                partialSynthesis = partialSynthesis,
                totalCalls = acceptedCalls.get(),
                totalTokens = totalTokens.get(),
                lanes = _state.value.lanes,
                verifiedSources = finalSources,
                customSquadName = activeCustomSquad?.name,
                documentSummaryLabel = formatAgentDocumentSummaryLabel(request.attachedDocuments)
            )
            val groundingMetadata = finalSources.takeIf { it.isNotEmpty() }?.let { sources ->
                GeminiGroundingMetadata(
                    sources = sources.map {
                        GroundingSource(title = it.title, uri = it.url, kind = GroundingSourceKind.WEB_SEARCH)
                    }
                )
            }
            updateState {
                it.copy(
                    phase = SwarmExecutionPhase.COMPLETED,
                    statusLabel = "Completed",
                    verifiedSources = finalSources,
                    totalCalls = acceptedCalls.get(),
                    totalTokens = totalTokens.get(),
                    completedAtMillis = completedAt,
                    completedTrace = trace,
                    partialSynthesis = partialSynthesis,
                    hedgedWinCount = hedgedWins.get()
                )
            }
            runCatching { withContext(ioDispatcher) { blackBoxStore?.saveTrace(trace) } }
            return SwarmRunOutcome(
                finalText = finalText,
                trace = trace,
                groundingMetadata = groundingMetadata,
                judgeModelId = judgeModel.id,
                partialSynthesis = partialSynthesis,
                skippedFollowUpWave = skippedFollowUpWave
            )
        } catch (cancelled: SwarmPlanCancelledException) {
            updateState {
                it.copy(
                    phase = SwarmExecutionPhase.CANCELLED,
                    statusLabel = "Plan cancelled",
                    completedAtMillis = clock(),
                    totalCalls = acceptedCalls.get(),
                    totalTokens = totalTokens.get(),
                    pendingPlanAngles = emptyList()
                )
            }
            throw cancelled
        } catch (cancelled: CancellationException) {
            updateState {
                it.copy(
                    phase = SwarmExecutionPhase.CANCELLED,
                    statusLabel = "Cancelled",
                    completedAtMillis = clock(),
                    totalCalls = acceptedCalls.get(),
                    totalTokens = totalTokens.get()
                )
            }
            throw cancelled
        } catch (error: Exception) {
            updateState {
                it.copy(
                    phase = SwarmExecutionPhase.FAILED,
                    statusLabel = "Failed",
                    errorMessage = explainedMessage(error),
                    completedAtMillis = clock(),
                    totalCalls = acceptedCalls.get(),
                    totalTokens = totalTokens.get()
                )
            }
            throw error
        } finally {
            pendingPlanApproval.getAndSet(null)?.complete(null)
            activeLaneJobs.clear()
            skippedLaneIds.clear()
            pool.releaseAllLeasesForRun(request.runId)
        }
    }
}
