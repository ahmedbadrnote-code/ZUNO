package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InterruptedGenerationTest {
    private fun message(
        id: String,
        role: String,
        status: String = "complete",
        createdAt: Long
    ) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = id,
        createdAt = createdAt,
        status = status
    )

    @Test
    fun unansweredUserMessageIsDetected() {
        val user = message("user-1", "user", createdAt = 1L)
        assertEquals(user, findInterruptedUserMessage(listOf(user)))
    }

    @Test
    fun savedPartialModelResponseKeepsItsUserTurnRetryable() {
        val user = message("user-1", "user", createdAt = 1L)
        val partial = message("partial-1", "model", status = "partial", createdAt = 2L)
        assertEquals(user, findInterruptedUserMessage(listOf(user, partial)))
    }

    @Test
    fun completedModelResponseDoesNotOfferInterruptedRetry() {
        val user = message("user-1", "user", createdAt = 1L)
        val answer = message("answer-1", "model", createdAt = 2L)
        assertNull(findInterruptedUserMessage(listOf(user, answer)))
    }

    @Test
    fun emptyConversationHasNoInterruptedTurn() {
        assertNull(findInterruptedUserMessage(emptyList()))
    }

    @Test
    fun onlyLatestUnansweredTurnIsReturned() {
        val earlierUser = message("user-1", "user", createdAt = 1L)
        val earlierAnswer = message("answer-1", "model", createdAt = 2L)
        val latestUser = message("user-2", "user", createdAt = 3L)
        assertEquals(latestUser, findInterruptedUserMessage(listOf(earlierUser, earlierAnswer, latestUser)))
    }
}
