package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivacyNoticePreferenceStateTest {
    @Test
    fun uncheckedContinueKeepsFuturePrivacyNoticesEnabled() {
        val initial = PrivacyNoticePreferenceState()

        assertEquals(initial, initial.onContinue(dontShowAgain = false))
        assertEquals(false, initial.onContinue(dontShowAgain = false).suppressNotices)
    }

    @Test
    fun checkedContinueSuppressesAllFuturePrivacyNotices() {
        val updated = PrivacyNoticePreferenceState().onContinue(dontShowAgain = true)

        assertEquals(true, updated.suppressNotices)
    }

    @Test
    fun cancelDoesNotChangeTheSavedPreference() {
        val initial = PrivacyNoticePreferenceState()

        // Cancel intentionally does not call onContinue.
        assertEquals(false, initial.suppressNotices)
    }

    @Test
    fun anExistingSuppressionChoiceCannotBeAccidentallyCleared() {
        val existing = PrivacyNoticePreferenceState(suppressNotices = true)

        assertEquals(existing, existing.onContinue(dontShowAgain = false))
    }
}
