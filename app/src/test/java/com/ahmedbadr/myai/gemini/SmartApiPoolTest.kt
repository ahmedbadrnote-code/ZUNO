package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartApiPoolTest {
    private class MemoryPoolStore : PoolKeyValueStore {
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

    private class Fixture(startMillis: Long = 1_735_689_600_000L) {
        var nowMillis: Long = startMillis
        val store = MemoryPoolStore()
        val pool = SmartApiPool(store) { nowMillis }
        fun account(id: String, default: Boolean = false) = ApiAccountEntity(
            id = id,
            accountLabel = "Account $id",
            projectLabel = "Project $id",
            secureKeyAlias = "alias-$id",
            isDefault = default,
            createdAt = 1L,
            updatedAt = 1L
        )
    }

    @Test
    fun roundRobinCursorsAreIsolatedPerModel() {
        val fixture = Fixture()
        val accounts = listOf(fixture.account("a"), fixture.account("b"), fixture.account("c"))

        fixture.pool.recordAttempt("a", "model-a")
        fixture.pool.recordAttempt("b", "model-b")

        assertEquals(
            listOf("b", "c", "a"),
            fixture.pool.candidates(accounts, "model-a", null).map { it.id }
        )
    }

    @Test
    fun invalidKeyBlocksEveryModelAndClearingItPreservesModelCooldowns() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordFailure(account.id, "audio-model", 429, retryAfterSeconds = 600L)
        fixture.pool.recordFailure(
            account.id,
            "chat-model",
            400,
            isInvalidApiKey = true
        )

        assertEquals(ApiPoolAccountStatus.INVALID_KEY, fixture.pool.snapshot(account.id, "audio-model").state)
        assertEquals(
            fixture.nowMillis + INVALID_API_KEY_COOLDOWN_MILLIS,
            fixture.pool.blockedUntil(account.id, "chat-model")
        )
        assertTrue(fixture.pool.candidates(listOf(account), "another-model", null).isEmpty())
        assertTrue(fixture.pool.clearInvalidApiKeyBlock(account.id))
        assertEquals(0L, fixture.pool.blockedUntil(account.id, "chat-model"))
        assertEquals(
            fixture.nowMillis + 600_000L,
            fixture.pool.blockedUntil(account.id, "audio-model")
        )
        assertEquals(ApiPoolAccountStatus.RATE_LIMITED, fixture.pool.snapshot(account.id, "audio-model").state)
    }

    @Test
    fun plainBadRequestDoesNotBlockAccountOrModel() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordFailure(account.id, "chat-model", 400, isInvalidApiKey = false)

        assertEquals(0L, fixture.pool.blockedUntil(account.id, "chat-model"))
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(account.id, "chat-model").state)
        assertEquals(listOf(account.id), fixture.pool.candidates(listOf(account), "chat-model", null).map { it.id })
    }

    @Test
    fun rateLimitBackoffEscalatesResetsAndSupportsDailyQuota() {
        val fixture = Fixture()
        val account = fixture.account("account-a")

        fixture.pool.recordFailure(account.id, "chat-model", 429)
        assertEquals(fixture.nowMillis + 60_000L, fixture.pool.blockedUntil(account.id, "chat-model"))
        fixture.pool.recordFailure(account.id, "chat-model", 429)
        assertEquals(fixture.nowMillis + 120_000L, fixture.pool.blockedUntil(account.id, "chat-model"))
        fixture.pool.recordFailure(account.id, "chat-model", 429)
        assertEquals(fixture.nowMillis + 300_000L, fixture.pool.blockedUntil(account.id, "chat-model"))

        fixture.pool.recordSuccess(account.id, "chat-model")
        fixture.pool.recordFailure(account.id, "chat-model", 429)
        assertEquals(fixture.nowMillis + 60_000L, fixture.pool.blockedUntil(account.id, "chat-model"))

        fixture.pool.recordSuccess(account.id, "chat-model")
        fixture.pool.recordFailure(
            account.id,
            "chat-model",
            429,
            isDailyQuotaExceeded = true
        )
        assertEquals(
            nextPacificMidnightMillis(fixture.nowMillis),
            fixture.pool.blockedUntil(account.id, "chat-model")
        )
        assertEquals(
            ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED,
            fixture.pool.snapshot(account.id, "chat-model").state
        )
    }

    @Test
    fun laterFailureNeverShortensLongerActiveCooldown() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordFailure(account.id, "chat-model", 429, retryAfterSeconds = 600L)
        val longerBlock = fixture.pool.blockedUntil(account.id, "chat-model")

        fixture.pool.recordFailure(account.id, "chat-model", 500)

        assertEquals(longerBlock, fixture.pool.blockedUntil(account.id, "chat-model"))
    }

    @Test
    fun snapshotDropsExpired401AfterSuccessfulRequest() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordFailure(account.id, "chat-model", 401)
        fixture.nowMillis += INVALID_API_KEY_COOLDOWN_MILLIS + 1L
        fixture.pool.recordSuccess(account.id, "chat-model")

        val snapshot = fixture.pool.snapshot(account.id, "chat-model")
        assertEquals(0L, snapshot.blockedUntil)
        assertEquals(200, snapshot.lastHttpStatus)
        assertEquals(ApiPoolAccountStatus.READY, snapshot.state)
    }

    @Test
    fun credentialReadFailureExcludesAccountUntilCredentialBlockIsCleared() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordCredentialError(account.id)

        assertEquals(ApiPoolAccountStatus.INVALID_KEY, fixture.pool.snapshot(account.id, "chat-model").state)
        assertTrue(fixture.pool.candidates(listOf(account), "chat-model", null).isEmpty())
        assertTrue(fixture.pool.clearInvalidApiKeyBlock(account.id))
        assertEquals(listOf(account.id), fixture.pool.candidates(listOf(account), "chat-model", null).map { it.id })
    }

    @Test
    fun clearAccountStateRemovesOwnedStateAndCursorWithoutTouchingOtherAccounts() {
        val fixture = Fixture()
        val removed = fixture.account("removed")
        val retained = fixture.account("retained")
        fixture.pool.recordFailure(removed.id, "model-a", 429)
        fixture.pool.recordFailure(removed.id, "model-b", 500)
        fixture.pool.recordFailure(retained.id, "model-a", 500)
        fixture.pool.recordAttempt(removed.id, "model-a")
        fixture.pool.recordAttempt(retained.id, "model-b")

        fixture.pool.clearAccountState(removed.id)

        assertFalse(fixture.store.allKeys().any { it.startsWith("state_${removed.id}_") })
        assertTrue(fixture.store.allKeys().contains("state_${retained.id}_model-a"))
        assertFalse(fixture.store.allKeys().contains("cursor_model-a"))
        assertEquals(retained.id, fixture.store.getString("cursor_model-b"))
        assertEquals(0L, fixture.pool.blockedUntil(removed.id, "model-a"))
        assertTrue(fixture.pool.blockedUntil(retained.id, "model-a") > fixture.nowMillis)
    }
    @Test
    fun clearCooldownsClearsModelAndAccountWideBlocks() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordFailure(account.id, "daily-model", 429, isDailyQuotaExceeded = true)
        fixture.pool.recordFailure(account.id, "chat-model", 400, isInvalidApiKey = true)

        assertTrue(fixture.pool.clearCooldowns(account.id))
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(account.id, "daily-model").state)
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(account.id, "chat-model").state)
        assertEquals(0L, fixture.pool.blockedUntil(account.id, "daily-model"))
        assertEquals(0L, fixture.pool.blockedUntil(account.id, "chat-model"))
    }

    @Test
    fun clearCooldownsPreservesHistoricalSuccessAndFailureCounters() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordSuccess(account.id, "chat-model")
        fixture.pool.recordSuccess(account.id, "chat-model")
        fixture.pool.recordFailure(account.id, "chat-model", 429)
        val before = fixture.pool.snapshot(account.id, "chat-model")

        assertTrue(fixture.pool.clearCooldowns(account.id))
        val after = fixture.pool.snapshot(account.id, "chat-model")
        assertEquals(before.successes, after.successes)
        assertEquals(before.failures, after.failures)
        assertEquals(2, after.successes)
        assertEquals(1, after.failures)
    }

    @Test
    fun clearCooldownsDoesNotAffectAnotherAccount() {
        val fixture = Fixture()
        val target = fixture.account("target")
        val other = fixture.account("other")
        fixture.pool.recordFailure(target.id, "chat-model", 429)
        fixture.pool.recordFailure(other.id, "chat-model", 429)
        val otherBlockedUntil = fixture.pool.blockedUntil(other.id, "chat-model")

        assertTrue(fixture.pool.clearCooldowns(target.id))
        assertEquals(0L, fixture.pool.blockedUntil(target.id, "chat-model"))
        assertEquals(otherBlockedUntil, fixture.pool.blockedUntil(other.id, "chat-model"))
        assertEquals(ApiPoolAccountStatus.RATE_LIMITED, fixture.pool.snapshot(other.id, "chat-model").state)
    }

    @Test
    fun clearCooldownsReturnsFalseWhenNoBlocksExist() {
        val fixture = Fixture()
        val account = fixture.account("account-a")
        fixture.pool.recordSuccess(account.id, "chat-model")

        assertFalse(fixture.pool.clearCooldowns(account.id))
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(account.id, "chat-model").state)
    }

    @Test
    fun clearAllCooldownsResetsBlockedAccountsDeduplicatesIdsAndPreservesCounters() {
        val fixture = Fixture()
        val rateLimited = fixture.account("rate-limited")
        val invalidKey = fixture.account("invalid-key")
        val healthy = fixture.account("healthy")

        fixture.pool.recordSuccess(rateLimited.id, "chat-model")
        fixture.pool.recordSuccess(rateLimited.id, "chat-model")
        fixture.pool.recordFailure(rateLimited.id, "chat-model", 429)
        fixture.pool.recordSuccess(invalidKey.id, "chat-model")
        fixture.pool.recordFailure(invalidKey.id, "chat-model", 401, isInvalidApiKey = true)

        val rateLimitedBefore = fixture.pool.snapshot(rateLimited.id, "chat-model")
        val invalidKeyBefore = fixture.pool.snapshot(invalidKey.id, "chat-model")

        assertEquals(
            2,
            fixture.pool.clearAllCooldowns(
                listOf(rateLimited.id, rateLimited.id, invalidKey.id, healthy.id)
            )
        )

        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(rateLimited.id, "chat-model").state)
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(invalidKey.id, "chat-model").state)
        assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(healthy.id, "chat-model").state)
        val rateLimitedAfter = fixture.pool.snapshot(rateLimited.id, "chat-model")
        val invalidKeyAfter = fixture.pool.snapshot(invalidKey.id, "chat-model")
        assertEquals(rateLimitedBefore.successes, rateLimitedAfter.successes)
        assertEquals(rateLimitedBefore.failures, rateLimitedAfter.failures)
        assertEquals(invalidKeyBefore.successes, invalidKeyAfter.successes)
        assertEquals(invalidKeyBefore.failures, invalidKeyAfter.failures)
        assertEquals(2, rateLimitedAfter.successes)
        assertEquals(1, rateLimitedAfter.failures)
        assertEquals(1, invalidKeyAfter.successes)
        assertEquals(1, invalidKeyAfter.failures)
    }

    @Test
    fun clearAllCooldownsReturnsZeroWhenNoAccountsHaveBlocks() {
        val fixture = Fixture()
        val accounts = listOf(fixture.account("healthy-a"), fixture.account("healthy-b"))
        accounts.forEach { fixture.pool.recordSuccess(it.id, "chat-model") }

        assertEquals(0, fixture.pool.clearAllCooldowns(accounts.map { it.id }))
        accounts.forEach {
            assertEquals(ApiPoolAccountStatus.READY, fixture.pool.snapshot(it.id, "chat-model").state)
        }
    }

}
