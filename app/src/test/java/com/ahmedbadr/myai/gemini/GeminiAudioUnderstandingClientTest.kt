package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiAudioUnderstandingClientTest {
    @Test
    fun extractsTextFromGenerateContentCandidateParts() {
        val response = """{"candidates":[{"content":{"parts":[{"text":"Summary of the recording."}],"role":"model"}}]}"""
        assertEquals("Summary of the recording.", GeminiAudioUnderstandingClient.extractText(response))
    }

    @Test
    fun joinsTextPartsAcrossCandidates() {
        val response = """{"candidates":[
          {"content":{"parts":[{"text":"First "},{"text":"second."}]}},
          {"content":{"parts":[{"text":" Third."}]}}
        ]}"""
        assertEquals("First second. Third.", GeminiAudioUnderstandingClient.extractText(response))
    }

    @Test
    fun ignoresNonTextParts() {
        val response = """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/wav","data":"AA=="}},{"text":"Readable result."}]}}]}"""
        assertEquals("Readable result.", GeminiAudioUnderstandingClient.extractText(response))
    }

    @Test
    fun rejectsResponsesWithoutCandidateText() {
        assertThrows(java.io.IOException::class.java) {
            GeminiAudioUnderstandingClient.extractText("""{"candidates":[{"content":{"parts":[{"inlineData":{"data":"AA=="}}]}}]}""")
        }
    }

    @Test
    fun makesTheSpokenAudioLanguageTheMandatoryOutputLanguage() {
        val prompt = GeminiAudioUnderstandingClient.buildLanguageAwareInstruction(
            "Summarize this recording and list its key points."
        )
        org.junit.Assert.assertTrue(prompt.contains("MANDATORY OUTPUT-LANGUAGE RULE"))
        org.junit.Assert.assertTrue(prompt.contains("dominant language of the words actually spoken in the audio"))
        org.junit.Assert.assertTrue(prompt.contains("English speech must produce an English summary"))
        org.junit.Assert.assertTrue(prompt.contains("Arabic speech an Arabic summary"))
        org.junit.Assert.assertTrue(prompt.contains("Never answer in an unrelated third language"))
        org.junit.Assert.assertTrue(prompt.contains("rewrite it in that language if it does not"))
        org.junit.Assert.assertTrue(prompt.contains("\\n\\n").not())
        org.junit.Assert.assertTrue(prompt.contains("\n\n"))
    }

    @Test
    fun preservesAnExplicitOutputLanguageRequest() {
        val prompt = GeminiAudioUnderstandingClient.buildLanguageAwareInstruction("Summarize this in English.")
        assertEquals(true, prompt.startsWith("Summarize this in English."))
        org.junit.Assert.assertTrue(prompt.contains("Only an explicit output-language request from the user may override this rule."))
    }

    @Test
    fun audioAnalysisPrivacyDisclosureUsesActualModelAndOmitsUnverifiedQuotaNumbers() {
        val disclosure = GeminiAudioUnderstandingClient.audioAnalysisPrivacyDisclosure(
            GeminiAudioUnderstandingClient.MODEL_ID
        )

        org.junit.Assert.assertTrue(disclosure.contains(GeminiAudioUnderstandingClient.MODEL_ID))
        org.junit.Assert.assertFalse(disclosure.contains("Gemini 3.8 Flash"))
        org.junit.Assert.assertFalse(disclosure.contains("250,000"))
        org.junit.Assert.assertFalse(disclosure.contains("20 requests per day"))
        org.junit.Assert.assertTrue(disclosure.contains("Free Tier content may be used by Google"))
        org.junit.Assert.assertTrue(disclosure.contains("ZUNO requests deletion"))
    }

    @Test
    fun selectsTheHighestDailyQuotaModelFromTheUsersDashboard() {
        assertEquals("gemini-3.5-flash-lite", GeminiAudioUnderstandingClient.MODEL_ID)
        assertEquals(8_192, GeminiAudioUnderstandingClient.MAX_OUTPUT_TOKENS)
    }
}
