package com.ahmedbadr.myai.gemini
import org.junit.Assert.*
import org.junit.Test

class ModelCapabilityRegistryTest {

 @Test fun editingLiveVoiceTranscriptFallsBackToSelectedChatModel(){
  assertEquals(
   "gemini-3.5-flash-lite",
   ModelCapabilityRegistry.resolveChatModelId("gemini-3.8-live", "gemini-3.5-flash-lite")
  )
 }

 @Test fun editingRegularChatMessageKeepsItsSupportedModel(){
  assertEquals(
   "gemini-3.8-flash",
   ModelCapabilityRegistry.resolveChatModelId("gemini-3.8-flash", "gemini-3.5-flash-lite")
  )
 }
 @Test fun existingFlashLiteDefaultsRemainCorrect(){
  val c=ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
  assertEquals(listOf("minimal","low","medium","high"),c.thinkingLevels)
  assertEquals("minimal",c.defaultThinkingLevel);assertEquals(65_536,c.maxOutputTokens)
  assertEquals("minimal",ModelCapabilityRegistry.defaultSettings(c.id).thinkingLevel)
 }
 @Test fun existingFlashDefaultsRemainCorrectAndRejectMinimal(){
  val c=ModelCapabilityRegistry.require("gemini-3.8-flash")
  assertEquals(listOf("low","medium","high"),c.thinkingLevels);assertEquals("medium",c.defaultThinkingLevel)
  assertEquals(65_536,c.maxOutputTokens);assertFalse("minimal" in c.thinkingLevels)
  assertTrue(runCatching{ModelCapabilityRegistry.validate(c.id,ModelGenerationSettings("minimal",4096))}.isFailure)
 }
 @Test fun allDashboardChatModelsAreRegistered(){
  val expected=setOf("gemini-3.5-flash-lite","gemini-3.1-flash-lite","gemini-3.8-flash","gemini-3.6-flash","gemini-3-flash-preview","gemini-4-hydrogen","gemini-helium","gemini-2.5-flash-lite","gemma-4-26b-a4b-it","gemma-4-31b-it")
  assertEquals(expected,ModelCapabilityRegistry.chatModels.map{it.id}.toSet())
 }
 @Test fun thinkingLevelsAreModelSpecific(){
  assertEquals(listOf("low","medium","high","xhigh"),ModelCapabilityRegistry.require("gemini-4-hydrogen").thinkingLevels)
  assertFalse("minimal" in ModelCapabilityRegistry.require("gemini-3.8-flash").thinkingLevels)
  assertEquals("high",ModelCapabilityRegistry.defaultSettings("gemini-3-flash-preview").thinkingLevel)
 }
 @Test fun gemmaSamplingDefaultsAndLimitsAreValidated(){
  val id="gemma-4-26b-a4b-it";val d=ModelCapabilityRegistry.defaultSettings(id)
  assertEquals(1.0,d.temperature!!,0.0);assertEquals(0.95,d.topP!!,0.0);assertEquals(64,d.topK)
  assertEquals(32_768,ModelCapabilityRegistry.require(id).maxOutputTokens)
  assertTrue(runCatching{ModelCapabilityRegistry.validate(id,d.copy(topP=1.1))}.isFailure)
  assertTrue(runCatching{ModelCapabilityRegistry.validate(id,d.copy(temperature=null))}.isFailure)
 }
 @Test fun legacyModelIsMarkedConditionalAndHasNoThinkingControl(){
  val c=ModelCapabilityRegistry.require("gemini-2.5-flash-lite")
  assertTrue(c.availabilityNote!!.contains("Conditional access"));assertFalse(c.supportsThinking)
  assertEquals("",ModelCapabilityRegistry.defaultSettings(c.id).thinkingLevel)
 }
 @Test fun settingsCodecPreservesGemmaSamplingAndFallsBackForInvalidData(){
  val id="gemma-4-31b-it";val d=ModelCapabilityRegistry.defaultSettings(id)
  val custom=d.copy(temperature=0.7,topP=0.9,topK=32,maxOutputTokens=4096)
  assertEquals(custom,ModelSettingsCodec.decode(id,ModelSettingsCodec.encode(custom)))
  assertEquals(d,ModelSettingsCodec.decode(id,"""{"temperature":4.0}"""))
 }
 @Test fun samplingSettingsAreNotExposedForGemini(){
  val s=ModelCapabilityRegistry.defaultSettings("gemini-3.5-flash-lite")
  assertNull(s.temperature);assertNull(s.topP);assertNull(s.topK)
 }
    @Test
    fun allChatModelsExposeTheDashboardQuotaSnapshot() {
        ModelCapabilityRegistry.chatModels.forEach { model ->
            assertTrue(model.requestsPerMinute != null)
            assertTrue(model.tokensPerMinute != null)
            assertTrue(model.requestsPerDay != null)
        }
        val flashLite = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        assertEquals(15, flashLite.requestsPerMinute)
        assertEquals(250_000, flashLite.tokensPerMinute)
        assertEquals(500, flashLite.requestsPerDay)

        val gemma = ModelCapabilityRegistry.require("gemma-4-31b-it")
        assertEquals(30, gemma.requestsPerMinute)
        assertEquals(16_000, gemma.tokensPerMinute)
        assertEquals(14_400, gemma.requestsPerDay)
    }


