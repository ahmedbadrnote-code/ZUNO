package com.ahmedbadr.myai.gemini

/** Free-tier catalog based on official model docs and the user's AI Studio snapshot (2026-12-15). */
data class ModelCapability(
    val id: String,
    val displayName: String,
    val inputTypes: Set<String>,
    val outputTypes: Set<String>,
    val maxInputTokens: Int,
    val maxOutputTokens: Int,
    val thinkingLevels: List<String>,
    val defaultThinkingLevel: String,
    val availabilityNote: String? = null,
    val supportsSampling: Boolean = false,
    val defaultTemperature: Double? = null,
    val defaultTopP: Double? = null,
    val defaultTopK: Int? = null,
    val requestsPerMinute: Int? = null,
    val tokensPerMinute: Int? = null,
    val requestsPerDay: Int? = null,
    val supportsSystemInstruction: Boolean = true,
    val supportsStopSequences: Boolean = true,
    val supportsSeed: Boolean = true,
    val supportsPenalties: Boolean = false,
    val thinkingBudgetMin: Int? = null,
    val thinkingBudgetMax: Int? = null,
    val supportsIncludeThoughts: Boolean = false,
    val supportsSafetySettings: Boolean = true,
    val supportsGoogleSearchGrounding: Boolean = false,
    val supportsUrlContext: Boolean = false,
    val supportsYouTubeUrl: Boolean = false,
    val supportsCountTokens: Boolean = true
) {
    val supportsThinking: Boolean get() = thinkingLevels.isNotEmpty()
    val supportsThinkingBudget: Boolean get() = thinkingBudgetMax != null
    val supportsImages: Boolean get() = "image" in inputTypes
    val supportsPdf: Boolean get() = "pdf" in inputTypes
    val supportsOfficeDocuments: Boolean get() = "office" in inputTypes || "opendocument" in inputTypes
}

data class ModelSafetySetting(val category: String, val threshold: String)

data class ModelGenerationSettings(
    val thinkingLevel: String,
    val maxOutputTokens: Int,
    val temperature: Double? = null,
    val topP: Double? = null,
    val topK: Int? = null,
    val systemInstruction: String = "",
    val stopSequences: List<String> = emptyList(),
    val seed: Int? = null,
    val presencePenalty: Double? = null,
    val frequencyPenalty: Double? = null,
    val thinkingBudget: Int? = null,
    val includeThoughts: Boolean = false,
    val creativity: String = "balanced",
    val safetySettings: List<ModelSafetySetting> = emptyList()
)

data class SpecializedModelCatalogEntry(
    val modelId: String,
    val displayName: String,
    val purpose: String,
    val apiFamily: String,
    val quotaNote: String,
    val integrationStatus: String = "Catalog only — integration belongs to the audio phase",
    val supportsLiveVision: Boolean = false,
    val supportsLiveGoogleSearch: Boolean = false
)

data class ChatFeatureFlags(
    val googleSearchEnabled: Boolean = false,
    val urlContextEnabled: Boolean = false,
    val youtubeUnderstandingEnabled: Boolean = false
)

