package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiStreamParserTest {
    @Test
    fun extractsVisibleTextAndIgnoresThinkingParts() {
        val chunk = GeminiStreamParser.parse(
            """{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"internal","thought":true},{"text":"world"}]}}]}"""
        )

        assertEquals("Hello world", chunk.text)
        assertFalse(chunk.finished)
        assertNull(chunk.errorMessage)
    }

    @Test
    fun completeResponseExcludesThoughtPartsAndKeepsVisibleText() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"Visible start "},{"text":"private thought","thought":true},{"text":"visible end"}]}}]}"""

        val text = GeminiGenerateContentClient().parseCompleteResponse(response)

        assertEquals("Visible start visible end", text)
    }

    @Test
    fun completeResponsePreservesTextWhenThoughtMarkerIsAbsent() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"ordinary response"}]}}]}"""

        val text = GeminiGenerateContentClient().parseCompleteResponse(response)

        assertEquals("Hello ordinary response", text)
    }

    @Test
    fun recognizesFinalCandidateChunk() {
        val chunk = GeminiStreamParser.parse(
            """{"candidates":[{"content":{"parts":[{"text":"Done"}]},"finishReason":"STOP"}]}"""
        )

        assertEquals("Done", chunk.text)
        assertTrue(chunk.finished)
    }

    @Test
    fun reportsApiErrorsWithoutExposingRequestSecrets() {
        val chunk = GeminiStreamParser.parse(
            """{"error":{"code":429,"message":"Quota exceeded"}}"""
        )

        assertEquals("", chunk.text)
        assertEquals("Quota exceeded", chunk.errorMessage)
        assertFalse(chunk.finished)
    }

    @Test
    fun detectsPromptBlockingWhenNoCandidatesAreReturned() {
        val chunk = GeminiStreamParser.parse(
            """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        )

        assertEquals("SAFETY", chunk.errorMessage)
        assertEquals("", chunk.text)
    }

    @Test
    fun extractsTokenUsageFromFinalChunk() {
        val chunk = GeminiStreamParser.parse(
            """{"candidates":[{"content":{"parts":[{"text":"Done"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":120,"candidatesTokenCount":30,"thoughtsTokenCount":10,"totalTokenCount":160}}"""
        )

        assertEquals("Done", chunk.text)
        assertEquals(120, chunk.usage?.promptTokenCount)
        assertEquals(30, chunk.usage?.candidatesTokenCount)
        assertEquals(10, chunk.usage?.thoughtsTokenCount)
        assertEquals(160, chunk.usage?.totalTokenCount)
    }

    @Test
    fun preservesUsageMetadataWhenFinalChunkHasNoCandidateText() {
        val chunk = GeminiStreamParser.parse(
            """{"usageMetadata":{"promptTokenCount":80,"candidatesTokenCount":20,"totalTokenCount":100}}"""
        )

        assertEquals("", chunk.text)
        assertNull(chunk.errorMessage)
        assertTrue(chunk.finished)
        assertEquals(100, chunk.usage?.totalTokenCount)
    }
}
