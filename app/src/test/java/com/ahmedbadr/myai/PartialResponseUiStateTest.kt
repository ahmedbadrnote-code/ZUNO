package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Test

class PartialResponseUiStateTest {
    @Test
    fun successfulSaveClearsOnlyTheSavedStreamingText() {
        val before = PartialResponseUiState(
            text = "The partial answer",
            isSaved = false
        )

        val after = before.afterSave(
            success = true,
            savedContent = "The partial answer"
        )

        assertEquals("", after.text)
        assertEquals(true, after.isSaved)
    }

    @Test
    fun failedSaveKeepsStreamingTextAndSavedFlagUnchanged() {
        val before = PartialResponseUiState(
            text = "The partial answer",
            isSaved = false
        )

        val after = before.afterSave(
            success = false,
            savedContent = "The partial answer"
        )

        assertEquals(before, after)
    }

    @Test
    fun saveCompletionDoesNotClearANewerStreamingResponse() {
        val current = PartialResponseUiState(
            text = "A newer response",
            isSaved = false
        )

        val after = current.afterSave(
            success = true,
            savedContent = "The earlier partial answer"
        )

        assertEquals(current, after)
    }
}