object ModelCapabilityRegistry {
    val chatModels = listOf(
        ModelCapability(
            "gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, listOf("minimal", "low", "medium", "high"), "minimal",
            "Dashboard snapshot: 15 RPM · 250K TPM · 500 RPD",
            requestsPerMinute = 15, tokensPerMinute = 250000, requestsPerDay = 500,
            supportsPenalties = true, supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-3.1-flash-lite", "Gemini 3.1 Flash-Lite",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, listOf("minimal", "low", "medium", "high"), "minimal",
            "Dashboard snapshot: 15 RPM · 250K TPM · 500 RPD",
            requestsPerMinute = 15, tokensPerMinute = 250000, requestsPerDay = 500,
            supportsPenalties = true, supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-3.8-flash", "Gemini 3.8 Flash",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, listOf("low", "medium", "high"), "medium",
            "Dashboard snapshot: 5 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 5, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-3.6-flash", "Gemini 3.6 Flash",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, listOf("minimal", "low", "medium", "high"), "medium",
            "Dashboard snapshot: 5 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 5, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-3-flash-preview", "Gemini 3 Flash (Preview)",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, listOf("minimal", "low", "medium", "high"), "high",
            "Preview · dashboard snapshot: 5 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 5, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-4-hydrogen", "Gemini 4 Hydrogen",
            setOf("text", "image", "video", "audio", "pdf", "office", "opendocument"), setOf("text"),
            1_048_576, 65_536, listOf("low", "medium", "high", "xhigh"), "high",
            "Dashboard snapshot: 5 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 5, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-helium", "Gemini Helium",
            setOf("text", "image", "video", "audio", "pdf", "office", "opendocument"), setOf("text"),
            1_048_576, 65_536, listOf("minimal", "low", "medium", "high", "xhigh"), "high",
            "Free tier · 5 thinking levels (minimal–xhigh) · PDF & Office docs · 5 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 5, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsIncludeThoughts = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite (Legacy)",
            setOf("text", "image", "video", "audio", "pdf"), setOf("text"),
            1_048_576, 65_536, emptyList(), "",
            "Conditional access: Google restricts this model to projects that used it previously. Dashboard snapshot: 10 RPM · 250K TPM · 20 RPD",
            requestsPerMinute = 10, tokensPerMinute = 250000, requestsPerDay = 20,
            supportsPenalties = true, thinkingBudgetMin = 0, thinkingBudgetMax = 24_576,
            supportsIncludeThoughts = true, supportsGoogleSearchGrounding = true, supportsUrlContext = true, supportsYouTubeUrl = true
        ),
        ModelCapability(
            "gemma-4-26b-a4b-it", "Gemma 4 26B A4B",
            setOf("text", "image", "video"), setOf("text"),
            262_144, 32_768, emptyList(), "",
            "Gemma · no audio input at this size · dashboard snapshot: 30 RPM · 16K TPM · 14,400 RPD",
            supportsSampling = true, defaultTemperature = 1.0, defaultTopP = 0.95, defaultTopK = 64,
            requestsPerMinute = 30, tokensPerMinute = 16000, requestsPerDay = 14400,
            supportsSeed = false, supportsSafetySettings = false
        ),
        ModelCapability(
            "gemma-4-31b-it", "Gemma 4 31B",
            setOf("text", "image", "video"), setOf("text"),
            262_144, 32_768, emptyList(), "",
            "Gemma · no audio input at this size · dashboard snapshot: 30 RPM · 16K TPM · 14,400 RPD",
            supportsSampling = true, defaultTemperature = 1.0, defaultTopP = 0.95, defaultTopK = 64,
            requestsPerMinute = 30, tokensPerMinute = 16000, requestsPerDay = 14400,
            supportsSeed = false, supportsSafetySettings = false
        )
    )

