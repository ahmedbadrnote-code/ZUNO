package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.gemini.DocumentAttachmentCategory
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.ModelCapability
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.estimateDocumentTokens
import com.ahmedbadr.myai.gemini.estimateGeminiTextTokens
import org.json.JSONArray

internal val CONTEXT_WORKING_CEILING_OPTIONS = listOf(64_000, 128_000, 200_000)
internal const val DEFAULT_CONTEXT_WORKING_CEILING = 128_000
internal const val AUTO_COMPACT_TRIGGER_RATIO = 0.60f
internal const val AUTO_COMPACT_WARNING_RATIO = 0.55f
internal const val DEFAULT_PINNED_RECENT_MESSAGES = 4
internal const val MAX_PINNED_RECENT_MESSAGES = 6
internal const val ROLLING_CHECKPOINT_ACK_MESSAGE =
    "Understood. I have reviewed the compacted context checkpoint and will continue seamlessly with the same tone, decisions, and technical accuracy."

internal data class EffectiveContextCeiling(
    val effectiveCeilingTokens: Int,
    val selectedWorkingCeiling: Int,
    val modelMaxInputTokens: Int,
    val isTpmConstrained: Boolean,
    val tpmLimit: Int?
)

internal fun sanitizeWorkingCeiling(rawTokens: Int): Int =
    rawTokens.takeIf { it in CONTEXT_WORKING_CEILING_OPTIONS } ?: DEFAULT_CONTEXT_WORKING_CEILING

internal fun resolveEffectiveWorkingCeiling(
    capability: ModelCapability,
    selectedWorkingCeiling: Int = DEFAULT_CONTEXT_WORKING_CEILING
): EffectiveContextCeiling {
    val sanitized = sanitizeWorkingCeiling(selectedWorkingCeiling)
    val modelCap = capability.maxInputTokens.coerceAtLeast(1_024)
    val baseCeiling = minOf(sanitized, modelCap)
    val tpm = capability.tokensPerMinute?.takeIf { it > 0 }
    return if (tpm != null && tpm < baseCeiling) {
        EffectiveContextCeiling(tpm, sanitized, modelCap, true, tpm)
    } else {
        EffectiveContextCeiling(baseCeiling, sanitized, modelCap, false, tpm)
    }
}

internal fun resolveActiveCheckpointBoundaryIndex(
    messages: List<MessageEntity>,
    checkpoint: ContextCheckpoint?
): Int? {
    if (checkpoint == null || checkpoint.upToMessageId.isBlank() || checkpoint.summaryText.isBlank()) return null
    return messages.indexOfFirst { it.id == checkpoint.upToMessageId }.takeIf { it >= 0 }
}

internal data class ContextMeterBreakdown(
    val systemAndAttachmentsTokens: Int,
    val messagesTokens: Int,
    val activeMessageCount: Int,
    val compactedMessageCount: Int,
    val usedTokens: Int,
    val effectiveCeilingTokens: Int,
    val selectedWorkingCeiling: Int,
    val isTpmConstrained: Boolean,
    val tpmLimit: Int?,
    val usedRatio: Float,
    val usedPercent: Int,
    val systemAndAttachmentsFraction: Float,
    val messagesFraction: Float,
    val freeBeforeCompactionTokens: Int,
    val freeBeforeCompactionFraction: Float,
    val compactionBufferTokens: Int,
    val compactionBufferFraction: Float,
    val isApproachingCompaction: Boolean,
    val isOverCompactionThreshold: Boolean,
    val usesMeasuredPromptAnchor: Boolean
)

private data class AttachmentTokenEstimate(val documentTokens: Long, val imageTokens: Long) {
    val total: Long get() = documentTokens + imageTokens
}

