package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveTranscriptionClientTest {

    @Test
    fun setupUsesLiveTranscribeModelAndAutomaticLanguageDetection() {
        val setup = org.json.JSONObject(GeminiLiveTranscriptionClient.buildSetupMessage())
            .getJSONObject("setup")

        assertEquals("models/gemini-transcribe-live-1", setup.getString("model"))
        assertEquals(
            "TEXT",
            setup.getJSONObject("generationConfig")
                .getJSONArray("responseModalities")
                .getString(0)
        )
        assertTrue(setup.has("inputAudioTranscription"))
        assertEquals(0, setup.getJSONObject("inputAudioTranscription").length())
    }

    @Test
    fun websocketUrlEncodesApiKeyAsQueryParameter() {
        val url = GeminiLiveTranscriptionClient.buildWebSocketUrl("key with+symbols")
        assertTrue(url.startsWith("https://generativelanguage.googleapis.com/ws/"))
        assertTrue(url.contains("key=key%20with%2Bsymbols"))
        assertTrue(!url.contains("key with+symbols"))
    }

    @Test
    fun parsesInterimTranscriptWithoutTreatingItAsFinal() {
        val event = GeminiLiveTranscriptionClient.parseServerMessage(
            """{"serverContent":{"interimInputTranscription":{"text":"Hello wor"}}}"""
        )
        assertEquals(ServerEvent.Interim("Hello wor"), event)
    }

    @Test
    fun parsesFinalTranscriptAndDetectedLanguage() {
        val event = GeminiLiveTranscriptionClient.parseServerMessage(
            """{"serverContent":{"inputTranscription":{"text":"Hello world.","languageCode":"en-US"}}}"""
        )
        assertEquals(ServerEvent.Final("Hello world.", "en-US"), event)
    }

    @Test
    fun decodesBinaryUtf8SetupCompleteFrame() {
        val bytes = byteArrayOf(
            0x7b, 0x0a, 0x20, 0x20, 0x22, 0x73, 0x65, 0x74, 0x75,
            0x70, 0x43, 0x6f, 0x6d, 0x70, 0x6c, 0x65, 0x74, 0x65,
            0x22, 0x3a, 0x20, 0x7b, 0x7d, 0x0a, 0x7d, 0x0a
        )
        val json = GeminiLiveTranscriptionClient.decodeServerFrame(bytes)
        assertEquals(ServerEvent.SetupComplete, GeminiLiveTranscriptionClient.parseServerMessage(json))
    }

    @Test
    fun parsesSetupCompleteAndQuotaErrors() {
        assertEquals(
            ServerEvent.SetupComplete,
            GeminiLiveTranscriptionClient.parseServerMessage("""{"setupComplete":{}}""")
        )
        val error = GeminiLiveTranscriptionClient.parseServerMessage(
            """{"error":{"code":429,"message":"Quota exceeded"}}"""
        )
        assertEquals(ServerEvent.Error(429, "Quota exceeded"), error)
    }

    @Test
    fun audioStreamEndIsExplicit() {
        val end = org.json.JSONObject(GeminiLiveTranscriptionClient.buildAudioStreamEndMessage())
        assertTrue(end.getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
    }
}
