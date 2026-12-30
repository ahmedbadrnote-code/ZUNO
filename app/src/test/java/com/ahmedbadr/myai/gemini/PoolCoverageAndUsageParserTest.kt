package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoolCoverageAndUsageParserTest {

    @Test
    fun parseTotalTokenCount_prefersExplicitUsageMetadataTotal() {
        assertEquals(
            42,
            parseTotalTokenCount("""{"usageMetadata":{"totalTokenCount":42,"promptTokenCount":10,"candidatesTokenCount":20}}""")
        )
    }

    @Test
    fun parseTotalTokenCount_sumsUsageMetadataComponentsWhenTotalIsMissing() {
        assertEquals(
            37,
            parseTotalTokenCount("""{"usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":20,"thoughtsTokenCount":7}}""")
        )
    }

    @Test
    fun parseTotalTokenCount_supportsInteractionsUsage() {
        assertEquals(31, parseTotalTokenCount("""{"usage":{"total_tokens":31}}"""))
        assertEquals(
            29,
            parseTotalTokenCount("""{"usage":{"input_tokens":11,"output_tokens":18}}""")
        )
    }

    @Test
    fun parseTotalTokenCount_returnsNullForMissingZeroOrMalformedUsage() {
        assertNull(parseTotalTokenCount("""{}"""))
        assertNull(parseTotalTokenCount("""{"usageMetadata":{"totalTokenCount":0,"promptTokenCount":0,"candidatesTokenCount":0}}"""))
        assertNull(parseTotalTokenCount("""{"usage":{"total_tokens":0,"input_tokens":0,"output_tokens":0}}"""))
        assertNull(parseTotalTokenCount("""{"usageMetadata":{"totalTokenCount":"not-a-number"}}"""))
        assertNull(parseTotalTokenCount("""{"usage":"""))
    }

    @Test
    fun isSafeGeminiFailover_onlyAllowsCredentialSpecificHttp400() {
        assertTrue(isSafeGeminiFailover(400, isInvalidApiKey = true))
        assertFalse(isSafeGeminiFailover(400, isInvalidApiKey = false))
    }

    @Test
    fun isSafeGeminiFailover_allowsTransientAndAuthenticationStatusesOnly() {
        listOf(401, 403, 429, 500, 502, 503, 504).forEach {
            assertTrue("Expected HTTP $it to fail over", isSafeGeminiFailover(it, isInvalidApiKey = false))
        }
        listOf(404, 409).forEach {
            assertFalse("Expected HTTP $it not to fail over", isSafeGeminiFailover(it, isInvalidApiKey = false))
        }
    }

    @Test
    fun shouldFailoverLiveHandshake_retriesEligiblePreReadyErrors() {
        listOf(429, 401, 403, 503).forEach {
            assertTrue(
                "Expected HTTP $it to retry",
                shouldFailoverLiveHandshake(
                    reachedReady = false,
                    userStopped = false,
                    httpStatus = it,
                    isInvalidApiKey = false,
                    hasNextCandidate = true
                )
            )
        }
        assertTrue(
            shouldFailoverLiveHandshake(
                reachedReady = false,
                userStopped = false,
                httpStatus = 400,
                isInvalidApiKey = true,
                hasNextCandidate = true
            )
        )
    }

    @Test
    fun shouldFailoverLiveHandshake_stopsForReadyUserStopOrLastCandidate() {
        assertFalse(handshake(reachedReady = true))
        assertFalse(handshake(userStopped = true))
        assertFalse(handshake(hasNextCandidate = false))
    }

    @Test
    fun shouldFailoverLiveHandshake_rejectsNetworkAndUnsafeHttpErrors() {
        assertFalse(handshake(httpStatus = null))
        assertFalse(handshake(httpStatus = 409))
        assertFalse(handshake(httpStatus = 400))
    }

    private fun handshake(
        reachedReady: Boolean = false,
        userStopped: Boolean = false,
        httpStatus: Int? = 429,
        isInvalidApiKey: Boolean = false,
        hasNextCandidate: Boolean = true
    ): Boolean = shouldFailoverLiveHandshake(
        reachedReady = reachedReady,
        userStopped = userStopped,
        httpStatus = httpStatus,
        isInvalidApiKey = isInvalidApiKey,
        hasNextCandidate = hasNextCandidate
    )
}
