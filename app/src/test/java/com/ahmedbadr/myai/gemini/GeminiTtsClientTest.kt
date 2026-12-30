package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiTtsClientTest {
    @Test
    fun extractsAudioFromRawInteractionsModelOutput() {
        val response = """
            {"steps":[{"type":"model_output","content":[
              {"type":"text","text":"metadata"},
              {"type":"audio","mime_type":"audio/wav","data":"AQIDBA=="}
            ]}]}
        """.trimIndent()

        assertArrayEquals(byteArrayOf(1, 2, 3, 4), GeminiTtsClient.extractAudio(response) { java.util.Base64.getDecoder().decode(it) })
    }

    @Test
    fun selectsLastAudioBlockFromLastModelOutputStep() {
        val response = """
            {"steps":[
              {"type":"model_output","content":[{"type":"audio","data":"AQ=="}]},
              {"type":"model_output","content":[{"type":"audio","data":"AgM="}]}
            ]}
        """.trimIndent()

        assertArrayEquals(byteArrayOf(2, 3), GeminiTtsClient.extractAudio(response) { java.util.Base64.getDecoder().decode(it) })
    }

    @Test
    fun ignoresAudioInNonModelSteps() {
        val response = """
            {"steps":[
              {"type":"user_input","content":[{"type":"audio","data":"AQID"}]}
            ]}
        """.trimIndent()

        assertThrows(java.io.IOException::class.java) {
            GeminiTtsClient.extractAudio(response) { java.util.Base64.getDecoder().decode(it) }
        }
    }

    @Test
    fun rejectsEmptyAudioPayload() {
        val response = """{"steps":[{"type":"model_output","content":[{"type":"audio","data":""}]}]}"""
        assertThrows(java.io.IOException::class.java) {
            GeminiTtsClient.extractAudio(response) { java.util.Base64.getDecoder().decode(it) }
        }
    }

    @Test
    fun validatesTtsTextBeforeAnyPooledRequestCanBeRecorded() {
        assertEquals("Hello", GeminiTtsClient.validatedText("  Hello  "))
        assertThrows(IllegalArgumentException::class.java) {
            GeminiTtsClient.validatedText(" ".repeat(3))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GeminiTtsClient.validatedText("x".repeat(GeminiTtsClient.MAX_TEXT_CHARS + 1))
        }
        assertEquals(
            "x".repeat(GeminiTtsClient.MAX_TEXT_CHARS),
            GeminiTtsClient.validatedText("x".repeat(GeminiTtsClient.MAX_TEXT_CHARS))
        )
    }

    @Test
    fun buildsDocumentedSingleSpeakerRequest() {
        val json = org.json.JSONObject(
            GeminiTtsClient().buildRequestBody("Hello", "Kore", "warm and clear")
        )
        assertEquals(GeminiTtsClient.MODEL_ID, json.getString("model"))
        assertEquals("audio", json.getJSONObject("response_format").getString("type"))
        val input = json.getJSONArray("input").getJSONObject(0)
        assertEquals("user_input", input.getString("type"))
        val part = input.getJSONArray("content").getJSONObject(0)
        assertEquals("Hello", part.getString("text"))
        assertEquals(
            "speech_metadata",
            part.getJSONArray("annotations").getJSONObject(0).getString("type")
        )
        assertEquals(
            "Kore",
            json.getJSONObject("generation_config")
                .getJSONArray("speech_config").getJSONObject(0).getString("voice")
        )
    }
}