private fun estimateMessageAttachmentTokens(message: MessageEntity): AttachmentTokenEstimate {
    val raw = message.attachmentsJson?.takeIf { it.isNotBlank() } ?: return AttachmentTokenEstimate(0L, 0L)
    return runCatching {
        val documents = GeminiDocumentAttachmentStore.decodeDocumentMetadata(raw)
        val documentTokens = documents.sumOf { document ->
            when (document.category) {
                DocumentAttachmentCategory.TEXT,
                DocumentAttachmentCategory.PDF,
                DocumentAttachmentCategory.OFFICE -> estimateDocumentTokens(document).toLong()
            }
        }
        val entries = JSONArray(raw)
        val imageCount = (0 until entries.length()).count { index ->
            val item = entries.optJSONObject(index)
            item != null && item.optString("kind") != "document"
        }
        AttachmentTokenEstimate(documentTokens, imageCount.toLong() * 1_024L)
    }.getOrDefault(AttachmentTokenEstimate(0L, 0L))
}

private fun estimateMessagesAttachmentTokens(messages: List<MessageEntity>): Long =
    messages.sumOf { estimateMessageAttachmentTokens(it).total }

internal fun computeContextMeterBreakdown(
    messages: List<MessageEntity>,
    record: ConversationContextRecord?,
    draft: String,
    systemInstruction: String,
    activeMemoryText: String,
    stagedImageCount: Int,
    stagedDocuments: List<StoredGeminiDocument>,
    capability: ModelCapability,
    selectedWorkingCeiling: Int = DEFAULT_CONTEXT_WORKING_CEILING
): ContextMeterBreakdown {
    val ceiling = resolveEffectiveWorkingCeiling(capability, selectedWorkingCeiling)
    val ceilingTokens = ceiling.effectiveCeilingTokens.coerceAtLeast(1)
    val boundaryIndex = resolveActiveCheckpointBoundaryIndex(messages, record?.checkpoint)
    val activeMessages = if (boundaryIndex != null) messages.drop(boundaryIndex + 1) else messages
    val compactedCount = if (boundaryIndex != null) {
        (record?.checkpoint?.compactedMessageCount ?: (boundaryIndex + 1)).coerceAtLeast(boundaryIndex + 1)
    } else 0

    var systemTokens = if (capability.supportsSystemInstruction) {
        estimateGeminiTextTokens(systemInstruction).toLong()
    } else 0L
    systemTokens += estimateGeminiTextTokens(activeMemoryText.take(5_000)).toLong()
    systemTokens += estimateMessagesAttachmentTokens(activeMessages)
    systemTokens += stagedImageCount.coerceAtLeast(0).toLong() * 1_024L
    systemTokens += stagedDocuments.sumOf { estimateDocumentTokens(it).toLong() }

    var messagesTextTokens = if (boundaryIndex != null && record?.checkpoint != null) {
        estimateGeminiTextTokens(record.checkpoint.summaryText).toLong() +
            activeMessages.sumOf { estimateGeminiTextTokens(it.content).toLong() }
    } else {
        activeMessages.sumOf { estimateGeminiTextTokens(it.content).toLong() }
    }
    messagesTextTokens += estimateGeminiTextTokens(draft).toLong()

    var usesAnchor = false
    var effectiveMessagesTokens = messagesTextTokens
    val measuredTokens = record?.lastMeasuredPromptTokens
    val measuredMessageId = record?.lastMeasuredMessageId
    if (measuredTokens != null && measuredTokens > 0 && !measuredMessageId.isNullOrBlank()) {
        val anchorIndex = messages.indexOfFirst { it.id == measuredMessageId }
        if (anchorIndex >= 0 && (boundaryIndex == null || anchorIndex > boundaryIndex)) {
            val laterMessages = messages.drop(anchorIndex + 1)
            val delta = laterMessages.sumOf { estimateGeminiTextTokens(it.content).toLong() } +
                estimateMessagesAttachmentTokens(laterMessages) +
                estimateGeminiTextTokens(draft).toLong() +
                stagedImageCount.coerceAtLeast(0).toLong() * 1_024L +
                stagedDocuments.sumOf { estimateDocumentTokens(it).toLong() }
            val anchoredTotal = (measuredTokens.toLong() + delta).coerceAtLeast(systemTokens)
            effectiveMessagesTokens = (anchoredTotal - systemTokens).coerceAtLeast(0L)
            usesAnchor = true
        }
    }

    val usedTokens = (systemTokens + effectiveMessagesTokens).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val usedRatio = (usedTokens.toFloat() / ceilingTokens.toFloat()).coerceIn(0f, 1f)
    val usedPercent = (usedRatio * 100f).toInt().coerceIn(0, 100)
    val triggerTokens = (ceilingTokens * AUTO_COMPACT_TRIGGER_RATIO).toInt().coerceAtLeast(1)
    val compactionBufferTokens = (ceilingTokens - triggerTokens).coerceAtLeast(0)
    val compactionBufferFraction = (1f - AUTO_COMPACT_TRIGGER_RATIO).coerceIn(0f, 1f)
    val freeBeforeCompactionTokens = (triggerTokens - usedTokens).coerceAtLeast(0)
    val freeBeforeCompactionFraction =
        (freeBeforeCompactionTokens.toFloat() / ceilingTokens.toFloat()).coerceIn(0f, AUTO_COMPACT_TRIGGER_RATIO)
    val systemFraction = (systemTokens.toFloat() / ceilingTokens.toFloat()).coerceIn(0f, 1f)
    val messagesFraction = (usedRatio - systemFraction).coerceAtLeast(0f)
        .coerceIn(0f, (1f - systemFraction).coerceAtLeast(0f))

    return ContextMeterBreakdown(
        systemAndAttachmentsTokens = systemTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        messagesTokens = effectiveMessagesTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        activeMessageCount = activeMessages.size,
        compactedMessageCount = compactedCount,
        usedTokens = usedTokens,
        effectiveCeilingTokens = ceilingTokens,
        selectedWorkingCeiling = ceiling.selectedWorkingCeiling,
        isTpmConstrained = ceiling.isTpmConstrained,
        tpmLimit = ceiling.tpmLimit,
        usedRatio = usedRatio,
        usedPercent = usedPercent,
        systemAndAttachmentsFraction = systemFraction,
        messagesFraction = messagesFraction,
        freeBeforeCompactionTokens = freeBeforeCompactionTokens,
        freeBeforeCompactionFraction = freeBeforeCompactionFraction,
        compactionBufferTokens = compactionBufferTokens,
        compactionBufferFraction = compactionBufferFraction,
        isApproachingCompaction = usedRatio >= AUTO_COMPACT_WARNING_RATIO,
        isOverCompactionThreshold = usedRatio >= AUTO_COMPACT_TRIGGER_RATIO,
        usesMeasuredPromptAnchor = usesAnchor
    )
}