    val audioModels = listOf(
        SpecializedModelCatalogEntry("gemini-transcribe-1", "Gemini Transcribe 1", "Recorded audio transcription", "GenerateContent / Interactions", "30 RPM · 100K TPM · 300 RPD"),
        SpecializedModelCatalogEntry("gemini-3.5-transcribe", "Gemini 3.5 Transcribe", "Recorded transcription · previous generation", "Transcription", "3 RPM · 10K TPM · 25 RPD"),
        SpecializedModelCatalogEntry("gemini-transcribe-live-1", "Gemini Transcribe Live 1", "Live transcription", "Live API", "Unlimited RPM/RPD · 50K TPM"),
        SpecializedModelCatalogEntry("gemini-3.5-transcribe-live", "Gemini 3.5 Transcribe Live", "Live transcription · previous generation", "Live API", "Unlimited RPM/RPD · 20K TPM"),
        SpecializedModelCatalogEntry("gemini-3.8-flash-tts", "Gemini 3.8 Flash TTS", "Text to speech", "TTS", "3 RPM · 10K TPM · 10 RPD"),
        SpecializedModelCatalogEntry("gemini-3.8-flash-lite-tts", "Gemini 3.8 Flash-Lite TTS", "Text to speech · Lite", "TTS", "3 RPM · 10K TPM · 10 RPD"),
        SpecializedModelCatalogEntry("gemini-live-1", "Gemini Live 1", "Real-time voice & vision conversation", "Live API", "Free tier · 1 FPS video + Google Search Grounding", supportsLiveVision = true, supportsLiveGoogleSearch = true),
        SpecializedModelCatalogEntry("gemini-4-live", "Gemini 4 Live", "Real-time voice conversation", "Live API", "Unlimited RPM/RPD · 65K TPM", supportsLiveVision = true, supportsLiveGoogleSearch = true),
        SpecializedModelCatalogEntry("gemini-4-live-translate", "Gemini 4 Live Translate", "Real-time speech translation", "Live API", "Unlimited RPM/RPD · 20K TPM"),
        SpecializedModelCatalogEntry("gemini-3.8-live", "Gemini 3.8 Live", "Real-time voice conversation", "Live API", "Unlimited RPM/RPD · 65K TPM", supportsLiveVision = true, supportsLiveGoogleSearch = true),
        SpecializedModelCatalogEntry("gemini-3.8-live-extended-thinking", "Gemini 3.8 Live Extended Thinking", "Real-time voice with extended thinking", "Live API", "Unlimited RPM/RPD · 65K TPM", supportsLiveVision = true, supportsLiveGoogleSearch = true),
        SpecializedModelCatalogEntry("gemini-3.5-live-translate", "Gemini 3.5 Live Translate", "Real-time speech translation", "Live API", "Unlimited RPM/RPD · 20K TPM"),
        SpecializedModelCatalogEntry("gemini-3-flash-live", "Gemini 3 Flash Live", "Real-time voice conversation", "Live API", "Unlimited RPM/RPD · 65K TPM", supportsLiveVision = true, supportsLiveGoogleSearch = true),
        SpecializedModelCatalogEntry("gemini-2.5-flash-native-audio-dialog", "Gemini 2.5 Flash Native Audio Dialog", "Real-time native audio conversation", "Live API", "Unlimited RPM/RPD · 1M TPM", supportsLiveVision = true, supportsLiveGoogleSearch = true)
    )

    fun find(modelId: String): ModelCapability? = chatModels.firstOrNull { it.id == modelId }

    fun findAudioModel(modelId: String): SpecializedModelCatalogEntry? =
        audioModels.firstOrNull { it.modelId == modelId }

    fun sanitizeFeatureFlags(modelId: String, flags: ChatFeatureFlags): ChatFeatureFlags {
        val capability = find(modelId) ?: return ChatFeatureFlags()
        return ChatFeatureFlags(
            googleSearchEnabled = flags.googleSearchEnabled && capability.supportsGoogleSearchGrounding,
            urlContextEnabled = flags.urlContextEnabled && capability.supportsUrlContext,
            youtubeUnderstandingEnabled = flags.youtubeUnderstandingEnabled && capability.supportsYouTubeUrl
        )
    }

    /** Uses a stored model only when it is supported by the regular chat pipeline. */
    fun resolveChatModelId(preferredModelId: String?, fallbackModelId: String): String =
        preferredModelId?.takeIf { find(it) != null } ?: fallbackModelId
    fun require(modelId: String): ModelCapability = find(modelId) ?: throw IllegalArgumentException("Unsupported chat model")

    fun defaultSettings(modelId: String): ModelGenerationSettings {
        val capability = require(modelId)
        return ModelGenerationSettings(
            thinkingLevel = capability.defaultThinkingLevel,
            maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS.coerceAtMost(capability.maxOutputTokens),
            temperature = capability.defaultTemperature,
            topP = capability.defaultTopP,
            topK = capability.defaultTopK,
            creativity = "balanced"
        )
    }

