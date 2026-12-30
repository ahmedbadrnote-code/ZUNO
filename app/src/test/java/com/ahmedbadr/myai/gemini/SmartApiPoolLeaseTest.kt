package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class LeaseTestKeyValueStore : PoolKeyValueStore {
    private val values = mutableMapOf<String, String>()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        values[key]?.toBooleanStrictOrNull() ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        values[key] = value.toString()
    }

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun putStringSync(key: String, value: String): Boolean {
        values[key] = value
        return true
    }

    override fun allKeys(): Set<String> = values.keys.toSet()

    override fun removeKeys(keys: Set<String>) {
        keys.forEach(values::remove)
    }
}

class SmartApiPoolLeaseTest {
    private class Fixture {
        var nowMillis = 1_000_000L
        val pool = SmartApiPool(LeaseTestKeyValueStore()) { nowMillis }

        fun account(id: String, default: Boolean = false) = ApiAccountEntity(
            id = id,
            accountLabel = "Account $id",
            projectLabel = "Project $id",
            secureKeyAlias = "alias-$id",
            isDefault = default,
            createdAt = 1L,
            updatedAt = 1L
        )

        fun usage(
            requestsToday: Int = 0,
            requestsLastMinute: Int = 0,
            tokensLastMinute: Long = 0L
        ) = ModelUsageSnapshot(
            requestsLastMinute = requestsLastMinute,
            requestsToday = requestsToday,
            tokensLastMinute = tokensLastMinute,
            tokensToday = 0L,
            hasTokenUsageData = true
        )
    }

    @Test
    fun acquireFairShareLeaseAssignsDistinctKeysAtomicallyAndReleasesOnFinish() {
        val fixture = Fixture()
        val modelId = "gemini-3.8-flash"
        val accounts = listOf(
            fixture.account("a"),
            fixture.account("b"),
            fixture.account("c")
        )

        val leases = accounts.mapIndexed { index, _ ->
            fixture.pool.acquireFairShareLease(
                accounts = accounts,
                modelId = modelId,
                agentId = "agent-$index",
                runId = "run-main"
            )!!
        }

        assertEquals(3, leases.map { it.account.id }.distinct().size)
        assertEquals(3, fixture.pool.activeLeaseCount(modelId))
        assertNull(
            fixture.pool.acquireFairShareLease(
                accounts, modelId, agentId = "agent-overflow", runId = "run-extra"
            )
        )

        assertTrue(fixture.pool.releaseLease(leases.first().lease.leaseId))
        assertEquals(2, fixture.pool.activeLeaseCount(modelId))
        val replacement = fixture.pool.acquireFairShareLease(
            accounts, modelId, agentId = "agent-replacement", runId = "run-main"
        )
        assertTrue(replacement != null)
        assertEquals(3, fixture.pool.activeLeaseCount(modelId))
        assertEquals(3, fixture.pool.releaseAllLeasesForRun("run-main"))
        assertEquals(0, fixture.pool.activeLeaseCount())
        assertFalse(fixture.pool.releaseLease(leases.first().lease.leaseId))
    }

    @Test
    fun acquireFairShareLeaseRespectsMinuteSaturationBeforeDailyUsage() {
        val fixture = Fixture()
        val modelId = "custom-model"
        val accountA = fixture.account("a")
        val accountB = fixture.account("b")
        val usage = mapOf(
            "a" to fixture.usage(requestsToday = 1, requestsLastMinute = 15),
            "b" to fixture.usage(requestsToday = 5)
        )

        val lease = fixture.pool.acquireFairShareLease(
            accounts = listOf(accountA, accountB),
            modelId = modelId,
            agentId = "agent",
            runId = "run",
            usageByAccountId = usage,
            dailyLimit = 20,
            rpmLimit = 15,
            tpmLimit = 250_000
        )

        assertEquals("b", lease?.account?.id)
    }

    @Test
    fun acquireFairShareLeaseRespectsLruAcrossSequentialCyclesIncludingSameMillisecond() {
        val fixture = Fixture()
        val modelId = "custom-model"
        val accounts = listOf(fixture.account("a"), fixture.account("b"))

        val first = fixture.pool.acquireFairShareLease(
            accounts, modelId, agentId = "agent-a", runId = "run-a"
        )!!
        assertEquals("a", first.account.id)
        fixture.pool.releaseLease(first.lease.leaseId)

        val second = fixture.pool.acquireFairShareLease(
            accounts,
            modelId,
            agentId = "agent-b",
            runId = "run-b",
            excludedAccountIds = setOf("a")
        )!!
        assertEquals("b", second.account.id)
        fixture.pool.releaseLease(second.lease.leaseId)

        val third = fixture.pool.acquireFairShareLease(
            accounts, modelId, agentId = "agent-c", runId = "run-c"
        )
        assertEquals("a", third?.account?.id)
    }