internal data class RollingCompactionPlan(
    val canCompact: Boolean,
    val previousSummary: String?,
    val newMessagesToCompact: List<CompactionSourceMessage>,
    val preservedRecentTail: List<CompactionSourceMessage>,
    val targetUpToMessageId: String?,
    val totalCompactedMessageCount: Int,
    val reasonIfUnavailable: String? = null
)

internal fun planRollingCompaction(
    messages: List<CompactionSourceMessage>,
    activeCheckpoint: ContextCheckpoint?,
    targetPinnedPairs: Int = 2
): RollingCompactionPlan {
    val complete = messages.filter { it.status == "complete" }
    val previousBoundaryIndex = activeCheckpoint?.upToMessageId?.let { id ->
        complete.indexOfFirst { it.id == id }.takeIf { it >= 0 }
    }
    val uncompactedMessages = if (previousBoundaryIndex != null) {
        complete.drop(previousBoundaryIndex + 1)
    } else complete
    val pairsToKeep = targetPinnedPairs.coerceIn(
        DEFAULT_PINNED_RECENT_MESSAGES / 2,
        MAX_PINNED_RECENT_MESSAGES / 2
    )
    var splitIndex = uncompactedMessages.size
    var pairsTaken = 0
    while (pairsTaken < pairsToKeep && splitIndex - 2 >= 2) {
        val user = uncompactedMessages[splitIndex - 2]
        val assistant = uncompactedMessages[splitIndex - 1]
        if (user.role != "user" || (assistant.role != "model" && assistant.role != "assistant")) break
        splitIndex -= 2
        pairsTaken++
    }

    if (pairsTaken == 0 && uncompactedMessages.size >= 6) {
        val earliestCandidate = (uncompactedMessages.size - MAX_PINNED_RECENT_MESSAGES).coerceAtLeast(2)
        val latestCandidate = uncompactedMessages.size - DEFAULT_PINNED_RECENT_MESSAGES
        val candidate = (latestCandidate downTo earliestCandidate)
            .firstOrNull { uncompactedMessages[it].role == "user" }
        if (candidate != null) splitIndex = candidate
    }

    val toCompact = uncompactedMessages.take(splitIndex)
    val tail = uncompactedMessages.drop(splitIndex)
    if (toCompact.size < 2 || toCompact.isEmpty()) {
        return RollingCompactionPlan(
            canCompact = false,
            previousSummary = activeCheckpoint?.summaryText,
            newMessagesToCompact = emptyList<CompactionSourceMessage>(),
            preservedRecentTail = uncompactedMessages,
            targetUpToMessageId = null,
            totalCompactedMessageCount = previousBoundaryIndex?.plus(1) ?: 0,
            reasonIfUnavailable = "Not enough earlier messages to compact while keeping recent turns intact."
        )
    }
    val totalCompacted = (previousBoundaryIndex?.plus(1) ?: 0) + toCompact.size
    return RollingCompactionPlan(
        canCompact = true,
        previousSummary = activeCheckpoint?.summaryText?.takeIf { previousBoundaryIndex != null },
        newMessagesToCompact = toCompact,
        preservedRecentTail = tail,
        targetUpToMessageId = toCompact.last().id,
        totalCompactedMessageCount = totalCompacted
    )
}

