package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiTranscriptionClientTest {
    @Test
    fun extractsTextFromRawInteractionsModelOutputStep() {
        val response = """
            {
              "id": "interaction-1",
              "status": "completed",
              "steps": [
                {"type": "model_output", "content": [
                  {"type": "text", "text": "Hello from the audio."}
                ]}
              ]
            }
        """.trimIndent()

        assertEquals("Hello from the audio.", GeminiTranscriptionClient.extractTranscript(response))
    }

    @Test
    fun joinsMultipleTextContentBlocksInModelOutput() {
        val response = """
            {"steps":[{"type":"model_output","content":[
              {"type":"text","text":"First sentence. "},
              {"type":"text","text":"Second sentence."}
            ]}]}
        """.trimIndent()

        assertEquals("First sentence. Second sentence.", GeminiTranscriptionClient.extractTranscript(response))
    }

    @Test
    fun ignoresNonModelStepsAndNonTextContent() {
        val response = """
            {"steps":[
              {"type":"user_input","content":[{"type":"text","text":"Do not return this."}]},
              {"type":"thought","content":[{"type":"text","text":"Do not return this either."}]},
              {"type":"model_output","content":[{"type":"image","uri":"gs://image"}]}
            ]}
        """.trimIndent()

        assertThrows(java.io.IOException::class.java) {
            GeminiTranscriptionClient.extractTranscript(response)
        }
    }

    @Test
    fun keepsSdkOutputTextCompatibility() {
        assertEquals(
            "SDK transcript",
            GeminiTranscriptionClient.extractTranscript("""{"output_text":" SDK transcript "}""")
        )
    }

    @Test
    fun keepsLegacyOutputsCompatibility() {
        val response = """{"outputs":[{"type":"text","text":"Legacy transcript"}]}"""
        assertEquals("Legacy transcript", GeminiTranscriptionClient.extractTranscript(response))
    }
}
