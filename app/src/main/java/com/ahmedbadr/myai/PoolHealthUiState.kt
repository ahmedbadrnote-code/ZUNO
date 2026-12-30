package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.gemini.ApiPoolAccountSnapshot
import com.ahmedbadr.myai.gemini.ApiPoolAccountStatus
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.ModelUsageTracker
import com.ahmedbadr.myai.gemini.SmartApiPool
import kotlin.math.ceil

internal data class PoolMonitoredModel(
    val label: String,
    val modelId: String
)

internal data class PoolModelHealthRow(
    val modelLabel: String,
    val modelId: String,
    val health: ApiPoolAccountSnapshot,
    val usage: ModelUsageSnapshot
)

internal const val POOL_HEALTH_AUTO_COLLAPSE_THRESHOLD = 3

internal enum class PoolAccountSeverity { READY, COOLDOWN, ERROR }

internal enum class PoolHealthFilter { ALL, ISSUES_ONLY, READY_ONLY }

internal data class PoolHealthOverview(
    val totalAccounts: Int,
    val readyAccounts: Int,
    val cooldownAccounts: Int,
    val errorAccounts: Int,
    val resettableAccounts: Int
)

internal data class PoolAccountHealthUi(
    val accountId: String,
    val accountLabel: String,
    val projectLabel: String,
    val isDefault: Boolean,
    val hasActiveCooldown: Boolean,
    val rows: List<PoolModelHealthRow>,
    val severity: PoolAccountSeverity = PoolAccountSeverity.READY
)

internal data class PoolAggregateUsageSummary(
    val accountCount: Int,
    val readyAccountCount: Int,
    val requestsTodayTotal: Int,
    val requestsLastMinuteTotal: Int,
    val tokensTodayTotal: Long,
    val tokensLastMinuteTotal: Long,
    val hasTokenUsageData: Boolean
)

internal fun formatCooldownRemaining(remainingMillis: Long): String {
    if (remainingMillis <= 0L) return "0s"
    if (remainingMillis < 60_000L) {
        return "${ceil(remainingMillis / 1000.0).toLong()}s"
    }
    if (remainingMillis < 3_600_000L) {
        val totalSec = ceil(remainingMillis / 1000.0).toLong()
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return if (secs == 0L) "${mins}m" else "${mins}m ${secs}s"
    }
    val totalMin = ceil(remainingMillis / 60_000.0).toLong()
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (mins == 0L) "${hours}h" else "${hours}h ${mins}m"
}

internal fun formatPoolStatusLabel(
    health: ApiPoolAccountSnapshot,
    nowMillis: Long
): String {
    val remaining = (health.blockedUntil - nowMillis)
        .takeIf { it > 0L }
        ?.let(::formatCooldownRemaining)
    return when (health.state) {
        ApiPoolAccountStatus.READY -> "Ready"
        ApiPoolAccountStatus.INVALID_KEY -> buildList {
            add("Invalid key")
            if (health.lastHttpStatus > 0) add("HTTP ${health.lastHttpStatus}")
            if (remaining != null) add("$remaining left")
        }.joinToString(" · ")
        ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED ->
            "Daily quota reached" + (remaining?.let { " · $it left" } ?: "")
        ApiPoolAccountStatus.RATE_LIMITED -> buildList {
            add("Rate limited")
            if (remaining != null) add("$remaining left")
            add("HTTP 429")
        }.joinToString(" · ")
        ApiPoolAccountStatus.COOLING_DOWN -> buildList {
            add("Cooling down")
            if (remaining != null) add("$remaining left")
            if (health.lastHttpStatus > 0) add("HTTP ${health.lastHttpStatus}")
        }.joinToString(" · ")
    }
}

internal fun aggregatePoolUsage(
    snapshots: List<Pair<ApiPoolAccountSnapshot, ModelUsageSnapshot>>
): PoolAggregateUsageSummary = PoolAggregateUsageSummary(
    accountCount = snapshots.size,
    readyAccountCount = snapshots.count { it.first.state == ApiPoolAccountStatus.READY },
    requestsTodayTotal = snapshots.sumOf { it.second.requestsToday.toLong() }
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    requestsLastMinuteTotal = snapshots.sumOf { it.second.requestsLastMinute.toLong() }
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    tokensTodayTotal = snapshots.sumOf { it.second.tokensToday },
    tokensLastMinuteTotal = snapshots.sumOf { it.second.tokensLastMinute },
    hasTokenUsageData = snapshots.any { it.second.hasTokenUsageData }
)

internal fun classifyPoolAccountSeverity(
    rows: List<PoolModelHealthRow>,
    nowMillis: Long
): PoolAccountSeverity = when {
    rows.any {
        it.health.state == ApiPoolAccountStatus.INVALID_KEY ||
            it.health.state == ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED
    } -> PoolAccountSeverity.ERROR
    rows.any {
        it.health.state == ApiPoolAccountStatus.RATE_LIMITED ||
            it.health.state == ApiPoolAccountStatus.COOLING_DOWN ||
            it.health.blockedUntil > nowMillis
    } -> PoolAccountSeverity.COOLDOWN
    else -> PoolAccountSeverity.READY
}

internal fun summarizePoolHealth(
    accounts: List<PoolAccountHealthUi>
): PoolHealthOverview = PoolHealthOverview(
    totalAccounts = accounts.size,
    readyAccounts = accounts.count { it.severity == PoolAccountSeverity.READY },
    cooldownAccounts = accounts.count { it.severity == PoolAccountSeverity.COOLDOWN },
    errorAccounts = accounts.count { it.severity == PoolAccountSeverity.ERROR },
    resettableAccounts = accounts.count { it.hasActiveCooldown }
)

internal fun filterPoolHealthAccounts(
    accounts: List<PoolAccountHealthUi>,
    filter: PoolHealthFilter
): List<PoolAccountHealthUi> = when (filter) {
    PoolHealthFilter.ALL -> accounts
    PoolHealthFilter.ISSUES_ONLY ->
        accounts.filter { it.severity != PoolAccountSeverity.READY || it.hasActiveCooldown }
    PoolHealthFilter.READY_ONLY ->
        accounts.filter { it.severity == PoolAccountSeverity.READY && !it.hasActiveCooldown }
}

internal fun buildPoolHealthUi(
    accounts: List<ApiAccountEntity>,
    monitoredModels: List<PoolMonitoredModel>,
    smartApiPool: SmartApiPool,
    usageTracker: ModelUsageTracker,
    nowMillis: Long
): List<PoolAccountHealthUi> = accounts.map { account ->
    val rows = monitoredModels.map { model ->
        PoolModelHealthRow(
            modelLabel = model.label,
            modelId = model.modelId,
            health = smartApiPool.snapshot(account.id, model.modelId),
            usage = usageTracker.snapshot(account.id, model.modelId, nowMillis)
        )
    }
    PoolAccountHealthUi(
        accountId = account.id,
        accountLabel = account.accountLabel,
        projectLabel = account.projectLabel,
        isDefault = account.isDefault,
        hasActiveCooldown = rows.any {
            it.health.state != ApiPoolAccountStatus.READY || it.health.blockedUntil > nowMillis
        },
        rows = rows,
        severity = classifyPoolAccountSeverity(rows, nowMillis)
    )
}
