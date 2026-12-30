package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiApiFailoverPolicyTest {
    @Test
    fun permitsBadRequestFailoverOnlyForExplicitGeminiApiKeyInvalidReason() {
        assertTrue(
            isSafeGeminiFailover(
                GeminiApiException(
                    httpStatus = 400,
                    message = "API key invalid",
                    errorReason = "API_KEY_INVALID",
                    errorService = "generativelanguage.googleapis.com"
                )
            )
        )
    }

    @Test
    fun rejectsGenericOrUnverifiedBadRequestFailures() {
        val generic400 = GeminiApiException(400, "Invalid argument")
        val missingReason = GeminiApiException(
            400, "Invalid key", errorService = "generativelanguage.googleapis.com"
        )
        val wrongReason = GeminiApiException(
            400, "Invalid key", errorReason = "INVALID_ARGUMENT",
            errorService = "generativelanguage.googleapis.com"
        )
        val wrongService = GeminiApiException(
            400, "Invalid key", errorReason = "API_KEY_INVALID",
            errorService = "some-other.googleapis.com"
        )
        val missingService = GeminiApiException(
            400, "Invalid key", errorReason = "API_KEY_INVALID"
        )

        assertFalse(isSafeGeminiFailover(generic400))
        assertFalse(isSafeGeminiFailover(missingReason))
        assertFalse(isSafeGeminiFailover(wrongReason))
        assertFalse(isSafeGeminiFailover(wrongService))
        assertFalse(isSafeGeminiFailover(missingService))
    }

    @Test
    fun preservesPreviouslyAllowedHttpFailoverStatuses() {
        listOf(401, 403, 429, 500, 502, 503, 504).forEach { status ->
            assertTrue("Expected HTTP $status to remain eligible", isSafeGeminiFailover(
                GeminiApiException(status, "Existing retryable failure")
            ))
        }
        assertFalse(isSafeGeminiFailover(GeminiApiException(404, "Not found")))
    }

    @Test
    fun extractsReasonAndServiceFromGoogleErrorInfoDetails() {
        val response = """
            {
              "error": {
                "code": 400,
                "details": [{
                  "@type": "type.googleapis.com/google.rpc.ErrorInfo",
                  "reason": "API_KEY_INVALID",
                  "metadata": {
                    "service": "generativelanguage.googleapis.com"
                  }
                }]
              }
            }
        """.trimIndent()

        val metadata = GeminiGenerateContentClient.parseApiErrorMetadata(response)

        assertTrue(metadata.reason == "API_KEY_INVALID")
        assertTrue(metadata.service == "generativelanguage.googleapis.com")
    }

    @Test
    fun doesNotCombineReasonAndServiceAcrossDifferentDetailEntries() {
        val response = """
            {"error":{"details":[
              {"reason":"API_KEY_INVALID"},
              {"metadata":{"service":"generativelanguage.googleapis.com"}}
            ]}}
        """.trimIndent()

        val metadata = GeminiGenerateContentClient.parseApiErrorMetadata(response)

        assertTrue(metadata.reason == null)
        assertTrue(metadata.service == null)
    }

    @Test
    fun missingOrMalformedErrorDetailsDoNotCreateRetryMetadata() {
        assertTrue(
            GeminiGenerateContentClient.parseApiErrorMetadata("""{"error":{"message":"bad request"}}""")
                .let { it.reason == null && it.service == null }
        )
        assertTrue(
            GeminiGenerateContentClient.parseApiErrorMetadata("not-json")
                .let { it.reason == null && it.service == null }
        )
    }
}
