package com.ahmedbadr.myai.gemini

/**
 * Builds a bounded, newest-first-prioritized suffix for a model request.
 *
 * This is deliberately local: it does not make an extra countTokens API call
 * for every message. The estimate is conservative for multilingual text and
 * reserves room for output, system instructions, and non-text request overhead.
 */
internal fun selectGeminiTextContext(
    turns: List<GeminiTurn>,
    maxInputTokens: Int,
    maxOutputTokens: Int,
    systemInstruction: String = "",
    reserveRatio: Double = 0.10,
    imageTokenReserve: Int = 1_024
): List<GeminiTurn> {
    require(maxInputTokens > 0) { "Model input-token limit must be positive." }
    require(maxOutputTokens > 0) { "Model output-token limit must be positive." }
    require(reserveRatio in 0.0..0.5) { "Context reserve ratio is invalid." }
    require(imageTokenReserve >= 0) { "Image token reserve cannot be negative." }
    require(turns.isNotEmpty()) { "Conversation has no messages." }

    val safetyReserve = (maxInputTokens * reserveRatio).toInt()
    val systemTokens = estimateGeminiTextTokens(systemInstruction)
    val budget = maxInputTokens - maxOutputTokens - safetyReserve - systemTokens
    require(budget > 0) {
        "The selected output limit and system instruction leave no room for conversation context."
    }

    fun cost(turn: GeminiTurn): Int {
        val imageCost = turn.images.size.toLong() * imageTokenReserve
        return (estimateGeminiTextTokens(turn.text).toLong() + imageCost)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    val selected = ArrayDeque<GeminiTurn>()
    var used = 0L
    for (turn in turns.asReversed()) {
        val turnCost = cost(turn)
        if (turnCost > budget && selected.isEmpty()) {
            throw IllegalArgumentException(
                "The latest message exceeds the safe context budget. Shorten it or reduce its image attachments."
            )
        }
        if (used + turnCost > budget) break
        selected.addFirst(turn)
        used += turnCost
    }

    // Avoid sending an orphaned assistant turn as the first item in a trimmed context.
    while (selected.isNotEmpty() && selected.first().role.equals("model", ignoreCase = true)) {
        selected.removeFirst()
    }
    require(selected.isNotEmpty()) {
        "The latest user message does not fit in the safe context budget."
    }
    return selected.toList()
}

/**
 * A deliberately conservative heuristic: roughly one token per two Unicode
 * code points. It avoids network calls and tends to overestimate Arabic text.
 */
internal fun estimateGeminiTextTokens(text: String): Int {
    if (text.isEmpty()) return 0
    val codePoints = text.codePointCount(0, text.length)
    return ((codePoints.toLong() + 1L) / 2L)
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
