package com.ahmedbadr.myai.gemini

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiRequestBodyTest {
    private val client = GeminiGenerateContentClient()
    private val apiKey = "test-key".toByteArray()
    private val turns = listOf(GeminiTurn("user", "Hello"))

    @Test
    fun includesSupportedCoreSettingsInGenerateContentBody() {
        val settings = ModelCapabilityRegistry.defaultSettings("gemini-3.5-flash-lite").copy(
            systemInstruction = "Be concise.",
            stopSequences = listOf("END"),
            seed = 17,
            presencePenalty = 0.4,
            frequencyPenalty = -0.2,
            includeThoughts = true
        )
        val root = JSONObject(client.buildRequestBody("gemini-3.5-flash-lite", apiKey, turns, settings))
        val generation = root.getJSONObject("generationConfig")
        val thinking = generation.getJSONObject("thinkingConfig")

        assertEquals("Be concise.", root.getJSONObject("systemInstruction")
            .getJSONArray("parts").getJSONObject(0).getString("text"))
        assertEquals("END", generation.getJSONArray("stopSequences").getString(0))
        assertEquals(17, generation.getInt("seed"))
        assertEquals(0.4, generation.getDouble("presencePenalty"), 0.0)
        assertEquals(-0.2, generation.getDouble("frequencyPenalty"), 0.0)
        assertEquals("MINIMAL", thinking.getString("thinkingLevel"))
        assertTrue(thinking.getBoolean("includeThoughts"))
    }

    @Test
    fun omitsUnsupportedPenaltyAndSamplingFieldsForNewerGeminiModels() {
        val id = "gemini-3.8-flash"
        val settings = ModelCapabilityRegistry.defaultSettings(id).copy(
            systemInstruction = "Use short answers.",
            stopSequences = listOf("END"),
            seed = 5
        )
        val root = JSONObject(client.buildRequestBody(id, apiKey, turns, settings))
        val generation = root.getJSONObject("generationConfig")

        assertTrue(root.has("systemInstruction"))
        assertTrue(generation.has("stopSequences"))
        assertEquals(5, generation.getInt("seed"))
        assertFalse(generation.has("temperature"))
        assertFalse(generation.has("presencePenalty"))
        assertFalse(generation.has("frequencyPenalty"))
    }

    @Test
    fun legacyModelUsesThinkingBudgetInsteadOfThinkingLevel() {
        val id = "gemini-2.5-flash-lite"
        val settings = ModelCapabilityRegistry.defaultSettings(id).copy(thinkingBudget = 1024)
        val root = JSONObject(client.buildRequestBody(id, apiKey, turns, settings))
        val thinking = root.getJSONObject("generationConfig").getJSONObject("thinkingConfig")

        assertEquals(1024, thinking.getInt("thinkingBudget"))
        assertFalse(thinking.has("thinkingLevel"))
    }

    @Test
    fun safetyOverridesAreAtRequestRootAndGoogleDefaultsAreOmitted() {
        val id = "gemini-3.8-flash"
        val settings = ModelCapabilityRegistry.defaultSettings(id).copy(safetySettings = listOf(
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_LOW_AND_ABOVE"),
            ModelSafetySetting("HARM_CATEGORY_HATE_SPEECH", "BLOCK_ONLY_HIGH")
        ))
        val root = JSONObject(client.buildRequestBody(id, apiKey, turns, settings))
        val safety = root.getJSONArray("safetySettings")
        assertEquals(2, safety.length())
        assertEquals("HARM_CATEGORY_HARASSMENT", safety.getJSONObject(0).getString("category"))
        assertEquals("BLOCK_LOW_AND_ABOVE", safety.getJSONObject(0).getString("threshold"))
        assertFalse(root.getJSONObject("generationConfig").has("safetySettings"))
        val defaultRoot = JSONObject(client.buildRequestBody(id, apiKey, turns, ModelCapabilityRegistry.defaultSettings(id)))
        assertFalse(defaultRoot.has("safetySettings"))
    }

    @Test
    fun gemmaDoesNotReceiveGeminiSafetyOverrides() {
        val id = "gemma-4-31b-it"
        val root = JSONObject(client.buildRequestBody(id, apiKey, turns, ModelCapabilityRegistry.defaultSettings(id)))
        assertFalse(root.has("safetySettings"))
    }

    @Test
    fun gemmaKeepsOnlyItsSupportedSamplingConfiguration() {
        val id = "gemma-4-31b-it"
        val settings = ModelCapabilityRegistry.defaultSettings(id)
        val root = JSONObject(client.buildRequestBody(id, apiKey, turns, settings))
        val generation = root.getJSONObject("generationConfig")

        assertEquals(1.0, generation.getDouble("temperature"), 0.0)
        assertEquals(0.95, generation.getDouble("topP"), 0.0)
        assertEquals(64, generation.getInt("topK"))
        assertNull(generation.opt("seed"))
        assertNull(generation.opt("thinkingConfig"))
    }

    @Test
    fun encodesImagePartsAlongsideTextInTheSameUserTurn() {
        val turn = GeminiTurn(
            "user",
            "What is in this picture?",
            listOf(GeminiImagePart("image/png", byteArrayOf(1, 2, 3)))
        )
        val root = JSONObject(client.buildRequestBody(
            "gemini-3.8-flash",
            apiKey,
            listOf(turn),
            ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
        ))
        val parts = root.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")

        assertEquals(2, parts.length())
        assertEquals("What is in this picture?", parts.getJSONObject(0).getString("text"))
        val inline = parts.getJSONObject(1).getJSONObject("inlineData")
        assertEquals("image/png", inline.getString("mimeType"))
        assertEquals("AQID", inline.getString("data"))
    }

    @Test
    fun rejectsUnknownModelsBeforeBuildingImageRequests() {
        val imageTurn = GeminiTurn("user", "Describe", listOf(
            GeminiImagePart("image/jpeg", byteArrayOf(1))
        ))
        val exception = runCatching {
            client.buildRequestBody(
                "unknown-image-model",
                apiKey,
                listOf(imageTurn),
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.exceptionOrNull()
        assertTrue(exception is IllegalArgumentException)
    }

    @Test
    fun rejectsUnsupportedImageMimeTypesAndOversizedPayloads() {
        val unsupported = GeminiTurn("user", "Describe", listOf(
            GeminiImagePart("image/gif", byteArrayOf(1))
        ))
        assertTrue(runCatching {
            client.buildRequestBody(
                "gemini-3.8-flash", apiKey, listOf(unsupported),
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.isFailure)

        val oversized = GeminiTurn("user", "Describe", listOf(
            GeminiImagePart("image/jpeg", ByteArray(GeminiGenerateContentClient.MAX_IMAGE_BYTES + 1))
        ))
        assertTrue(runCatching {
            client.buildRequestBody(
                "gemini-3.8-flash", apiKey, listOf(oversized),
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.isFailure)
    }

    @Test
    fun rejectsMoreThanFourImagesOrExcessiveCombinedImageSize() {
        val tooMany = GeminiTurn("user", "Describe", List(5) {
            GeminiImagePart("image/jpeg", byteArrayOf(1))
        })
        assertTrue(runCatching {
            client.buildRequestBody(
                "gemini-3.8-flash", apiKey, listOf(tooMany),
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.isFailure)

        val tooLargeTogether = GeminiTurn("user", "Describe", listOf(
            GeminiImagePart("image/jpeg", ByteArray(7 * 1024 * 1024)),
            GeminiImagePart("image/jpeg", ByteArray(6 * 1024 * 1024))
        ))
        assertTrue(runCatching {
            client.buildRequestBody(
                "gemini-3.8-flash", apiKey, listOf(tooLargeTogether),
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.isFailure)
    }

    @Test
    fun rejectsMoreThanFourImagesAcrossDifferentConversationTurns() {
        val turns = (0..4).map { index ->
            GeminiTurn("user", "Image $index", listOf(
                GeminiImagePart("image/jpeg", byteArrayOf(index.toByte()))
            ))
        }
        val exception = runCatching {
            client.buildRequestBody(
                "gemini-3.8-flash",
                apiKey,
                turns,
                ModelCapabilityRegistry.defaultSettings("gemini-3.8-flash")
            )
        }.exceptionOrNull()

        assertTrue(exception is IllegalArgumentException)
    }

}
