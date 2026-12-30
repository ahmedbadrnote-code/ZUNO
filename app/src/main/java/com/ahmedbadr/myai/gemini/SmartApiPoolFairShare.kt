package com.ahmedbadr.myai.gemini

internal enum class PoolReservePolicy { SOFT, STRICT }

internal data class ApiKeyLease(
    val leaseId: String,
    val accountId: String,
    val modelId: String,
    val agentId: String,
    val runId: String,
    val acquiredAt: Long,
    val expiresAt: Long
)

internal data class PoolAccountCandidateMetrics(
    val accountId: String,
    val isBlocked: Boolean,
    val isLeasedInFlight: Boolean,
    val requestsToday: Int,
    val requestsLastMinute: Int,
    val tokensLastMinute: Long,
    val dailyLimit: Int?,
    val rpmLimit: Int?,
    val tpmLimit: Int?,
    val lastLeasedAt: Long
)

internal data class FairShareSelectionResult(
    val selectedAccountId: String?,
    val usedReserveTier: Boolean,
    val eligiblePrimaryCount: Int,
    val eligibleReserveCount: Int
)

internal fun isAccountInChatReserve(
    requestsToday: Int,
    dailyLimit: Int?,
    reserveFraction: Double = 0.15
): Boolean {
    if (dailyLimit == null || dailyLimit <= 0 || reserveFraction <= 0.0) return false
    val primaryQuotaCap = (
        dailyLimit * (1.0 - reserveFraction.coerceIn(0.0, 0.9)) + 1e-9
    ).toInt().coerceAtLeast(1)
    return requestsToday >= primaryQuotaCap
}

internal fun isAccountMinuteSaturated(candidate: PoolAccountCandidateMetrics): Boolean =
    (candidate.rpmLimit != null && candidate.rpmLimit > 0 &&
        candidate.requestsLastMinute >= candidate.rpmLimit) ||
        (candidate.tpmLimit != null && candidate.tpmLimit > 0 &&
            candidate.tokensLastMinute >= candidate.tpmLimit.toLong())

internal fun selectFairShareAccount(
    candidates: List<PoolAccountCandidateMetrics>,
    reservePolicy: PoolReservePolicy = PoolReservePolicy.SOFT,
    reserveFraction: Double = 0.15
): FairShareSelectionResult {
    val available = candidates.filterNot { it.isBlocked || it.isLeasedInFlight }
    val primaryTier = available.filterNot {
        isAccountInChatReserve(it.requestsToday, it.dailyLimit, reserveFraction)
    }
    val reserveTier = available.filter {
        isAccountInChatReserve(it.requestsToday, it.dailyLimit, reserveFraction)
    }
    val comparator = compareBy<PoolAccountCandidateMetrics> { isAccountMinuteSaturated(it) }
        .thenBy { it.requestsToday }
        .thenBy { it.requestsLastMinute }
        .thenBy { it.tokensLastMinute }
        .thenBy { it.lastLeasedAt }
        .thenBy { it.accountId }

    return when {
        primaryTier.isNotEmpty() -> FairShareSelectionResult(
            selectedAccountId = primaryTier.minWith(comparator).accountId,
            usedReserveTier = false,
            eligiblePrimaryCount = primaryTier.size,
            eligibleReserveCount = reserveTier.size
        )
        reservePolicy == PoolReservePolicy.SOFT && reserveTier.isNotEmpty() ->
            FairShareSelectionResult(
                selectedAccountId = reserveTier.minWith(comparator).accountId,
                usedReserveTier = true,
                eligiblePrimaryCount = 0,
                eligibleReserveCount = reserveTier.size
            )
        else -> FairShareSelectionResult(
            selectedAccountId = null,
            usedReserveTier = false,
            eligiblePrimaryCount = 0,
            eligibleReserveCount = reserveTier.size
        )
    }
}
