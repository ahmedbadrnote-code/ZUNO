package com.ahmedbadr.myai.data.repository

import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationTitleEligibilityTest {
    @Test
    fun returnsOnlyDefaultTitledConversationIdsInInputOrder() {
        val conversations = listOf(
            conversation("first", "New conversation"),
            conversation("renamed", "My project"),
            conversation("second", "New conversation")
        )

        assertEquals(
            listOf("first", "second"),
            defaultTitleConversationIds(conversations)
        )
    }

    @Test
    fun returnsEmptyListWhenNoConversationNeedsATitle() {
        assertEquals(
            emptyList<String>(),
            defaultTitleConversationIds(listOf(conversation("named", "Saved title")))
        )
    }

    private fun conversation(id: String, title: String) = ConversationEntity(
        id = id,
        title = title,
        createdAt = 1L,
        updatedAt = 1L
    )
}
