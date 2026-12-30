package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.PoolKeyValueStore
import com.ahmedbadr.myai.gemini.SmartApiPool
import com.ahmedbadr.myai.formatSwarmTraceDetailsMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SwarmTurboHedgeAndBackgroundTest {
    @Test
    fun preferencesAndBlackBoxPersistHedgeAndBackgroundFlagsWithLegacyDefaults() {
        val values = TestSwarmStore()
        values.putString("swarm_config", """{"recipe":"DEEP_RESEARCH","preset":"BALANCED"}""")
        val preferences = SwarmPreferencesStore(values)
        assertFalse(preferences.loadConfig().turboHedgeEnabled)
        assertFalse(preferences.loadConfig().backgroundRunServiceEnabled)
        preferences.saveConfig(preferences.loadConfig().copy(
            turboHedgeEnabled = true, backgroundRunServiceEnabled = true
        ))
        assertTrue(preferences.loadConfig().turboHedgeEnabled)
        assertTrue(preferences.loadConfig().backgroundRunServiceEnabled)

        val dir = File(System.getProperty("java.io.tmpdir"), "zuno-hedge-test-${System.nanoTime()}")
        val blackBox = SwarmBlackBoxStore(dir)
        try {
            val legacy = SwarmRunTrace(
                runId = "legacy", conversationId = "conv", recipe = SwarmRecipe.BEST_OF_N,
                preset = SwarmPreset.TURBO, query = "q", startedAtMillis = 1L, completedAtMillis = 2L,
                lanes = emptyList<SwarmLaneTrace>()
            )
            assertTrue(blackBox.saveTrace(legacy))
            val legacyLoaded = blackBox.loadTracesForConversation("conv").single()
            assertFalse(legacyLoaded.lanes.any { it.hedgedWin })
            assertEquals(0, legacyLoaded.hedgedWinCount)
            val hedged = legacy.copy(
                runId = "hedged", hedgedWinCount = 1,
                lanes = listOf(SwarmLaneTrace(
                    "worker", 1, SwarmAgentRole.CONTESTANT, "Solver", "model", "Account",
                    SwarmLaneStatus.COMPLETED, hedgedWin = true
                ))
            )
            assertTrue(blackBox.saveTrace(hedged))
            val loaded = blackBox.loadTracesForConversation("conv").first { it.runId == "hedged" }
            assertEquals(1, loaded.hedgedWinCount)
            assertTrue(loaded.lanes.single().hedgedWin)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun adaptiveHedgeThresholdPolicyAndRoleEligibility() {
        assertEquals(6_500L, computeAdaptiveHedgeDelayMillis(SwarmPreset.TURBO, emptyList<Long>()))
        assertEquals(9_000L, computeAdaptiveHedgeDelayMillis(SwarmPreset.BALANCED, listOf(100L)))
        assertEquals(12_000L, computeAdaptiveHedgeDelayMillis(SwarmPreset.GOD_MODE, listOf(0L, -1L)))
        assertEquals(3_500L, computeAdaptiveHedgeDelayMillis(SwarmPreset.BALANCED, listOf(1_000L, 2_000L)))
        assertEquals(20_000L, computeAdaptiveHedgeDelayMillis(SwarmPreset.BALANCED, listOf(20_000L, 20_000L)))
        assertEquals(7_000L, computeAdaptiveHedgeDelayMillis(SwarmPreset.BALANCED, listOf(4_000L, 4_000L)))
        assertFalse(isRoleEligibleForTurboHedge(SwarmAgentRole.JUDGE))
        listOf(
            SwarmAgentRole.WEB_SEARCHER, SwarmAgentRole.CRITIC, SwarmAgentRole.CONTESTANT,
            SwarmAgentRole.SPECIALIST, SwarmAgentRole.MAPPER, SwarmAgentRole.REDUCER
        ).forEach { assertTrue(isRoleEligibleForTurboHedge(it)) }
    }

    @Test
    fun acquireHedgeSpareLeaseStrictlyProtectsChatReserveAndExcludesPrimary() {
        val accounts = testAccounts(4)
        val pool = SmartApiPool(TestPoolStore())
        val usage = mapOf(
            accounts[0].id to ModelUsageSnapshot(
                requestsLastMinute = 0,
                requestsToday = 0,
                tokensLastMinute = 0L,
                tokensToday = 0L,
                hasTokenUsageData = false
            ),
            accounts[1].id to ModelUsageSnapshot(
                requestsLastMinute = 0,
                requestsToday = 85,
                tokensLastMinute = 0L,
                tokensToday = 0L,
                hasTokenUsageData = false
            ),
            accounts[2].id to ModelUsageSnapshot(
                requestsLastMinute = 0,
                requestsToday = 0,
                tokensLastMinute = 0L,
                tokensToday = 0L,
                hasTokenUsageData = false
            )
        )
        val reserveOnly = pool.acquireHedgeSpareLease(
            accounts.take(2), "gemini-2.5-flash", "swarm", "reserve",
            usageByAccountId = usage, excludedAccountIds = setOf(accounts[0].id),
            dailyLimit = 100, rpmLimit = null, tpmLimit = null
        )
        assertNull(reserveOnly)
        assertEquals(0, pool.activeLeaseCount())

        val acquired = pool.acquireHedgeSpareLease(
            accounts, "gemini-2.5-flash", "swarm", "healthy",
            usageByAccountId = usage, excludedAccountIds = setOf(accounts[0].id),
            dailyLimit = 100, rpmLimit = null, tpmLimit = null,
            minPrimarySpareAfterAcquire = 1
        )
        assertTrue(acquired != null)
        assertFalse(acquired!!.usedReserveTier)
        assertTrue(acquired.account.id != accounts[0].id)
        pool.releaseLease(acquired.lease.leaseId)
        assertEquals(0, pool.activeLeaseCount())
    }

    @Test
    fun backgroundBridgeIgnoresInitialIdleEngineStateUntilExplicitFinish() {
        SwarmBackgroundRunBridge.resetForTests()
        try {
            SwarmBackgroundRunBridge.onRunStarted(
                "run-idle",
                SwarmExecutionState(
                    runId = "run-idle",
                    phase = SwarmExecutionPhase.PLANNING,
                    statusLabel = "Starting Swarm..."
                ),
                onStopRequested = {}
            )

            SwarmBackgroundRunBridge.onStateChanged(
                "run-idle",
                SwarmExecutionState(phase = SwarmExecutionPhase.IDLE)
            )
            assertTrue(SwarmBackgroundRunBridge.hasActiveRun())
            assertEquals(SwarmExecutionPhase.PLANNING, SwarmBackgroundRunBridge.activeState.value?.phase)

            SwarmBackgroundRunBridge.onStateChanged(
                "run-idle",
                SwarmExecutionState(
                    runId = "run-idle",
                    phase = SwarmExecutionPhase.RESEARCHING,
                    statusLabel = "Analyzing"
                )
            )
            assertEquals(SwarmExecutionPhase.RESEARCHING, SwarmBackgroundRunBridge.activeState.value?.phase)

            SwarmBackgroundRunBridge.onRunFinished(
                "run-idle",
                SwarmExecutionState(
                    runId = "run-idle",
                    phase = SwarmExecutionPhase.COMPLETED,
                    statusLabel = "Completed"
                )
            )
            assertFalse(SwarmBackgroundRunBridge.hasActiveRun())
            assertEquals(SwarmExecutionPhase.COMPLETED, SwarmBackgroundRunBridge.activeState.value?.phase)
        } finally {
            SwarmBackgroundRunBridge.resetForTests()
        }
    }

    @Test
    fun backgroundNotificationFormatterBridgeAndMarkdownHedgeExport() {
        val running = SwarmExecutionState(
            runId = "run", recipe = SwarmRecipe.BEST_OF_N, phase = SwarmExecutionPhase.SOLVING,
            statusLabel = "Solving", hedgedWinCount = 1,
            lanes = listOf(
                lane("done", SwarmLaneStatus.COMPLETED),
                lane("active", SwarmLaneStatus.RUNNING),
                lane("queued", SwarmLaneStatus.QUEUED)
            )
        )
        val model = buildSwarmNotificationModel(running)
        assertTrue(model.title.contains("Best-of-N"))
        assertTrue(model.body.contains("1/3"))
        assertTrue(model.body.contains("1 active"))
        assertTrue(model.body.contains("1 hedged"))
        val approval = buildSwarmNotificationModel(running.copy(phase = SwarmExecutionPhase.AWAITING_PLAN_APPROVAL))
        assertTrue(approval.title.contains("Plan ready"))
        listOf(SwarmExecutionPhase.COMPLETED, SwarmExecutionPhase.FAILED, SwarmExecutionPhase.CANCELLED).forEach {
            assertTrue(buildSwarmNotificationModel(running.copy(phase = it)).isTerminal)
            assertTrue(isTerminalSwarmPhase(it))
        }
        assertFalse(isTerminalSwarmPhase(SwarmExecutionPhase.SOLVING))

        var stops = 0
        SwarmBackgroundRunBridge.resetForTests()
        try {
            SwarmBackgroundRunBridge.onRunStarted("run", running) { stops++ }
            assertTrue(SwarmBackgroundRunBridge.hasActiveRun())
            SwarmBackgroundRunBridge.onStateChanged("other", running.copy(statusLabel = "wrong"))
            assertEquals("Solving", SwarmBackgroundRunBridge.activeState.value?.statusLabel)
            assertTrue(SwarmBackgroundRunBridge.requestStop())
            assertFalse(SwarmBackgroundRunBridge.requestStop())
            assertEquals(1, stops)
            SwarmBackgroundRunBridge.onRunFinished("other")
            assertTrue(SwarmBackgroundRunBridge.hasActiveRun())
            SwarmBackgroundRunBridge.onRunFinished("run", running.copy(phase = SwarmExecutionPhase.COMPLETED))
            assertFalse(SwarmBackgroundRunBridge.hasActiveRun())
        } finally {
            SwarmBackgroundRunBridge.resetForTests()
        }

        val trace = SwarmRunTrace(
            runId = "run", conversationId = "conv", recipe = SwarmRecipe.BEST_OF_N,
            preset = SwarmPreset.TURBO, query = "q", startedAtMillis = 1L, completedAtMillis = 2L,
            hedgedWinCount = 1, lanes = listOf(lane("winner", SwarmLaneStatus.COMPLETED).copy(hedgedWin = true))
        )
        val markdown = formatSwarmTraceDetailsMarkdown(trace)
        assertTrue(markdown.contains("Hedged wins: 1"))
        assertTrue(markdown.contains("[Hedged]"))
        val plain = formatSwarmTraceDetailsMarkdown(trace.copy(
            hedgedWinCount = 0, lanes = trace.lanes.map { it.copy(hedgedWin = false) }
        ))
        assertFalse(plain.contains("Hedged wins:"))
        assertFalse(plain.contains("[Hedged]"))
    }

    private fun lane(id: String, status: SwarmLaneStatus) = SwarmLaneTrace(
        id, 1, SwarmAgentRole.CONTESTANT, id, "model", "Account", status
    )

    private fun testAccounts(count: Int) = (1..count).map { index ->
        ApiAccountEntity(
            "account-$index", "Account $index", "Project $index", "alias-$index",
            index == 1, 1_700_000_000_000L, 1_700_000_000_000L
        )
    }
}

private class TestSwarmStore : SwarmKeyValueStore {
    private val values = mutableMapOf<String, String>()
    override fun getString(key: String): String? = values[key]
    override fun putString(key: String, value: String) { values[key] = value }
}

private class TestPoolStore : PoolKeyValueStore {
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
