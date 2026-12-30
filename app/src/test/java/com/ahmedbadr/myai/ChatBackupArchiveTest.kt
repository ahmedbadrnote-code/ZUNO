package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.backup.BackupConversation
import com.ahmedbadr.myai.data.backup.ChatBackup
import com.ahmedbadr.myai.data.backup.ChatBackupArchive
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.gemini.DocumentAttachmentCategory
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject

class ChatBackupArchiveTest {
    @Test
    fun roundTripsConversationsAndMessagesWithoutPreservingDatabaseIds() {
        val conversation = ConversationEntity("old-conversation", "Trip notes", 10L, 20L, "model-a", true)
        val settingsSnapshot = """{"temperature":0.4,"topP":0.8,"topK":32,"systemInstruction":"Keep this role"}"""
        val message = MessageEntity(
            "old-message", conversation.id, "user", "Hello", 15L, "model-a", "complete",
            generationSettingsJson = settingsSnapshot
        )
        val archive = ChatBackupArchive.encode(ChatBackup(listOf(BackupConversation(conversation, listOf(message))), emptyMap()))

        val manifest = ZipInputStream(archive.inputStream()).use { zip ->
            zip.nextEntry
            JSONObject(zip.readBytes().toString(Charsets.UTF_8))
        }
        assertEquals(3, manifest.getInt("version"))

        val restored = ChatBackupArchive.decode(archive)
        val restoredConversation = restored.conversations.single().conversation
        val restoredMessage = restored.conversations.single().messages.single()

        assertEquals("Trip notes", restoredConversation.title)
        assertEquals(true, restoredConversation.isArchived)
        assertEquals("Hello", restoredMessage.content)
        assertEquals(settingsSnapshot, restoredMessage.generationSettingsJson)
        assertEquals(restoredConversation.id, restoredMessage.conversationId)
        assertNotEquals(conversation.id, restoredConversation.id)
        assertNotEquals(message.id, restoredMessage.id)
    }

    @Test
    fun roundTripsImageBytesAndRewritesAttachmentReferences() {
        val originalName = "${UUID.randomUUID()}.img"
        val attachment = """[{"fileName":"$originalName","mimeType":"image/png","displayName":"photo.png","sizeBytes":3}]"""
        val conversation = ConversationEntity("old", "Images", 1L, 2L)
        val message = MessageEntity("message", "old", "user", "What is this?", 2L, attachmentsJson = attachment)
        val bytes = byteArrayOf(1, 2, 3)
        val encoded = ChatBackupArchive.encode(ChatBackup(
            listOf(BackupConversation(conversation, listOf(message))),
            mapOf(originalName to bytes)
        ))

        val restored = ChatBackupArchive.decode(encoded)
        val restoredMessage = restored.conversations.single().messages.single()
        val newName = org.json.JSONArray(restoredMessage.attachmentsJson).getJSONObject(0).getString("fileName")
        assertNotEquals(originalName, newName)
        assertTrue(restored.images[newName]!!.contentEquals(bytes))
    }

    @Test
    fun importsLegacyVersionOneBackupWithoutMessageSettings() {
        val legacyMessage = JSONObject().put("id", "legacy-message").put("role", "user").put("content", "Legacy message").put("createdAt", 2L)
        val legacyConversation = JSONObject().put("id", "legacy-conversation").put("title", "Legacy").put("createdAt", 1L).put("updatedAt", 2L).put("messages", JSONArray().put(legacyMessage))
        val manifest = JSONObject().put("format", "my-ai-chat-backup").put("version", 1).put("createdAt", 3L).put("conversations", JSONArray().put(legacyConversation))
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val restored = ChatBackupArchive.decode(output.toByteArray())
        val message = restored.conversations.single().messages.single()

        assertEquals("Legacy message", message.content)
        assertEquals(null, message.generationSettingsJson)
    }

