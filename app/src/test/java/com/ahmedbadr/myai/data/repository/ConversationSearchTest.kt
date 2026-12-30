package com.ahmedbadr.myai.data.repository

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSearchTest {

    @Test
    fun buildSqlLikePatternEscapesWildcardsAndRejectsBlank() {
        assertEquals(null, buildSqlLikePattern("   \n\t"))
        assertEquals("%100!%!_test!!ok%", buildSqlLikePattern("100%_test!ok"))
    }

    @Test
    fun buildSearchSnippetCentersAroundMatchInLongEnglishAndArabicText() {
        val english = "Beginning of a long message. ".repeat(12) +
            "distinctive search phrase appears here. " + "Ending of the message. ".repeat(12)
        val englishSnippet = buildSearchSnippet(english, "distinctive search phrase")
        assertTrue(englishSnippet.startsWith("…"))
        assertTrue(englishSnippet.endsWith("…"))
        assertTrue(englishSnippet.contains("distinctive search phrase"))

        val arabic = "مقدمة طويلة للنص العربي. ".repeat(12) +
            "عبارة البحث المميزة موجودة هنا. " + "نهاية طويلة للنص العربي. ".repeat(12)
        val arabicSnippet = buildSearchSnippet(arabic, "عبارة البحث المميزة")
        assertTrue(arabicSnippet.startsWith("…"))
        assertTrue(arabicSnippet.endsWith("…"))
        assertTrue(arabicSnippet.contains("عبارة البحث المميزة"))

        val shortText = "  Short text\nwith spacing.  "
        assertEquals("Short text with spacing.", buildSearchSnippet(shortText, "text"))
    }

    @Test
    fun findInChatMatchMessageIdsMatchesCaseInsensitivelyAndPreservesOrder() {
        val messages = listOf(
            message("first", "Hello WORLD", 1L),
            message("second", "Nothing relevant", 2L),
            message("third", "another world appears", 3L),
            message("fourth", "اللغة العربية جميلة", 4L),
            message("fifth", "العربية لغة غنية", 5L)
        )

        assertEquals(
            listOf("first", "third"),
            findInChatMatchMessageIds(messages, "world")
        )
        assertEquals(
            listOf("fourth", "fifth"),
            findInChatMatchMessageIds(messages, "العربية")
        )
        assertEquals(emptyList<String>(), findInChatMatchMessageIds(messages, "  "))
    }

    @Test
    fun stepSearchMatchIndexWrapsForwardAndBackwardSafely() {
        assertEquals(-1, stepSearchMatchIndex(0, 0, 1))
        assertEquals(0, stepSearchMatchIndex(4, 5, 1))
        assertEquals(4, stepSearchMatchIndex(0, 5, -1))
    }

    private fun message(id: String, content: String, createdAt: Long) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = "user",
        content = content,
        createdAt = createdAt
    )
}
