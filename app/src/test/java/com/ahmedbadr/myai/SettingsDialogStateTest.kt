package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDialogStateTest {
    @Test
    fun openingDialogClearsPreviousError() {
        val state = SettingsDialogState(isVisible = true, errorMessage = "Previous failure")

        assertEquals(SettingsDialogState(isVisible = true), state.open())
    }

    @Test
    fun failureKeepsDialogOpenAndExposesError() {
        val state = SettingsDialogState().open().failed("Account could not be saved", "Fallback")

        assertEquals(true, state.isVisible)
        assertEquals("Account could not be saved", state.errorMessage)
    }

    @Test
    fun blankFailureUsesFallbackAndKeepsDialogOpen() {
        val state = SettingsDialogState().open().failed(" ", "Unable to save account")

        assertEquals(SettingsDialogState(isVisible = true, errorMessage = "Unable to save account"), state)
    }

    @Test
    fun lateFailureDoesNotReopenDialogAfterUserDismissesIt() {
        val state = SettingsDialogState().open().dismiss().failed("Late failure", "Fallback")

        assertEquals(false, state.isVisible)
        assertEquals("Late failure", state.errorMessage)
    }

    @Test
    fun successClosesDialogAndClearsError() {
        val state = SettingsDialogState(isVisible = true, errorMessage = "Previous failure")

        assertEquals(SettingsDialogState(), state.succeeded())
    }

    @Test
    fun dismissClosesDialogAndClearsError() {
        val state = SettingsDialogState(isVisible = true, errorMessage = "Previous failure")

        assertEquals(SettingsDialogState(), state.dismiss())
    }
}