    @Test
    fun roundTripsMixedImagesAndDocumentsRewritingAllAttachmentReferences() {
        val image = StoredGeminiImage("${UUID.randomUUID()}.img", "image/png", "photo.png", 3L)
        val pdf = StoredGeminiDocument(
            "${UUID.randomUUID()}.doc", "application/pdf", "report.pdf", 4L, DocumentAttachmentCategory.PDF
        )
        val text = StoredGeminiDocument(
            "${UUID.randomUUID()}.doc", "text/plain", "notes.txt", 5L, DocumentAttachmentCategory.TEXT
        )
        val attachments = GeminiDocumentAttachmentStore.encodeCombinedMetadata(listOf(image), listOf(pdf, text))!!
        val conversation = ConversationEntity("mixed", "Mixed files", 1L, 2L)
        val message = MessageEntity("mixed-message", "mixed", "user", "Review these", 2L, attachmentsJson = attachments)
        val imageBytes = byteArrayOf(1, 2, 3)
        val pdfBytes = byteArrayOf(4, 5, 6, 7)
        val textBytes = "hello".toByteArray()
        val encoded = ChatBackupArchive.encode(
            ChatBackup(
                listOf(BackupConversation(conversation, listOf(message))),
                mapOf(image.fileName to imageBytes),
                mapOf(pdf.fileName to pdfBytes, text.fileName to textBytes)
            )
        )

        val restored = ChatBackupArchive.decode(encoded)
        val restoredItems = JSONArray(restored.conversations.single().messages.single().attachmentsJson)
        assertEquals(3, restoredItems.length())
        val restoredImage = restoredItems.getJSONObject(0)
        val restoredPdf = restoredItems.getJSONObject(1)
        val restoredText = restoredItems.getJSONObject(2)
        val newImageName = restoredImage.getString("fileName")
        val newPdfName = restoredPdf.getString("fileName")
        val newTextName = restoredText.getString("fileName")
        assertNotEquals(image.fileName, newImageName)
        assertNotEquals(pdf.fileName, newPdfName)
        assertNotEquals(text.fileName, newTextName)
        assertTrue(newImageName.matches(Regex("[0-9a-fA-F-]{36}\\.img")))
        assertTrue(newPdfName.matches(Regex("[0-9a-fA-F-]{36}\\.doc")))
        assertTrue(newTextName.matches(Regex("[0-9a-fA-F-]{36}\\.doc")))
        assertEquals("document", restoredPdf.getString("kind"))
        assertEquals("document", restoredText.getString("kind"))
        assertEquals("pdf", restoredPdf.getString("category"))
        assertEquals("text", restoredText.getString("category"))
        assertTrue(restored.images.getValue(newImageName).contentEquals(imageBytes))
        assertTrue(restored.documents.getValue(newPdfName).contentEquals(pdfBytes))
        assertTrue(restored.documents.getValue(newTextName).contentEquals(textBytes))
    }

    @Test
    fun importsLegacyVersionTwoBackupWithImagesAndGroundingMetadata() {
        val imageName = "${UUID.randomUUID()}.img"
        val groundingSettings = """{"groundingMetadata":{"webSearchQueries":["ZUNO"]}}"""
        val attachment = JSONArray().put(
            JSONObject().put("fileName", imageName).put("mimeType", "image/png")
                .put("displayName", "legacy.png").put("sizeBytes", 3L)
        ).toString()
        val message = JSONObject()
            .put("id", "legacy-assistant")
            .put("role", "assistant")
            .put("content", "Grounded answer")
            .put("createdAt", 2L)
            .put("status", "complete")
            .put("attachmentsJson", attachment)
            .put("generationSettingsJson", groundingSettings)
        val conversation = JSONObject()
            .put("id", "legacy-v2")
            .put("title", "Legacy v2")
            .put("createdAt", 1L)
            .put("updatedAt", 2L)
            .put("messages", JSONArray().put(message))
        val manifest = JSONObject()
            .put("format", "my-ai-chat-backup")
            .put("version", 2)
            .put("createdAt", 3L)
            .put("conversations", JSONArray().put(conversation))
        val imageBytes = byteArrayOf(9, 8, 7)
        val archive = buildZip(manifest, mapOf("images/$imageName" to imageBytes))

        val restored = ChatBackupArchive.decode(archive)
        val restoredMessage = restored.conversations.single().messages.single()
        val restoredImageName = JSONArray(restoredMessage.attachmentsJson)
            .getJSONObject(0).getString("fileName")
        assertEquals("Grounded answer", restoredMessage.content)
        assertTrue(restored.images.getValue(restoredImageName).contentEquals(imageBytes))
        assertEquals(groundingSettings, restoredMessage.generationSettingsJson)
    }

