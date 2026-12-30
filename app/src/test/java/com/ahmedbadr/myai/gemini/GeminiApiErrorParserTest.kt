package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiApiErrorParserTest {
    @Test
    fun parsesRetryDelaySecondsAndRejectsInvalidValues() {
        assertEquals(42L, parseRetryDelaySeconds("42s"))
        assertEquals(16L, parseRetryDelaySeconds("15.3s"))
        assertEquals(1L, parseRetryDelaySeconds("0.2s"))
        assertNull(parseRetryDelaySeconds("0s"))
        assertNull(parseRetryDelaySeconds("-5s"))
        assertNull(parseRetryDelaySeconds("bad"))
        assertNull(parseRetryDelaySeconds(null))
    }

    @Test
    fun parsesErrorInfoOnlyWhenReasonAndServiceShareOneDetail() {
        val response = """
            {"error":{"details":[{
              "@type":"type.googleapis.com/google.rpc.ErrorInfo",
              "reason":"API_KEY_INVALID",
              "metadata":{"service":"generativelanguage.googleapis.com"}
            }]}}
        """.trimIndent()

        val parsed = parseGeminiApiError(response)
        assertEquals("API_KEY_INVALID", parsed.reason)
        assertEquals("generativelanguage.googleapis.com", parsed.service)
    }

    @Test
    fun doesNotCombineErrorInfoFieldsAcrossSeparateDetails() {
        val response = """
            {"error":{"details":[
              {"reason":"API_KEY_INVALID"},
              {"metadata":{"service":"generativelanguage.googleapis.com"}}
            ]}}
        """.trimIndent()

        val parsed = parseGeminiApiError(response)
        assertNull(parsed.reason)
        assertNull(parsed.service)
    }

    @Test
    fun parsesRetryInfoDuration() {
        val parsed = parseGeminiApiError(
            """{"error":{"details":[{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"37.4s"}]}}"""
        )
        assertEquals(38L, parsed.retryDelaySeconds)
    }

    @Test
    fun detectsDailyQuotaViolationVariants() {
        listOf("PerDay", "per_day", "Daily").forEach { quota ->
            val response = """
                {"error":{"details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
                  "violations":[{"quotaId":"$quota"}]}]}}
            """.trimIndent()
            assertTrue("$quota should identify daily quota", parseGeminiApiError(response).isDailyQuotaExceeded)
        }
    }

    @Test
    fun doesNotTreatShortWindowQuotaViolationsAsDaily() {
        val response = """
            {"error":{"details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure",
              "violations":[{"quotaId":"PerMinute"},{"quotaMetric":"PerSecond"}]}]}}
        """.trimIndent()
        assertFalse(parseGeminiApiError(response).isDailyQuotaExceeded)
    }

    @Test
    fun classifiesInvalidKeysAndSafeFailoverStatuses() {
        assertTrue(isInvalidApiKeyError(401, null, null))
        assertTrue(isInvalidApiKeyError(400, "API_KEY_INVALID", "generativelanguage.googleapis.com"))
        assertFalse(isInvalidApiKeyError(400, "API_KEY_INVALID", "other.googleapis.com"))
        assertFalse(isInvalidApiKeyError(400, null, null))

        assertTrue(isSafeGeminiFailover(401, null, null))
        assertTrue(isSafeGeminiFailover(400, "API_KEY_INVALID", "generativelanguage.googleapis.com"))
        assertFalse(isSafeGeminiFailover(400, "API_KEY_INVALID", "other.googleapis.com"))
        assertFalse(isSafeGeminiFailover(400, null, null))
        assertTrue(isSafeGeminiFailover(403, null, null))
        assertTrue(isSafeGeminiFailover(429, null, null))
        assertTrue(isSafeGeminiFailover(503, null, null))
        assertFalse(isSafeGeminiFailover(404, null, null))
    }

    @Test
    fun dailyQuotaBlocksUntilNextPacificMidnight() {
        val now = 1_735_689_600_000L
        val expected = nextPacificMidnightMillis(now)
        assertTrue(expected > now)
        assertEquals(
            expected,
            apiPoolBlockedUntil(
                httpStatus = 429,
                nowMillis = now,
                isDailyQuotaExceeded = true
            )
        )
    }

    @Test
    fun explicitRetryAfterIsRespected() {
        val now = 1_735_689_600_000L
        assertEquals(
            now + 90_000L,
            apiPoolBlockedUntil(httpStatus = 429, nowMillis = now, retryAfterSeconds = 90L)
        )
    }

    @Test
    fun rateLimitBackoffEscalatesProgressively() {
        val now = 1_735_689_600_000L
        assertEquals(now + 60_000L, apiPoolBlockedUntil(429, now, consecutiveRateLimits = 1))
        assertEquals(now + 120_000L, apiPoolBlockedUntil(429, now, consecutiveRateLimits = 2))
        assertEquals(now + 300_000L, apiPoolBlockedUntil(429, now, consecutiveRateLimits = 3))
    }
}
