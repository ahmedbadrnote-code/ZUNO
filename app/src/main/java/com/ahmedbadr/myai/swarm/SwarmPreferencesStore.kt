package com.ahmedbadr.myai.swarm

import android.content.Context
import android.content.SharedPreferences
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import org.json.JSONArray
import org.json.JSONObject

internal interface SwarmKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

internal class SharedPreferencesSwarmKeyValueStore(context: Context) : SwarmKeyValueStore {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences("zuno_swarm_prefs", Context.MODE_PRIVATE)

    override fun getString(key: String): String? = preferences.getString(key, null)
    override fun putString(key: String, value: String) {
        preferences.edit().putString(key, value).apply()
    }
}

internal class SwarmPreferencesStore internal constructor(private val store: SwarmKeyValueStore) {
    constructor(context: Context) : this(SharedPreferencesSwarmKeyValueStore(context))

    private val lock = Any()
    private val configKey = "swarm_config"
    private val safetyKey = "swarm_custom_safety"

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: default

    fun loadConfig(): SwarmConfig = synchronized(lock) {
        runCatching {
            val raw = store.getString(configKey) ?: return@runCatching SwarmConfig()
            val json = JSONObject(raw)
            val manualCap = if (!json.has("manualConcurrencyCap") || json.isNull("manualConcurrencyCap")) {
                null
            } else {
                json.optInt("manualConcurrencyCap", 1).coerceIn(1, DEFAULT_MOBILE_MAX_CONCURRENCY)
            }
            SwarmConfig(
                recipe = enumValue(json.optNullableString("recipe"), SwarmRecipe.DEEP_RESEARCH),
                preset = enumValue(json.optNullableString("preset"), SwarmPreset.BALANCED),
                workerModelOverrideId = json.optNullableString("workerModelOverrideId"),
                judgeModelOverrideId = json.optNullableString("judgeModelOverrideId"),
                workerThinkingTier = enumValue(json.optNullableString("workerThinkingTier"), SwarmThinkingTier.AUTO),
                judgeThinkingTier = enumValue(json.optNullableString("judgeThinkingTier"), SwarmThinkingTier.AUTO),
                manualConcurrencyCap = manualCap,
                maxCallsPerRun = json.optInt("maxCallsPerRun", 12).coerceIn(3, 30),
                reserveMode = enumValue(json.optNullableString("reserveMode"), SwarmReserveMode.SOFT),
                reserveFraction = json.optDouble("reserveFraction", 0.15).coerceIn(0.0, 0.5),
                safetyMode = enumValue(json.optNullableString("safetyMode"), SwarmSafetyMode.MATCH_CHAT),
                judgeStyleMode = enumValue(json.optNullableString("judgeStyleMode"), SwarmJudgeStyleMode.CLEAN_NEUTRAL),
                customJudgeInstruction = json.optString("customJudgeInstruction", ""),
                oneShotReturnToChat = json.optBoolean("oneShotReturnToChat", false),
                requirePlanApproval = json.optBoolean("requirePlanApproval", false),
                selectedCustomSquadId = json.optNullableString("selectedCustomSquadId"),
                turboHedgeEnabled = json.optBoolean("turboHedgeEnabled", false),
                backgroundRunServiceEnabled = json.optBoolean("backgroundRunServiceEnabled", false)
            )
        }.getOrDefault(SwarmConfig())
    }

    fun saveConfig(config: SwarmConfig) = synchronized(lock) {
        val json = JSONObject().apply {
            put("recipe", config.recipe.name)
            put("preset", config.preset.name)
            put("workerModelOverrideId", config.workerModelOverrideId ?: JSONObject.NULL)
            put("judgeModelOverrideId", config.judgeModelOverrideId ?: JSONObject.NULL)
            put("workerThinkingTier", config.workerThinkingTier.name)
            put("judgeThinkingTier", config.judgeThinkingTier.name)
            put("manualConcurrencyCap", config.manualConcurrencyCap ?: JSONObject.NULL)
            put("maxCallsPerRun", config.maxCallsPerRun.coerceIn(3, 30))
            put("reserveMode", config.reserveMode.name)
            put("reserveFraction", config.reserveFraction.coerceIn(0.0, 0.5))
            put("safetyMode", config.safetyMode.name)
            put("judgeStyleMode", config.judgeStyleMode.name)
            put("customJudgeInstruction", config.customJudgeInstruction)
            put("oneShotReturnToChat", config.oneShotReturnToChat)
            put("requirePlanApproval", config.requirePlanApproval)
            put("selectedCustomSquadId", config.selectedCustomSquadId ?: JSONObject.NULL)
            put("turboHedgeEnabled", config.turboHedgeEnabled)
            put("backgroundRunServiceEnabled", config.backgroundRunServiceEnabled)
        }
        store.putString(configKey, json.toString())
    }

    fun loadCustomSafetySettings(): List<ModelSafetySetting> = synchronized(lock) {
        runCatching {
            val raw = store.getString(safetyKey) ?: return@runCatching emptyList()
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val category = item.optString("category").trim()
                val threshold = item.optString("threshold").trim()
                if (category.isBlank() || threshold.isBlank()) null else ModelSafetySetting(category, threshold)
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomSafetySettings(settings: List<ModelSafetySetting>) = synchronized(lock) {
        val array = JSONArray().apply {
            settings.forEach { setting ->
                put(JSONObject().put("category", setting.category).put("threshold", setting.threshold))
            }
        }
        store.putString(safetyKey, array.toString())
    }

    fun resetToDefaults() = synchronized(lock) {
        saveConfig(SwarmConfig())
        saveCustomSafetySettings(emptyList())
    }
}
