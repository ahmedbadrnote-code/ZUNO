package com.ahmedbadr.myai.gemini

import java.util.Calendar
import java.util.TimeZone

internal const val INVALID_API_KEY_COOLDOWN_MILLIS = 24L * 60L * 60L * 1000L

internal fun nextPacificMidnightMillis(nowMillis: Long): Long {
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("America/Los_Angeles"))
    calendar.timeInMillis = nowMillis
    calendar.add(Calendar.DAY_OF_YEAR, 1)
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

internal fun apiPoolBlockedUntil(
    httpStatus: Int,
    nowMillis: Long,
    retryAfterSeconds: Long? = null,
    isInvalidApiKey: Boolean = false,
    isDailyQuotaExceeded: Boolean = false,
    consecutiveRateLimits: Int = 0
): Long = when {
    isInvalidApiKey || httpStatus == 401 -> nowMillis + INVALID_API_KEY_COOLDOWN_MILLIS
    httpStatus == 403 -> nowMillis + 30L * 60L * 1000L
    httpStatus == 429 && isDailyQuotaExceeded -> {
        val midnight = maxOf(nextPacificMidnightMillis(nowMillis), nowMillis + 60_000L)
        if (retryAfterSeconds != null) {
            maxOf(
                midnight,
                nowMillis + retryAfterSeconds.coerceIn(1L, 24L * 60L * 60L) * 1000L
            )
        } else midnight
    }
    httpStatus == 429 && retryAfterSeconds != null ->
        nowMillis + retryAfterSeconds.coerceIn(1L, 24L * 60L * 60L) * 1000L
    httpStatus == 429 -> {
        val seconds = when {
            consecutiveRateLimits <= 1 -> 60L
            consecutiveRateLimits == 2 -> 120L
            else -> 300L
        }
        nowMillis + seconds * 1000L
    }
    httpStatus in setOf(500, 502, 503, 504) -> nowMillis + 30_000L
    else -> 0L
}

internal fun shouldClearInvalidApiKeyBlock(
    lastStatus: Int,
    invalidApiKeyFlag: Boolean = false
): Boolean = lastStatus == 401 || invalidApiKeyFlag

internal fun migrateLegacy401BlockUntil(
    lastStatus: Int,
    blockedUntil: Long,
    lastFailureAt: Long,
    nowMillis: Long
): Long? {
    if (lastStatus != 401 || blockedUntil != Long.MAX_VALUE) return null
    val failureTime = lastFailureAt.takeIf { it > 0L } ?: nowMillis
    return failureTime + INVALID_API_KEY_COOLDOWN_MILLIS
}