    @Test
    fun acquireFairShareLeaseExpiresStaleLeasesAfterTtl() {
        val fixture = Fixture()
        val accounts = listOf(fixture.account("only"))
        val first = fixture.pool.acquireFairShareLease(
            accounts,
            "custom-model",
            agentId = "agent",
            runId = "run",
            leaseTtlMillis = 60_000L
        )!!

        fixture.nowMillis += 30_000L
        assertNull(
            fixture.pool.acquireFairShareLease(
                accounts, "custom-model", agentId = "agent-2", runId = "run-2"
            )
        )

        fixture.nowMillis += 30_001L
        val afterExpiry = fixture.pool.acquireFairShareLease(
            accounts, "custom-model", agentId = "agent-3", runId = "run-3"
        )
        assertTrue(afterExpiry != null)
        assertEquals(1, fixture.pool.activeLeaseCount())
        assertEquals(1, fixture.pool.releaseAllLeasesForRun("run-3"))
        assertFalse(fixture.pool.releaseLease(first.lease.leaseId))
    }

    @Test
    fun acquireFairShareLeaseExcludesBlockedAndExcludedAccounts() {
        val fixture = Fixture()
        val modelId = "custom-model"
        val blocked = fixture.account("blocked")
        val excluded = fixture.account("excluded")
        val available = fixture.account("available")
        fixture.pool.recordFailure(blocked.id, modelId, httpStatus = 429)

        val lease = fixture.pool.acquireFairShareLease(
            accounts = listOf(blocked, excluded, available),
            modelId = modelId,
            agentId = "agent",
            runId = "run",
            excludedAccountIds = setOf("excluded")
        )

        assertEquals("available", lease?.account?.id)
    }

    @Test
    fun acquireFairShareLeaseRespectsSoftVsStrictChatReserveAndReadyCount() {
        val fixture = Fixture()
        val modelId = "custom-model"
        val accountA = fixture.account("a")
        val accountB = fixture.account("b")
        val accounts = listOf(accountA, accountB)
        val usage = mapOf(
            "a" to fixture.usage(requestsToday = 18),
            "b" to fixture.usage(requestsToday = 19)
        )

        assertEquals(
            2,
            fixture.pool.countReadyAccountsForSwarm(
                accounts, modelId, usageByAccountId = usage,
                reservePolicy = PoolReservePolicy.SOFT, dailyLimit = 20
            )
        )
        val softLease = fixture.pool.acquireFairShareLease(
            accounts, modelId, agentId = "soft-agent", runId = "soft-run",
            usageByAccountId = usage, reservePolicy = PoolReservePolicy.SOFT,
            dailyLimit = 20
        )
        assertEquals("a", softLease?.account?.id)
        assertTrue(softLease?.usedReserveTier == true)

        assertNull(
            fixture.pool.acquireFairShareLease(
                accounts, modelId, agentId = "strict-agent", runId = "strict-run",
                usageByAccountId = usage, reservePolicy = PoolReservePolicy.STRICT,
                dailyLimit = 20
            )
        )
        assertEquals(
            0,
            fixture.pool.countReadyAccountsForSwarm(
                accounts, modelId, usageByAccountId = usage,
                reservePolicy = PoolReservePolicy.STRICT, dailyLimit = 20
            )
        )
    }

    @Test
    fun acquireFairShareLeaseAndReadyCountRespectDisabledPoolMode() {
        val fixture = Fixture()
        val preferred = fixture.account("preferred", default = true)
        val other = fixture.account("other")
        val accounts = listOf(preferred, other)
        val modelId = "custom-model"
        fixture.pool.setEnabled(false)

        assertEquals(
            1,
            fixture.pool.countReadyAccountsForSwarm(accounts, modelId)
        )
        val lease = fixture.pool.acquireFairShareLease(
            accounts, modelId, agentId = "agent", runId = "run"
        )!!
        assertEquals("preferred", lease.account.id)
        assertNull(
            fixture.pool.acquireFairShareLease(
                accounts, modelId, agentId = "agent-2", runId = "run-2"
            )
        )
        fixture.pool.releaseLease(lease.lease.leaseId)

        fixture.pool.recordFailure(preferred.id, modelId, httpStatus = 429)
        assertNull(
            fixture.pool.acquireFairShareLease(
                accounts, modelId, agentId = "agent-3", runId = "run-3"
            )
        )
        assertEquals(0, fixture.pool.countReadyAccountsForSwarm(accounts, modelId))
    }
}
