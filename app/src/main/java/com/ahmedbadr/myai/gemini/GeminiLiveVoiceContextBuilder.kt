package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import java.util.ArrayDeque

data class LiveVoiceContextHandoff(
    val contextText: String = "",
    val includedMessageCount: Int = 0,
    val totalChars: Int = 0
) {
    val hasContext: Boolean
        get() = contextText.isNotBlank() && includedMessageCount > 0
}

object GeminiLiveVoiceContextBuilder {
    const val MAX_CONTEXT_CHARS = 4_000
    const val MAX_MESSAGES = 12
    const val MAX_CHARS_PER_MESSAGE = 800

    const val BASE_SYSTEM_INSTRUCTION = "You are a warm, concise, helpful voice assistant. Reply naturally in the language the user is speaking. You MUST reply in the same language the user is speaking: use unmistakable colloquial Egyptian Arabic (ar-EG), with a natural Egyptian accent rather than Modern Standard Arabic, for Arabic; use natural English for English. Switch naturally mid-conversation when the user changes languages. The user is speaking directly to you; ignore unrelated background speech. Do not translate unless asked. Keep spoken replies conversational and reasonably brief."

    fun buildHandoff(
        messages: List<MessageEntity>,
        maxChars: Int = MAX_CONTEXT_CHARS,
        maxMessages: Int = MAX_MESSAGES,
        maxCharsPerMessage: Int = MAX_CHARS_PER_MESSAGE
    ): LiveVoiceContextHandoff {
        require(maxChars > 0)
        require(maxMessages > 0)
        require(maxCharsPerMessage > 0)

        val eligibleMessages = messages.filter { message ->
            message.status.equals("complete", ignoreCase = true) &&
                (message.role.equals("user", ignoreCase = true) ||
                    message.role.equals("model", ignoreCase = true) ||
                    message.role.equals("assistant", ignoreCase = true)) &&
                message.content.isNotBlank()
        }

        val selected = ArrayDeque<String>()
        var usedChars = 0

        for (message in eligibleMessages.asReversed().take(maxMessages)) {
            var normalized = message.content.trim().replace(Regex("\\s+"), " ")
            if (normalized.length > maxCharsPerMessage) {
                normalized = normalized.take((maxCharsPerMessage - 1).coerceAtLeast(1))
                    .trimEnd() + "…"
            }

            val line = "${if (message.role.equals("user", ignoreCase = true)) "User" else "Assistant"}: $normalized"
            val addCost = (if (selected.isEmpty()) 0 else 1) + line.length

            if (usedChars + addCost <= maxChars) {
                selected.addFirst(line)
                usedChars += addCost
            } else if (selected.isEmpty()) {
                selected.addFirst(
                    line.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
                )
                break
            } else {
                break
            }
        }

        val joined = selected.joinToString("\n")
        return LiveVoiceContextHandoff(
            contextText = joined,
            includedMessageCount = selected.size,
            totalChars = joined.length
        )
    }

    fun buildSystemInstruction(
        baseInstruction: String = BASE_SYSTEM_INSTRUCTION,
        chatContext: String? = null
    ): String {
        val trimmed = chatContext?.trim().orEmpty()
        if (trimmed.isBlank()) return baseInstruction

        val safeContext = if (trimmed.length > MAX_CONTEXT_CHARS) {
            trimmed.take((MAX_CONTEXT_CHARS - 1).coerceAtLeast(1)).trimEnd() + "…"
        } else {
            trimmed
        }

        return "$baseInstruction\n\nRecent written conversation context (use this as background continuity so the user does not have to repeat themselves; prioritize the user's current spoken words if anything conflicts):\n$safeContext"
    }
}
