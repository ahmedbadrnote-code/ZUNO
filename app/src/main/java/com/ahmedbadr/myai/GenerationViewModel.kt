package com.ahmedbadr.myai

import androidx.lifecycle.ViewModel
import androidx.compose.runtime.mutableStateOf
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.repository.LocalDataRepository
import com.ahmedbadr.myai.data.repository.SecureApiAccountRepository
import com.ahmedbadr.myai.data.repository.MemorySuggestionGenerator
import com.ahmedbadr.myai.gemini.GeminiChatRepository
import com.ahmedbadr.myai.gemini.GeminiGenerateContentClient
import com.ahmedbadr.myai.gemini.GeminiTurn
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.ErrorRecoveryAction
import com.ahmedbadr.myai.gemini.GeminiErrorExplainer
import com.ahmedbadr.myai.gemini.GeminiOperation
import com.ahmedbadr.myai.gemini.ModelUsageTracker
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.gemini.GroundingSource
import com.ahmedbadr.myai.gemini.GroundingSourceKind
import com.ahmedbadr.myai.swarm.CustomSquad
import com.ahmedbadr.myai.swarm.DefaultSwarmRuntimeGateway
import com.ahmedbadr.myai.swarm.SwarmBlackBoxStore
import com.ahmedbadr.myai.swarm.SwarmConfig
import com.ahmedbadr.myai.swarm.SwarmExtractedDocument
import com.ahmedbadr.myai.swarm.MAP_REDUCE_DEFAULT_QUERY
import com.ahmedbadr.myai.swarm.SwarmRecipe
import com.ahmedbadr.myai.swarm.SwarmExecutionPhase
import com.ahmedbadr.myai.swarm.SwarmExecutionState
import com.ahmedbadr.myai.swarm.SwarmBackgroundRunBridge
import com.ahmedbadr.myai.swarm.SwarmPlanCancelledException
import com.ahmedbadr.myai.swarm.SwarmSubTask
import com.ahmedbadr.myai.swarm.SwarmRunTrace
import com.ahmedbadr.myai.swarm.ZunoSwarmEngine
import com.ahmedbadr.myai.swarm.buildPartialFindingsMarkdown
import com.ahmedbadr.myai.swarm.formatAgentDocumentSummaryLabel
import com.ahmedbadr.myai.swarm.toSwarmModelDescriptor
import com.ahmedbadr.myai.swarm.resolveSwarmModels
import com.ahmedbadr.myai.gemini.SmartApiPool
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID


/**
 * Identifies the generation that currently owns shared streaming UI state.
 *
 * A cancelled coroutine may still execute its catch/finally blocks after a newer
 * generation has started. Only the current run is allowed to publish or clear state.
 */
internal class GenerationRunOwnership {
    private val guard = MonotonicOperationGuard()

    fun begin(): Long = guard.begin()

    fun invalidate(): Long = guard.invalidate()

    fun isCurrent(runId: Long): Boolean = guard.isCurrent(runId)

    fun current(): Long = guard.current()
}



/**
 * Returns the latest user turn when a conversation ends with an unanswered
 * user message or an explicitly saved partial model response.
 *
 * A completed model response always closes the latest turn.
 */
internal fun findInterruptedUserMessage(messages: List<MessageEntity>): MessageEntity? {
    val lastMessage = messages.lastOrNull() ?: return null
    return when {
        lastMessage.role == "user" -> lastMessage
        lastMessage.role in setOf("model", "assistant") && lastMessage.status == "partial" ->
            messages.lastOrNull { it.role == "user" }
        else -> null
    }
}


/**
 * UI state for a response that was interrupted and may be saved separately.
 * Only clear the currently displayed text when it is the exact content that
 * was successfully persisted; a newer response must remain untouched.
 */
data class PartialResponseUiState(
    val text: String,
    val isSaved: Boolean
) {
    fun afterSave(success: Boolean, savedContent: String): PartialResponseUiState {
        if (!success || text != savedContent) return this
        return copy(text = "", isSaved = true)
    }
}

internal enum class BranchSheetMode { FULL, COMPACT }

internal enum class CompactionGenerationStatus { IDLE, GENERATING, READY, ERROR }

internal data class BranchCompactionSheetState(
    val conversationId: String,
    val targetMessageId: String,
    val targetIsUserMessage: Boolean,
    val mode: BranchSheetMode = BranchSheetMode.FULL,
    val keepRecentVerbatim: Boolean = true,
    val useRecommendedSummarizer: Boolean = true,
    val activeModelId: String,
    val recommendedSummarizerModelId: String,
    val beforeTokens: Int,
    val messageCountToBranch: Int,
    val canCompact: Boolean,
    val compactUnavailableReason: String? = null,
    val summarizedMessageCount: Int = 0,
    val preservedVerbatimCount: Int = 0,
    val status: CompactionGenerationStatus = CompactionGenerationStatus.IDLE,
    val summaryDraft: String = "",
    val errorMessage: String? = null,
    val isCreatingBranch: Boolean = false
)

internal data class PendingSwarmPartial(
    val conversationId: String,
    val query: String,
    val judgeModelId: String,
    val markdown: String,
    val trace: SwarmRunTrace,
    val groundingMetadata: GeminiGroundingMetadata?
)

internal data class PendingSwarmRetry(
    val conversationId: String,
    val userMessageId: String,
    val query: String,
    val config: SwarmConfig,
    val accounts: List<ApiAccountEntity>,
    val preferredAccountId: String?,
    val activeChatModelId: String,
    val recentChatTurns: List<Pair<String, String>>,
    val chatSystemInstruction: String,
    val chatSafetySettings: List<ModelSafetySetting>,
    val customAgentSafetySettings: List<ModelSafetySetting>,
    val customSquad: CustomSquad? = null,
    val attachedDocuments: List<SwarmExtractedDocument> = emptyList<SwarmExtractedDocument>()
)

