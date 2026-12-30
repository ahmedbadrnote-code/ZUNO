package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationRunOwnershipTest {
    @Test
    fun newerGenerationTakesOwnershipFromPreviousRun() {
        val ownership = GenerationRunOwnership()

        val oldRun = ownership.begin()
        assertTrue(ownership.isCurrent(oldRun))

        val newRun = ownership.begin()

        assertFalse(ownership.isCurrent(oldRun))
        assertTrue(ownership.isCurrent(newRun))
    }

    @Test
    fun clearingConversationStateInvalidatesTheCurrentRun() {
        val ownership = GenerationRunOwnership()
        val run = ownership.begin()

        ownership.invalidate()

        assertFalse(ownership.isCurrent(run))
    }

    @Test
    fun oldRunFinallyCannotClearNewRunState() {
        val ownership = GenerationRunOwnership()
        val oldRun = ownership.begin()
        val newRun = ownership.begin()
        var isSending = true
        var activeRunId: Long? = newRun

        if (ownership.isCurrent(oldRun)) {
            isSending = false
            activeRunId = null
        }

        assertTrue(isSending)
        assertEquals(newRun, activeRunId)
    }
}
