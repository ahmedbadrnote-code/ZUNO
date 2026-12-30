package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import java.util.Locale
import org.json.JSONArray

enum class TokenBudgetSeverity { NORMAL, WARNING, CRITICAL }

data class PreFlightTokenState(
    val tokenCount: Int,
    val ceilingTokens: Int,
    val ceilingLabel: String,
    val isVerified: Boolean = false,
    val includesLargeFileEstimate: Boolean = false,
    val isVerifying: Boolean = false,
    val errorMessage: String? = null
) {
    val usageRatio: Float
        get() = if (ceilingTokens <= 0) 0f
        else (tokenCount.toFloat() / ceilingTokens.toFloat()).coerceIn(0f, 1f)

    val percentInt: Int
        get() = (usageRatio * 100f).toInt().coerceIn(0, 100)

    val severity: TokenBudgetSeverity
        get() = when {
            usageRatio >= 0.90f -> TokenBudgetSeverity.CRITICAL
            usageRatio >= 0.65f -> TokenBudgetSeverity.WARNING
            else -> TokenBudgetSeverity.NORMAL
        }
}

fun resolveTokenCeiling(capability: ModelCapability): Pair<Int, String> =
    if (capability.tokensPerMinute != null &&
        capability.tokensPerMinute > 0 &&
        capability.tokensPerMinute < capability.maxInputTokens
    ) capability.tokensPerMinute to "TPM"
    else capability.maxInputTokens to "ctx"

fun estimateDocumentTokens(document: StoredGeminiDocument): Int =
    if (document.category == DocumentAttachmentCategory.TEXT) {
        ((document.sizeBytes + 1L) / 2L).coerceIn(1L, 100_000L).toInt()
    } else {
        (document.sizeBytes / 256L).coerceIn(512L, 60_000L).toInt()
    }

fun estimatePreFlightTokens(
    messages: List<MessageEntity>,
    draft: String,
    systemInstruction: String,
    stagedImageCount: Int,
    stagedDocuments: List<StoredGeminiDocument>,
    capability: ModelCapability
): PreFlightTokenState {
    var total = if (capability.supportsSystemInstruction) {
        estimateGeminiTextTokens(systemInstruction).toLong()
    } else 0L

    messages.forEach { message ->
        total += estimateGeminiTextTokens(message.content).toLong()
        val attachmentsJson = message.attachmentsJson
        if (!attachmentsJson.isNullOrBlank()) {
            runCatching {
                val documents = GeminiDocumentAttachmentStore.decodeDocumentMetadata(attachmentsJson)
                total += documents.sumOf { estimateDocumentTokens(it).toLong() }
                val entries = JSONArray(attachmentsJson)
                val imageCount = (0 until entries.length()).count { index ->
                    val item = entries.optJSONObject(index)
                    item != null && item.optString("kind") != "document"
                }
                total += imageCount.toLong() * 1_024L
            }
        }
    }

    total += estimateGeminiTextTokens(draft).toLong()
    total += stagedImageCount.coerceAtLeast(0).toLong() * 1_024L
    total += stagedDocuments.sumOf { estimateDocumentTokens(it).toLong() }
    val (ceiling, label) = resolveTokenCeiling(capability)
    return PreFlightTokenState(
        tokenCount = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        ceilingTokens = ceiling,
        ceilingLabel = label,
        isVerified = false
    )
}

fun formatCompactTokenCount(tokens: Int): String {
    if (tokens <= 0) return "0"
    if (tokens < 1_000) return tokens.toString()
    if (tokens < 1_000_000) {
        if (tokens >= 100_000 || tokens % 1_000 == 0) return "${tokens / 1_000}K"
        return String.format(Locale.US, "%.1fK", tokens / 1_000.0).removeSuffix(".0K") + "K".takeIf {
            String.format(Locale.US, "%.1fK", tokens / 1_000.0).endsWith(".0K")
        }.orEmpty()
    }
    if (tokens % 1_000_000 < 50_000) return "${tokens / 1_000_000}M"
    return String.format(Locale.US, "%.1fM", tokens / 1_000_000.0).removeSuffix(".0M")
}
