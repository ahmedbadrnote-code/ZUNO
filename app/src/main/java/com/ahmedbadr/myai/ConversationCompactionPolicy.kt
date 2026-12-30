package com.ahmedbadr.myai

internal const val MIN_MESSAGES_TO_SUMMARIZE = 2
internal const val DEFAULT_MAX_COMPACTION_TRANSCRIPT_CHARS = 60_000
internal const val COMPACTION_ACK_MESSAGE = "Context loaded — ready to continue."

internal enum class BranchTitleKind { BRANCH, COMPACT }

internal data class CompactionSourceMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val modelId: String?,
    val status: String,
    val attachmentTags: List<String> = emptyList(),
    val attachmentsJson: String? = null,
    val generationSettingsJson: String? = null
)

internal data class CompactionPlan(
    val canCompact: Boolean,
    val messagesToSummarize: List<CompactionSourceMessage>,
    val preservedVerbatimMessages: List<CompactionSourceMessage>,
    val reasonIfUnavailable: String? = null
)

internal data class CompactedMessageBlueprint(
    val role: String,
    val content: String,
    val createdAt: Long,
    val modelId: String?,
    val status: String,
    val sourceMessageId: String? = null,
    val attachmentsJson: String? = null,
    val generationSettingsJson: String? = null
)

internal data class CompactionModelOption(
    val modelId: String,
    val tpmLimit: Int,
    val rpdLimit: Int
)

internal data class CompactionSavingsEstimate(
    val beforeTokens: Int,
    val afterTokens: Int,
    val savedTokens: Int,
    val savedPercent: Int
)

internal fun planConversationCompaction(
    prefixMessages: List<CompactionSourceMessage>,
    keepRecentVerbatim: Boolean,
    maxRecentPairs: Int = 1
): CompactionPlan {
    if (prefixMessages.size < MIN_MESSAGES_TO_SUMMARIZE) {
        return CompactionPlan(
            canCompact = false,
            messagesToSummarize = emptyList<CompactionSourceMessage>(),
            preservedVerbatimMessages = emptyList<CompactionSourceMessage>(),
            reasonIfUnavailable = "At least 2 messages are required to summarize and compact."
        )
    }

    var splitIndex = prefixMessages.size
    var pairsTaken = 0
    if (keepRecentVerbatim && maxRecentPairs > 0) {
        while (pairsTaken < maxRecentPairs && splitIndex - 2 >= MIN_MESSAGES_TO_SUMMARIZE) {
            val user = prefixMessages[splitIndex - 2]
            val assistant = prefixMessages[splitIndex - 1]
            val isUser = user.role == "user"
            val isAssistant = assistant.role == "model" || assistant.role == "assistant"
            if (!isUser || !isAssistant) break
            splitIndex -= 2
            pairsTaken++
        }
    }

    return CompactionPlan(
        canCompact = true,
        messagesToSummarize = prefixMessages.take(splitIndex),
        preservedVerbatimMessages = prefixMessages.drop(splitIndex)
    )
}

internal fun buildCompactionTranscript(
    messagesToSummarize: List<CompactionSourceMessage>,
    maxChars: Int = DEFAULT_MAX_COMPACTION_TRANSCRIPT_CHARS
): String {
    val formatted = messagesToSummarize.joinToString("\n\n") { message ->
        val speaker = if (message.role == "user") "User" else "Assistant"
        val attachments = message.attachmentTags.map { tag ->
            val cleanTag = tag.trim()
            if (cleanTag.startsWith("[") && cleanTag.endsWith("]")) cleanTag else "[$cleanTag]"
        }
        (listOf("$speaker:\n${message.content}") + attachments).joinToString("\n")
    }
    val effectiveMaxChars = maxChars.coerceAtLeast(256)
    if (formatted.length <= effectiveMaxChars) return formatted

    val marker = "\n\n[... earlier middle messages omitted for length ...]\n\n"
    val available = (effectiveMaxChars - marker.length).coerceAtLeast(0)
    val headBudget = available * 25 / 100
    val tailBudget = available - headBudget
    return formatted.take(headBudget).trimEnd() + marker + formatted.takeLast(tailBudget).trimStart()
}

internal fun buildCompactionPrompt(transcript: String): String = """
You are preparing a context handoff for a continuing conversation.

Write the handoff summary in the exact same primary language used by the user in this conversation (for example, Arabic when the conversation is in Arabic, or English when it is in English). Preserve technical identifiers, filenames, commands, and code symbols verbatim.

Output ONLY the compact structured handoff brief. Do not include a greeting or preamble such as "Here is the summary". Use these sections:
- Goal & Context
- Key Decisions & Constraints
- Important Facts / Code / Files
- Current State & Next Steps

Keep it concise (approximately 8–15 compact bullet points). Do not invent facts that are not present in the transcript.

CONVERSATION TRANSCRIPT (source material):
--- BEGIN TRANSCRIPT ---
$transcript
--- END TRANSCRIPT ---
""".trimIndent()

