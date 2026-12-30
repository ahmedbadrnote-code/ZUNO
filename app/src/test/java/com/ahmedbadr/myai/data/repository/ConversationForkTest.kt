package com.ahmedbadr.myai.data.repository

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.gemini.GeminiGenerateContentClient
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import com.ahmedbadr.myai.gemini.cloneStoredImageFiles
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationForkTest {
    @Test
    fun buildForkedConversationTitleAppendsBranchSuffixOnce() {
        assertEquals("API Design (Branch)", buildForkedConversationTitle("API Design"))
        assertEquals("API Design (Branch)", buildForkedConversationTitle("API Design (Branch)"))
        assertEquals("New conversation (Branch)", buildForkedConversationTitle("   "))
        assertTrue(buildForkedConversationTitle("x".repeat(700)).length <= 500)
    }

    @Test
    fun buildForkedMessagesPreservesOrderAndAssignsNewIdsAndClonedAttachments() {
        val source = listOf(
            MessageEntity(
                id = "source-1",
                conversationId = "original",
                role = "user",
                content = "First message",
                createdAt = 100L,
                modelId = "model-a",
                status = "complete",
                attachmentsJson = """[{"fileName":"original.img"}]""",
                generationSettingsJson = """{"temperature":0.4}"""
            ),
            MessageEntity(
                id = "source-2",
                conversationId = "original",
                role = "assistant",
                content = "Second message",
                createdAt = 200L,
                modelId = "model-b",
                status = "complete",
                attachmentsJson = null,
                generationSettingsJson = """{"topK":20}"""
            )
        )
        val ids = listOf("fork-1", "fork-2").iterator()
        val clonedJson = """[{"fileName":"cloned.img"}]"""

        val forked = buildForkedMessages(
            sourceMessages = source,
            newConversationId = "forked-conversation",
            clonedAttachmentsByMessageId = mapOf("source-1" to clonedJson),
            idGenerator = { ids.next() }
        )

        assertEquals(listOf("First message", "Second message"), forked.map { it.content })
        assertEquals(listOf("user", "assistant"), forked.map { it.role })
        assertEquals(listOf(100L, 200L), forked.map { it.createdAt })
        assertEquals(listOf("model-a", "model-b"), forked.map { it.modelId })
        assertEquals(listOf("complete", "complete"), forked.map { it.status })
        assertEquals(listOf("""{"temperature":0.4}""", """{"topK":20}"""), forked.map { it.generationSettingsJson })
        assertEquals(listOf("fork-1", "fork-2"), forked.map { it.id })
        assertEquals("forked-conversation", forked[0].conversationId)
        assertEquals("forked-conversation", forked[1].conversationId)
        assertNotEquals(source[0].id, forked[0].id)
        assertNotEquals(source[1].id, forked[1].id)
        assertEquals(clonedJson, forked[0].attachmentsJson)
        assertEquals(null, forked[1].attachmentsJson)
    }

    @Test
    fun cloneStoredImageFilesCreatesIndependentCopiesLeavingOriginalsIntact() {
        val directory = Files.createTempDirectory("zuno-fork-images").toFile()
        try {
            val firstBytes = byteArrayOf(1, 2, 3, 4)
            val secondBytes = byteArrayOf(5, 6, 7, 8)
            val first = File(directory, "11111111-1111-1111-1111-111111111111.img").apply { writeBytes(firstBytes) }
            val second = File(directory, "22222222-2222-2222-2222-222222222222.img").apply { writeBytes(secondBytes) }
            val generatedNames = listOf(
                "33333333-3333-3333-3333-333333333333",
                "44444444-4444-4444-4444-444444444444"
            ).iterator()
            val images = listOf(
                StoredGeminiImage(first.name, "image/jpeg", "first.jpg", first.length()),
                StoredGeminiImage(second.name, "image/png", "second.png", second.length())
            )

            val cloned = cloneStoredImageFiles(directory, images) { generatedNames.next() }

            assertEquals(2, cloned.size)
            cloned.forEach { image ->
                assertTrue(image.fileName.matches(Regex("[0-9a-fA-F-]{36}\\.img")))
                assertFalse(image.fileName == first.name || image.fileName == second.name)
            }
            assertEquals(firstBytes.toList(), File(directory, cloned[0].fileName).readBytes().toList())
            assertEquals(secondBytes.toList(), File(directory, cloned[1].fileName).readBytes().toList())
            assertTrue(first.exists())
            assertTrue(second.exists())
            assertEquals(firstBytes.toList(), first.readBytes().toList())
            assertEquals(secondBytes.toList(), second.readBytes().toList())

            cloned.forEach { File(directory, it.fileName).delete() }
            assertTrue(first.exists())
            assertTrue(second.exists())
            assertEquals(2, directory.listFiles()?.size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun cloneStoredImageFilesCleansUpCreatedFilesWhenSecondImageIsMissing() {
        val directory = Files.createTempDirectory("zuno-fork-image-failure").toFile()
        try {
            val originalBytes = byteArrayOf(9, 8, 7, 6)
            val original = File(directory, "55555555-5555-5555-5555-555555555555.img")
                .apply { writeBytes(originalBytes) }
            val images = listOf(
                StoredGeminiImage(original.name, "image/jpeg", "original.jpg", original.length()),
                StoredGeminiImage(
                    "66666666-6666-6666-6666-666666666666.img",
                    "image/jpeg",
                    "missing.jpg",
                    4L
                )
            )
            val generatedNames = listOf("77777777-7777-7777-7777-777777777777").iterator()

            try {
                cloneStoredImageFiles(directory, images) { generatedNames.next() }
                throw AssertionError("Expected cloning to fail for the missing source image.")
            } catch (_: IllegalArgumentException) {
                // Expected: the first clone must be removed when the second source is missing.
            }

            assertTrue(original.exists())
            assertEquals(originalBytes.toList(), original.readBytes().toList())
            assertEquals(listOf(original), directory.listFiles()?.toList())
        } finally {
            directory.deleteRecursively()
        }
    }
    @Test
    fun splitMessagesForForkOnAssistantMessageKeepsAssistantAndNoPrefill() {
        val messages = listOf(
            MessageEntity("user-1", "source", "user", "First question", 100L),
            MessageEntity("assistant-1", "source", "assistant", "First answer", 200L),
            MessageEntity("user-2", "source", "user", "Second question", 300L),
            MessageEntity("assistant-2", "source", "assistant", "Second answer", 400L)
        )

        val split = splitMessagesForFork(messages, "assistant-1")

        assertEquals(listOf("user-1", "assistant-1"), split.persistedPrefix.map { it.id })
        assertEquals(null, split.prefillUserMessage)
    }

    @Test
    fun splitMessagesForForkOnLaterUserMessageExcludesUserAndPrefillsComposer() {
        val messages = listOf(
            MessageEntity("user-1", "source", "user", "First question", 100L),
            MessageEntity("assistant-1", "source", "assistant", "First answer", 200L),
            MessageEntity("user-2", "source", "user", "Second question", 300L),
            MessageEntity("assistant-2", "source", "assistant", "Second answer", 400L)
        )

        val split = splitMessagesForFork(messages, "user-2")

        assertEquals(listOf("user-1", "assistant-1"), split.persistedPrefix.map { it.id })
        assertEquals("user-2", split.prefillUserMessage?.id)
        assertEquals("Second question", split.prefillUserMessage?.content)
    }

    @Test
    fun splitMessagesForForkOnFirstUserMessageReturnsEmptyPrefixAndPrefillsComposer() {
        val messages = listOf(
            MessageEntity("user-1", "source", "user", "First question", 100L),
            MessageEntity("assistant-1", "source", "assistant", "First answer", 200L)
        )

        val split = splitMessagesForFork(messages, "user-1")

        assertTrue(split.persistedPrefix.isEmpty())
        assertEquals("user-1", split.prefillUserMessage?.id)
        assertEquals("First question", split.prefillUserMessage?.content)
    }

}