    @Test
    fun allowsMaxFourImagesPlusTwoDocumentsInSingleMessageAndRejectsThreeDocuments() {
        val images = (1..4).map {
            StoredGeminiImage("${UUID.randomUUID()}.img", "image/png", "image-$it.png", 1L)
        }
        val documents = listOf(
            StoredGeminiDocument("${UUID.randomUUID()}.doc", "application/pdf", "a.pdf", 1L, DocumentAttachmentCategory.PDF),
            StoredGeminiDocument("${UUID.randomUUID()}.doc", "text/plain", "b.txt", 1L, DocumentAttachmentCategory.TEXT)
        )
        val validMessage = MessageEntity(
            "valid", "limits", "user", "all attachments", 2L,
            attachmentsJson = GeminiDocumentAttachmentStore.encodeCombinedMetadata(images, documents)
        )
        val validBackup = ChatBackup(
            listOf(BackupConversation(ConversationEntity("limits", "Limits", 1L, 2L), listOf(validMessage))),
            images.associate { it.fileName to byteArrayOf(1) },
            documents.associate { it.fileName to byteArrayOf(2) }
        )
        assertTrue(ChatBackupArchive.decode(ChatBackupArchive.encode(validBackup)).documents.size == 2)

        val threeDocuments = documents + StoredGeminiDocument(
            "${UUID.randomUUID()}.doc", "text/plain", "c.txt", 1L, DocumentAttachmentCategory.TEXT
        )
        val invalidMessage = validMessage.copy(
            attachmentsJson = GeminiDocumentAttachmentStore.encodeCombinedMetadata(images, threeDocuments)
        )
        val invalidBackup = validBackup.copy(
            conversations = listOf(BackupConversation(validBackup.conversations.single().conversation, listOf(invalidMessage))),
            documents = threeDocuments.associate { it.fileName to byteArrayOf(3) }
        )
        try {
            ChatBackupArchive.encode(invalidBackup)
            throw AssertionError("Expected three documents in one message to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }

    @Test
    fun rejectsArchiveWithOrphanOrMissingDocumentFiles() {
        val referencedName = "${UUID.randomUUID()}.doc"
        val orphanName = "${UUID.randomUUID()}.doc"
        val attachments = JSONArray().put(
            JSONObject().put("kind", "document").put("fileName", referencedName)
                .put("mimeType", "text/plain").put("displayName", "doc.txt")
                .put("sizeBytes", 1L).put("category", "text")
        ).toString()
        val message = JSONObject().put("id", "doc-message").put("role", "user")
            .put("content", "Document").put("createdAt", 2L).put("attachmentsJson", attachments)
        val conversation = JSONObject().put("id", "doc-conversation").put("title", "Docs")
            .put("createdAt", 1L).put("updatedAt", 2L).put("messages", JSONArray().put(message))
        val manifest = JSONObject().put("format", "my-ai-chat-backup").put("version", 3)
            .put("createdAt", 3L).put("conversations", JSONArray().put(conversation))

        val orphanArchive = buildZip(
            manifest,
            mapOf("documents/$referencedName" to byteArrayOf(1), "documents/$orphanName" to byteArrayOf(2))
        )
        try {
            ChatBackupArchive.decode(orphanArchive)
            throw AssertionError("Expected unreferenced document file to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected orphan validation failure.
        }

        val missingArchive = buildZip(manifest, emptyMap())
        try {
            ChatBackupArchive.decode(missingArchive)
            throw AssertionError("Expected missing document file to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected missing-file validation failure.
        }
    }

    private fun buildZip(manifest: JSONObject, files: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonBackupZip() {
        ChatBackupArchive.decode("not a zip".toByteArray())
    }
}
