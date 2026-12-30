package com.ahmedbadr.myai.gemini

import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiDocumentAttachmentStoreTest {

    @Test
    fun resolveDocumentTypeClassifiesPdfOfficeAndTextCodeExtensions() {
        val cases = listOf(
            "report.pdf" to DocumentAttachmentCategory.PDF,
            "report.docx" to DocumentAttachmentCategory.OFFICE,
            "sheet.xlsx" to DocumentAttachmentCategory.OFFICE,
            "slides.pptx" to DocumentAttachmentCategory.OFFICE,
            "notes.odt" to DocumentAttachmentCategory.OFFICE,
            "Source.KT" to DocumentAttachmentCategory.TEXT,
            "readme.md" to DocumentAttachmentCategory.TEXT,
            "data.json" to DocumentAttachmentCategory.TEXT
        )
        cases.forEach { (name, category) ->
            val resolved = GeminiDocumentAttachmentStore.resolveDocumentType(
                if (name.endsWith(".KT")) "application/octet-stream" else null, name
            )
            assertEquals(name, category, resolved?.first)
        }
        assertNull(GeminiDocumentAttachmentStore.resolveDocumentType("application/octet-stream", "payload.exe"))
        assertNull(GeminiDocumentAttachmentStore.resolveDocumentType("application/zip", "archive.zip"))
    }

    @Test
    fun isSupportedByCapabilityEnforcesFreeTierModelGates() {
        val gemma = ModelCapabilityRegistry.require("gemma-4-31b-it")
        val flash = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val helium = ModelCapabilityRegistry.require("gemini-helium")
        val hydrogen = ModelCapabilityRegistry.require("gemini-4-hydrogen")
        fun document(category: DocumentAttachmentCategory) =
            StoredGeminiDocument("${UUID.randomUUID()}.doc", "application/octet-stream", "file", 1L, category)

        listOf(gemma, flash, helium).forEach {
            assertTrue(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.TEXT), it))
        }
        assertFalse(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.PDF), gemma))
        assertTrue(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.PDF), flash))
        assertTrue(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.PDF), helium))
        assertFalse(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.OFFICE), gemma))
        assertFalse(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.OFFICE), flash))
        assertTrue(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.OFFICE), hydrogen))
        assertTrue(GeminiDocumentAttachmentStore.isSupportedByCapability(document(DocumentAttachmentCategory.OFFICE), helium))
    }

    @Test
    fun combinedMetadataRoundTripsImagesAndDocumentsWithoutBreakingLegacyImageFormat() {
        val image = StoredGeminiImage("11111111-1111-1111-1111-111111111111.img", "image/png", "photo.png", 123L)
        val document = StoredGeminiDocument(
            "22222222-2222-2222-2222-222222222222.doc",
            "application/pdf", "paper.pdf", 456L, DocumentAttachmentCategory.PDF
        )
        val legacy = JSONArray().put(JSONObject()
            .put("fileName", image.fileName).put("mimeType", image.mimeType)
            .put("displayName", image.displayName).put("sizeBytes", image.sizeBytes)).toString()
        assertEquals(legacy, GeminiDocumentAttachmentStore.encodeCombinedMetadata(listOf(image), emptyList()))
        assertNull(GeminiDocumentAttachmentStore.encodeCombinedMetadata(emptyList(), emptyList()))

        val mixed = GeminiDocumentAttachmentStore.encodeCombinedMetadata(listOf(image), listOf(document))!!
        val decoded = GeminiDocumentAttachmentStore.decodeDocumentMetadata(mixed)
        assertEquals(listOf(document), decoded)
        assertEquals(2, JSONArray(mixed).length())
        assertFalse(JSONObject(JSONArray(mixed).getJSONObject(0).toString()).has("kind"))
    }

    @Test
    fun decodeUtf8TextAttachmentRejectsBinaryNullBytesAndStripsBom() {
        val bomText = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "hello".toByteArray()
        assertEquals("hello", decodeUtf8TextAttachment(bomText))
        assertEquals("abc\n[Truncated due to size limit]", decodeUtf8TextAttachment("abcdef".toByteArray(), 3))
        assertThrows(IllegalArgumentException::class.java) {
            decodeUtf8TextAttachment(byteArrayOf(0x41, 0x00, 0x42))
        }
    }

    @Test
    fun cloneStoredDocumentFilesIsolatesCopiesAndCleansUpOnFailure() {
        val directory = Files.createTempDirectory("zuno-doc-test").toFile()
        try {
            val first = File(directory, "11111111-1111-1111-1111-111111111111.doc")
            first.writeText("document bytes")
            val original = StoredGeminiDocument(
                first.name, "text/plain", "source.txt", first.length(), DocumentAttachmentCategory.TEXT
            )
            var sequence = 0
            val clones = cloneStoredDocumentFiles(directory, listOf(original)) {
                sequence++
                "00000000-0000-0000-0000-00000000000$sequence"
            }
            assertEquals(1, clones.size)
            assertFalse(clones.single().fileName == original.fileName)
            assertEquals(first.readBytes().toList(), File(directory, clones.single().fileName).readBytes().toList())
            assertTrue(first.exists())

            val missing = original.copy(fileName = "33333333-3333-3333-3333-333333333333.doc")
            val before = directory.listFiles().orEmpty().map { it.name }.toSet()
            assertThrows(IllegalArgumentException::class.java) {
                cloneStoredDocumentFiles(directory, listOf(original, missing)) {
                    sequence++
                    "44444444-4444-4444-4444-${sequence.toString().padStart(12, '0')}"
                }
            }
            assertEquals(before, directory.listFiles().orEmpty().map { it.name }.toSet())
        } finally {
            directory.deleteRecursively()
        }
    }
}