    @Test
    fun legacyThinkingBudgetAndPenaltyCapabilitiesAreModelSpecific() {
        val legacy = ModelCapabilityRegistry.require("gemini-2.5-flash-lite")
        assertTrue(legacy.supportsThinkingBudget)
        assertEquals(0, legacy.thinkingBudgetMin)
        assertEquals(24_576, legacy.thinkingBudgetMax)
        assertTrue(legacy.supportsPenalties)
        assertFalse(ModelCapabilityRegistry.require("gemini-3.8-flash").supportsPenalties)
        assertFalse(ModelCapabilityRegistry.require("gemma-4-31b-it").supportsSeed)
    }

    @Test
    fun validatesOptionalCoreBehaviorSettings() {
        val id = "gemini-3.5-flash-lite"
        val defaults = ModelCapabilityRegistry.defaultSettings(id)
        val custom = defaults.copy(
            systemInstruction = "Answer clearly.",
            stopSequences = listOf("END", "STOP"),
            seed = 42,
            presencePenalty = 0.5,
            frequencyPenalty = -0.25,
            includeThoughts = true
        )
        assertEquals(custom, ModelCapabilityRegistry.validate(id, custom))
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(seed = -1)) }.isFailure)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(stopSequences = (1..6).map { "S$it" })) }.isFailure)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(presencePenalty = 2.1)) }.isFailure)
    }

    @Test
    fun validatesLegacyThinkingBudgetAndRejectsWrongThinkingMode() {
        val id = "gemini-2.5-flash-lite"
        val defaults = ModelCapabilityRegistry.defaultSettings(id)
        assertEquals(defaults.copy(thinkingBudget = 24_576), ModelCapabilityRegistry.validate(id, defaults.copy(thinkingBudget = 24_576)))
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, defaults.copy(thinkingBudget = 24_577)) }.isFailure)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, defaults.copy(thinkingLevel = "high")) }.isFailure)
    }

    @Test
    fun codecRoundTripsNewSettingsAndReadsLegacyJson() {
        val id = "gemini-3.5-flash-lite"
        val defaults = ModelCapabilityRegistry.defaultSettings(id)
        val custom = defaults.copy(
            systemInstruction = "Be concise.",
            stopSequences = listOf("DONE"),
            seed = 123,
            presencePenalty = 0.2,
            frequencyPenalty = 0.4,
            includeThoughts = true
        )
        assertEquals(custom, ModelSettingsCodec.decode(id, ModelSettingsCodec.encode(custom)))
        assertEquals(defaults, ModelSettingsCodec.decode(id, """{"thinkingLevel":"minimal","maxOutputTokens":2048}"""))
    }

    @Test
    fun safetySettingsRoundTripAndValidate() {
        val id = "gemini-3.5-flash-lite"
        val defaults = ModelCapabilityRegistry.defaultSettings(id)
        val custom = defaults.copy(safetySettings = listOf(
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_MEDIUM_AND_ABOVE"),
            ModelSafetySetting("HARM_CATEGORY_DANGEROUS_CONTENT", "OFF")
        ))
        assertEquals(custom, ModelSettingsCodec.decode(id, ModelSettingsCodec.encode(custom)))
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(creativity = "wild")) }.isFailure)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(safetySettings = listOf(
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "OFF"),
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_NONE")
        ))) }.isFailure)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, custom.copy(safetySettings = listOf(
            ModelSafetySetting("HARM_CATEGORY_CIVIC_INTEGRITY", "OFF")
        ))) }.isFailure)
    }

    @Test
    fun gemmaCreativityIsSupportedButGeminiSafetyOverridesAreNot() {
        val id = "gemma-4-31b-it"
        val defaults = ModelCapabilityRegistry.defaultSettings(id)
        assertEquals("balanced", defaults.creativity)
        assertEquals("creative", ModelCapabilityRegistry.validate(id, defaults.copy(creativity = "creative")).creativity)
        assertTrue(runCatching { ModelCapabilityRegistry.validate(id, defaults.copy(safetySettings = listOf(
            ModelSafetySetting("HARM_CATEGORY_HATE_SPEECH", "OFF")
        ))) }.isFailure)
    }

    @Test
    fun geminiHeliumSupportsFiveThinkingLevelsAndOfficeDocuments() {
        val model = ModelCapabilityRegistry.require("gemini-helium")
        assertEquals(listOf("minimal", "low", "medium", "high", "xhigh"), model.thinkingLevels)
        assertTrue(model.supportsPdf)
        assertTrue(model.supportsOfficeDocuments)
        assertTrue(model.supportsUrlContext)
        assertTrue(model.supportsYouTubeUrl)
        assertFalse(model.supportsGoogleSearchGrounding)
    }

    @Test
    fun freeTierGoogleSearchGroundingIsEnabledOnlyForLegacyFlashLite() {
        val grounded = ModelCapabilityRegistry.chatModels.filter { it.supportsGoogleSearchGrounding }
        assertEquals(listOf("gemini-2.5-flash-lite"), grounded.map { it.id })
        listOf(
            "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-3.8-flash",
            "gemini-3.6-flash", "gemini-3-flash-preview", "gemini-4-hydrogen",
            "gemini-helium", "gemma-4-26b-a4b-it", "gemma-4-31b-it"
        ).forEach { assertFalse(ModelCapabilityRegistry.require(it).supportsGoogleSearchGrounding) }
    }

    @Test
    fun gemmaModelsHidePdfOfficeGroundingUrlAndYouTube() {
        listOf("gemma-4-26b-a4b-it", "gemma-4-31b-it").forEach { id ->
            val model = ModelCapabilityRegistry.require(id)
            assertTrue(model.supportsImages)
            assertTrue(model.supportsCountTokens)
            assertFalse(model.supportsPdf)
            assertFalse(model.supportsOfficeDocuments)
            assertFalse(model.supportsGoogleSearchGrounding)
            assertFalse(model.supportsUrlContext)
            assertFalse(model.supportsYouTubeUrl)
        }
    }

    @Test
    fun sanitizeFeatureFlagsDisablesUnsupportedToolsOnModelSwitch() {
        val flags = ChatFeatureFlags(googleSearchEnabled = true, urlContextEnabled = true)
        assertEquals(flags, ModelCapabilityRegistry.sanitizeFeatureFlags("gemini-2.5-flash-lite", flags))
        assertEquals(
            ChatFeatureFlags(googleSearchEnabled = false, urlContextEnabled = true),
            ModelCapabilityRegistry.sanitizeFeatureFlags("gemini-3.5-flash-lite", flags)
        )
        assertEquals(
            ChatFeatureFlags(),
            ModelCapabilityRegistry.sanitizeFeatureFlags("gemma-4-31b-it", flags)
        )
        assertEquals(ChatFeatureFlags(), ModelCapabilityRegistry.sanitizeFeatureFlags("unknown-model", flags))
    }

    @Test
    fun liveVisionAndLiveSearchCapabilitiesAreLimitedToLiveVoiceModels() {
        listOf("gemini-live-1", "gemini-4-live", "gemini-3.8-live").forEach { id ->
            val model = ModelCapabilityRegistry.findAudioModel(id)!!
            assertTrue(model.supportsLiveVision)
            assertTrue(model.supportsLiveGoogleSearch)
        }
        listOf(
            "gemini-transcribe-live-1", "gemini-3.8-flash-lite-tts", "gemini-4-live-translate"
        ).forEach { id ->
            val model = ModelCapabilityRegistry.findAudioModel(id)!!
            assertFalse(model.supportsLiveVision)
            assertFalse(model.supportsLiveGoogleSearch)
        }
    }

}
