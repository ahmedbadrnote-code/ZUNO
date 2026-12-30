package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.security.ApiKeyVault
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiErrorExplainerTest {
    @Test
    fun explains429DailyQuotaSeparatelyFromRateLimitWithRetryWait() {
        val daily = GeminiErrorExplainer.explain(
            GeminiApiException(429, "quota exceeded", isDailyQuotaExceeded = true)
        )
        assertTrue(daily.message.contains("Daily free-tier quota"))
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, daily.action)

        val rateLimited = GeminiErrorExplainer.explain(
            GeminiApiException(429, "rate limit", retryAfterSeconds = 45)
        )
        assertTrue(rateLimited.message.contains("~45s"))
        assertEquals(ErrorRecoveryAction.RETRY, rateLimited.action)
        assertEquals("~2m", GeminiErrorExplainer.formatRetryWait(95))
    }

    @Test
    fun explainsInvalidApiKeyFor401AndSpecific400AndRecommendsSettings() {
        val unauthorized = GeminiErrorExplainer.explain(GeminiApiException(401, "unauthorized"))
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, unauthorized.action)
        assertTrue(unauthorized.message.contains("API key"))

        val invalidKey400 = GeminiErrorExplainer.explain(
            GeminiApiException(
                400,
                "API key invalid",
                errorReason = "API_KEY_INVALID",
                errorService = "generativelanguage.googleapis.com"
            )
        )
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, invalidKey400.action)

        val tokenLimit = GeminiErrorExplainer.explain(
            GeminiApiException(400, "Input exceeds the maximum token context")
        )
        assertEquals(ErrorRecoveryAction.NEW_CHAT, tokenLimit.action)
    }

    @Test
    fun explains503AndNetworkErrorsOnlyMentioningPartialResponseWhenPresent() {
        val serviceUnavailable = GeminiApiException(503, "overloaded")
        val withoutPartial = GeminiErrorExplainer.explain(serviceUnavailable)
        assertFalse(withoutPartial.message.contains("partial response", ignoreCase = true))
        val withPartial = GeminiErrorExplainer.explain(serviceUnavailable, hasPartialResponse = true)
        assertTrue(withPartial.message.contains("partial response", ignoreCase = true))

        val timeout = GeminiErrorExplainer.explain(SocketTimeoutException("read timed out"))
        assertFalse(timeout.message.contains("partial response", ignoreCase = true))
        assertTrue(
            GeminiErrorExplainer.explain(
                SocketTimeoutException("read timed out"),
                hasPartialResponse = true
            ).message.contains("partial response", ignoreCase = true)
        )

        val unknownHost = GeminiErrorExplainer.explain(UnknownHostException("unable to resolve host"))
        assertFalse(unknownHost.message.contains("partial response", ignoreCase = true))
        assertTrue(
            GeminiErrorExplainer.explain(
                UnknownHostException("unable to resolve host"),
                hasPartialResponse = true
            ).message.contains("partial response", ignoreCase = true)
        )
    }

    @Test
    fun explainsVaultMissingAndCorruptKeyFailuresWithSettingsAction() {
        val missing = GeminiErrorExplainer.explain(ApiKeyVault.MissingApiKeyException("missing"))
        val corrupt = GeminiErrorExplainer.explain(ApiKeyVault.CorruptApiKeyException("corrupt"))
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, missing.action)
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, corrupt.action)
        assertTrue(missing.message.contains("Settings"))
        assertTrue(corrupt.message.contains("Settings"))
    }

    @Test
    fun explainsTranscriptionAndTtsHttpErrorsConsistently() {
        val transcription = GeminiErrorExplainer.explain(
            GeminiTranscriptionException(403, "permission denied"),
            GeminiOperation.TRANSCRIPTION
        )
        assertTrue(transcription.message.contains("audio transcription"))
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, transcription.action)

        val tts = GeminiErrorExplainer.explain(
            GeminiTtsException(429, "rate limited", retryAfterSeconds = 30),
            GeminiOperation.TTS
        )
        assertTrue(tts.message.contains("Speech generation"))
        assertTrue(tts.message.contains("~30s"))
        assertEquals(ErrorRecoveryAction.RETRY, tts.action)
    }

    @Test
    fun explainsAbnormalFinishReasonsForMaxTokensSafetyAndRecitation() {
        val maxTokens = GeminiErrorExplainer.explainAbnormalFinishReason("MAX_TOKENS")
        assertNotNull(maxTokens)
        assertTrue(maxTokens!!.isWarningOnly)
        assertEquals(ErrorRecoveryAction.OPEN_SETTINGS, maxTokens.action)

        val safety = GeminiErrorExplainer.explainAbnormalFinishReason("SAFETY")
        assertNotNull(safety)
        assertTrue(safety!!.isWarningOnly)

        val recitation = GeminiErrorExplainer.explainAbnormalFinishReason("RECITATION")
        assertNotNull(recitation)
        assertTrue(recitation!!.isWarningOnly)

        assertNull(GeminiErrorExplainer.explainAbnormalFinishReason("STOP"))
        assertNull(GeminiErrorExplainer.explainAbnormalFinishReason(null))
    }

    @Test
    fun streamParserExposesFinishReasonAndClientExplainsSafetyEmptyResponse() {
        val chunk = GeminiStreamParser.parse(
            """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[]}}]}"""
        )
        assertEquals("MAX_TOKENS", chunk.finishReason)

        val error = runCatching {
            GeminiGenerateContentClient().parseCompleteResponse(
                """{"candidates":[{"finishReason":"SAFETY","content":{"parts":[]}}]}"""
            )
        }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message.orEmpty().contains("safety filters"))
    }

    @Test
    fun parseCompleteResponseKeepsDefaultMessageForStopWithEmptyText() {
        val error = runCatching {
            GeminiGenerateContentClient().parseCompleteResponse(
                """{"candidates":[{"finishReason":"STOP","content":{"parts":[]}}]}"""
            )
        }.exceptionOrNull()
        assertNotNull(error)
        assertEquals("Gemini returned no text", error!!.message)
    }
}
