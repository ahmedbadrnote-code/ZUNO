package com.ahmedbadr.myai.gemini

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiGroundingAndWebToolsTest {
    private val client = GeminiGenerateContentClient()
    private val apiKey = "test-key".toByteArray()

    @Test
    fun googleSearchToolIsSerializedOnlyForFreeTierFlashLite() {
        val enabled = ChatFeatureFlags(googleSearchEnabled = true)
        val allowed = request("gemini-2.5-flash-lite", enabled)
        assertEquals(1, allowed.getJSONArray("tools").length())
        assertTrue(allowed.getJSONArray("tools").getJSONObject(0).has("google_search"))

        listOf("gemini-3.5-flash-lite", "gemini-helium", "gemma-4-31b-it").forEach { model ->
            assertFalse(request(model, enabled).has("tools"))
        }
    }

    @Test
    fun urlContextToolIsSerializedForGeminiModelsAndOmittedForGemma() {
        val enabled = ChatFeatureFlags(urlContextEnabled = true)
        listOf("gemini-3.5-flash-lite", "gemini-helium").forEach { model ->
            val tools = request(model, enabled).getJSONArray("tools")
            assertEquals(1, tools.length())
            assertTrue(tools.getJSONObject(0).has("url_context"))
        }
        assertFalse(request("gemma-4-31b-it", enabled).has("tools"))
    }

    @Test
    fun bothWebToolsCombineOnFlashLite() {
        val tools = request(
            "gemini-2.5-flash-lite",
            ChatFeatureFlags(googleSearchEnabled = true, urlContextEnabled = true)
        ).getJSONArray("tools")
        assertEquals(2, tools.length())
        assertTrue((0 until tools.length()).any { tools.getJSONObject(it).has("google_search") })
        assertTrue((0 until tools.length()).any { tools.getJSONObject(it).has("url_context") })
    }

    @Test
    fun streamParserExtractsGroundingChunksQueriesAndUrlContext() {
        val payload = JSONObject()
            .put("candidates", JSONArray().put(
                JSONObject()
                    .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Grounded reply"))))
                    .put("groundingMetadata", JSONObject()
                        .put("webSearchQueries", JSONArray().put("latest Gemini news").put("AI updates"))
                        .put("groundingChunks", JSONArray()
                            .put(JSONObject().put("web", JSONObject()
                                .put("title", "Gemini docs")
                                .put("uri", "https://ai.google.dev/gemini-api")))
                        )
                    )
                    .put("urlContextMetadata", JSONObject()
                        .put("urlMetadata", JSONArray()
                            .put(JSONObject()
                                .put("retrievedUrl", "https://example.com/article")
                                .put("urlRetrievalStatus", "URL_RETRIEVAL_STATUS_SUCCESS"))
                            .put(JSONObject()
                                .put("retrievedUrl", "https://unsafe.example/fail")
                                .put("urlRetrievalStatus", "URL_RETRIEVAL_STATUS_FAILED"))
                        )
                    )
            ))
            .toString()

        val parsed = GeminiStreamParser.parse(payload)
        val grounding = parsed.grounding!!
        assertEquals(listOf("latest Gemini news", "AI updates"), grounding.searchQueries)
        assertEquals(2, grounding.sources.size)
        assertEquals(GroundingSourceKind.WEB_SEARCH, grounding.sources[0].kind)
        assertEquals("https://ai.google.dev/gemini-api", grounding.sources[0].uri)
        assertEquals(GroundingSourceKind.URL_CONTEXT, grounding.sources[1].kind)
        assertEquals("https://example.com/article", grounding.sources[1].uri)
    }

    @Test
    fun groundingMetadataSanitizesUnsafeUrlsDeduplicatesAndRoundTripsCodec() {
        assertNull(GeminiGroundingMetadata.sanitizeHttpUrl("javascript:alert(1)"))
        assertNull(GeminiGroundingMetadata.sanitizeHttpUrl("file:///etc/passwd"))
        assertNull(GeminiGroundingMetadata.sanitizeHttpUrl("intent://foo"))

        val candidate = JSONObject()
            .put("groundingMetadata", JSONObject()
                .put("groundingChunks", JSONArray()
                    .put(JSONObject().put("web", JSONObject()
                        .put("title", "First title")
                        .put("uri", "https://example.com/source")))
                    .put(JSONObject().put("web", JSONObject()
                        .put("title", "Duplicate title")
                        .put("uri", "https://example.com/source")))
                    .put(JSONObject().put("web", JSONObject()
                        .put("title", "Unsafe")
                        .put("uri", "javascript:alert(1)")))
                )
            )
        val parsed = GeminiGroundingMetadata.extractFromCandidate(candidate)!!
        assertEquals(1, parsed.sources.size)
        assertEquals("First title", parsed.sources.single().title)

        val encoded = GeminiGroundingMetadata.encodeForMessageMetadata(parsed)
        val decoded = GeminiGroundingMetadata.decodeFromMessageMetadata(encoded)
        assertEquals(parsed, decoded)
        assertNull(GeminiGroundingMetadata.decodeFromMessageMetadata(
            """{"thinkingLevel":"high","maxOutputTokens":2048}"""
        ))
    }

    private fun request(modelId: String, flags: ChatFeatureFlags): JSONObject =
        JSONObject(client.buildRequestBody(
            modelId = modelId,
            apiKey = apiKey,
            turns = listOf(GeminiTurn(role = "user", text = "Find sources")),
            settings = ModelCapabilityRegistry.defaultSettings(modelId),
            featureFlags = flags
        ))
}
