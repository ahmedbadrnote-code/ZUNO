package com.ahmedbadr.myai.gemini

import org.json.JSONArray
import org.json.JSONObject

/** Stores only model preferences; never API keys or conversation content. */
object ModelSettingsCodec {
    fun encode(settings: ModelGenerationSettings): String = JSONObject().apply {
        put("thinkingLevel", settings.thinkingLevel)
        put("maxOutputTokens", settings.maxOutputTokens)
        settings.temperature?.let { put("temperature", it) }
        settings.topP?.let { put("topP", it) }
        settings.topK?.let { put("topK", it) }
        put("systemInstruction", settings.systemInstruction)
        put("stopSequences", JSONArray(settings.stopSequences))
        settings.seed?.let { put("seed", it) }
        settings.presencePenalty?.let { put("presencePenalty", it) }
        settings.frequencyPenalty?.let { put("frequencyPenalty", it) }
        settings.thinkingBudget?.let { put("thinkingBudget", it) }
        put("includeThoughts", settings.includeThoughts)
        put("creativity", settings.creativity)
        put("safetySettings", JSONArray().apply {
            settings.safetySettings.forEach { put(JSONObject().put("category", it.category).put("threshold", it.threshold)) }
        })
    }.toString()

    fun decode(modelId: String, json: String?): ModelGenerationSettings {
        val defaults = ModelCapabilityRegistry.defaultSettings(modelId)
        if (json.isNullOrBlank()) return defaults
        return runCatching {
            val value = JSONObject(json)
            val safetySettings = value.optJSONArray("safetySettings")?.let { array ->
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        add(ModelSafetySetting(item.optString("category"), item.optString("threshold")))
                    }
                }
            } ?: defaults.safetySettings
            val stopSequences = value.optJSONArray("stopSequences")?.let { array ->
                buildList { for (index in 0 until array.length()) add(array.optString(index)) }
            } ?: defaults.stopSequences
            ModelCapabilityRegistry.validate(
                modelId,
                ModelGenerationSettings(
                    thinkingLevel = value.optString("thinkingLevel", defaults.thinkingLevel),
                    maxOutputTokens = value.optInt("maxOutputTokens", defaults.maxOutputTokens),
                    temperature = if (value.has("temperature")) value.optDouble("temperature") else defaults.temperature,
                    topP = if (value.has("topP")) value.optDouble("topP") else defaults.topP,
                    topK = if (value.has("topK")) value.optInt("topK") else defaults.topK,
                    systemInstruction = value.optString("systemInstruction", defaults.systemInstruction),
                    stopSequences = stopSequences,
                    seed = if (value.has("seed")) value.optInt("seed") else defaults.seed,
                    presencePenalty = if (value.has("presencePenalty")) value.optDouble("presencePenalty") else defaults.presencePenalty,
                    frequencyPenalty = if (value.has("frequencyPenalty")) value.optDouble("frequencyPenalty") else defaults.frequencyPenalty,
                    thinkingBudget = if (value.has("thinkingBudget")) value.optInt("thinkingBudget") else defaults.thinkingBudget,
                    includeThoughts = value.optBoolean("includeThoughts", defaults.includeThoughts),
                    creativity = value.optString("creativity", defaults.creativity),
                    safetySettings = safetySettings
                )
            )
        }.getOrDefault(defaults)
    }
}
