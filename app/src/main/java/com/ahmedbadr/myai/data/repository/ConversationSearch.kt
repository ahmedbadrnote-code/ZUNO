package com.ahmedbadr.myai.data.repository

import com.ahmedbadr.myai.data.local.entity.MessageEntity

data class MessageSearchHit(
    val conversationId: String,
    val conversationTitle: String,
    val messageId: String,
    val role: String,
    val snippet: String,
    val createdAt: Long
)

fun escapeSqlLikeQuery(query: String): String =
    query.replace("!", "!!")
        .replace("%", "!%")
        .replace("_", "!_")

fun buildSqlLikePattern(query: String): String? {
    val trimmed = query.trim()
    if (trimmed.isBlank()) return null
    return "%${escapeSqlLikeQuery(trimmed)}%"
}

fun buildSearchSnippet(content: String, query: String, maxLength: Int = 110): String {
    val normalized = content.replace(Regex("\\s+"), " ").trim()
    if (normalized.isEmpty() || normalized.length <= maxLength) return normalized

    val matchIndex = normalized.indexOf(query.trim(), ignoreCase = true)
    if (matchIndex < 0) return normalized.take(maxLength - 1).trimEnd() + "…"

    val start = (matchIndex - 30).coerceIn(0, normalized.length - maxLength)
    val end = start + maxLength
    return buildString {
        if (start > 0) append("…")
        append(normalized.substring(start, end))
        if (end < normalized.length) append("…")
    }
}

fun findInChatMatchMessageIds(messages: List<MessageEntity>, query: String): List<String> {
    val trimmed = query.trim()
    if (trimmed.isBlank()) return emptyList()
    return messages.filter { it.content.contains(trimmed, ignoreCase = true) }.map { it.id }
}

fun stepSearchMatchIndex(currentIndex: Int, totalMatches: Int, delta: Int): Int {
    if (totalMatches <= 0) return -1
    return ((currentIndex + delta) % totalMatches + totalMatches) % totalMatches
}