internal fun buildRollingCompactionPrompt(previousSummary: String?, newMessagesTranscript: String): String {
    val rollingInstruction = if (!previousSummary.isNullOrBlank()) {
        """
PREVIOUS CHECKPOINT SUMMARY:
--- BEGIN PREVIOUS CHECKPOINT ---
$previousSummary
--- END PREVIOUS CHECKPOINT ---

Merge the previous checkpoint cleanly with the NEW CONVERSATION TURNS below into one concise updated checkpoint. Retain all still-relevant earlier decisions, rules, technical details, names, filenames, commands, code symbols, and IDs. Do not discard a still-relevant fact merely because it is not repeated in the new turns.
""".trimIndent()
    } else {
        "Create the first checkpoint from the NEW CONVERSATION TURNS below."
    }
    return """
You are preparing a rolling context checkpoint for a continuing conversation.

Write in the same primary language used by the user. Preserve exact user language, filenames, commands, code symbols, technical identifiers, and IDs verbatim. Do not invent facts. Output only the concise checkpoint, with these four sections:
1. Decisions, Rules, Names & IDs
2. Technical & Working Context
3. Tone & Conversation Style
4. Latest Stopping Point

$rollingInstruction

NEW CONVERSATION TURNS:
--- BEGIN NEW TURNS ---
$newMessagesTranscript
--- END NEW TURNS ---
""".trimIndent()
}

internal fun formatRollingCheckpointUserTurn(summaryText: String, compactedMessageCount: Int): String =
    "[Context Checkpoint · $compactedMessageCount earlier messages compacted]\n\n" +
        summaryText.trim()

internal fun invalidateCheckpointForMutation(
    record: ConversationContextRecord?,
    remainingMessages: List<MessageEntity>,
    editedMessageId: String? = null
): ConversationContextRecord? {
    if (record == null) return null
    val remainingIds = remainingMessages.map { it.id }.toSet()
    val checkpoint = record.checkpoint
    var nextCheckpoint = checkpoint
    var checkpointChanged = false
    if (checkpoint != null) {
        val boundaryIndex = remainingMessages.indexOfFirst { it.id == checkpoint.upToMessageId }
        val editedIndex = editedMessageId?.let { id ->
            remainingMessages.indexOfFirst { it.id == id }
        } ?: -1
        val invalid = checkpoint.upToMessageId !in remainingIds ||
            editedMessageId == checkpoint.upToMessageId ||
            (editedMessageId != null && editedIndex >= 0 &&
                boundaryIndex >= 0 && editedIndex <= boundaryIndex)
        if (invalid) {
            val previous = checkpoint.previousCheckpoint
            val previousIndex = previous?.let { prev ->
                remainingMessages.indexOfFirst { it.id == prev.upToMessageId }
            } ?: -1
            nextCheckpoint = if (previous != null && previous.upToMessageId in remainingIds &&
                (editedMessageId == null || editedIndex > previousIndex)
            ) {
                ContextCheckpoint(
                    previous.upToMessageId, previous.compactedMessageCount,
                    previous.summaryText, previous.updatedAtMillis
                )
            } else null
            checkpointChanged = true
        }
    }
    val keepAnchor = !checkpointChanged && editedMessageId == null &&
        record.lastMeasuredMessageId?.let { it in remainingIds } == true &&
        record.lastMeasuredPromptTokens != null && record.lastMeasuredPromptTokens > 0
    val nextMeasuredTokens = record.lastMeasuredPromptTokens.takeIf { keepAnchor }
    val nextMeasuredId = record.lastMeasuredMessageId.takeIf { keepAnchor }
    if (nextCheckpoint == null && nextMeasuredTokens == null) return null
    return record.copy(
        checkpoint = nextCheckpoint,
        lastMeasuredPromptTokens = nextMeasuredTokens,
        lastMeasuredMessageId = nextMeasuredId
    )
}

