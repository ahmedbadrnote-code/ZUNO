package com.ahmedbadr.myai.gemini

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreFlightTokenCounterTest {

    @Test
    fun resolveTokenCeilingUsesTighterTpmLimitForGeminiAndGemma() {
        assertEquals(
            250_000 to "TPM",
            resolveTokenCeiling(ModelCapabilityRegistry.require("gemini-3.5-flash-lite"))
        )
        assertEquals(
            16_000 to "TPM",
            resolveTokenCeiling(ModelCapabilityRegistry.require("gemma-4-31b-it"))
        )
    }

    @Test
    fun severityThresholdsClassifyNormalWarningAndCriticalAccurately() {
        assertEquals(TokenBudgetSeverity.NORMAL, PreFlightTokenState(64, 100, "ctx").severity)
        assertEquals(TokenBudgetSeverity.WARNING, PreFlightTokenState(70, 100, "ctx").severity)
        assertEquals(TokenBudgetSeverity.CRITICAL, PreFlightTokenState(92, 100, "ctx").severity)
    }

    @Test
    fun formatCompactTokenCountFormatsSmallThousandsAndMillionsCleanly() {
        assertEquals("0", formatCompactTokenCount(0))
        assertEquals("420", formatCompactTokenCount(420))
        assertEquals("16K", formatCompactTokenCount(16_000))
        assertEquals("250K", formatCompactTokenCount(250_000))
        assertEquals("1M", formatCompactTokenCount(1_000_000))
    }

    @Test
    fun buildCountTokensRequestBodyUsesDirectContentsOrGenerateContentRequestWrapper() {
        val modelId = "gemini-2.5-flash-lite"
        val client = GeminiGenerateContentClient()
        val turns = listOf(GeminiTurn(role = "user", text = "Count these tokens"))
        val settings = ModelCapabilityRegistry.defaultSettings(modelId)

        val plain = JSONObject(client.buildCountTokensRequestBody(modelId, turns, settings))
        assertTrue(plain.has("contents"))
        assertFalse(plain.has("generateContentRequest"))

        val withSystemInstruction = JSONObject(
            client.buildCountTokensRequestBody(
                modelId,
                turns,
                settings.copy(systemInstruction = "Follow the user's instructions.")
            )
        )
        val systemRequest = withSystemInstruction.getJSONObject("generateContentRequest")
        assertEquals("models/$modelId", systemRequest.getString("model"))
        assertTrue(systemRequest.has("systemInstruction"))

        val withSearch = JSONObject(
            client.buildCountTokensRequestBody(
                modelId,
                turns,
                settings,
                ChatFeatureFlags(googleSearchEnabled = true)
            )
        )
        val searchRequest = withSearch.getJSONObject("generateContentRequest")
        assertEquals("models/$modelId", searchRequest.getString("model"))
        assertTrue(searchRequest.has("tools"))
    }

    @Test
    fun parseCountTokensResponseExtractsTotalTokensAndRejectsInvalid() {
        val client = GeminiGenerateContentClient()
        assertEquals(1842, client.parseCountTokensResponse("""{"totalTokens":1842}"""))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            client.parseCountTokensResponse("""{"totalTokens":-1}""")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            client.parseCountTokensResponse("""{"other":1842}""")
        }
    }
}
