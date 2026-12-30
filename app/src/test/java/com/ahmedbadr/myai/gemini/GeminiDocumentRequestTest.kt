package com.ahmedbadr.myai.gemini

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiDocumentRequestTest {
    private val client = GeminiGenerateContentClient()
    private val apiKey = "unit-test-key".toByteArray()

    private fun request(modelId: String, document: GeminiDocumentPart, text: String = "Review this document"): JSONObject =
        JSONObject(client.buildRequestBody(
            modelId = modelId,
            apiKey = apiKey,
            turns = listOf(GeminiTurn("user", text, documents = listOf(document))),
            settings = ModelCapabilityRegistry.defaultSettings(modelId)
        ))

    @Test
    fun encodesInlinePdfDocumentPartForSupportedGeminiModel() {
        val bytes = "sample pdf".toByteArray()
        val parts = request(
            "gemini-3.5-flash-lite",
            GeminiDocumentPart("application/pdf", inlineData = bytes, category = DocumentAttachmentCategory.PDF)
        ).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val inline = parts.getJSONObject(1).getJSONObject("inlineData")
        assertEquals("application/pdf", inline.getString("mimeType"))
        assertEquals(Base64.getEncoder().encodeToString(bytes), inline.getString("data"))
    }

    @Test
    fun encodesFilesApiDocumentPartWithFileDataUri() {
        val parts = request(
            "gemini-helium",
            GeminiDocumentPart(
                "application/pdf",
                fileUri = "https://generativelanguage.googleapis.com/v1beta/files/test-file",
                category = DocumentAttachmentCategory.PDF
            )
        ).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val fileData = parts.getJSONObject(1).getJSONObject("fileData")
        assertEquals("application/pdf", fileData.getString("mimeType"))
        assertEquals("https://generativelanguage.googleapis.com/v1beta/files/test-file", fileData.getString("fileUri"))
    }

    @Test
    fun rejectsPdfAttachmentOnGemmaModels() {
        assertThrows(IllegalArgumentException::class.java) {
            request(
                "gemma-4-31b-it",
                GeminiDocumentPart("application/pdf", inlineData = byteArrayOf(1), category = DocumentAttachmentCategory.PDF)
            )
        }
    }

    @Test
    fun allowsOfficeDocumentOnlyOnHydrogenAndHelium() {
        val docx = GeminiDocumentPart(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            inlineData = byteArrayOf(1, 2, 3),
            category = DocumentAttachmentCategory.OFFICE
        )
        assertTrue(request("gemini-4-hydrogen", docx).getJSONArray("contents").length() > 0)
        assertTrue(request("gemini-helium", docx).getJSONArray("contents").length() > 0)
        assertThrows(IllegalArgumentException::class.java) { request("gemini-3.5-flash-lite", docx) }
        assertThrows(IllegalArgumentException::class.java) { request("gemma-4-31b-it", docx) }
    }

    @Test
    fun allowsDocumentOnlyTurnWithoutUserText() {
        val parts = request(
            "gemini-3.5-flash-lite",
            GeminiDocumentPart("application/pdf", inlineData = byteArrayOf(9, 8, 7), category = DocumentAttachmentCategory.PDF),
            text = " "
        ).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(1, parts.length())
        assertTrue(parts.getJSONObject(0).has("inlineData"))
    }
}
