package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveVoiceContextHandoffTest {

    @Test
    fun buildHandoffPrioritizesNewestCompletedMessagesWithinCharCap() {
        val messages = listOf(
            message("old-user", "user", "an older message that should be dropped"),
            message("old-assistant", "assistant", "an older assistant reply that should be dropped"),
            message("unfinished", "user", "pending content", status = "streaming"),
            message("blank", "assistant", "   "),
            message("new-user", "user", "newest user message"),
            message("new-assistant", "model", "newest assistant reply")
        )

        val handoff = GeminiLiveVoiceContextBuilder.buildHandoff(
            messages = messages,
            maxChars = 60,
            maxMessages = 12
        )

        assertTrue(handoff.hasContext)
        assertTrue(handoff.totalChars <= 60)
        assertEquals(2, handoff.includedMessageCount)
        assertTrue(handoff.contextText.indexOf("User: newest user message") <
            handoff.contextText.indexOf("Assistant: newest assistant reply"))
        assertFalse(handoff.contextText.contains("older"))
        assertFalse(handoff.contextText.contains("pending"))
    }

    @Test
    fun buildHandoffTruncatesOversizedSingleMessageSafely() {
        val longContent = "أهلاً بالعالم hello ".repeat(150)
        val handoff = GeminiLiveVoiceContextBuilder.buildHandoff(
            listOf(message("long", "user", longContent))
        )

        assertTrue(handoff.hasContext)
        assertTrue(
            handoff.totalChars <= GeminiLiveVoiceContextBuilder.MAX_CHARS_PER_MESSAGE + 12
        )
        assertTrue(handoff.totalChars <= GeminiLiveVoiceContextBuilder.MAX_CONTEXT_CHARS)
        assertTrue(handoff.contextText.endsWith("…"))
    }

    @Test
    fun buildHandoffReturnsEmptyWhenNoCompletedMessagesExist() {
        val handoff = GeminiLiveVoiceContextBuilder.buildHandoff(
            listOf(
                message("pending", "user", "not complete", status = "generating"),
                message("blank", "model", " \n\t ")
            )
        )

        assertFalse(handoff.hasContext)
        assertEquals(0, handoff.includedMessageCount)
        assertEquals("", handoff.contextText)
    }

    @Test
    fun buildSetupMessageWithoutContextMatchesExactBaseInstruction() {
        val noContext = JSONObject(GeminiLiveVoiceClient.buildSetupMessage())
            .getJSONObject("setup")
            .getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        val blankContext = JSONObject(GeminiLiveVoiceClient.buildSetupMessage("   "))
            .getJSONObject("setup")
            .getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")

        assertEquals(GeminiLiveVoiceContextBuilder.BASE_SYSTEM_INSTRUCTION, noContext)
        assertEquals(GeminiLiveVoiceContextBuilder.BASE_SYSTEM_INSTRUCTION, blankContext)
    }

    @Test
    fun buildSetupMessageWithContextEmbedsChatContextAndPreservesSetupFields() {
        val setup = JSONObject(
            GeminiLiveVoiceClient.buildSetupMessage("User: ازيك\nAssistant: أهلاً بيك")
        ).getJSONObject("setup")
        val systemInstruction = setup.getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")

        assertTrue(systemInstruction.contains("User: ازيك\nAssistant: أهلاً بيك"))
        assertEquals("models/${GeminiLiveVoiceClient.MODEL_ID}", setup.getString("model"))
        assertEquals(
            "AUDIO",
            setup.getJSONObject("generationConfig")
                .getJSONArray("responseModalities")
                .getString(0)
        )
        assertTrue(setup.has("generationConfig"))
        assertTrue(setup.has("realtimeInputConfig"))
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
    }

    private fun message(
        id: String,
        role: String,
        content: String,
        status: String = "complete"
    ) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = content,
        createdAt = id.hashCode().toLong(),
        status = status
    )
}
