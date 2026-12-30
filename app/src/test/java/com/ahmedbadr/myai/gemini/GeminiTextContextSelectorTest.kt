package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeminiTextContextSelectorTest {
    @Test
    fun keepsAllTurnsWhenTheyFitWithinBudget() {
        val turns = listOf(
            GeminiTurn("user", "first"),
            GeminiTurn("model", "answer"),
            GeminiTurn("user", "latest")
        )
        assertEquals(turns, selectGeminiTextContext(turns, 10_000, 100))
    }

    @Test
    fun dropsOldestTurnsAndKeepsNewestContextInOrder() {
        val turns = listOf(
            GeminiTurn("user", "a".repeat(400)),
            GeminiTurn("model", "b".repeat(400)),
            GeminiTurn("user", "c".repeat(100))
        )
        val selected = selectGeminiTextContext(
            turns = turns,
            maxInputTokens = 600,
            maxOutputTokens = 100,
            reserveRatio = 0.10
        )
        assertEquals(listOf(turns[2]), selected)
    }

    @Test
    fun doesNotStartTrimmedContextWithOrphanedModelTurn() {
        val turns = listOf(
            GeminiTurn("user", "o".repeat(1_000)),
            GeminiTurn("model", "m".repeat(600)),
            GeminiTurn("user", "latest")
        )
        val selected = selectGeminiTextContext(
            turns = turns,
            maxInputTokens = 1_000,
            maxOutputTokens = 100,
            reserveRatio = 0.10
        )
        assertEquals("user", selected.first().role)
        assertEquals("latest", selected.last().text)
        assertEquals(1, selected.size)
    }

    @Test
    fun reservesOutputAndSystemInstructionTokens() {
        val turns = listOf(GeminiTurn("user", "x".repeat(1_000)))
        try {
            selectGeminiTextContext(
                turns = turns,
                maxInputTokens = 1_000,
                maxOutputTokens = 300,
                systemInstruction = "s".repeat(400),
                reserveRatio = 0.10
            )
            fail("Expected latest turn to exceed safe context budget")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("latest message"))
        }
    }

    @Test
    fun accountsForImageOverheadWithoutMutatingAttachments() {
        val bytes = byteArrayOf(1, 2, 3)
        val turn = GeminiTurn("user", "describe", listOf(GeminiImagePart("image/png", bytes)))
        val selected = selectGeminiTextContext(
            turns = listOf(turn),
            maxInputTokens = 4_000,
            maxOutputTokens = 100
        )
        assertEquals(1, selected.single().images.size)
        assertEquals(listOf<Byte>(1, 2, 3), bytes.map { it })
    }
}
