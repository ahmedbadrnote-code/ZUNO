package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.PrivacyNoticePreferenceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiTtsVoiceTest {
    @Test
    fun defaultVoiceIsIncludedInVoiceOptions() {
        val voiceIds = GeminiTtsClient.VOICE_OPTIONS.map { it.first }

        assertTrue(GeminiTtsClient.VOICE_OPTIONS.isNotEmpty())
        assertEquals(voiceIds.size, voiceIds.distinct().size)
        assertTrue(GeminiTtsClient.DEFAULT_VOICE in voiceIds)
    }

    @Test
    fun resolveVoiceReturnsMatchingSupportedVoice() {
        assertEquals("Puck", GeminiTtsClient.resolveVoice("Puck"))
        assertEquals("Aoede", GeminiTtsClient.resolveVoice("  Aoede  "))
        assertEquals("Kore", GeminiTtsClient.resolveVoice("Kore"))
    }

    @Test
    fun resolveVoiceFallsBackToDefaultForNullBlankOrUnknownVoice() {
        assertEquals(GeminiTtsClient.DEFAULT_VOICE, GeminiTtsClient.resolveVoice(null))
        assertEquals(GeminiTtsClient.DEFAULT_VOICE, GeminiTtsClient.resolveVoice(""))
        assertEquals(GeminiTtsClient.DEFAULT_VOICE, GeminiTtsClient.resolveVoice("   "))
        assertEquals(GeminiTtsClient.DEFAULT_VOICE, GeminiTtsClient.resolveVoice("UnknownVoice"))
    }

    @Test
    fun privacyNoticePreferenceStateRestoreReEnablesNotices() {
        val suppressed = PrivacyNoticePreferenceState(suppressNotices = false).onContinue(true)

        assertTrue(suppressed.suppressNotices)
        assertFalse(suppressed.restore().suppressNotices)
    }

    @Test
    fun privacyNoticePreferenceStateOnContinueFalsePreservesState() {
        val visible = PrivacyNoticePreferenceState(suppressNotices = false)

        assertFalse(visible.onContinue(false).suppressNotices)
    }
}