    fun validate(modelId: String, settings: ModelGenerationSettings): ModelGenerationSettings {
        val capability = require(modelId)
        if (capability.supportsThinking) {
            require(settings.thinkingLevel in capability.thinkingLevels) { "Thinking level is not supported by this model" }
        } else {
            require(settings.thinkingLevel.isBlank()) { "Thinking is not configurable for this model" }
        }
        require(settings.maxOutputTokens in 1..capability.maxOutputTokens) {
            "Output token limit is outside this model's supported range"
        }
        if (capability.supportsSampling) {
            require(settings.temperature != null && settings.temperature in 0.0..2.0) { "Temperature must be between 0 and 2" }
            require(settings.topP != null && settings.topP in 0.0..1.0) { "Top-P must be between 0 and 1" }
            require(settings.topK != null && settings.topK in 1..128) { "Top-K must be between 1 and 128" }
        } else {
            require(settings.temperature == null && settings.topP == null && settings.topK == null) {
                "Sampling settings are not supported by this model"
            }
        }
        require(capability.supportsSystemInstruction || settings.systemInstruction.isBlank()) {
            "System instructions are not supported by this model"
        }
        require(capability.supportsStopSequences || settings.stopSequences.isEmpty()) {
            "Stop sequences are not supported by this model"
        }
        require(settings.stopSequences.size <= 5 && settings.stopSequences.all { it.isNotBlank() }) {
            "Use up to five non-empty stop sequences"
        }
        require(capability.supportsSeed || settings.seed == null) { "Seed is not supported by this model" }
        require(settings.seed == null || settings.seed >= 0) { "Seed must be a non-negative integer" }
        require(capability.supportsPenalties || (settings.presencePenalty == null && settings.frequencyPenalty == null)) {
            "Penalty settings are not supported by this model"
        }
        require(settings.presencePenalty == null || settings.presencePenalty in -2.0..2.0) {
            "Presence penalty must be between -2 and 2"
        }
        require(settings.frequencyPenalty == null || settings.frequencyPenalty in -2.0..2.0) {
            "Frequency penalty must be between -2 and 2"
        }
        if (capability.supportsThinkingBudget) {
            require(settings.thinkingBudget == null ||
                settings.thinkingBudget in capability.thinkingBudgetMin!!..capability.thinkingBudgetMax!!) {
                "Thinking budget is outside this model's supported range"
            }
            require(settings.thinkingLevel.isBlank()) { "This model uses thinking budget, not thinking level" }
        } else {
            require(settings.thinkingBudget == null) { "Thinking budget is not supported by this model" }
        }
        require(capability.supportsSampling || settings.creativity == "balanced") { "Creativity controls are not supported by this model" }
        require(settings.creativity in setOf("precise", "balanced", "creative")) { "Unknown creativity setting" }
        require(capability.supportsSafetySettings || settings.safetySettings.isEmpty()) { "Safety settings are not supported by this model" }
        val safetyCategories = setOf("HARM_CATEGORY_HARASSMENT", "HARM_CATEGORY_HATE_SPEECH", "HARM_CATEGORY_SEXUALLY_EXPLICIT", "HARM_CATEGORY_DANGEROUS_CONTENT")
        val safetyThresholds = setOf("HARM_BLOCK_THRESHOLD_UNSPECIFIED", "BLOCK_LOW_AND_ABOVE", "BLOCK_MEDIUM_AND_ABOVE", "BLOCK_ONLY_HIGH", "BLOCK_NONE", "OFF")
        require(settings.safetySettings.map { it.category }.distinct().size == settings.safetySettings.size &&
            settings.safetySettings.all { it.category in safetyCategories && it.threshold in safetyThresholds }) {
            "Safety settings contain an unsupported category or threshold"
        }
        require(capability.supportsIncludeThoughts || !settings.includeThoughts) {
            "Thought summaries are not supported by this model"
        }
        return settings
    }

    const val DEFAULT_MAX_OUTPUT_TOKENS = 2048
}
