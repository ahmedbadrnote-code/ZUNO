package com.ahmedbadr.myai.gemini

import android.content.Context
import android.content.SharedPreferences
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

internal interface PoolKeyValueStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun putStringSync(key: String, value: String): Boolean
    fun allKeys(): Set<String>
    fun removeKeys(keys: Set<String>)
}

private class SharedPreferencesPoolKeyValueStore(
    private val preferences: SharedPreferences
) : PoolKeyValueStore {
    override fun getBoolean(key: String, defaultValue: Boolean) =
        preferences.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }

    override fun getString(key: String) = preferences.getString(key, null)

    override fun putString(key: String, value: String) {
        preferences.edit().putString(key, value).apply()
    }

    override fun putStringSync(key: String, value: String) =
        preferences.edit().putString(key, value).commit()

    override fun allKeys(): Set<String> = preferences.all.keys

    override fun removeKeys(keys: Set<String>) {
        preferences.edit().also { editor -> keys.forEach(editor::remove) }.apply()
    }
}

enum class ApiPoolAccountStatus { READY, INVALID_KEY, RATE_LIMITED, DAILY_QUOTA_EXCEEDED, COOLING_DOWN }

data class ApiPoolAccountSnapshot(
    val status: String,
    val successes: Int,
    val failures: Int,
    val lastHttpStatus: Int,
    val blockedUntil: Long,
    val state: ApiPoolAccountStatus = ApiPoolAccountStatus.READY
)

/**
 * Local request scheduler for independently configured Google API projects.
 *
 * This is a client-side rotation aid, not a quota bypass: Google may enforce
 * service-, organization-, or account-wide limits across otherwise separate
 * projects. Retry-After is always respected.
 */
internal data class AcquiredApiKeyLease(
    val lease: ApiKeyLease,
    val account: ApiAccountEntity,
    val usedReserveTier: Boolean
)

