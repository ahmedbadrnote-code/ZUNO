package com.ahmedbadr.myai.swarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal class SwarmBlackBoxStore internal constructor(
    private val tracesDir: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "swarm-traces"))

    private val lock = Any()

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun sanitizeId(raw: String): String =
        raw.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }
            .take(80).ifBlank { "unknown" }

    private fun traceFile(conversationId: String, messageOrRunId: String): File =
        File(tracesDir, "trace_${sanitizeId(conversationId)}__${sanitizeId(messageOrRunId)}.json")

    private fun <T : Enum<T>> decodeEnum(values: Array<T>, raw: String?, fallback: T): T =
        values.firstOrNull { it.name == raw } ?: fallback

    private fun encode(trace: SwarmRunTrace): String = JSONObject().apply {
        put("runId", trace.runId)
        put("conversationId", trace.conversationId)
        put("messageId", trace.messageId ?: JSONObject.NULL)
        put("recipe", trace.recipe.name)
        put("preset", trace.preset.name)
        put("query", trace.query)
        put("startedAtMillis", trace.startedAtMillis)
        put("completedAtMillis", trace.completedAtMillis)
        put("customSquadName", trace.customSquadName ?: JSONObject.NULL)
        if (!trace.documentSummaryLabel.isNullOrBlank()) {
            put("documentSummaryLabel", trace.documentSummaryLabel.take(180))
        }
        put("skippedFollowUpWave", trace.skippedFollowUpWave)
        put("partialSynthesis", trace.partialSynthesis)
        put("totalCalls", trace.totalCalls)
        put("totalTokens", trace.totalTokens)
        if (trace.hedgedWinCount > 0) put("hedgedWinCount", trace.hedgedWinCount)
        put("lanes", JSONArray().apply {
            trace.lanes.forEach { lane ->
                put(JSONObject().apply {
                    put("laneId", lane.laneId)
                    put("waveIndex", lane.waveIndex)
                    put("role", lane.role.name)
                    put("title", lane.title)
                    put("modelId", lane.modelId)
                    put("accountLabel", lane.accountLabel)
                    put("status", lane.status.name)
                    put("outputText", lane.outputText)
                    put("errorNote", lane.errorNote ?: JSONObject.NULL)
                    put("durationMillis", lane.durationMillis)
                    put("totalTokens", lane.totalTokens)
                    put("sourcesCount", lane.sourcesCount)
                    if (lane.hedgedWin) put("hedgedWin", true)
                })
            }
        })
        put("verifiedSources", JSONArray().apply {
            trace.verifiedSources.forEach { source ->
                put(JSONObject().put("index", source.index).put("title", source.title)
                    .put("url", source.url).put("domain", source.domain))
            }
        })
    }.toString()

    private fun decode(raw: String): SwarmRunTrace {
        val root = JSONObject(raw)
        val lanes = root.optJSONArray("lanes") ?: JSONArray()
        val decodedLanes = (0 until lanes.length()).mapNotNull { index ->
            val item = lanes.optJSONObject(index) ?: return@mapNotNull null
            SwarmLaneTrace(
                laneId = item.optString("laneId"),
                waveIndex = item.optInt("waveIndex"),
                role = decodeEnum(SwarmAgentRole.entries.toTypedArray(), item.optNullableString("role"), SwarmAgentRole.WEB_SEARCHER),
                title = item.optString("title"),
                modelId = item.optString("modelId"),
                accountLabel = item.optString("accountLabel"),
                status = decodeEnum(SwarmLaneStatus.entries.toTypedArray(), item.optNullableString("status"), SwarmLaneStatus.FAILED),
                outputText = item.optString("outputText"),
                errorNote = item.optNullableString("errorNote"),
                durationMillis = item.optLong("durationMillis"),
                totalTokens = item.optInt("totalTokens"),
                sourcesCount = item.optInt("sourcesCount"),
                hedgedWin = item.optBoolean("hedgedWin", false)
            )
        }
        val sources = root.optJSONArray("verifiedSources") ?: JSONArray()
        val decodedSources = (0 until sources.length()).mapNotNull { index ->
            val item = sources.optJSONObject(index) ?: return@mapNotNull null
            SwarmNumberedSource(item.optInt("index"), item.optString("title"), item.optString("url"), item.optString("domain"))
        }
        return SwarmRunTrace(
            runId = root.optString("runId"),
            conversationId = root.optString("conversationId"),
            messageId = root.optNullableString("messageId"),
            recipe = decodeEnum(SwarmRecipe.entries.toTypedArray(), root.optNullableString("recipe"), SwarmRecipe.DEEP_RESEARCH),
            preset = decodeEnum(SwarmPreset.entries.toTypedArray(), root.optNullableString("preset"), SwarmPreset.BALANCED),
            query = root.optString("query"),
            startedAtMillis = root.optLong("startedAtMillis"),
            completedAtMillis = root.optLong("completedAtMillis"),
            skippedFollowUpWave = root.optBoolean("skippedFollowUpWave"),
            partialSynthesis = root.optBoolean("partialSynthesis"),
            totalCalls = root.optInt("totalCalls"),
            totalTokens = root.optInt("totalTokens"),
            lanes = decodedLanes,
            verifiedSources = decodedSources,
            customSquadName = root.optNullableString("customSquadName"),
            documentSummaryLabel = root.optString("documentSummaryLabel", "").trim().ifBlank { null },
            hedgedWinCount = root.optInt("hedgedWinCount", 0).coerceAtLeast(0)
        )
    }

    fun saveTrace(trace: SwarmRunTrace): Boolean = synchronized(lock) {
        runCatching {
            val capped = capSwarmRunTraceForStorage(trace)
            tracesDir.mkdirs()
            val targetKey = capped.messageId?.takeIf { it.isNotBlank() } ?: capped.runId
            val target = traceFile(capped.conversationId, targetKey)
            val temp = File(target.parentFile, target.name + ".tmp")
            try {
                temp.writeText(encode(capped), Charsets.UTF_8)
                if (!temp.renameTo(target)) {
                    target.delete()
                    if (!temp.copyTo(target, overwrite = true).exists()) return@runCatching false
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
            if (!capped.messageId.isNullOrBlank()) {
                val oldRunFile = traceFile(capped.conversationId, capped.runId)
                if (oldRunFile != target) oldRunFile.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun loadTraceForMessage(conversationId: String, messageId: String): SwarmRunTrace? = synchronized(lock) {
        runCatching {
            val file = traceFile(conversationId, messageId)
            if (!file.isFile) null else decode(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun loadTracesForConversation(conversationId: String): List<SwarmRunTrace> = synchronized(lock) {
        val prefix = "trace_${sanitizeId(conversationId)}__"
        tracesDir.listFiles()?.filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(".json") }
            ?.mapNotNull { file -> runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull() }
            ?.sortedByDescending { it.completedAtMillis }.orEmpty()
    }

    fun deleteTracesForConversation(conversationId: String): Int = synchronized(lock) {
        val prefix = "trace_${sanitizeId(conversationId)}__"
        tracesDir.listFiles()?.filter { it.isFile && it.name.startsWith(prefix) && (it.name.endsWith(".json") || it.name.endsWith(".json.tmp")) }
            ?.count { it.delete() } ?: 0
    }

    fun cleanupOrphanedTraces(
        validConversationIds: Set<String>,
        validMessageIds: Set<String>,
        maxFiles: Int = 100,
        staleTmpAgeMillis: Long = 300_000L
    ): Int = synchronized(lock) {
        var deleted = 0
        val files = tracesDir.listFiles()?.toList().orEmpty()
        files.filter { it.isFile && it.name.endsWith(".tmp") &&
            clock() - it.lastModified() >= staleTmpAgeMillis
        }.forEach { if (it.delete()) deleted++ }

        val jsonFiles = tracesDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
        val valid = mutableListOf<Pair<File, SwarmRunTrace>>()
        jsonFiles.forEach { file ->
            val trace = runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()
            if (trace == null || trace.conversationId !in validConversationIds ||
                (trace.messageId != null && trace.messageId !in validMessageIds)
            ) {
                if (file.delete()) deleted++
            } else valid += file to trace
        }
        val remaining = tracesDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedBy { it.lastModified() }.orEmpty()
        val excess = (remaining.size - maxFiles.coerceAtLeast(0)).coerceAtLeast(0)
        remaining.take(excess).forEach { if (it.delete()) deleted++ }
        deleted
    }
}