internal class GenerationViewModel(
    private val localData: LocalDataRepository,
    private val chatRepository: GeminiChatRepository,
    private val accountRepository: SecureApiAccountRepository,
    private val usageTracker: ModelUsageTracker,
    private val memorySuggestionGenerator: MemorySuggestionGenerator,
    private val apiPool: SmartApiPool? = null,
    private val swarmBlackBoxStore: SwarmBlackBoxStore? = null,
    private val contextCheckpointStore: ContextCheckpointStore? = null
) : ViewModel() {
    private val generationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val compactionClient = GeminiGenerateContentClient()
    private var compactionJob: Job? = null
    private val compactionGuard = MonotonicOperationGuard()
    private var autoCompactionJob: Job? = null
    private val autoCompactionGuard = MonotonicOperationGuard()
    private val autoCompactionBackoff = AutoCompactionBackoffTracker()

    val isAutoCompacting = mutableStateOf(false)
    val autoCompactingConversationId = mutableStateOf<String?>(null)
    val autoCompactionVersion = mutableStateOf(0L)
    val autoCompactionStatusMessage = mutableStateOf<String?>(null)

    val branchCompactionSheet = mutableStateOf<BranchCompactionSheetState?>(null)
    val isCompacting = mutableStateOf(false)
    val swarmState = mutableStateOf(SwarmExecutionState())
    val isSwarmRunning = mutableStateOf(false)
    val pendingSwarmPartial = mutableStateOf<PendingSwarmPartial?>(null)
    val pendingSwarmRetry = mutableStateOf<PendingSwarmRetry?>(null)
    val pendingPlanDrafts = mutableStateOf<List<SwarmSubTask>>(emptyList())
    private var initializedPlanDraftRunId: String? = null
    val lastPersistedSwarmTrace = mutableStateOf<SwarmRunTrace?>(null)
    val pendingReturnToChatAfterSwarm = mutableStateOf(false)

    val selectedConversationId = mutableStateOf<String?>(null)
    val isSending = mutableStateOf(false)
    val isPreparingSend = mutableStateOf(false)
    val isSavingPartial = mutableStateOf(false)
    val streamingText = mutableStateOf("")
    val streamingGrounding = mutableStateOf<GeminiGroundingMetadata?>(null)
    val retryContext = mutableStateOf<RetryContext?>(null)
    val partialSaved = mutableStateOf(false)
    val errorText = mutableStateOf<String?>(null)
    val errorRecoveryAction = mutableStateOf(ErrorRecoveryAction.NONE)
    val errorIsWarning = mutableStateOf(false)
    val memoryStatus = mutableStateOf<String?>(null)
    val editingMessageId = mutableStateOf<String?>(null)
    val editingOriginalImageNames = mutableStateOf<Set<String>>(emptySet())
    val editingOriginalDocumentNames = mutableStateOf<Set<String>>(emptySet())
    val selectedImages = mutableStateOf<List<StoredGeminiImage>>(emptyList())
    val selectedDocuments = mutableStateOf<List<StoredGeminiDocument>>(emptyList())
    val showSharedPresets = mutableStateOf(false)
    val backupBusy = mutableStateOf(false)
    val backupStatus = mutableStateOf<String?>(null)
    val pendingPostBackupImportTarget = mutableStateOf<PostBackupImportTarget?>(null)
    val postBackupImportEventId = mutableStateOf(0L)

    private var activeJob: Job? = null
    private var preparingJob: Job? = null
    private val generationOwnership = GenerationRunOwnership()
    private var activeSwarmEngine: ZunoSwarmEngine? = null
    private var swarmJob: Job? = null
    private val swarmGuard = MonotonicOperationGuard()
    private var swarmUserStopRequested = false

    fun cancelAutoCompaction() {
        autoCompactionGuard.invalidate()
        autoCompactionJob?.cancel()
        autoCompactionJob = null
        isAutoCompacting.value = false
        autoCompactingConversationId.value = null
    }

    fun notifyContextRecordChanged() {
        autoCompactionVersion.value += 1L
    }

    fun clearAutoCompactionBackoff(conversationId: String) {
        autoCompactionBackoff.clear(conversationId)
    }

    fun clearAutoCompactionStatusMessage() {
        autoCompactionStatusMessage.value = null
    }

    fun triggerRollingCompaction(
        conversationId: String,
        preferredAccountId: String,
        activeModelId: String,
        messages: List<CompactionSourceMessage>,
        isManual: Boolean
    ) {
        val store = contextCheckpointStore ?: return
        if (isSending.value || isPreparingSend.value || isSwarmRunning.value ||
            isCompacting.value || backupBusy.value
        ) return

        if (isAutoCompacting.value) {
            if (!isManual || autoCompactingConversationId.value == conversationId) return
            cancelAutoCompaction()
        }
        if (isManual) {
            autoCompactionBackoff.clear(conversationId)
            autoCompactionStatusMessage.value = null
        } else if (!autoCompactionBackoff.canAttempt(conversationId, System.currentTimeMillis())) {
            return
        }

        val opId = autoCompactionGuard.begin()
        isAutoCompacting.value = true
        autoCompactingConversationId.value = conversationId
        val job = generationScope.launch(start = CoroutineStart.LAZY) {
            try {
                val existingRecord = withContext(Dispatchers.IO) { store.loadRecord(conversationId) }
                val plan = planRollingCompaction(
                    messages = messages,
                    activeCheckpoint = existingRecord?.checkpoint
                )
                if (!plan.canCompact || plan.targetUpToMessageId.isNullOrBlank()) {
                    if (isManual && autoCompactionGuard.isCurrent(opId)) {
                        autoCompactionStatusMessage.value = plan.reasonIfUnavailable
                            ?: "Not enough earlier messages to compact yet."
                    }
                    return@launch
                }

                val summarizerModelId = selectRecommendedCompactionModelId(
                    activeModelId,
                    ModelCapabilityRegistry.chatModels.map {
                        CompactionModelOption(it.id, it.tokensPerMinute ?: 0, it.requestsPerDay ?: 0)
                    }
                )
                val transcript = buildCompactionTranscript(plan.newMessagesToCompact)
                val prompt = buildRollingCompactionPrompt(plan.previousSummary, transcript)
                val summarizerCap = ModelCapabilityRegistry.find(summarizerModelId)
                val compactionSettings = ModelCapabilityRegistry.defaultSettings(summarizerModelId).copy(
                    maxOutputTokens = 1536.coerceAtMost(summarizerCap?.maxOutputTokens ?: 1536)
                )
                val rawSummary = if (apiPool != null) {
                    val accounts = localData.observeApiAccounts().first()
                    runPooledApiRequestWithUsage(
                        pool = apiPool,
                        accounts = accounts,
                        preferredAccountId = preferredAccountId,
                        modelId = summarizerModelId,
                        accountRepository = accountRepository,
                        usageTracker = usageTracker
                    ) { apiKey, onRequestAccepted, onTokenUsage ->
                        compactionClient.generate(
                            modelId = summarizerModelId,
                            apiKey = apiKey,
                            turns = listOf(GeminiTurn("user", prompt)),
                            settings = compactionSettings,
                            onRequestAccepted = onRequestAccepted,
                            onTokenUsage = onTokenUsage
                        )
                    }.first
                } else {
                    var key: ByteArray? = null
                    try {
                        key = accountRepository.readApiKey(preferredAccountId)
                        compactionClient.generate(
                            modelId = summarizerModelId,
                            apiKey = key,
                            turns = listOf(GeminiTurn("user", prompt)),
                            settings = compactionSettings,
                            onRequestAccepted = {
                                usageTracker.recordRequest(preferredAccountId, summarizerModelId)
                            },
                            onTokenUsage = { tokens ->
                                usageTracker.recordTokenUsage(preferredAccountId, summarizerModelId, tokens)
                            }
                        )
                    } finally {
                        key?.fill(0)
                    }
                }
                val cleaned = rawSummary.trim()
                require(cleaned.isNotEmpty()) { "Compaction summary was empty." }
                if (!autoCompactionGuard.isCurrent(opId)) return@launch
                val targetStillExists = withContext(Dispatchers.IO) {
                    localData.observeMessages(conversationId).first().any {
                        it.id == plan.targetUpToMessageId && it.status == "complete"
                    }
                }
                if (!targetStillExists || !autoCompactionGuard.isCurrent(opId)) return@launch

                val previousSnapshot = existingRecord?.checkpoint?.let {
                    ContextCheckpointSnapshot(
                        it.upToMessageId,
                        it.compactedMessageCount,
                        it.summaryText,
                        it.updatedAtMillis
                    )
                }
                val newCheckpoint = ContextCheckpoint(
                    upToMessageId = plan.targetUpToMessageId,
                    compactedMessageCount = plan.totalCompactedMessageCount,
                    summaryText = cleaned,
                    updatedAtMillis = System.currentTimeMillis(),
                    previousCheckpoint = previousSnapshot
                )
                val saved = withContext(Dispatchers.IO) {
                    store.saveCheckpoint(
                        conversationId = conversationId,
                        checkpoint = newCheckpoint,
                        clearPromptAnchor = true
                    )
                }
                if (saved != null && autoCompactionGuard.isCurrent(opId)) {
                    autoCompactionBackoff.recordSuccess(conversationId)
                    autoCompactionVersion.value += 1L
                    if (isManual) {
                        autoCompactionStatusMessage.value =
                            "Compacted ${plan.totalCompactedMessageCount} earlier messages."
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                autoCompactionBackoff.recordFailure(conversationId, System.currentTimeMillis())
                if (isManual && autoCompactionGuard.isCurrent(opId)) {
                    autoCompactionStatusMessage.value = error.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to compact context right now."
                }
            } finally {
                if (autoCompactionGuard.isCurrent(opId)) {
                    isAutoCompacting.value = false
                    autoCompactingConversationId.value = null
                    autoCompactionJob = null
                }
            }
        }
        autoCompactionJob = job
        job.start()
    }

    fun launch(block: suspend CoroutineScope.() -> Unit): Job =
        generationScope.launch(block = block)

    fun recordCompletedBackupImport(target: PostBackupImportTarget) {
        pendingPostBackupImportTarget.value = target
        postBackupImportEventId.value += 1L
    }

    fun cancelGeneration() {
        preparingJob?.cancel()
        activeJob?.cancel()
    }

    fun isCurrentRun(runId: Long): Boolean = generationOwnership.isCurrent(runId)

    fun launchPreparation(block: suspend CoroutineScope.(runId: Long) -> Unit): Boolean {
        if (isSending.value || isPreparingSend.value) return false
        val prepRunId = generationOwnership.begin()
        preparingJob?.cancel()
        activeJob?.cancel()
        activeJob = null
        isPreparingSend.value = true
        val job = generationScope.launch(start = CoroutineStart.LAZY) {
            try {
                block(prepRunId)
            } finally {
                if (generationOwnership.isCurrent(prepRunId)) {
                    isPreparingSend.value = false
                    preparingJob = null
                }
            }
        }
        preparingJob = job
        job.start()
        return true
    }

    fun clearError() {
        errorText.value = null
        errorRecoveryAction.value = ErrorRecoveryAction.NONE
        errorIsWarning.value = false
    }

    fun clearRetryContext() {
        swarmUserStopRequested = false
        swarmGuard.invalidate()
        swarmJob?.cancel()
        swarmJob = null
        activeSwarmEngine = null
        isSwarmRunning.value = false
        pendingSwarmPartial.value = null
        swarmState.value = SwarmExecutionState()
        dismissBranchCompactionSheet()
        generationOwnership.invalidate()
        preparingJob?.cancel()
        preparingJob = null
        activeJob?.cancel()
        activeJob = null
        isPreparingSend.value = false
        isSavingPartial.value = false
        isSending.value = false
        retryContext.value = null
        errorText.value = null
        errorRecoveryAction.value = ErrorRecoveryAction.NONE
        errorIsWarning.value = false
        streamingText.value = ""
        streamingGrounding.value = null
        partialSaved.value = false
    }

    internal fun consumeReturnToChatAfterSwarm() {
        pendingReturnToChatAfterSwarm.value = false
    }

    internal fun dismissSwarmPartial() {
        pendingSwarmPartial.value = null
    }

    internal fun clearSwarmError() {
        if (!isSwarmRunning.value) swarmState.value = swarmState.value.copy(errorMessage = null)
    }

    internal fun skipSwarmLane(laneId: String): Boolean =
        activeSwarmEngine?.skipLane(laneId) ?: false

    internal fun updatePendingPlanAngle(index: Int, title: String, prompt: String) {
        val drafts = pendingPlanDrafts.value
        if (index !in drafts.indices) return
        pendingPlanDrafts.value = drafts.toMutableList().also { items ->
            items[index] = items[index].copy(title = title, prompt = prompt)
        }
    }

    internal fun removePendingPlanAngle(index: Int) {
        val drafts = pendingPlanDrafts.value
        if (drafts.size > 1 && index in drafts.indices) {
            pendingPlanDrafts.value = drafts.filterIndexed { itemIndex, _ -> itemIndex != index }
        }
    }

    internal fun addPendingPlanAngle(title: String = "", prompt: String = "") {
        val drafts = pendingPlanDrafts.value
        if (drafts.size < 6) {
            pendingPlanDrafts.value = drafts + SwarmSubTask(
                id = "custom-${UUID.randomUUID().toString().take(8)}",
                title = title,
                prompt = prompt
            )
        }
    }

    internal fun approvePendingPlan(): Boolean =
        activeSwarmEngine?.approvePendingPlan(pendingPlanDrafts.value) ?: false

    internal fun cancelPendingPlan(): Boolean =
        activeSwarmEngine?.cancelPendingPlan() ?: false

    fun clearPendingSwarmRetry(conversationId: String? = null) {
        if (conversationId == null || pendingSwarmRetry.value?.conversationId == conversationId) {
            pendingSwarmRetry.value = null
        }
    }

    internal fun stopSwarmRun() {
        if (activeSwarmEngine?.state?.value?.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL &&
            activeSwarmEngine?.cancelPendingPlan() == true
        ) return
        swarmUserStopRequested = true
        swarmJob?.cancel()
    }

    internal fun startSwarmRun(
        conversationId: String?,
        query: String,
        config: SwarmConfig,
        accounts: List<ApiAccountEntity>,
        preferredAccountId: String?,
        activeChatModelId: String,
        recentChatTurns: List<Pair<String, String>>,
        chatSystemInstruction: String,
        chatSafetySettings: List<ModelSafetySetting>,
        customAgentSafetySettings: List<ModelSafetySetting>,
        onConversationCreated: ((String) -> Unit)? = null,
        persistedUserContent: String = query,
        customSquad: CustomSquad? = null,
        persistedUserGenerationSettingsJson: String? = null,
        attachedDocuments: List<SwarmExtractedDocument> = emptyList<SwarmExtractedDocument>(),
        existingUserMessageId: String? = null,
        onBackgroundServiceStart: (() -> Unit)? = null
    ) {
        pendingSwarmRetry.value = null
        cancelAutoCompaction()
        val effectiveQuery = query.trim().ifBlank {
            if (config.recipe == SwarmRecipe.MAP_REDUCE && attachedDocuments.isNotEmpty()) MAP_REDUCE_DEFAULT_QUERY else ""
        }
        val displayUserText = persistedUserContent.trim().ifBlank { effectiveQuery }
        if (effectiveQuery.isBlank()) return
        if (apiPool == null) {
            errorText.value = "Smart API Pool is unavailable."
            return
        }

        swarmUserStopRequested = false
        val token = swarmGuard.begin()
        swarmJob?.cancel()
        pendingSwarmPartial.value = null
        errorText.value = null
        isSwarmRunning.value = true

        swarmJob = generationScope.launch {
            var targetConversationId: String? = conversationId
            var persistedUserMessageId: String? = existingUserMessageId
            val runId = UUID.randomUUID().toString()
            val useBackgroundService = config.backgroundRunServiceEnabled
            if (useBackgroundService) {
                val initialBgState = SwarmExecutionState(
                    runId = runId,
                    recipe = config.recipe,
                    preset = config.preset,
                    phase = SwarmExecutionPhase.PLANNING,
                    statusLabel = "Starting Swarm...",
                    startedAtMillis = System.currentTimeMillis(),
                    customSquadName = customSquad?.name
                )
                SwarmBackgroundRunBridge.onRunStarted(
                    runId = runId,
                    initialState = initialBgState,
                    onStopRequested = { stopSwarmRun() }
                )
                onBackgroundServiceStart?.invoke()
            }
            try {
                if (targetConversationId == null) {
                    val created = localData.createConversation(
                        title = displayUserText.take(80),
                        selectedModelId = activeChatModelId
                    )
                    targetConversationId = created.id
                    selectedConversationId.value = created.id
                    onConversationCreated?.invoke(created.id)
                }
                val resolvedConversationId = targetConversationId ?: return@launch
                if (persistedUserMessageId == null) {
                    val savedUser = localData.appendMessage(
                        conversationId = resolvedConversationId,
                        role = "user",
                        content = displayUserText,
                        generationSettingsJson = persistedUserGenerationSettingsJson
                    )
                    persistedUserMessageId = savedUser.id
                }

                val gateway = DefaultSwarmRuntimeGateway(
                    accountRepository = accountRepository,
                    usageTracker = usageTracker,
                    client = compactionClient
                )
                val engine = ZunoSwarmEngine(
                    pool = apiPool,
                    gateway = gateway,
                    blackBoxStore = swarmBlackBoxStore
                )
                activeSwarmEngine = engine
                val request = com.ahmedbadr.myai.swarm.SwarmRunRequest(
                    runId = runId,
                    conversationId = resolvedConversationId,
                    query = effectiveQuery,
                    config = config,
                    accounts = accounts,
                    preferredAccountId = preferredAccountId,
                    activeChatModelId = activeChatModelId,
                    recentChatTurns = recentChatTurns,
                    chatSystemInstruction = chatSystemInstruction,
                    chatSafetySettings = chatSafetySettings,
                    customAgentSafetySettings = customAgentSafetySettings,
                    customSquad = customSquad,
                    attachedDocuments = attachedDocuments
                )
                val stateCollector = launch {
                    engine.state.collect { latest ->
                        if (swarmGuard.isCurrent(token)) {
                            swarmState.value = latest
                            if (useBackgroundService && latest.phase != SwarmExecutionPhase.IDLE) SwarmBackgroundRunBridge.onStateChanged(runId, latest)
                            if (latest.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL &&
                                latest.pendingPlanAngles.isNotEmpty()
                            ) {
                                if (initializedPlanDraftRunId != latest.runId) {
                                    initializedPlanDraftRunId = latest.runId
                                    pendingPlanDrafts.value = latest.pendingPlanAngles
                                }
                            } else if (latest.phase != SwarmExecutionPhase.AWAITING_PLAN_APPROVAL &&
                                (initializedPlanDraftRunId != null || pendingPlanDrafts.value.isNotEmpty())
                            ) {
                                pendingPlanDrafts.value = emptyList()
                                initializedPlanDraftRunId = null
                            }
                        }
                    }
                }
                val outcome = try {
                    engine.execute(request)
                } finally {
                    stateCollector.cancel()
                }
                if (!swarmGuard.isCurrent(token)) return@launch

                val encodedGrounding = GeminiGroundingMetadata.encodeForMessageMetadata(outcome.groundingMetadata)
                val savedMessage = localData.appendMessage(
                    conversationId = resolvedConversationId,
                    role = "model",
                    content = outcome.finalText,
                    modelId = outcome.judgeModelId,
                    status = "complete",
                    generationSettingsJson = encodedGrounding
                )
                val promotedTrace = outcome.trace.copy(messageId = savedMessage.id)
                withContext(Dispatchers.IO) {
                    runCatching { swarmBlackBoxStore?.saveTrace(promotedTrace) }
                }
                lastPersistedSwarmTrace.value = promotedTrace
                val completedState = engine.state.value.copy(
                    phase = SwarmExecutionPhase.COMPLETED,
                    statusLabel = "Completed",
                    completedTrace = promotedTrace
                )
                swarmState.value = completedState
                if (useBackgroundService) SwarmBackgroundRunBridge.onRunFinished(runId, completedState)
                if (config.oneShotReturnToChat) pendingReturnToChatAfterSwarm.value = true
            } catch (_: SwarmPlanCancelledException) {
                pendingPlanDrafts.value = emptyList()
                initializedPlanDraftRunId = null
                if (swarmGuard.isCurrent(token)) {
                    swarmState.value = (activeSwarmEngine?.state?.value ?: swarmState.value).copy(
                        phase = SwarmExecutionPhase.CANCELLED,
                        statusLabel = "Plan cancelled",
                        pendingPlanAngles = emptyList()
                    )
                }
                if (useBackgroundService) SwarmBackgroundRunBridge.onRunFinished(
                    runId, if (swarmGuard.isCurrent(token)) swarmState.value else null
                )
            } catch (cancelled: CancellationException) {
                val convId = targetConversationId
                val snap = activeSwarmEngine?.state?.value ?: swarmState.value
                if (swarmUserStopRequested && convId != null &&
                    snap.phase != SwarmExecutionPhase.AWAITING_PLAN_APPROVAL
                ) {
                    val partialMd = buildPartialFindingsMarkdown(
                        effectiveQuery, snap.lanes, snap.verifiedSources, snap.streamingJudgeText
                    )
                    if (partialMd.isNotBlank()) {
                        val judgeId = resolveSwarmModels(
                            config,
                            ModelCapabilityRegistry.chatModels.map { it.toSwarmModelDescriptor() },
                            activeChatModelId
                        ).judgeModelId
                        val partialTrace = SwarmRunTrace(
                            runId = runId,
                            conversationId = convId,
                            messageId = null,
                            recipe = config.recipe,
                            preset = config.preset,
                            query = effectiveQuery,
                            startedAtMillis = snap.startedAtMillis,
                            completedAtMillis = System.currentTimeMillis(),
                            skippedFollowUpWave = snap.skippedFollowUpWave,
                            partialSynthesis = true,
                            totalCalls = snap.totalCalls,
                            totalTokens = snap.totalTokens,
                            lanes = snap.lanes,
                            verifiedSources = snap.verifiedSources,
                            documentSummaryLabel = formatAgentDocumentSummaryLabel(attachedDocuments),
                        hedgedWinCount = snap.hedgedWinCount
                        )
                        val partialGrounding = snap.verifiedSources.takeIf { it.isNotEmpty() }?.let { sources ->
                            GeminiGroundingMetadata(
                                sources = sources.map {
                                    GroundingSource(
                                        title = it.title,
                                        uri = it.url,
                                        kind = GroundingSourceKind.WEB_SEARCH
                                    )
                                }
                            )
                        }
                        pendingSwarmPartial.value = PendingSwarmPartial(
                            convId, effectiveQuery, judgeId, partialMd, partialTrace, partialGrounding
                        )
                    }
                }
                if (swarmGuard.isCurrent(token) && pendingSwarmPartial.value == null &&
                    convId != null && persistedUserMessageId != null
                ) {
                    pendingSwarmRetry.value = PendingSwarmRetry(
                        conversationId = convId,
                        userMessageId = persistedUserMessageId!!,
                        query = effectiveQuery,
                        config = config,
                        accounts = accounts,
                        preferredAccountId = preferredAccountId,
                        activeChatModelId = activeChatModelId,
                        recentChatTurns = recentChatTurns,
                        chatSystemInstruction = chatSystemInstruction,
                        chatSafetySettings = chatSafetySettings,
                        customAgentSafetySettings = customAgentSafetySettings,
                        customSquad = customSquad,
                        attachedDocuments = attachedDocuments
                    )
                }
                if (snap.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL) {
                    pendingPlanDrafts.value = emptyList()
                    initializedPlanDraftRunId = null
                }
                if (swarmGuard.isCurrent(token)) {
                    swarmState.value = (activeSwarmEngine?.state?.value ?: swarmState.value).copy(
                        phase = SwarmExecutionPhase.CANCELLED,
                        statusLabel = "Swarm stopped",
                        pendingPlanAngles = emptyList()
                    )
                }
                if (useBackgroundService) SwarmBackgroundRunBridge.onRunFinished(
                    runId, if (swarmGuard.isCurrent(token)) swarmState.value else null
                )
                throw cancelled
            } catch (error: Exception) {
                if (swarmGuard.isCurrent(token) && targetConversationId != null && persistedUserMessageId != null) {
                    pendingSwarmRetry.value = PendingSwarmRetry(
                        conversationId = targetConversationId!!,
                        userMessageId = persistedUserMessageId!!,
                        query = effectiveQuery,
                        config = config,
                        accounts = accounts,
                        preferredAccountId = preferredAccountId,
                        activeChatModelId = activeChatModelId,
                        recentChatTurns = recentChatTurns,
                        chatSystemInstruction = chatSystemInstruction,
                        chatSafetySettings = chatSafetySettings,
                        customAgentSafetySettings = customAgentSafetySettings,
                        customSquad = customSquad,
                        attachedDocuments = attachedDocuments
                    )
                }
                if (swarmGuard.isCurrent(token)) {
                    val explained = GeminiErrorExplainer.explain(error, GeminiOperation.CHAT)
                    errorText.value = explained.message
                    errorRecoveryAction.value = explained.action
                    errorIsWarning.value = explained.isWarningOnly
                    swarmState.value = (activeSwarmEngine?.state?.value ?: swarmState.value).copy(
                        phase = SwarmExecutionPhase.FAILED,
                        errorMessage = explained.message
                    )
                }
                if (useBackgroundService) SwarmBackgroundRunBridge.onRunFinished(
                    runId, if (swarmGuard.isCurrent(token)) swarmState.value else null
                )
            } finally {
                if (useBackgroundService) SwarmBackgroundRunBridge.onRunFinished(
                    runId, if (swarmGuard.isCurrent(token)) swarmState.value else null
                )
                if (swarmGuard.isCurrent(token)) {
                    isSwarmRunning.value = false
                    activeSwarmEngine = null
                    swarmJob = null
                }
            }
        }
    }

    fun retryFailedSwarmRun(
        accountsOverride: List<ApiAccountEntity>? = null,
        preferredAccountIdOverride: String? = null,
        onBackgroundServiceStart: (() -> Unit)? = null
    ): Boolean {
        val pending = pendingSwarmRetry.value ?: return false
        if (isSwarmRunning.value || isSending.value || isPreparingSend.value) return false
        startSwarmRun(
            conversationId = pending.conversationId,
            query = pending.query,
            config = pending.config,
            accounts = accountsOverride ?: pending.accounts,
            preferredAccountId = preferredAccountIdOverride ?: pending.preferredAccountId,
            activeChatModelId = pending.activeChatModelId,
            recentChatTurns = pending.recentChatTurns,
            chatSystemInstruction = pending.chatSystemInstruction,
            chatSafetySettings = pending.chatSafetySettings,
            customAgentSafetySettings = pending.customAgentSafetySettings,
            customSquad = pending.customSquad,
            attachedDocuments = pending.attachedDocuments,
            existingUserMessageId = pending.userMessageId,
            onBackgroundServiceStart = onBackgroundServiceStart
        )
        return true
    }

    internal fun savePendingSwarmPartial() {
        val pending = pendingSwarmPartial.value ?: return
        pendingSwarmPartial.value = null
        generationScope.launch {
            try {
                val encodedGrounding = GeminiGroundingMetadata.encodeForMessageMetadata(pending.groundingMetadata)
                val saved = localData.appendMessage(
                    conversationId = pending.conversationId,
                    role = "model",
                    content = pending.markdown,
                    modelId = pending.judgeModelId,
                    status = "partial",
                    generationSettingsJson = encodedGrounding
                )
                val promoted = pending.trace.copy(messageId = saved.id)
                withContext(Dispatchers.IO) {
                    runCatching { swarmBlackBoxStore?.saveTrace(promoted) }
                }
                lastPersistedSwarmTrace.value = promoted
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorText.value = error.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to save partial swarm findings."
            }
        }
    }

    fun openBranchCompactionSheet(state: BranchCompactionSheetState) {
        compactionGuard.invalidate()
        compactionJob?.cancel()
        compactionJob = null
        isCompacting.value = false
        branchCompactionSheet.value = state
    }

    fun updateBranchCompactionSheet(transform: (BranchCompactionSheetState) -> BranchCompactionSheetState) {
        branchCompactionSheet.value = branchCompactionSheet.value?.let(transform)
    }

    fun cancelCompactionSummary() {
        compactionGuard.invalidate()
        compactionJob?.cancel()
        compactionJob = null
        isCompacting.value = false
        branchCompactionSheet.value = branchCompactionSheet.value?.copy(
            status = CompactionGenerationStatus.IDLE,
            errorMessage = null
        )
    }

    fun dismissBranchCompactionSheet() {
        compactionGuard.invalidate()
        compactionJob?.cancel()
        compactionJob = null
        isCompacting.value = false
        branchCompactionSheet.value = null
    }

    fun setBranchCompactionCreating(creating: Boolean) {
        branchCompactionSheet.value = branchCompactionSheet.value?.copy(isCreatingBranch = creating)
    }

    fun generateCompactionSummary(
        preferredAccountId: String,
        summarizerModelId: String,
        transcript: String,
        summarizedMessageCount: Int,
        preservedVerbatimCount: Int
    ) {
        val sheet = branchCompactionSheet.value ?: return
        if (sheet.isCreatingBranch || isSending.value || isPreparingSend.value || backupBusy.value) return

        val opId = compactionGuard.begin()
        compactionJob?.cancel()
        isCompacting.value = true
        branchCompactionSheet.value = sheet.copy(
            status = CompactionGenerationStatus.GENERATING,
            errorMessage = null,
            summarizedMessageCount = summarizedMessageCount,
            preservedVerbatimCount = preservedVerbatimCount
        )

        val job = generationScope.launch(start = CoroutineStart.LAZY) {
            try {
                val prompt = buildCompactionPrompt(transcript)
                val summarizerCap = ModelCapabilityRegistry.find(summarizerModelId)
                val compactionSettings = ModelCapabilityRegistry.defaultSettings(summarizerModelId).copy(
                    maxOutputTokens = 1536.coerceAtMost(summarizerCap?.maxOutputTokens ?: 1536)
                )
                val rawSummary = if (apiPool != null) {
                    val accounts = localData.observeApiAccounts().first()
                    runPooledApiRequestWithUsage(
                        pool = apiPool,
                        accounts = accounts,
                        preferredAccountId = preferredAccountId,
                        modelId = summarizerModelId,
                        accountRepository = accountRepository,
                        usageTracker = usageTracker
                    ) { apiKey, onRequestAccepted, onTokenUsage ->
                        compactionClient.generate(
                            modelId = summarizerModelId,
                            apiKey = apiKey,
                            turns = listOf(GeminiTurn("user", prompt)),
                            settings = compactionSettings,
                            onRequestAccepted = onRequestAccepted,
                            onTokenUsage = onTokenUsage
                        )
                    }.first
                } else {
                    var key: ByteArray? = null
                    try {
                        key = accountRepository.readApiKey(preferredAccountId)
                        compactionClient.generate(
                            modelId = summarizerModelId,
                            apiKey = key,
                            turns = listOf(GeminiTurn("user", prompt)),
                            settings = compactionSettings,
                            onRequestAccepted = { usageTracker.recordRequest(preferredAccountId, summarizerModelId) },
                            onTokenUsage = { tokens ->
                                usageTracker.recordTokenUsage(preferredAccountId, summarizerModelId, tokens)
                            }
                        )
                    } finally {
                        key?.fill(0)
                    }
                }
                val cleaned = rawSummary.trim()
                require(cleaned.isNotEmpty()) { "Summary response was empty. Please retry." }
                if (compactionGuard.isCurrent(opId)) {
                    branchCompactionSheet.value = branchCompactionSheet.value?.copy(
                        status = CompactionGenerationStatus.READY,
                        summaryDraft = cleaned,
                        errorMessage = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (compactionGuard.isCurrent(opId)) {
                    val explained = explainGeminiErrorDetails(error, GeminiOperation.CHAT).message
                    branchCompactionSheet.value = branchCompactionSheet.value?.copy(
                        status = CompactionGenerationStatus.ERROR,
                        errorMessage = explained
                    )
                }
            } finally {
                if (compactionGuard.isCurrent(opId)) {
                    isCompacting.value = false
                    compactionJob = null
                }
            }
        }
        compactionJob = job
        job.start()
    }

    fun startStreaming(
        context: RetryContext,
        retry: Boolean,
        existingMessage: Boolean = false,
        memoryEnabled: Boolean,
        memorySuggestionsEnabled: Boolean,
        expectedRunId: Long? = null
    ) {
        if (pendingSwarmRetry.value?.conversationId == context.conversationId) {
            pendingSwarmRetry.value = null
        }
        cancelAutoCompaction()
        if (expectedRunId != null) {
            if (!generationOwnership.isCurrent(expectedRunId)) return
            preparingJob = null
            isPreparingSend.value = false
        } else {
            preparingJob?.cancel()
            preparingJob = null
            isPreparingSend.value = false
        }
        isSavingPartial.value = false
        val runId = generationOwnership.begin()
        activeJob?.cancel()
        streamingText.value = ""
        streamingGrounding.value = null
        errorText.value = null
        errorRecoveryAction.value = ErrorRecoveryAction.NONE
        errorIsWarning.value = false
        partialSaved.value = false
        retryContext.value = context
        isSending.value = true
        val job = generationScope.launch(start = CoroutineStart.LAZY) {
            var completed = false
            var actualAccountId = context.accountId
            var lastFinishReason: String? = null
            try {
                val memoryContext = if (memoryEnabled) {
                    localData.activeMemories().joinToString("\n") { "- ${it.title}: ${it.content}" }
                } else ""
                val stream = if (retry) {
                    chatRepository.retryLastMessage(
                        conversationId = context.conversationId,
                        accountId = context.accountId,
                        modelId = context.modelId,
                        settings = context.settings,
                        featureFlags = context.featureFlags,
                        memoryContext = memoryContext
                    )
                } else if (existingMessage) {
                    chatRepository.streamExistingMessage(
                        conversationId = context.conversationId,
                        accountId = context.accountId,
                        modelId = context.modelId,
                        settings = context.settings,
                        featureFlags = context.featureFlags,
                        memoryContext = memoryContext
                    )
                } else {
                    chatRepository.streamMessage(
                        conversationId = context.conversationId,
                        accountId = context.accountId,
                        modelId = context.modelId,
                        message = context.message,
                        settings = context.settings,
                        attachmentsJson = context.attachmentsJson,
                        featureFlags = context.featureFlags,
                        memoryContext = memoryContext
                    )
                }
                stream.collect { event ->
                    if (event.finishReason != null) lastFinishReason = event.finishReason
                    event.accountId?.let { actualAccountId = it }
                    if (generationOwnership.isCurrent(runId) && event.text.isNotEmpty()) {
                        streamingText.value += event.text
                    }
                    if (generationOwnership.isCurrent(runId) && event.grounding != null) {
                        streamingGrounding.value = (streamingGrounding.value ?: GeminiGroundingMetadata()).merge(event.grounding)
                    }
                }
                completed = true
                if (generationOwnership.isCurrent(runId) && memoryEnabled && memorySuggestionsEnabled && streamingText.value.isNotBlank()) {
                    val completedReply = streamingText.value
                    generationScope.launch {
                        var suggestionKey: ByteArray? = null
                        try {
                            val exchange = localData.observeMessages(context.conversationId).first()
                            val latestUser = exchange.lastOrNull { it.role == "user" }?.content.orEmpty()
                            if (latestUser.isNotBlank()) {
                                val suggestions = if (apiPool != null) {
                                    val accounts = localData.observeApiAccounts().first()
                                    runPooledApiRequestWithUsage(
                                        pool = apiPool,
                                        accounts = accounts,
                                        preferredAccountId = actualAccountId,
                                        modelId = context.modelId,
                                        accountRepository = accountRepository,
                                        usageTracker = usageTracker
                                    ) { apiKey, onRequestAccepted, onTokenUsage ->
                                        memorySuggestionGenerator.suggest(
                                            modelId = context.modelId,
                                            apiKey = apiKey,
                                            userMessage = latestUser,
                                            assistantReply = completedReply,
                                            onRequestAccepted = onRequestAccepted,
                                            onTokenUsage = onTokenUsage
                                        )
                                    }.first
                                } else {
                                    suggestionKey = accountRepository.readApiKey(actualAccountId)
                                    try {
                                        memorySuggestionGenerator.suggest(
                                            modelId = context.modelId,
                                            apiKey = suggestionKey!!,
                                            userMessage = latestUser,
                                            assistantReply = completedReply,
                                            onRequestAccepted = { usageTracker.recordRequest(actualAccountId, context.modelId) },
                                            onTokenUsage = { tokens -> usageTracker.recordTokenUsage(actualAccountId, context.modelId, tokens) }
                                        )
                                    } finally {
                                        suggestionKey?.fill(0)
                                    }
                                }
                                suggestions.forEach { (title, content) ->
                                    localData.addMemory(title, content, source = "suggested", status = "pending")
                                }
                                if (suggestions.isNotEmpty()) memoryStatus.value = "New memory suggestions are waiting for your approval."
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Memory suggestions are optional and must never turn a successful chat into a failure.
                        } finally {
                            suggestionKey?.fill(0)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                if (generationOwnership.isCurrent(runId)) {
                    errorText.value = if (streamingText.value.isNotBlank()) {
                        "Response stopped. You can save the partial text or retry."
                    } else {
                        "Generation stopped. You can retry the last message."
                    }
                    errorRecoveryAction.value = ErrorRecoveryAction.RETRY
                    errorIsWarning.value = false
                }
                throw cancelled
            } catch (error: Exception) {
                if (generationOwnership.isCurrent(runId)) {
                    val explained = explainGeminiErrorDetails(
                        error,
                        GeminiOperation.CHAT,
                        hasPartialResponse = streamingText.value.isNotBlank()
                    )
                    errorText.value = explained.message
                    errorRecoveryAction.value = explained.action
                    errorIsWarning.value = explained.isWarningOnly
                }
            } finally {
                if (generationOwnership.isCurrent(runId)) {
                    if (completed) {
                        autoCompactionVersion.value += 1L
                        streamingText.value = ""
                        streamingGrounding.value = null
                        retryContext.value = null
                        partialSaved.value = false
                        val abnormalFinish = GeminiErrorExplainer.explainAbnormalFinishReason(lastFinishReason)
                        if (abnormalFinish != null) {
                            errorText.value = abnormalFinish.message
                            errorRecoveryAction.value = abnormalFinish.action
                            errorIsWarning.value = abnormalFinish.isWarningOnly
                        } else {
                            errorText.value = null
                            errorRecoveryAction.value = ErrorRecoveryAction.NONE
                            errorIsWarning.value = false
                        }
                    }
                    isSending.value = false
                    activeJob = null
                }
            }
        }
        activeJob = job
        job.start()
    }

    fun savePartialResponse() {
        if (isSavingPartial.value || partialSaved.value) return
        val context = retryContext.value ?: return
        val content = streamingText.value
        if (content.isBlank()) return
        val expectedRunId = generationOwnership.current()
        isSavingPartial.value = true
        generationScope.launch {
            try {
                chatRepository.savePartialResponse(
                    conversationId = context.conversationId,
                    modelId = context.modelId,
                    content = content
                )
                if (generationOwnership.isCurrent(expectedRunId)) {
                    val savedState = PartialResponseUiState(
                        text = streamingText.value,
                        isSaved = partialSaved.value
                    ).afterSave(success = true, savedContent = content)
                    streamingText.value = savedState.text
                    partialSaved.value = savedState.isSaved
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generationOwnership.isCurrent(expectedRunId)) {
                    errorText.value = error.message ?: "Unable to save partial response"
                }
            } finally {
                if (generationOwnership.isCurrent(expectedRunId)) {
                    isSavingPartial.value = false
                }
            }
        }
    }

    override fun onCleared() {
        if (SwarmBackgroundRunBridge.hasActiveRun()) SwarmBackgroundRunBridge.requestStop()
        cancelAutoCompaction()
        generationScope.cancel()
        super.onCleared()
    }
}
