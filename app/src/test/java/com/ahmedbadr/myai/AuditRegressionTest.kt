package com.ahmedbadr.myai

import com.ahmedbadr.myai.gemini.INVALID_API_KEY_COOLDOWN_MILLIS
import com.ahmedbadr.myai.gemini.apiPoolBlockedUntil
import com.ahmedbadr.myai.gemini.migrateLegacy401BlockUntil
import com.ahmedbadr.myai.gemini.shouldClearInvalidApiKeyBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression coverage for the three fixes in the independent audit. */
class AuditRegressionTest {
    @Test
    fun liveTranscriptUsesAnActualNewlineBetweenFinalSegments() {
        assertEquals("first\nsecond", appendLiveTranscript("first", "second"))
        assertEquals("first", appendLiveTranscript("first", " "))
        assertEquals("first", appendLiveTranscript("", "first"))
    }

    @Test
    fun imageThumbnailSamplingReducesLargeImagesWithoutUpscaling() {
        assertEquals(16, calculateThumbnailInSampleSize(4000, 3000, 152, 152))
        assertEquals(1, calculateThumbnailInSampleSize(120, 90, 152, 152))
        assertEquals(1, calculateThumbnailInSampleSize(0, 3000, 152, 152))
    }

    @Test
    fun unauthorizedApiKeyUsesFiniteCooldown() {
        val now = 1_000L
        val blockedUntil = apiPoolBlockedUntil(401, now)
        assertEquals(now + INVALID_API_KEY_COOLDOWN_MILLIS, blockedUntil)
        assertTrue(blockedUntil < Long.MAX_VALUE)
    }

    @Test
    fun replacingCredentialsClearsOnlyUnauthorizedAccountBlocks() {
        assertTrue(shouldClearInvalidApiKeyBlock(401))
        assertEquals(false, shouldClearInvalidApiKeyBlock(429))
        assertEquals(false, shouldClearInvalidApiKeyBlock(403))
        assertEquals(false, shouldClearInvalidApiKeyBlock(0))
    }

    @Test
    fun legacyPermanentUnauthorizedLockIsConvertedToItsOriginalCooldownWindow() {
        val now = 10_000_000L
        assertEquals(
            1_000L + INVALID_API_KEY_COOLDOWN_MILLIS,
            migrateLegacy401BlockUntil(401, Long.MAX_VALUE, 1_000L, now)
        )
        assertNull(migrateLegacy401BlockUntil(403, Long.MAX_VALUE, 1_000L, now))
        assertNull(migrateLegacy401BlockUntil(401, 50_000L, 1_000L, now))
    }
}