internal fun wrapCompactedSummaryMessage(rawSummary: String, summarizedMessageCount: Int): String {
    val summary = rawSummary.trim()
    require(summary.isNotBlank()) { "Summary cannot be empty." }
    return if (summary.startsWith("[Compacted Context")) {
        summary
    } else {
        "[Compacted Context · Summarized $summarizedMessageCount earlier messages]\n\n$summary"
    }
}

internal fun buildCompactedMessageBlueprints(
    summaryText: String,
    summarizedMessageCount: Int,
    preservedVerbatimMessages: List<CompactionSourceMessage>,
    activeModelId: String?,
    baseTimestampMillis: Long
): List<CompactedMessageBlueprint> {
    val blueprints = mutableListOf(
        CompactedMessageBlueprint(
            role = "user",
            content = wrapCompactedSummaryMessage(summaryText, summarizedMessageCount),
            createdAt = baseTimestampMillis,
            modelId = activeModelId,
            status = "complete",
            sourceMessageId = null,
            attachmentsJson = null,
            generationSettingsJson = null
        ),
        CompactedMessageBlueprint(
            role = "model",
            content = COMPACTION_ACK_MESSAGE,
            createdAt = baseTimestampMillis + 1L,
            modelId = activeModelId,
            status = "complete",
            sourceMessageId = null,
            attachmentsJson = null,
            generationSettingsJson = null
        )
    )
    preservedVerbatimMessages.forEachIndexed { index, message ->
        blueprints += CompactedMessageBlueprint(
            role = if (message.role == "user") "user" else "model",
            content = message.content,
            createdAt = baseTimestampMillis + 2L + index.toLong(),
            modelId = message.modelId ?: activeModelId,
            status = message.status,
            sourceMessageId = message.id,
            attachmentsJson = message.attachmentsJson,
            generationSettingsJson = message.generationSettingsJson
        )
    }
    return blueprints
}

internal fun buildUniqueBranchTitle(
    originalTitle: String,
    kind: BranchTitleKind,
    existingTitles: Collection<String> = emptyList(),
    maxLength: Int = 500
): String {
    val suffixPattern = Regex("""\s*\((?:Branch|Compact)(?:\s+\d+)?\)$""", RegexOption.IGNORE_CASE)
    var base = originalTitle.trim()
    while (true) {
        val stripped = base.replace(suffixPattern, "").trimEnd()
        if (stripped == base) break
        base = stripped
    }
    if (base.isBlank()) base = "New conversation"

    val label = if (kind == BranchTitleKind.BRANCH) "Branch" else "Compact"
    val normalizedExisting = existingTitles.map { it.trim().lowercase() }.toSet()
    var index = 1
    while (true) {
        val suffix = if (index == 1) " ($label)" else " ($label $index)"
        val availableBaseLength = (maxLength - suffix.length).coerceAtLeast(1)
        val candidate = base.take(availableBaseLength).trimEnd() + suffix
        if (candidate.lowercase() !in normalizedExisting) return candidate
        index++
    }
}

internal fun selectRecommendedCompactionModelId(
    activeModelId: String,
    candidates: List<CompactionModelOption>
): String {
    val workhorseCandidates = candidates.filter { it.tpmLimit >= 100_000 && it.rpdLimit >= 100 }
    if (workhorseCandidates.any { it.modelId == activeModelId }) return activeModelId
    if (workhorseCandidates.isNotEmpty()) {
        return workhorseCandidates.maxWithOrNull(
            compareBy<CompactionModelOption> { it.rpdLimit }.thenBy { it.tpmLimit }
        )!!.modelId
    }
    return candidates.maxByOrNull { it.tpmLimit }?.modelId ?: activeModelId
}

internal fun shouldSuggestCompaction(
    messageCount: Int,
    estimatedOrVerifiedTokens: Int,
    modelTpmLimit: Int
): Boolean {
    if (messageCount < 4) return false
    return messageCount >= 10 ||
        (modelTpmLimit > 0 && estimatedOrVerifiedTokens >= modelTpmLimit * 40L / 100L) ||
        estimatedOrVerifiedTokens >= 8_000
}

internal fun estimateTextTokens(text: String): Int =
    if (text.isBlank()) 0 else ((text.trim().length + 3) / 4).coerceAtLeast(1)

internal fun estimateCompactionSavings(beforeTokens: Int, afterTokens: Int): CompactionSavingsEstimate {
    val safeBefore = beforeTokens.coerceAtLeast(0)
    val safeAfter = afterTokens.coerceAtLeast(0)
    val saved = (safeBefore - safeAfter).coerceAtLeast(0)
    val percent = if (safeBefore <= 0) 0 else ((saved * 100L) / safeBefore).toInt().coerceIn(0, 99)
    return CompactionSavingsEstimate(safeBefore, safeAfter, saved, percent)
}