class SmartApiPool internal constructor(
    private val store: PoolKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val activeLeases = mutableMapOf<String, ApiKeyLease>()
    private val lastLeasedAtByAccountModel = mutableMapOf<String, Long>()
    private var lastLruStamp = 0L
    constructor(context: Context) : this(
        SharedPreferencesPoolKeyValueStore(
            context.applicationContext.getSharedPreferences("smart_api_pool", Context.MODE_PRIVATE)
        ),
        { System.currentTimeMillis() }
    )

    val isEnabled: Boolean
        get() = synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            store.getBoolean(KEY_ENABLED, true)
        }

    fun setEnabled(enabled: Boolean) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            store.putBoolean(KEY_ENABLED, enabled)
        }
    }

    private fun leaseHistoryKey(accountId: String, modelId: String) = "${accountId}|${modelId}"

    private fun nextLruStampLocked(now: Long): Long {
        val next = maxOf(now, lastLruStamp + 1L)
        lastLruStamp = next
        return next
    }

    private fun pruneExpiredLeasesLocked(now: Long) {
        activeLeases.entries.removeAll { it.value.expiresAt <= now }
    }

    private fun isBlockedLocked(accountId: String, modelId: String, now: Long): Boolean =
        readState(accountId, ACCOUNT_SCOPE).optLong("blockedUntil", 0L) > now ||
            readState(accountId, modelId).optLong("blockedUntil", 0L) > now

    private fun scopeAccountsLocked(
        accounts: List<ApiAccountEntity>,
        preferredAccountId: String?
    ): List<ApiAccountEntity> {
        if (accounts.isEmpty()) return emptyList()
        if (!isEnabled) {
            return accounts.firstOrNull { it.id == preferredAccountId }?.let(::listOf)
                ?: accounts.firstOrNull { it.isDefault }?.let(::listOf)
                ?: listOf(accounts.first())
        }
        return accounts
    }

    private fun buildMetricsLocked(
        scopedAccounts: List<ApiAccountEntity>,
        modelId: String,
        excludedAccountIds: Set<String>,
        usageByAccountId: Map<String, ModelUsageSnapshot>,
        dailyLimit: Int?,
        rpmLimit: Int?,
        tpmLimit: Int?,
        now: Long
    ): List<PoolAccountCandidateMetrics> =
        scopedAccounts.filterNot { it.id in excludedAccountIds }.map { account ->
            val usage = usageByAccountId[account.id]
            PoolAccountCandidateMetrics(
                accountId = account.id,
                isBlocked = isBlockedLocked(account.id, modelId, now),
                isLeasedInFlight = activeLeases.values.any {
                    it.accountId == account.id && it.modelId == modelId
                },
                requestsToday = usage?.requestsToday ?: 0,
                requestsLastMinute = usage?.requestsLastMinute ?: 0,
                tokensLastMinute = usage?.tokensLastMinute ?: 0L,
                dailyLimit = dailyLimit,
                rpmLimit = rpmLimit,
                tpmLimit = tpmLimit,
                lastLeasedAt = lastLeasedAtByAccountModel[leaseHistoryKey(account.id, modelId)] ?: 0L
            )
        }

    internal fun acquireFairShareLease(
        accounts: List<ApiAccountEntity>,
        modelId: String,
        agentId: String,
        runId: String,
        preferredAccountId: String? = null,
        usageByAccountId: Map<String, ModelUsageSnapshot> = emptyMap(),
        excludedAccountIds: Set<String> = emptySet(),
        reservePolicy: PoolReservePolicy = PoolReservePolicy.SOFT,
        reserveFraction: Double = 0.15,
        leaseTtlMillis: Long = DEFAULT_LEASE_TTL_MILLIS,
        dailyLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerDay,
        rpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerMinute,
        tpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.tokensPerMinute
    ): AcquiredApiKeyLease? = synchronized(SharedPreferencesMutationLocks.smartApiPool) {
        val now = clock()
        pruneExpiredLeasesLocked(now)
        val scoped = scopeAccountsLocked(accounts, preferredAccountId)
        val metrics = buildMetricsLocked(
            scoped, modelId, excludedAccountIds, usageByAccountId,
            dailyLimit, rpmLimit, tpmLimit, now
        )
        val selection = selectFairShareAccount(
            metrics, reservePolicy = reservePolicy, reserveFraction = reserveFraction
        )
        val chosenId = selection.selectedAccountId ?: return@synchronized null
        val account = scoped.firstOrNull { it.id == chosenId } ?: return@synchronized null
        val lease = ApiKeyLease(
            leaseId = UUID.randomUUID().toString(),
            accountId = chosenId,
            modelId = modelId,
            agentId = agentId,
            runId = runId,
            acquiredAt = now,
            expiresAt = now + leaseTtlMillis.coerceAtLeast(1_000L)
        )
        activeLeases[lease.leaseId] = lease
        lastLeasedAtByAccountModel[leaseHistoryKey(chosenId, modelId)] = nextLruStampLocked(now)
        store.putString(cursorKey(modelId), chosenId)
        AcquiredApiKeyLease(lease, account, selection.usedReserveTier)
    }

    internal fun acquireHedgeSpareLease(
        accounts: List<ApiAccountEntity>,
        modelId: String,
        agentId: String,
        runId: String,
        preferredAccountId: String? = null,
        usageByAccountId: Map<String, ModelUsageSnapshot> = emptyMap(),
        excludedAccountIds: Set<String> = emptySet(),
        reserveFraction: Double = 0.15,
        leaseTtlMillis: Long = DEFAULT_LEASE_TTL_MILLIS,
        dailyLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerDay,
        rpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerMinute,
        tpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.tokensPerMinute,
        minPrimarySpareAfterAcquire: Int = 0
    ): AcquiredApiKeyLease? = synchronized(SharedPreferencesMutationLocks.smartApiPool) {
        val now = clock()
        pruneExpiredLeasesLocked(now)
        val scoped = scopeAccountsLocked(accounts, preferredAccountId)
        val metrics = buildMetricsLocked(
            scoped, modelId, excludedAccountIds, usageByAccountId,
            dailyLimit, rpmLimit, tpmLimit, now
        )
        val selection = selectFairShareAccount(
            metrics, reservePolicy = PoolReservePolicy.STRICT, reserveFraction = reserveFraction
        )
        if (
            selection.selectedAccountId == null ||
            selection.usedReserveTier ||
            selection.eligiblePrimaryCount < 1 + minPrimarySpareAfterAcquire.coerceAtLeast(0)
        ) return@synchronized null
        val account = scoped.firstOrNull { it.id == selection.selectedAccountId }
            ?: return@synchronized null
        val lease = ApiKeyLease(
            leaseId = UUID.randomUUID().toString(),
            accountId = account.id,
            modelId = modelId,
            agentId = agentId,
            runId = runId,
            acquiredAt = now,
            expiresAt = now + leaseTtlMillis.coerceAtLeast(1_000L)
        )
        activeLeases[lease.leaseId] = lease
        lastLeasedAtByAccountModel[leaseHistoryKey(account.id, modelId)] = nextLruStampLocked(now)
        AcquiredApiKeyLease(lease, account, usedReserveTier = false)
    }

    internal fun releaseLease(leaseId: String): Boolean =
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            pruneExpiredLeasesLocked(clock())
            activeLeases.remove(leaseId) != null
        }

    internal fun releaseAllLeasesForRun(runId: String): Int =
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            pruneExpiredLeasesLocked(clock())
            val leaseIds = activeLeases.filterValues { it.runId == runId }.keys.toList()
            leaseIds.forEach(activeLeases::remove)
            leaseIds.size
        }

    internal fun activeLeaseCount(modelId: String? = null): Int =
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            pruneExpiredLeasesLocked(clock())
            if (modelId == null) activeLeases.size
            else activeLeases.values.count { it.modelId == modelId }
        }

    internal fun countReadyAccountsForSwarm(
        accounts: List<ApiAccountEntity>,
        modelId: String,
        preferredAccountId: String? = null,
        usageByAccountId: Map<String, ModelUsageSnapshot> = emptyMap(),
        reservePolicy: PoolReservePolicy = PoolReservePolicy.SOFT,
        reserveFraction: Double = 0.15,
        dailyLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerDay,
        rpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.requestsPerMinute,
        tpmLimit: Int? = ModelCapabilityRegistry.find(modelId)?.tokensPerMinute
    ): Int = synchronized(SharedPreferencesMutationLocks.smartApiPool) {
        val now = clock()
        pruneExpiredLeasesLocked(now)
        val scoped = scopeAccountsLocked(accounts, preferredAccountId)
        val metrics = buildMetricsLocked(
            scoped, modelId, emptySet<String>(), usageByAccountId,
            dailyLimit, rpmLimit, tpmLimit, now
        )
        val selection = selectFairShareAccount(
            metrics, reservePolicy = reservePolicy, reserveFraction = reserveFraction
        )
        if (reservePolicy == PoolReservePolicy.STRICT) selection.eligiblePrimaryCount
        else selection.eligiblePrimaryCount + selection.eligibleReserveCount
    }

    fun candidates(
        accounts: List<ApiAccountEntity>,
        modelId: String,
        preferredAccountId: String?
    ): List<ApiAccountEntity> {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            if (accounts.isEmpty()) return emptyList()
            if (!isEnabled) {
                return accounts.firstOrNull { it.id == preferredAccountId }?.let(::listOf)
                    ?: accounts.firstOrNull { it.isDefault }?.let(::listOf)
                    ?: listOf(accounts.first())
            }

            val now = clock()
            val usable = accounts.filter { account ->
                val accountState = readState(account.id, ACCOUNT_SCOPE)
                val modelState = readState(account.id, modelId)
                accountState.optLong("blockedUntil", 0L) <= now &&
                    modelState.optLong("blockedUntil", 0L) <= now
            }
            if (usable.isEmpty()) return emptyList()
            val cursor = cursorKey(modelId)
            val lastId = store.getString(cursor)
            val start = usable.indexOfFirst { it.id == lastId }
                .let { if (it < 0) 0 else (it + 1) % usable.size }
            return usable.drop(start) + usable.take(start)
        }
    }

    fun recordAttempt(accountId: String, modelId: String) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            store.putString(cursorKey(modelId), accountId)
        }
    }

    fun recordSuccess(accountId: String, modelId: String) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val state = readState(accountId, modelId)
            state.put("blockedUntil", 0L)
            state.put("lastStatus", 200)
            state.put("consecutive429s", 0)
            state.put("dailyQuotaExhausted", false)
            state.put("successes", state.optInt("successes", 0) + 1)
            state.put("lastSuccessAt", clock())
            store.putString(stateKey(accountId, modelId), state.toString())
        }
    }

    fun recordFailure(
        accountId: String,
        modelId: String,
        httpStatus: Int,
        retryAfterSeconds: Long? = null,
        isInvalidApiKey: Boolean = false,
        isDailyQuotaExceeded: Boolean = false
    ) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val now = clock()
            val isAccountKeyError = httpStatus == 401 || isInvalidApiKey
            val scope = if (isAccountKeyError) ACCOUNT_SCOPE else modelId
            val state = readState(accountId, scope)
            val nextConsecutive429s = if (!isAccountKeyError) {
                if (httpStatus == 429 && !isDailyQuotaExceeded) {
                    state.optInt("consecutive429s", 0) + 1
                } else 0
            } else 0

            if (isAccountKeyError) {
                state.put("invalidApiKey", true)
            } else {
                state.put("consecutive429s", nextConsecutive429s)
                state.put("dailyQuotaExhausted", httpStatus == 429 && isDailyQuotaExceeded)
            }

            val blockedUntil = apiPoolBlockedUntil(
                httpStatus = httpStatus,
                nowMillis = now,
                retryAfterSeconds = retryAfterSeconds,
                isInvalidApiKey = isAccountKeyError,
                isDailyQuotaExceeded = isDailyQuotaExceeded,
                consecutiveRateLimits = nextConsecutive429s
            )
            val nextUntil = maxOf(state.optLong("blockedUntil", 0L), blockedUntil)
            if (nextUntil > now) state.put("blockedUntil", nextUntil)
            state.put("lastStatus", httpStatus)
            state.put("failures", state.optInt("failures", 0) + 1)
            state.put("lastFailureAt", now)
            store.putString(stateKey(accountId, scope), state.toString())
        }
    }

    fun recordCredentialError(accountId: String) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val now = clock()
            val state = readState(accountId, ACCOUNT_SCOPE)
            state.put("invalidApiKey", true)
            state.put("lastStatus", 401)
            state.put(
                "blockedUntil",
                maxOf(state.optLong("blockedUntil", 0L), now + INVALID_API_KEY_COOLDOWN_MILLIS)
            )
            state.put("failures", state.optInt("failures", 0) + 1)
            state.put("lastFailureAt", now)
            store.putString(stateKey(accountId, ACCOUNT_SCOPE), state.toString())
        }
    }

    fun clearInvalidApiKeyBlock(accountId: String): Boolean {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val state = readState(accountId, ACCOUNT_SCOPE)
            if (!shouldClearInvalidApiKeyBlock(
                    state.optInt("lastStatus"),
                    state.optBoolean("invalidApiKey", false)
                )
            ) return false
            state.remove("blockedUntil")
            state.remove("invalidApiKey")
            state.put("lastStatus", 0)
            state.put("credentialUpdatedAt", clock())
            return store.putStringSync(stateKey(accountId, ACCOUNT_SCOPE), state.toString())
        }
    }

    fun clearCooldowns(accountId: String): Boolean {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            var modified = false
            val keys = accountScopedPreferenceKeys(store.allKeys(), "state_", accountId)
            keys.forEach { key ->
                val raw = store.getString(key)?.takeIf { it.isNotBlank() } ?: return@forEach
                val state = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach
                val isAccountScope = key == stateKey(accountId, ACCOUNT_SCOPE)
                val hasCooldownOrLock = state.optLong("blockedUntil", 0L) > 0L ||
                    state.optInt("consecutive429s", 0) > 0 ||
                    state.optBoolean("dailyQuotaExhausted", false) ||
                    state.optBoolean("invalidApiKey", false) ||
                    (isAccountScope && state.optInt("lastStatus", 0) != 0)
                if (!hasCooldownOrLock) return@forEach

                state.remove("blockedUntil")
                state.remove("invalidApiKey")
                state.put("consecutive429s", 0)
                state.put("dailyQuotaExhausted", false)
                if (isAccountScope) state.put("lastStatus", 0)
                store.putString(key, state.toString())
                modified = true
            }
            return modified
        }
    }

    fun clearAllCooldowns(accountIds: Collection<String>): Int {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            return accountIds.distinct().count { accountId -> clearCooldowns(accountId) }
        }
    }

    fun status(accountId: String, modelId: String): String =
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            statusState(accountId, modelId).second
        }

    private fun statusState(accountId: String, modelId: String): Pair<ApiPoolAccountStatus, String> {
        val accountState = readState(accountId, ACCOUNT_SCOPE)
        val modelState = readState(accountId, modelId)
        val now = clock()
        val accountActive = accountState.optLong("blockedUntil", 0L)
            .takeIf { it > now } ?: 0L
        val modelActive = modelState.optLong("blockedUntil", 0L)
            .takeIf { it > now } ?: 0L
        val state = when {
            accountActive > 0L && (accountState.optBoolean("invalidApiKey", false) ||
                accountState.optInt("lastStatus") == 401) ->
                ApiPoolAccountStatus.INVALID_KEY
            modelActive > 0L && modelState.optBoolean("dailyQuotaExhausted", false) ->
                ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED
            modelActive > 0L && modelState.optInt("lastStatus") == 429 ->
                ApiPoolAccountStatus.RATE_LIMITED
            modelActive > 0L || accountActive > 0L -> ApiPoolAccountStatus.COOLING_DOWN
            else -> ApiPoolAccountStatus.READY
        }
        val label = when (state) {
            ApiPoolAccountStatus.INVALID_KEY -> "مفتاح غير صالح"
            ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED -> "نفدت الحصة اليومية"
            ApiPoolAccountStatus.RATE_LIMITED -> "انتظار الحصة"
            ApiPoolAccountStatus.COOLING_DOWN -> "تهدئة مؤقتة"
            ApiPoolAccountStatus.READY -> "جاهز للمحاولة"
        }
        return state to label
    }

    fun snapshot(accountId: String, modelId: String): ApiPoolAccountSnapshot {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val accountState = readState(accountId, ACCOUNT_SCOPE)
            val modelState = readState(accountId, modelId)
            val now = clock()
            val accountUntil = accountState.optLong("blockedUntil", 0L)
            val modelUntil = modelState.optLong("blockedUntil", 0L)
            val accountActive = accountUntil.takeIf { it > now } ?: 0L
            val modelActive = modelUntil.takeIf { it > now } ?: 0L
            val (state, label) = statusState(accountId, modelId)
            val accountFailureAt = accountState.optLong("lastFailureAt", 0L)
            val modelEventAt = maxOf(
                modelState.optLong("lastSuccessAt", 0L),
                modelState.optLong("lastFailureAt", 0L)
            )
            val lastStatus = when {
                accountActive > 0L && accountActive >= modelActive ->
                    accountState.optInt("lastStatus")
                modelActive > 0L -> modelState.optInt("lastStatus")
                accountState.optInt("lastStatus") != 0 && accountFailureAt > modelEventAt ->
                    accountState.optInt("lastStatus")
                else -> modelState.optInt("lastStatus")
            }
            return ApiPoolAccountSnapshot(
                status = label,
                successes = modelState.optInt("successes", 0),
                failures = modelState.optInt("failures", 0) + accountState.optInt("failures", 0),
                lastHttpStatus = lastStatus,
                blockedUntil = maxOf(accountActive, modelActive),
                state = state
            )
        }
    }

    fun blockedUntil(accountId: String, modelId: String): Long =
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            maxOf(
                readState(accountId, ACCOUNT_SCOPE).optLong("blockedUntil", 0L),
                readState(accountId, modelId).optLong("blockedUntil", 0L)
            )
        }

    fun clearAccountState(accountId: String) {
        synchronized(SharedPreferencesMutationLocks.smartApiPool) {
            val keys = accountScopedPreferenceKeys(store.allKeys(), "state_", accountId)
            val cursorKeys = store.allKeys().filter { it.startsWith("cursor_") }
            val matchingCursorKeys = cursorKeys.filter { key ->
                cursorAfterAccountRemoval(store.getString(key), accountId) == null
            }
            store.removeKeys(keys + matchingCursorKeys)
            activeLeases.entries.removeAll { it.value.accountId == accountId }
            lastLeasedAtByAccountModel.entries.removeAll { it.key.startsWith("${accountId}|") }
        }
    }

    private fun readState(accountId: String, scope: String): JSONObject {
        val state = runCatching {
            JSONObject(store.getString(stateKey(accountId, scope)).orEmpty())
        }.getOrDefault(JSONObject())
        if (scope == ACCOUNT_SCOPE) {
            val migratedUntil = migrateLegacy401BlockUntil(
                lastStatus = state.optInt("lastStatus"),
                blockedUntil = state.optLong("blockedUntil", 0L),
                lastFailureAt = state.optLong("lastFailureAt", 0L),
                nowMillis = clock()
            )
            if (migratedUntil != null) {
                state.put("blockedUntil", migratedUntil)
                store.putString(stateKey(accountId, scope), state.toString())
            }
        }
        return state
    }

    private fun stateKey(accountId: String, scope: String) = "state_${accountId}_${scope}"
    private fun cursorKey(modelId: String) = "cursor_${modelId}"

    internal companion object {
        private const val KEY_ENABLED = "enabled"
        private const val ACCOUNT_SCOPE = "_account"
        private const val LEGACY_CURSOR_MODEL = "global"
        internal const val DEFAULT_LEASE_TTL_MILLIS = 120_000L
    }
}

internal fun parseRetryAfterSeconds(header: String?): Long? {
    val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    value.toLongOrNull()?.let { return it.coerceAtLeast(1L) }
    val retryAt = runCatching {
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("GMT")
        }.parse(value)?.time
    }.getOrNull() ?: return null
    return ((retryAt - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
}