internal fun remapCheckpointForFork(
    sourceRecord: ConversationContextRecord?,
    sourceMessages: List<MessageEntity>,
    forkedMessages: List<MessageEntity>,
    forkedConversationId: String
): ConversationContextRecord? {
    val checkpoint = sourceRecord?.checkpoint ?: return null
    val boundaryIndex = sourceMessages.indexOfFirst { it.id == checkpoint.upToMessageId }
    if (boundaryIndex !in forkedMessages.indices) return null
    val previous = checkpoint.previousCheckpoint?.let { previousCheckpoint ->
        val previousIndex = sourceMessages.indexOfFirst { it.id == previousCheckpoint.upToMessageId }
        if (previousIndex in forkedMessages.indices) {
            ContextCheckpointSnapshot(
                upToMessageId = forkedMessages[previousIndex].id,
                compactedMessageCount = previousCheckpoint.compactedMessageCount,
                summaryText = previousCheckpoint.summaryText,
                updatedAtMillis = previousCheckpoint.updatedAtMillis
            )
        } else null
    }
    return ConversationContextRecord(
        conversationId = forkedConversationId,
        checkpoint = checkpoint.copy(
            upToMessageId = forkedMessages[boundaryIndex].id,
            previousCheckpoint = previous
        ),
        lastMeasuredPromptTokens = null,
        lastMeasuredMessageId = null,
        updatedAtMillis = sourceRecord.updatedAtMillis
    )
}

internal class AutoCompactionBackoffTracker(
    private val baseDelayMillis: Long = 60_000L,
    private val maxDelayMillis: Long = 600_000L
) {
    private data class FailureState(val failures: Int, val nextAttemptAtMillis: Long)
    private val lock = Any()
    private val states = mutableMapOf<String, FailureState>()

    fun canAttempt(conversationId: String, nowMillis: Long): Boolean = synchronized(lock) {
        val state = states[conversationId] ?: return@synchronized true
        nowMillis >= state.nextAttemptAtMillis
    }

    fun recordFailure(conversationId: String, nowMillis: Long) {
        synchronized(lock) {
            val previousFailures = states[conversationId]?.failures ?: 0
            val failures = (previousFailures + 1).coerceAtMost(62)
            var delay = baseDelayMillis.coerceAtLeast(0L)
            repeat((failures - 1).coerceAtMost(62)) {
                delay = if (delay > maxDelayMillis.coerceAtLeast(0L) / 2L) {
                    maxDelayMillis.coerceAtLeast(0L)
                } else delay * 2L
            }
            delay = delay.coerceAtMost(maxDelayMillis.coerceAtLeast(0L))
            val nextAt = if (Long.MAX_VALUE - nowMillis < delay) Long.MAX_VALUE else nowMillis + delay
            states[conversationId] = FailureState(failures, nextAt)
        }
    }

    fun recordSuccess(conversationId: String) {
        synchronized(lock) {
            states.remove(conversationId)
        }
    }

    fun clear(conversationId: String) {
        synchronized(lock) {
            states.remove(conversationId)
        }
    }
}
