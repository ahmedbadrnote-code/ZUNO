package com.ahmedbadr.myai

import android.content.Context
import org.json.JSONObject
import java.io.File

internal data class ContextCheckpointSnapshot(
    val upToMessageId: String,
    val compactedMessageCount: Int,
    val summaryText: String,
    val updatedAtMillis: Long
)

internal data class ContextCheckpoint(
    val upToMessageId: String,
    val compactedMessageCount: Int,
    val summaryText: String,
    val updatedAtMillis: Long,
    val previousCheckpoint: ContextCheckpointSnapshot? = null
)

internal data class ConversationContextRecord(
    val conversationId: String,
    val checkpoint: ContextCheckpoint? = null,
    val lastMeasuredPromptTokens: Int? = null,
    val lastMeasuredMessageId: String? = null,
    val updatedAtMillis: Long = 0L
)

internal class ContextCheckpointStore internal constructor(
    private val checkpointsDir: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "context-checkpoints"))

    private val lock = Any()

    private fun sanitizeId(raw: String): String =
        raw.map { char ->
            if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char == '_' || char == '-') char
            else '_'
        }.joinToString("").take(80).ifBlank { "conv" }

    private fun checkpointFile(conversationId: String): File =
        File(checkpointsDir, "checkpoint_${sanitizeId(conversationId)}.json")

    private fun encode(record: ConversationContextRecord): String = JSONObject().apply {
        put("conversationId", record.conversationId)
        put("lastMeasuredPromptTokens", record.lastMeasuredPromptTokens ?: JSONObject.NULL)
        put("lastMeasuredMessageId", record.lastMeasuredMessageId ?: JSONObject.NULL)
        put("updatedAtMillis", record.updatedAtMillis)
        val checkpoint = record.checkpoint
        put("checkpoint", if (checkpoint == null) JSONObject.NULL else JSONObject().apply {
            put("upToMessageId", checkpoint.upToMessageId)
            put("compactedMessageCount", checkpoint.compactedMessageCount)
            put("summaryText", checkpoint.summaryText.take(MAX_SUMMARY_CHARS))
            put("updatedAtMillis", checkpoint.updatedAtMillis)
            val previous = checkpoint.previousCheckpoint
            put("previousCheckpoint", if (previous == null) JSONObject.NULL else JSONObject().apply {
                put("upToMessageId", previous.upToMessageId)
                put("compactedMessageCount", previous.compactedMessageCount)
                put("summaryText", previous.summaryText.take(MAX_SUMMARY_CHARS))
                put("updatedAtMillis", previous.updatedAtMillis)
            })
        })
    }.toString()

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun decodeSnapshot(json: JSONObject): ContextCheckpointSnapshot? {
        val id = json.optString("upToMessageId")
        val summary = json.optString("summaryText")
        require(id.isNotBlank() && summary.isNotBlank()) { "Invalid previous context checkpoint." }
        return ContextCheckpointSnapshot(
            upToMessageId = id,
            compactedMessageCount = json.optInt("compactedMessageCount").coerceAtLeast(0),
            summaryText = summary.take(MAX_SUMMARY_CHARS),
            updatedAtMillis = json.optLong("updatedAtMillis")
        )
    }

    private fun decode(raw: String): ConversationContextRecord {
        val root = JSONObject(raw)
        val checkpointJson = root.optJSONObject("checkpoint")
        val checkpoint = checkpointJson?.let { json ->
            val id = json.optString("upToMessageId")
            val summary = json.optString("summaryText")
            require(id.isNotBlank() && summary.isNotBlank()) { "Invalid context checkpoint." }
            val previous = json.optJSONObject("previousCheckpoint")?.let(::decodeSnapshot)
            ContextCheckpoint(
                    upToMessageId = id,
                    compactedMessageCount = json.optInt("compactedMessageCount").coerceAtLeast(0),
                    summaryText = summary.take(MAX_SUMMARY_CHARS),
                    updatedAtMillis = json.optLong("updatedAtMillis"),
                    previousCheckpoint = previous
                )
        }
        return ConversationContextRecord(
            conversationId = root.optString("conversationId"),
            checkpoint = checkpoint,
            lastMeasuredPromptTokens = if (root.isNull("lastMeasuredPromptTokens")) null
                else root.optInt("lastMeasuredPromptTokens").takeIf { it > 0 },
            lastMeasuredMessageId = root.optNullableString("lastMeasuredMessageId"),
            updatedAtMillis = root.optLong("updatedAtMillis")
        )
    }

    private fun saveRecordLocked(record: ConversationContextRecord): Boolean {
        if (record.checkpoint == null && record.lastMeasuredPromptTokens == null) {
            val target = checkpointFile(record.conversationId)
            val temp = File(target.parentFile, target.name + ".tmp")
            val targetDeleted = !target.exists() || target.delete()
            val tempDeleted = !temp.exists() || temp.delete()
            return targetDeleted && tempDeleted
        }
        return runCatching {
            if (!checkpointsDir.exists() && !checkpointsDir.mkdirs()) return@runCatching false
            val target = checkpointFile(record.conversationId)
            val temp = File(target.parentFile, target.name + ".tmp")
            try {
                temp.writeText(encode(record), Charsets.UTF_8)
                if (!temp.renameTo(target)) {
                    target.delete()
                    if (!temp.copyTo(target, overwrite = true).exists()) return@runCatching false
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun loadRecord(conversationId: String): ConversationContextRecord? = synchronized(lock) {
        runCatching {
            val file = checkpointFile(conversationId)
            if (!file.isFile) null else decode(file.readText(Charsets.UTF_8))
                .takeIf { it.conversationId == conversationId }
        }.getOrNull()
    }

    fun saveRecord(record: ConversationContextRecord): Boolean = synchronized(lock) {
        saveRecordLocked(record)
    }

    fun saveCheckpoint(
        conversationId: String,
        checkpoint: ContextCheckpoint,
        clearPromptAnchor: Boolean = true
    ): ConversationContextRecord? = synchronized(lock) {
        val existing = loadRecord(conversationId)
        val saved = (existing ?: ConversationContextRecord(conversationId)).copy(
            checkpoint = checkpoint.copy(summaryText = checkpoint.summaryText.take(MAX_SUMMARY_CHARS)),
            lastMeasuredPromptTokens = if (clearPromptAnchor) null else existing?.lastMeasuredPromptTokens,
            lastMeasuredMessageId = if (clearPromptAnchor) null else existing?.lastMeasuredMessageId,
            updatedAtMillis = clock()
        )
        if (saveRecordLocked(saved)) saved else null
    }

    fun recordPromptTokenAnchor(
        conversationId: String,
        promptTokenCount: Int,
        lastMeasuredMessageId: String
    ): ConversationContextRecord? = synchronized(lock) {
        if (promptTokenCount <= 0 || lastMeasuredMessageId.isBlank()) return@synchronized null
        val existing = loadRecord(conversationId) ?: ConversationContextRecord(conversationId)
        val saved = existing.copy(
            lastMeasuredPromptTokens = promptTokenCount,
            lastMeasuredMessageId = lastMeasuredMessageId,
            updatedAtMillis = clock()
        )
        if (saveRecordLocked(saved)) saved else null
    }

    fun undoCheckpoint(conversationId: String): ConversationContextRecord? = synchronized(lock) {
        val existing = loadRecord(conversationId) ?: return@synchronized null
        val active = existing.checkpoint ?: return@synchronized existing
        val restored = active.previousCheckpoint?.let { previous ->
            ContextCheckpoint(
                upToMessageId = previous.upToMessageId,
                compactedMessageCount = previous.compactedMessageCount,
                summaryText = previous.summaryText,
                updatedAtMillis = previous.updatedAtMillis,
                previousCheckpoint = null
            )
        }
        val updated = existing.copy(
            checkpoint = restored,
            lastMeasuredPromptTokens = null,
            lastMeasuredMessageId = null,
            updatedAtMillis = clock()
        )
        if (saveRecordLocked(updated)) updated.takeIf {
            it.checkpoint != null || it.lastMeasuredPromptTokens != null
        } else null
    }

    fun deleteCheckpointForConversation(conversationId: String): Boolean = synchronized(lock) {
        val target = checkpointFile(conversationId)
        val temp = File(target.parentFile, target.name + ".tmp")
        ( !target.exists() || target.delete()) && (!temp.exists() || temp.delete())
    }

    fun cleanupOrphanedCheckpoints(
        validConversationIds: Set<String>,
        validMessageIds: Set<String>,
        maxFiles: Int = 150,
        staleTmpAgeMillis: Long = 300_000L
    ): Int = synchronized(lock) {
        var deleted = 0
        val files = checkpointsDir.listFiles()?.toList().orEmpty()
        files.filter { it.isFile && it.name.endsWith(".tmp") &&
            clock() - it.lastModified() >= staleTmpAgeMillis
        }.forEach { if (it.delete()) deleted++ }

        val jsonFiles = checkpointsDir.listFiles()?.filter {
            it.isFile && it.name.startsWith("checkpoint_") && it.name.endsWith(".json")
        }.orEmpty()
        val valid = mutableListOf<Pair<File, ConversationContextRecord>>()
        jsonFiles.forEach { file ->
            val record = runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()
            if (record == null || record.conversationId !in validConversationIds) {
                if (file.delete()) deleted++
            } else {
                var checkpoint = record.checkpoint
                if (checkpoint != null && validMessageIds.isNotEmpty() &&
                    checkpoint.upToMessageId !in validMessageIds
                ) {
                    val previous = checkpoint.previousCheckpoint
                    checkpoint = if (previous != null && previous.upToMessageId in validMessageIds) {
                        ContextCheckpoint(
                            previous.upToMessageId, previous.compactedMessageCount,
                            previous.summaryText, previous.updatedAtMillis
                        )
                    } else null
                }
                val repaired = record.copy(
                    checkpoint = checkpoint,
                    lastMeasuredPromptTokens = record.lastMeasuredPromptTokens.takeIf {
                        checkpoint == record.checkpoint &&
                            record.lastMeasuredMessageId?.let { it in validMessageIds } == true
                    },
                    lastMeasuredMessageId = record.lastMeasuredMessageId.takeIf {
                        checkpoint == record.checkpoint && it?.let { id -> id in validMessageIds } == true
                    }
                )
                if (repaired.checkpoint == null && repaired.lastMeasuredPromptTokens == null) {
                    if (file.delete()) deleted++
                } else if (repaired != record) {
                    if (saveRecordLocked(repaired)) valid += file to repaired
                    else valid += file to record
                } else valid += file to record
            }
        }
        val remaining = valid.map { it.first }.filter { it.exists() }.sortedBy { it.lastModified() }
        val excess = (remaining.size - maxFiles.coerceAtLeast(0)).coerceAtLeast(0)
        remaining.take(excess).forEach { if (it.delete()) deleted++ }
        deleted
    }

    private companion object {
        const val MAX_SUMMARY_CHARS = 24_000
    }
}
