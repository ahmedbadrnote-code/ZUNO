package com.ahmedbadr.myai.gemini

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLinkDetectorAndYouTubeTest {
    private val client = GeminiGenerateContentClient()
    private val apiKey = "test-key".toByteArray()

    @Test
    fun detectLinksInTextCanonicalizesAllYouTubeFormatsAndStripsPunctuation() {
        val id = "dQw4w9WgXcQ"
        val detected = detectLinksInText(
            "Watch https://www.youtube.com/watch?v=$id&t=30s, " +
                "https://youtu.be/$id. " +
                "https://youtube.com/shorts/AbCdEfGhI12، " +
                "https://m.youtube.com/live/ZyXwVuTsRqP) " +
                "and https://example.com/article.",
            maxYouTube = 5
        )

        assertEquals(
            listOf(
                "https://www.youtube.com/watch?v=$id",
                "https://www.youtube.com/watch?v=AbCdEfGhI12",
                "https://www.youtube.com/watch?v=ZyXwVuTsRqP"
            ),
            detected.youtubeUrls
        )
        assertEquals(
            2,
            detectLinksInText(
                "https://youtu.be/$id " +
                    "https://youtube.com/shorts/AbCdEfGhI12 " +
                    "https://m.youtube.com/live/ZyXwVuTsRqP"
            ).youtubeUrls.size
        )

        assertEquals(listOf("https://example.com/article"), detected.webUrls)
        assertTrue(detected.hasYouTube)
        assertTrue(detected.hasWebLinks)
        assertFalse(detected.isEmpty)
    }

    @Test
    fun detectLinksInTextTreatsChannelLinksAsWebAndIgnoresUnsafeSchemes() {
        val detected = detectLinksInText(
            "Channel https://www.youtube.com/@Google and unsafe javascript:alert(1) " +
                "plus file:///etc/passwd"
        )

        assertTrue(detected.youtubeUrls.isEmpty())
        assertEquals(listOf("https://www.youtube.com/@Google"), detected.webUrls)
    }

    @Test
    fun sanitizeFeatureFlagsGatesYouTubeByModelCapability() {
        val enabled = ChatFeatureFlags(youtubeUnderstandingEnabled = true)

        assertTrue(
            ModelCapabilityRegistry.sanitizeFeatureFlags("gemini-3.5-flash-lite", enabled)
                .youtubeUnderstandingEnabled
        )
        assertTrue(
            ModelCapabilityRegistry.sanitizeFeatureFlags("gemini-helium", enabled)
                .youtubeUnderstandingEnabled
        )
        assertFalse(
            ModelCapabilityRegistry.sanitizeFeatureFlags("gemma-4-31b-it", enabled)
                .youtubeUnderstandingEnabled
        )
    }

    @Test
    fun buildRequestBodySerializesYouTubeFileDataOnGeminiAndRejectsGemma() {
        val id = "dQw4w9WgXcQ"
        val turn = GeminiTurn(
            role = "user",
            text = "Summarize",
            youtubeUrls = listOf("https://youtu.be/$id")
        )
        val geminiId = "gemini-3.5-flash-lite"
        val root = JSONObject(
            client.buildRequestBody(
                geminiId,
                apiKey,
                listOf(turn),
                ModelCapabilityRegistry.defaultSettings(geminiId)
            )
        )
        val parts = root.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val fileData = parts.getJSONObject(1).getJSONObject("fileData")

        assertEquals("https://www.youtube.com/watch?v=$id", fileData.getString("fileUri"))
        assertEquals(1, fileData.length())

        val gemmaId = "gemma-4-31b-it"
        val failure = runCatching {
            client.buildRequestBody(
                gemmaId,
                apiKey,
                listOf(turn),
                ModelCapabilityRegistry.defaultSettings(gemmaId)
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun buildRequestBodyRejectsMoreThanTwoYouTubeUrls() {
        val turn = GeminiTurn(
            role = "user",
            text = "Compare these videos",
            youtubeUrls = listOf(
                "https://youtu.be/dQw4w9WgXcQ",
                "https://youtu.be/AbCdEfGhI12",
                "https://youtu.be/ZyXwVuTsRqP"
            )
        )
        val modelId = "gemini-3.5-flash-lite"
        val failure = runCatching {
            client.buildRequestBody(
                modelId,
                apiKey,
                listOf(turn),
                ModelCapabilityRegistry.defaultSettings(modelId)
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun buildCountTokensRequestBodyIncludesYouTubeFileData() {
        val id = "dQw4w9WgXcQ"
        val turn = GeminiTurn(
            role = "user",
            text = "Summarize",
            youtubeUrls = listOf("https://youtu.be/$id")
        )
        val modelId = "gemini-3.5-flash-lite"
        val root = JSONObject(
            client.buildCountTokensRequestBody(
                modelId,
                listOf(turn),
                ModelCapabilityRegistry.defaultSettings(modelId)
            )
        )
        val parts = root.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val fileData = parts.getJSONObject(1).getJSONObject("fileData")

        assertEquals("https://www.youtube.com/watch?v=$id", fileData.getString("fileUri"))
        assertEquals(1, fileData.length())
    }
}
