package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.gemini.ChatFeatureFlags
import com.ahmedbadr.myai.gemini.GeminiApiException
import com.ahmedbadr.myai.gemini.GeminiGenerateDetailedResult
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.GeminiStreamEvent
import com.ahmedbadr.myai.gemini.GeminiTurn
import com.ahmedbadr.myai.gemini.GeminiUsageMetadata
import com.ahmedbadr.myai.gemini.GroundingSource
import com.ahmedbadr.myai.gemini.GroundingSourceKind
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.PoolKeyValueStore
import com.ahmedbadr.myai.gemini.SmartApiPool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class ZunoSwarmEngineTest {
    private val workerId = "gemini-3.5-flash-lite"
    private val judgeId = "gemini-3.8-flash"

    @Test
    fun deepResearchSmartFastExitSkipsWave4DeduplicatesSourcesAndRecordsJudgeTokensOnce() = runBlocking {
        val gateway = FakeSwarmGateway().apply {
            judgeUsage = listOf(120, 350)
            searchGrounding = listOf(
                GeminiGroundingMetadata(listOf(GroundingSource("One", "https://example.com/a/?utm_source=x"))),
                GeminiGroundingMetadata(listOf(GroundingSource("One duplicate", "https://example.com/a/")))
            )
        }
        val dir = java.nio.file.Files.createTempDirectory("swarm-engine-trace").toFile()
        try {
            val store = SwarmBlackBoxStore(dir)
            val engine = engine(gateway, store)
            val chunks = CopyOnWriteArrayList<String>()
            val outcome = withTimeout(5_000L) {
                async(Dispatchers.Default) { engine.execute(request(accounts = accounts(3)), chunks::add) }.await()
            }
            assertTrue(outcome.skippedFollowUpWave)
            assertFalse(outcome.trace.lanes.any { it.role == SwarmAgentRole.VERIFIER })
            assertEquals(listOf("A", "B", "C"), chunks.toList())
            assertEquals(listOf(350), gateway.tokenRecords.filter { it.second == judgeId }.map { it.third })
            assertTrue(outcome.trace.verifiedSources.isNotEmpty())
            assertEquals(outcome.trace.verifiedSources.map { it.url }.distinct().size, outcome.trace.verifiedSources.size)
            assertNotNull(outcome.groundingMetadata)
            assertTrue(store.loadTracesForConversation("conv").isNotEmpty())
            assertEquals(0, enginePool(engine).activeLeaseCount())
            assertTrue(gateway.issuedKeyBuffers.all { buf -> buf.all { byte -> byte == 0.toByte() } })
            assertTrue(gateway.calls.any { it.responseMimeType == "application/json" && it.settings.systemInstruction.isEmpty() })
            assertWebToolsDisabled(gateway)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun deepResearchRunsWave4WhenGapsDetectedAndMergesVerifierSources() = runBlocking {
        val gateway = FakeSwarmGateway().apply { gapNeedsFollowUp = true }
        val engine = engine(gateway)
        val outcome = withTimeout(5_000L) {
            async(Dispatchers.Default) { engine.execute(request(accounts = accounts(3))) }.await()
        }
        assertFalse(outcome.skippedFollowUpWave)
        assertTrue(outcome.trace.lanes.any { it.role == SwarmAgentRole.VERIFIER && it.status == SwarmLaneStatus.COMPLETED })
        assertTrue(outcome.trace.verifiedSources.any { it.url.contains("verify.example") })
        assertWebToolsDisabled(gateway)
        assertEquals(outcome.trace.verifiedSources.map { it.url }.distinct().size, outcome.trace.verifiedSources.size)
    }

    @Test
    fun warRoomHandlesSafetyFilterAndSkipStuckLaneWithPartialSynthesis() = runBlocking {
        val gateway = FakeSwarmGateway()
        val started = CompletableDeferred<Unit>()
        val blocked = CompletableDeferred<Unit>()
        gateway.behavior = { call ->
            when {
                call.prompt.contains("Identify subtle edge cases") -> GeminiGenerateDetailedResult("Edge review")
                call.prompt.contains("Verify factual accuracy") -> GeminiGenerateDetailedResult("", finishReason = "SAFETY", blockedBySafety = true)
                call.prompt.contains("Flag unnecessary complexity") -> {
                    started.complete(Unit); blocked.await(); GeminiGenerateDetailedResult("unreachable")
                }
                else -> null
            }
        }
        val engine = engine(gateway)
        val run = async(Dispatchers.Default) { engine.execute(request(recipe = SwarmRecipe.WAR_ROOM, accounts = accounts(4))) }
        withTimeout(5_000L) { started.await() }
        val laneId = engine.state.value.lanes.first {
            it.role == SwarmAgentRole.CRITIC && it.title.contains("Pragmatism")
        }.laneId
        assertTrue(engine.skipLane(laneId))
        val outcome = withTimeout(5_000L) { run.await() }
        assertTrue(outcome.partialSynthesis)
        assertTrue(engine.state.value.lanes.any { it.status == SwarmLaneStatus.FILTERED_SAFETY })
        assertTrue(engine.state.value.lanes.any { it.laneId == laneId && it.status == SwarmLaneStatus.SKIPPED })
        assertEquals(0, enginePool(engine).activeLeaseCount())
        assertTrue(gateway.issuedKeyBuffers.all { it.all { byte -> byte == 0.toByte() } })
        assertWebToolsDisabled(gateway)
    }

    @Test
    fun failoverSwitchesKeyOn429WhileIoExceptionRetriesWithoutBurningOtherKeys() = runBlocking {
        val gateway = FakeSwarmGateway()
        gateway.behavior = { call ->
            if (call.prompt.contains("Create exactly") && call.accountId == "account-1") throw GeminiApiException(429, "rate limited")
            null
        }
        withTimeout(5_000L) {
            async(Dispatchers.Default) { engine(gateway).execute(request(accounts = accounts(3))) }.await()
        }
        assertTrue(gateway.calls.any { it.accountId != "account-1" })
        assertWebToolsDisabled(gateway)

        val ioGateway = FakeSwarmGateway()
        ioGateway.behavior = { call ->
            if (call.prompt.contains("Identify subtle edge cases")) throw IOException("Network reset")
            null
        }
        val ioEngine = engine(ioGateway)
        val outcome = withTimeout(5_000L) {
            async(Dispatchers.Default) { ioEngine.execute(request(recipe = SwarmRecipe.WAR_ROOM, accounts = accounts(3))) }.await()
        }
        assertTrue(outcome.partialSynthesis)
        assertTrue(ioGateway.calls.count { it.prompt.contains("Identify subtle edge cases") } <= 2)
        assertWebToolsDisabled(ioGateway)
        accounts(3).forEach { account -> assertEquals(0, enginePool(ioEngine).snapshot(account.id, workerId).failures) }
    }

    @Test
    fun callBudgetCapIsStrictlyEnforcedUnderParallelExecution() = runBlocking {
        val gateway = FakeSwarmGateway()
        val outcome = withTimeout(5_000L) {
            async(Dispatchers.Default) {
                engine(gateway).execute(request(accounts = accounts(4), config = SwarmConfig(maxCallsPerRun = 4)))
            }.await()
        }
        assertTrue(outcome.trace.totalCalls <= 4)
        assertEquals(1, gateway.requestRecords.count { it.second == judgeId })
        assertTrue(outcome.trace.lanes.any { it.role == SwarmAgentRole.JUDGE && it.status == SwarmLaneStatus.COMPLETED })
        assertWebToolsDisabled(gateway)
    }

    @Test
    fun fullRunCancellationReleasesAllLeasesZerosAllKeysAndBuildPartialFindingsFormatsCompletedLanes() = runBlocking {
        val gateway = FakeSwarmGateway()
        val started = CompletableDeferred<Unit>()
        val blocked = CompletableDeferred<Unit>()
        gateway.behavior = { call ->
            if (call.prompt.contains("Angle:")) { started.complete(Unit); blocked.await() }
            null
        }
        val engine = engine(gateway)
        val parent = launch(Dispatchers.Default) { engine.execute(request(accounts = accounts(3))) }
        withTimeout(5_000L) { started.await() }
        parent.cancelAndJoin()
        assertEquals(SwarmExecutionPhase.CANCELLED, engine.state.value.phase)
        assertEquals(0, enginePool(engine).activeLeaseCount())
        assertTrue(gateway.issuedKeyBuffers.all { it.all { byte -> byte == 0.toByte() } })
        assertWebToolsDisabled(gateway)
        val lane = SwarmLaneTrace("worker", 2, SwarmAgentRole.WEB_SEARCHER, "Finding", workerId, "A",
            SwarmLaneStatus.COMPLETED, outputText = "completed finding")
        assertTrue(buildPartialFindingsMarkdown("question", listOf(lane), emptyList<SwarmNumberedSource>()).contains("completed finding"))
        assertFalse(buildPartialFindingsMarkdown("question",
            listOf(lane.copy(role = SwarmAgentRole.PLANNER, outputText = "raw JSON")), emptyList<SwarmNumberedSource>()).contains("raw JSON"))
        assertTrue(buildPartialFindingsMarkdown("question", emptyList<SwarmLaneTrace>(), emptyList<SwarmNumberedSource>(), "streaming text").contains("streaming text"))
    }

    @Test
    fun workerIsolationStripsChatSystemInstructionWhileJudgeFollowsStyleAndSafetyGate() = runBlocking {
        val gateway = FakeSwarmGateway()
        val chatStyle = "Follow concise chat style"
        engine(gateway).execute(request(
            accounts = accounts(3), config = SwarmConfig(judgeStyleMode = SwarmJudgeStyleMode.BORROW_CHAT_STYLE),
            chatSystemInstruction = chatStyle,
            chatSafetySettings = listOf(ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_LOW_AND_ABOVE"))
        ))
        assertTrue(gateway.calls.filter { it.modelId == workerId }.all { it.settings.systemInstruction.isEmpty() })
        assertTrue(gateway.streamCalls.single().settings.systemInstruction.contains(chatStyle))
        assertWebToolsDisabled(gateway)
        val gemmaGateway = FakeSwarmGateway()
        engine(gemmaGateway).execute(request(
            accounts = accounts(3),
            config = SwarmConfig(workerModelOverrideId = "gemma-4-26b-a4b-it", judgeModelOverrideId = judgeId),
            chatSafetySettings = listOf(ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_LOW_AND_ABOVE"))
        ))
        assertTrue(gemmaGateway.calls.filter { it.modelId.startsWith("gemma") }.all { it.settings.safetySettings.isEmpty() })
    }


    @Test
    fun bestOfNRunsIndependentContestantsThenJudgesEveryCandidateWithoutWebToolsAndPersistsTrace() = runBlocking {
        val gateway = FakeSwarmGateway()
        gateway.behavior = { call ->
            when {
                call.prompt.contains("Contestant 1 of 3") -> GeminiGenerateDetailedResult("Candidate output one")
                call.prompt.contains("Contestant 2 of 3") -> GeminiGenerateDetailedResult("Candidate output two")
                call.prompt.contains("Contestant 3 of 3") -> GeminiGenerateDetailedResult("Candidate output three")
                else -> null
            }
        }
        val dir = java.nio.file.Files.createTempDirectory("swarm-best-of-n-trace").toFile()
        try {
            val store = SwarmBlackBoxStore(dir)
            val engine = engine(gateway, store)
            val outcome = withTimeout(5_000L) {
                async(Dispatchers.Default) {
                    engine.execute(
                        request(
                            recipe = SwarmRecipe.BEST_OF_N,
                            accounts = accounts(8),
                            config = SwarmConfig(
                                recipe = SwarmRecipe.BEST_OF_N,
                                preset = SwarmPreset.BALANCED,
                                workerModelOverrideId = "gemma-4-26b-a4b-it",
                                judgeModelOverrideId = judgeId
                            )
                        )
                    )
                }.await()
            }

            val contestants = gateway.calls.filter { it.prompt.contains("independent tournament contestant") }
            assertEquals(3, contestants.size)
            assertEquals(3, contestants.map { it.accountId }.distinct().size)
            assertEquals(listOf(0.20, 0.45, 0.65), contestants.map { requireNotNull(it.settings.temperature) }.sorted())
            assertTrue(contestants.all { it.modelId == "gemma-4-26b-a4b-it" })
            val judgePrompt = gateway.streamCalls.single().prompt
            assertTrue(judgePrompt.contains("Candidate output one"))
            assertTrue(judgePrompt.contains("Candidate output two"))
            assertTrue(judgePrompt.contains("Candidate output three"))
            assertTrue(judgePrompt.contains("final, impartial tournament Judge"))
            assertEquals(1, outcome.trace.lanes.filter { it.role == SwarmAgentRole.CONTESTANT }.first().waveIndex)
            assertEquals(3, outcome.trace.lanes.count { it.role == SwarmAgentRole.CONTESTANT })
            assertTrue(outcome.trace.lanes.any { it.role == SwarmAgentRole.JUDGE && it.waveIndex == 2 })
            assertEquals(SwarmRecipe.BEST_OF_N, outcome.trace.recipe)
            assertEquals(SwarmRecipe.BEST_OF_N, store.loadTracesForConversation("conv").single().recipe)
            assertEquals(0, enginePool(engine).activeLeaseCount("gemma-4-26b-a4b-it"))
            assertWebToolsDisabled(gateway)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun preFlightPlanApprovalResumesOnlyEditedApprovedAnglesAfterReleasingPlannerLease() = runBlocking {
        val gateway = FakeSwarmGateway()
        val engine = engine(gateway)
        val run = async(Dispatchers.Default) {
            engine.execute(
                request(
                    accounts = accounts(4),
                    config = SwarmConfig(
                        recipe = SwarmRecipe.DEEP_RESEARCH,
                        preset = SwarmPreset.TURBO,
                        workerModelOverrideId = workerId,
                        judgeModelOverrideId = judgeId,
                        requirePlanApproval = true
                    )
                )
            )
        }

        val paused = withTimeout(5_000L) {
            engine.state.first { it.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL }
        }
        assertTrue(paused.pendingPlanAngles.isNotEmpty())
        assertEquals(0, enginePool(engine).activeLeaseCount(workerId))
        val approved = listOf(
            SwarmSubTask("edited-angle", "Edited approved angle", "Inspect the edited scope only"),
            SwarmSubTask("added-angle", "Added approved angle", "Inspect the newly added scope")
        )
        assertTrue(engine.approvePendingPlan(approved))

        val outcome = withTimeout(5_000L) { run.await() }
        val waveTwoCalls = gateway.calls.filter { it.prompt.contains("Angle:") }
        assertEquals(2, waveTwoCalls.size)
        assertTrue(waveTwoCalls.any { it.prompt.contains("Angle: Edited approved angle") })
        assertTrue(waveTwoCalls.any { it.prompt.contains("Angle: Added approved angle") })
        assertFalse(waveTwoCalls.any { it.prompt.contains("Angle: Operations") })
        assertEquals(SwarmExecutionPhase.COMPLETED, engine.state.value.phase)
        assertEquals(SwarmRecipe.DEEP_RESEARCH, outcome.trace.recipe)
        assertEquals(0, enginePool(engine).activeLeaseCount(workerId))
        assertWebToolsDisabled(gateway)
    }

    @Test
    fun preFlightPlanApprovalCancelStopsBeforeWaveTwoAndReleasesAllLeases() = runBlocking {
        val gateway = FakeSwarmGateway()
        val engine = engine(gateway)
        val run = async(Dispatchers.Default) {
            engine.execute(
                request(
                    accounts = accounts(4),
                    config = SwarmConfig(
                        recipe = SwarmRecipe.DEEP_RESEARCH,
                        workerModelOverrideId = workerId,
                        judgeModelOverrideId = judgeId,
                        requirePlanApproval = true
                    )
                )
            )
        }

        withTimeout(5_000L) {
            engine.state.first { it.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL }
        }
        assertEquals(0, enginePool(engine).activeLeaseCount(workerId))
        assertTrue(engine.cancelPendingPlan())
        try {
            run.await()
            fail("Expected plan cancellation to abort the run")
        } catch (_: SwarmPlanCancelledException) {
            // Expected: cancellation must not launch the approved-angle worker wave.
        }
        assertFalse(gateway.calls.any { it.prompt.contains("Angle:") })
        assertEquals(SwarmExecutionPhase.CANCELLED, engine.state.value.phase)
        assertEquals(0, enginePool(engine).activeLeaseCount(workerId))
        assertWebToolsDisabled(gateway)
    }

    private fun assertWebToolsDisabled(gateway: FakeSwarmGateway) {
        assertTrue(gateway.calls.all { !it.featureFlags.googleSearchEnabled && !it.featureFlags.urlContextEnabled })
        assertTrue(gateway.streamCalls.all { !it.featureFlags.googleSearchEnabled && !it.featureFlags.urlContextEnabled })
    }

    private fun request(
        recipe: SwarmRecipe = SwarmRecipe.DEEP_RESEARCH,
        accounts: List<ApiAccountEntity> = accounts(3),
        config: SwarmConfig = SwarmConfig(workerModelOverrideId = workerId, judgeModelOverrideId = judgeId),
        chatSystemInstruction: String = "",
        chatSafetySettings: List<ModelSafetySetting> = emptyList<ModelSafetySetting>()
    ) = SwarmRunRequest(
        runId = "run-1", conversationId = "conv", query = "Explain deterministic distributed scheduling",
        config = config.copy(recipe = recipe), accounts = accounts, preferredAccountId = null,
        activeChatModelId = workerId, chatSystemInstruction = chatSystemInstruction,
        chatSafetySettings = chatSafetySettings,
        availableModels = listOf(
            ModelCapabilityRegistry.require(workerId).toSwarmModelDescriptor(),
            ModelCapabilityRegistry.require(judgeId).toSwarmModelDescriptor(),
            ModelCapabilityRegistry.require("gemma-4-26b-a4b-it").toSwarmModelDescriptor()
        )
    )

    private fun accounts(count: Int) = (1..count).map { index ->
        ApiAccountEntity("account-$index", "Account $index", "Project $index", "alias-$index",
            index == 1, 1_700_000_000_000L, 1_700_000_000_000L)
    }

    private fun engine(gateway: FakeSwarmGateway, store: SwarmBlackBoxStore? = null) = ZunoSwarmEngine(
        pool = SmartApiPool(SwarmEngineTestPoolStore()), gateway = gateway, blackBoxStore = store,
        clock = { 1_700_000_000_000L }, staggerDelayMillis = 0L, networkRetryDelayMillis = 0L,
        leaseWaitRetryDelayMillis = 0L, ioDispatcher = Dispatchers.Default
    )

    private fun enginePool(engine: ZunoSwarmEngine): SmartApiPool {
        val field = ZunoSwarmEngine::class.java.getDeclaredField("pool")
        field.isAccessible = true
        return field.get(engine) as SmartApiPool
    }

    @Test
    fun customSquadParallelSpecialistsRunWithMemberTemperaturesAndCustomJudgeInstructions() = runBlocking {
        val gateway = FakeSwarmGateway()
        val directory = java.nio.file.Files.createTempDirectory("custom-squad-parallel").toFile()
        try {
            val store = SwarmBlackBoxStore(directory)
            val squad = CustomSquad(
                id = "parallel-test", name = "Parallel Review",
                pattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
                members = listOf(
                    CustomSquadMember("a", "Architecture", "Review architecture", 0.20),
                    CustomSquadMember("b", "Performance", "Review performance", 0.45),
                    CustomSquadMember("c", "Security", "Review security", 0.75)
                ),
                judgeInstruction = "Prioritize actionable risks and give exact fixes."
            )
            val outcome = withTimeout(5_000L) {
                engine(gateway, store).execute(
                    request(
                        recipe = SwarmRecipe.CUSTOM_SQUAD,
                        accounts = accounts(4),
                        config = SwarmConfig(workerModelOverrideId = "gemma-4-26b-a4b-it", judgeModelOverrideId = judgeId)
                    ).copy(customSquad = squad)
                )
            }
            assertEquals(3, outcome.trace.lanes.count { it.waveIndex == 1 && it.role == SwarmAgentRole.SPECIALIST })
            val specialistCalls = gateway.calls.filter { call ->
                call.prompt.contains("Architecture") || call.prompt.contains("Performance") || call.prompt.contains("Security")
            }
            assertEquals(3, specialistCalls.size)
            assertEquals(listOf(0.20, 0.45, 0.75), specialistCalls.map { requireNotNull(it.settings.temperature) }.sorted())
            val judgePrompt = gateway.streamCalls.single().prompt
            assertTrue(judgePrompt.contains("Architecture"))
            assertTrue(judgePrompt.contains("Performance"))
            assertTrue(judgePrompt.contains("Security"))
            assertTrue(judgePrompt.contains("SQUAD JUDGE INSTRUCTIONS:"))
            assertTrue(judgePrompt.contains("Prioritize actionable risks and give exact fixes."))
            assertEquals(SwarmRecipe.CUSTOM_SQUAD, outcome.trace.recipe)
            assertEquals(squad.name, outcome.trace.customSquadName)
            assertEquals(squad.name, store.loadTracesForConversation("conv").single().customSquadName)
            assertWebToolsDisabled(gateway)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun customSquadLeadAndCriticsRunSequentialWavesAndJudgeReceivesAllOutputs() = runBlocking {
        val gateway = FakeSwarmGateway()
        val squad = CustomSquad(
            id = "lead-critics-test", name = "Lead Critic Squad",
            pattern = CustomSquadPattern.LEAD_AND_CRITICS,
            members = listOf(
                CustomSquadMember("lead", "Lead Architect", "Create the proposal", 0.20),
                CustomSquadMember("critic-a", "Risk Critic", "Find risks", 0.45),
                CustomSquadMember("critic-b", "Clarity Critic", "Improve clarity", 0.75)
            ),
            judgeInstruction = "Return a concise final plan with explicit trade-offs."
        )
        val outcome = withTimeout(5_000L) {
            engine(gateway).execute(
                request(recipe = SwarmRecipe.CUSTOM_SQUAD, accounts = accounts(4)).copy(customSquad = squad)
            )
        }
        val lead = outcome.trace.lanes.single { it.role == SwarmAgentRole.ARCHITECT }
        val critics = outcome.trace.lanes.filter { it.role == SwarmAgentRole.CRITIC }
        assertEquals(1, lead.waveIndex)
        assertEquals(2, critics.size)
        assertTrue(critics.all { it.waveIndex == 2 })
        val criticCalls = gateway.calls.filter { it.prompt.contains("LEAD PROPOSAL (Lead Architect):") }
        assertEquals(2, criticCalls.size)
        assertTrue(criticCalls.all { it.prompt.contains("Worker finding") })
        val judge = gateway.streamCalls.single()
        assertTrue(judge.prompt.contains("LEAD PROPOSAL (Lead Architect):"))
        assertTrue(judge.prompt.contains("MEMBER OUTPUTS:"))
        assertTrue(judge.prompt.contains("Risk Critic"))
        assertTrue(judge.prompt.contains("Clarity Critic"))
        assertTrue(judge.prompt.contains("SQUAD JUDGE INSTRUCTIONS:"))
        assertTrue(judge.prompt.contains("Return a concise final plan with explicit trade-offs."))
        assertEquals(squad.name, outcome.trace.customSquadName)
        assertEquals(3, outcome.trace.lanes.single { it.role == SwarmAgentRole.JUDGE }.waveIndex)
        assertWebToolsDisabled(gateway)
    }

}

private class SwarmEngineTestPoolStore : PoolKeyValueStore {
    private val booleans = mutableMapOf<String, Boolean>()
    private val strings = mutableMapOf<String, String>()
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = booleans[key] ?: defaultValue
    override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
    override fun getString(key: String): String? = strings[key]
    override fun putString(key: String, value: String) { strings[key] = value }
    override fun putStringSync(key: String, value: String): Boolean { strings[key] = value; return true }
    override fun allKeys(): Set<String> = strings.keys.toSet()
    override fun removeKeys(keys: Set<String>) { keys.forEach(strings::remove) }
}

private data class SwarmGatewayCall(
    val modelId: String, val accountId: String, val featureFlags: ChatFeatureFlags,
    val responseMimeType: String?, val settings: ModelGenerationSettings, val prompt: String
)

private class FakeSwarmGateway : SwarmRuntimeGateway {
    val issuedKeyBuffers = CopyOnWriteArrayList<ByteArray>()
    val requestRecords = CopyOnWriteArrayList<Pair<String, String>>()
    val tokenRecords = CopyOnWriteArrayList<Triple<String, String, Int>>()
    val calls = CopyOnWriteArrayList<SwarmGatewayCall>()
    val streamCalls = CopyOnWriteArrayList<SwarmGatewayCall>()
    var gapNeedsFollowUp = false
    var judgeUsage: List<Int> = emptyList<Int>()
    var searchGrounding: List<GeminiGroundingMetadata> = emptyList<GeminiGroundingMetadata>()
    @Volatile var behavior: suspend (SwarmGatewayCall) -> GeminiGenerateDetailedResult? = { null }
    private val callIndex = java.util.concurrent.atomic.AtomicInteger()

    override suspend fun readApiKey(accountId: String): ByteArray {
        val accountNumber = accountId.substringAfterLast("-").toIntOrNull() ?: 1
        return ByteArray(32) { idx -> if (idx == 0) accountNumber.toByte() else (idx + 1).toByte() }
            .also(issuedKeyBuffers::add)
    }

    override fun usageSnapshots(accountIds: List<String>, modelId: String): Map<String, ModelUsageSnapshot> =
        accountIds.associateWith { ModelUsageSnapshot(0, 0, 0L, 0L, false) }
    override fun recordRequest(accountId: String, modelId: String) { requestRecords += accountId to modelId }
    override fun recordTokenUsage(accountId: String, modelId: String, totalTokens: Int) {
        tokenRecords += Triple(accountId, modelId, totalTokens)
    }

    override suspend fun generateDetailed(
        modelId: String, apiKey: ByteArray, turns: List<GeminiTurn>, settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?, onTokenUsage: ((Int) -> Unit)?,
        featureFlags: ChatFeatureFlags, responseMimeType: String?
    ): GeminiGenerateDetailedResult {
        val prompt = turns.single().text
        val accountId = "account-" + apiKey.first().toInt()
        val call = SwarmGatewayCall(modelId, accountId, featureFlags, responseMimeType, settings, prompt)
        calls += call
        val override = behavior(call)
        if (override != null) {
            onRequestAccepted?.invoke()
            override.totalTokens?.let { if (it > 0) onTokenUsage?.invoke(it) }
            return override
        }
        onRequestAccepted?.invoke()
        val text = when {
            prompt.contains("Create exactly") ->
                """{"angles":[{"title":"Architecture","prompt":"Inspect architecture"},{"title":"Operations","prompt":"Inspect operations"}]}"""
            prompt.contains("Assess whether the findings") ->
                if (gapNeedsFollowUp) """{"needsFollowUp":true,"summaryOfGaps":"One gap","followUpQuestions":[{"title":"Verify gap","prompt":"Verify the missing fact"}]}"""
                else """{"needsFollowUp":false,"summaryOfGaps":"All clear","followUpQuestions":[]}"""
            prompt.contains("Angle:") -> "Search findings"
            prompt.contains("Independently verify") -> "Verified finding"
            prompt.contains("Act as an objective systems architect") -> "Architecture baseline"
            else -> "Worker finding"
        }
        val grounding = when {
            prompt.contains("Angle:") -> searchGrounding.getOrNull(callIndex.getAndIncrement())
                ?: GeminiGroundingMetadata(listOf(GroundingSource("Search", "https://search.example/result")))
            prompt.contains("Independently verify") ->
                GeminiGroundingMetadata(listOf(GroundingSource("Verifier", "https://verify.example/fact")))
            else -> null
        }
        onTokenUsage?.invoke(24)
        return GeminiGenerateDetailedResult(text, grounding, "STOP", 24, false)
    }

    override fun stream(
        modelId: String, apiKey: ByteArray, turns: List<GeminiTurn>, settings: ModelGenerationSettings,
        onRequestAccepted: (() -> Unit)?, featureFlags: ChatFeatureFlags
    ): Flow<GeminiStreamEvent> {
        streamCalls += SwarmGatewayCall(modelId, "judge", featureFlags, null, settings, turns.single().text)
        return flow {
            onRequestAccepted?.invoke()
            emit(GeminiStreamEvent(text = "A"))
            emit(GeminiStreamEvent(text = "B"))
            emit(GeminiStreamEvent(text = "C"))
            (judgeUsage.ifEmpty { listOf(350) }).forEach {
                emit(GeminiStreamEvent(usage = GeminiUsageMetadata(promptTokenCount = 0, candidatesTokenCount = 0, totalTokenCount = it, thoughtsTokenCount = 0)))
            }
            emit(GeminiStreamEvent(grounding = GeminiGroundingMetadata(
                listOf(GroundingSource("Judge source", "https://judge.example/final", GroundingSourceKind.WEB_SEARCH))
            )))
        }
    }
}
