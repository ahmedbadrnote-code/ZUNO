package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MessageHistoryIndexTest {
    @Test
    fun mapsEachAssistantMessageToTheMostRecentPriorUserMessage() {
        val messages = listOf(
            message("u1", "user"),
            message("a1", "model"),
            message("a2", "model"),
            message("u2", "user"),
            message("a3", "model")
        )

        val index = previousUserMessagesByMessageId(messages)

        assertEquals(mapOf("a1" to messages[0], "a2" to messages[0], "a3" to messages[3]), index)
        assertFalse(index.containsKey("u1"))
        assertFalse(index.containsKey("u2"))
    }

    @Test
    fun assistantMessagesBeforeAnyUserMessageHaveNoPreviousTurn() {
        val messages = listOf(message("system", "system"), message("assistant", "model"))
        assertEquals(emptyMap<String, MessageEntity>(), previousUserMessagesByMessageId(messages))
    }

    private fun message(id: String, role: String) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = id,
        createdAt = id.hashCode().toLong()
    )
}
