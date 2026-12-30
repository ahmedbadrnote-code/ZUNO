package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.gemini.GeminiGenerateContentClient
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class SwarmBlackBoxAndPromptTest {
    private val client = GeminiGenerateContentClient()
    private val key = "test-key".toByteArray()

    @Test
    fun buildRequestBodyIncludesOptionalResponseMimeTypeAndOmitsWhenNull() {
        val modelId = "gemini-3.5-flash-lite"
        val settings = ModelCapabilityRegistry.defaultSettings(modelId)
        val turn = listOf(com.ahmedbadr.myai.gemini.GeminiTurn("user", "return JSON"))
        val withMime = JSONObject(client.buildRequestBody(
            modelId, key, turn, settings, responseMimeType = "application/json"
        ))
        assertEquals("application/json", withMime.getJSONObject("generationConfig").getString("responseMimeType"))
        val withoutMime = JSONObject(client.buildRequestBody(modelId, key, turn, settings, responseMimeType = null))
        assertFalse(withoutMime.getJSONObject("generationConfig").has("responseMimeType"))
    }

    @Test
    fun parseDetailedResponseIsolatesSafetyBlockWithoutContentPartsAndExtractsGrounding() {
        val safety = client.parseDetailedResponse(
            """{"candidates":[{"finishReason":"SAFETY"}]}"""
        )
        assertTrue(safety.blockedBySafety)
        assertEquals("", safety.text)
        assertEquals("SAFETY", safety.finishReason)

        val promptBlocked = client.parseDetailedResponse(
            """{"promptFeedback":{"blockReason":"PROHIBITED_CONTENT"},"candidates":[]}"""
        )
        assertTrue(promptBlocked.blockedBySafety)

        val normal = client.parseDetailedResponse(
            """{
              "candidates":[{
                "content":{"parts":[{"text":"Grounded answer"}]},
                "finishReason":"STOP",
                "groundingMetadata":{
                  "webSearchQueries":["zuno swarm"],
                  "groundingChunks":[{"web":{"uri":"https://example.com/research","title":"Research"}}]
                }
              }],
              "usageMetadata":{"totalTokenCount":37}
            }"""
        )
        assertTrue(normal.text.isNotBlank())
        assertFalse(normal.blockedBySafety)
        assertEquals("https://example.com/research", normal.grounding?.sources?.single()?.uri)
        assertEquals(37, normal.totalTokens)
    }

    @Test
    fun promptBuilderResolvesJudgeInstructionModesAndBuildsCleanRoomPrompts() {
        val neutral = resolveJudgeSystemInstruction(SwarmConfig(), "")
        assertTrue(neutral.contains("neutral"))
        assertEquals("custom judge", resolveJudgeSystemInstruction(
            SwarmConfig(judgeStyleMode = SwarmJudgeStyleMode.CUSTOM_AGENT, customJudgeInstruction = " custom judge "), "chat"
        ))
        assertEquals(neutral, resolveJudgeSystemInstruction(
            SwarmConfig(judgeStyleMode = SwarmJudgeStyleMode.CUSTOM_AGENT, customJudgeInstruction = "  "), "chat"
        ))
        assertEquals("chat style", resolveJudgeSystemInstruction(
            SwarmConfig(judgeStyleMode = SwarmJudgeStyleMode.BORROW_CHAT_STYLE), " chat style "
        ))
        assertEquals(neutral, resolveJudgeSystemInstruction(
            SwarmConfig(judgeStyleMode = SwarmJudgeStyleMode.BORROW_CHAT_STYLE), " "
        ))

        val critics = buildWarRoomCritics("design a queue", "baseline")
        assertEquals(
            setOf("critic_edge_cases", "critic_logic", "critic_pragmatism"),
            critics.map { it.id }.toSet()
        )
        assertEquals(3, critics.map { it.prompt }.distinct().size)
        assertTrue(buildDeepResearchPlannerPrompt("topic", "", 2).contains("Return ONLY valid JSON"))
        assertTrue(buildDeepResearchGapPrompt("topic", listOf("a" to "b")).contains("needsFollowUp"))
        val judge = buildDeepResearchJudgePrompt(
            "topic", emptyList(), emptyList(),
            listOf(SwarmNumberedSource(1, "Source", "https://example.com", "example.com")),
            listOf("uncovered angle")
        )
        assertTrue(judge.contains("[1]"))
        assertTrue(judge.contains("uncovered angle"))
    }

    @Test
    fun blackBoxStoreRoundTripReplacesRunFileOnMessageSavePreservesNullsAndCleansOrphans() {
        val dir = Files.createTempDirectory("zuno-swarm-bb-test").toFile()
        try {
            var nowMillis = 1_700_000_000_000L
            val store = SwarmBlackBoxStore(dir) { nowMillis }
            val lane = SwarmLaneTrace(
                laneId = "worker-1", waveIndex = 2, role = SwarmAgentRole.WEB_SEARCHER,
                title = "Research", modelId = "gemini-3.5-flash-lite", accountLabel = "Account A",
                status = SwarmLaneStatus.COMPLETED, outputText = "Finding", errorNote = null,
                durationMillis = 42L, totalTokens = 19, sourcesCount = 1
            )
            val source = SwarmNumberedSource(1, "Source", "https://example.com", "example.com")
            val first = SwarmRunTrace(
                runId = "run-1", conversationId = "conv-1", recipe = SwarmRecipe.DEEP_RESEARCH,
                preset = SwarmPreset.BALANCED, query = "query", startedAtMillis = nowMillis,
                completedAtMillis = nowMillis, totalCalls = 2, totalTokens = 19,
                lanes = listOf(lane), verifiedSources = listOf(source)
            )
            assertTrue(store.saveTrace(first))
            assertTrue(dir.resolve("trace_conv-1__run-1.json").isFile)
            assertTrue(store.saveTrace(first.copy(messageId = "msg-1")))
            assertFalse(dir.resolve("trace_conv-1__run-1.json").exists())
            val restored = store.loadTraceForMessage("conv-1", "msg-1")
            assertNotNull(restored)
            assertEquals(first.copy(messageId = "msg-1"), restored)
            assertNull(restored?.lanes?.single()?.errorNote)
            assertEquals(listOf(source), restored?.verifiedSources)
            val json = dir.resolve("trace_conv-1__msg-1.json").readText()
            assertFalse(Regex("(?i)(api.?key|secureKeyAlias|secret)").containsMatchIn(json))
            assertFalse(json.contains("\"errorNote\":\"null\""))

            val orphan = first.copy(runId = "orphan", conversationId = "deleted-conversation")
            assertTrue(store.saveTrace(orphan))
            val freshTmp = dir.resolve("fresh.tmp").apply { writeText("fresh") }
            freshTmp.setLastModified(nowMillis - 10_000L)
            val staleTmp = dir.resolve("stale.tmp").apply { writeText("stale") }
            staleTmp.setLastModified(nowMillis - 600_000L)
            store.cleanupOrphanedTraces(
                validConversationIds = setOf("conv-1"),
                validMessageIds = setOf("msg-1"),
                staleTmpAgeMillis = 300_000L
            )
            assertFalse(dir.resolve("trace_deleted-conversation__orphan.json").exists())
            assertTrue(dir.resolve("trace_conv-1__msg-1.json").exists())
            assertTrue(freshTmp.exists())
            assertFalse(staleTmp.exists())
            assertEquals(0, store.deleteTracesForConversation("deleted-conversation"))
            val toDelete = first.copy(runId = "to-delete", conversationId = "conv-to-delete")
            assertTrue(store.saveTrace(toDelete))
            assertEquals(1, store.deleteTracesForConversation("conv-to-delete"))
            assertEquals(1, store.loadTracesForConversation("conv-1").size)
        } finally {
            dir.deleteRecursively()
        }
    }


    @Test
    fun bestOfNTraceRoundTripsRecipeAndContestantRole() {
        val dir = Files.createTempDirectory("zuno-best-of-n-trace-test").toFile()
        try {
            val store = SwarmBlackBoxStore(dir)
            val contestant = SwarmLaneTrace(
                laneId = "contestant-1",
                waveIndex = 1,
                role = SwarmAgentRole.CONTESTANT,
                title = "Analytical Rigor",
                modelId = "gemini-3.5-flash-lite",
                accountLabel = "Account A",
                status = SwarmLaneStatus.COMPLETED,
                outputText = "Independent candidate answer"
            )
            val judge = contestant.copy(
                laneId = "judge",
                waveIndex = 2,
                role = SwarmAgentRole.JUDGE,
                title = "Final Judge",
                outputText = "Selected verified answer"
            )
            val trace = SwarmRunTrace(
                runId = "best-of-n-run",
                conversationId = "best-of-n-conversation",
                recipe = SwarmRecipe.BEST_OF_N,
                preset = SwarmPreset.BALANCED,
                query = "Compare candidate answers",
                startedAtMillis = 10L,
                completedAtMillis = 20L,
                totalCalls = 2,
                lanes = listOf(contestant, judge)
            )

            assertTrue(store.saveTrace(trace))
            val restored = store.loadTracesForConversation("best-of-n-conversation").single()
            assertEquals(SwarmRecipe.BEST_OF_N, restored.recipe)
            assertEquals(listOf(SwarmAgentRole.CONTESTANT, SwarmAgentRole.JUDGE), restored.lanes.map { it.role })
            assertEquals(trace, restored)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun bestOfNPromptBuildersIncludePersonaContextAndEveryCandidateOutput() {
        val profile = tournamentContestantProfiles(1).single()
        val contestant = buildBestOfNContestantPrompt(
            query = "How should a queue recover?",
            contextBrief = "The queue is local-first and must survive process death.",
            profile = profile,
            contestantNumber = 1,
            totalContestants = 3
        )
        assertTrue(contestant.contains(profile.focusDirective))
        assertTrue(contestant.contains("The queue is local-first and must survive process death."))
        assertTrue(contestant.contains("How should a queue recover?"))

        val judge = buildBestOfNJudgePrompt(
            query = "How should a queue recover?",
            contextBrief = "The queue is local-first.",
            contestantOutputs = listOf(
                "Analytical Rigor" to "Candidate alpha output",
                "Pragmatic Direct" to "Candidate beta output"
            )
        )
        assertTrue(judge.contains("final, impartial tournament Judge"))
        assertTrue(judge.contains("The queue is local-first."))
        assertTrue(judge.contains("Candidate alpha output"))
        assertTrue(judge.contains("Candidate beta output"))
    }

    @Test
    fun preferencesStoreRoundTripsBestOfNAndPlanApprovalAndDefaultsLegacyApprovalToFalse() {
        val fake = FakeSwarmPrefsStore()
        val store = SwarmPreferencesStore(fake)
        val config = SwarmConfig(recipe = SwarmRecipe.BEST_OF_N, requirePlanApproval = true)

        store.saveConfig(config)
        assertEquals(config, store.loadConfig())

        fake.values["swarm_config"] =
            """{"recipe":"BEST_OF_N","preset":"BALANCED","maxCallsPerRun":12}"""
        val legacy = store.loadConfig()
        assertEquals(SwarmRecipe.BEST_OF_N, legacy.recipe)
        assertFalse(legacy.requirePlanApproval)
    }

    @Test
    fun preferencesStoreRoundTripClampsBoundsPreservesNullOverridesAndHandlesCorruptJson() {
        val fake = FakeSwarmPrefsStore()
        val store = SwarmPreferencesStore(fake)
        val settings = listOf(
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_MEDIUM_AND_ABOVE"),
            ModelSafetySetting("HARM_CATEGORY_HATE_SPEECH", "BLOCK_ONLY_HIGH")
        )
        val config = SwarmConfig(
            recipe = SwarmRecipe.WAR_ROOM,
            preset = SwarmPreset.GOD_MODE,
            workerModelOverrideId = null,
            judgeModelOverrideId = null,
            workerThinkingTier = SwarmThinkingTier.HIGH,
            judgeThinkingTier = SwarmThinkingTier.XHIGH,
            manualConcurrencyCap = null,
            maxCallsPerRun = 18,
            reserveMode = SwarmReserveMode.STRICT,
            reserveFraction = 0.35,
            safetyMode = SwarmSafetyMode.CUSTOM,
            judgeStyleMode = SwarmJudgeStyleMode.CUSTOM_AGENT,
            customJudgeInstruction = "Be exact",
            oneShotReturnToChat = true
        )
        store.saveConfig(config)
        store.saveCustomSafetySettings(settings)
        assertEquals(config, store.loadConfig())
        assertEquals(settings, store.loadCustomSafetySettings())
        assertFalse(fake.values.getValue("swarm_config").contains("\"workerModelOverrideId\":\"null\""))

        fake.values["swarm_config"] = """{"recipe":"UNKNOWN","preset":"BROKEN","maxCallsPerRun":99,"reserveFraction":9.0}"""
        val recovered = store.loadConfig()
        assertEquals(SwarmRecipe.DEEP_RESEARCH, recovered.recipe)
        assertEquals(SwarmPreset.BALANCED, recovered.preset)
        assertEquals(30, recovered.maxCallsPerRun)
        assertEquals(0.5, recovered.reserveFraction, 0.0)
        fake.values["swarm_config"] = "{broken"
        assertEquals(SwarmConfig(), store.loadConfig())
        fake.values["swarm_custom_safety"] = "[broken"
        assertTrue(store.loadCustomSafetySettings().isEmpty())
        store.resetToDefaults()
        assertEquals(SwarmConfig(), store.loadConfig())
        assertTrue(store.loadCustomSafetySettings().isEmpty())
    }

    private class FakeSwarmPrefsStore : SwarmKeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) { values[key] = value }
    }
}
