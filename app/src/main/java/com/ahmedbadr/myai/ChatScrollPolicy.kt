package com.ahmedbadr.myai

/**
 * Returns whether the idle, unselected, empty-chat welcome state should be visible.
 *
 * Sending the first message suppresses the welcome item immediately, before the
 * first streaming token arrives, so it cannot overlap the streaming item.
 */
internal fun shouldShowWelcomeEmptyState(
    messageCount: Int,
    selectedConversationId: String? = null,
    streamingText: String,
    isSending: Boolean,
    isSwarmRunning: Boolean = false
): Boolean {
    return messageCount == 0 &&
        streamingText.isEmpty() &&
        !isSending &&
        !isSwarmRunning
}

internal fun shouldShowTopBarNewChatAction(
    messageCount: Int,
    streamingText: String = "",
    isSending: Boolean = false,
    isSwarmRunning: Boolean = false
): Boolean = !shouldShowWelcomeEmptyState(
    messageCount = messageCount,
    streamingText = streamingText,
    isSending = isSending,
    isSwarmRunning = isSwarmRunning
)

/** Returns the total number of items represented by the chat LazyColumn. */
internal fun chatTotalLazyItemCount(
    messageCount: Int,
    showWelcome: Boolean,
    showStreaming: Boolean,
    hasCompactionDivider: Boolean = false
): Int {
    return (if (showWelcome) 1 else 0) +
        messageCount.coerceAtLeast(0) +
        (if (showStreaming) 1 else 0) +
        (if (hasCompactionDivider) 1 else 0)
}

/** Resolves the index of the final chat item, or null when the list is empty. */
internal fun resolveChatBottomItemIndex(
    messageCount: Int,
    showWelcome: Boolean,
    showStreaming: Boolean,
    hasCompactionDivider: Boolean = false
): Int? {
    val total = chatTotalLazyItemCount(
        messageCount = messageCount,
        showWelcome = showWelcome,
        showStreaming = showStreaming,
        hasCompactionDivider = hasCompactionDivider
    )
    return if (total > 0) total - 1 else null
}

/** Resolves a message's LazyColumn index, accounting for welcome and divider items. */
internal fun resolveMessageLazyItemIndex(
    messageIndex: Int,
    showWelcome: Boolean = false,
    compactionDividerAfterMessageIndex: Int? = null
): Int {
    if (messageIndex < 0) return -1
    val welcomeOffset = if (showWelcome) 1 else 0
    val dividerOffset = if (compactionDividerAfterMessageIndex != null &&
        compactionDividerAfterMessageIndex >= 0 && messageIndex > compactionDividerAfterMessageIndex
    ) 1 else 0
    return welcomeOffset + messageIndex + dividerOffset
}

/** Determines whether streaming should keep following the chat's bottom edge. */
internal fun shouldAutoFollowStreaming(
    isStreamingOrSending: Boolean,
    autoFollowEnabled: Boolean,
    inChatSearchOpen: Boolean,
    hasPendingJump: Boolean,
    hasHighlightedMessage: Boolean
): Boolean {
    return isStreamingOrSending &&
        autoFollowEnabled &&
        !inChatSearchOpen &&
        !hasPendingJump &&
        !hasHighlightedMessage
}

/**
 * Determines whether the floating jump-to-bottom affordance should be visible.
 *
 * Overflow is considered only when the final item is the last visible item. This
 * also supports long final replies while avoiding flicker from tiny overflows.
 */
internal fun shouldShowJumpToBottomButton(
    totalItemCount: Int,
    canScrollForward: Boolean,
    lastVisibleItemIndex: Int?,
    lastItemOverflowPx: Int = 0,
    minOverflowPx: Int = 140
): Boolean {
    if (totalItemCount <= 0 || !canScrollForward || lastVisibleItemIndex == null) {
        return false
    }
    if (lastVisibleItemIndex < totalItemCount - 1) {
        return true
    }
    return lastItemOverflowPx >= minOverflowPx.coerceAtLeast(0)
}

/** Returns the adaptive Markdown render throttle for the current streaming length. */
internal fun streamingMarkdownThrottleMillis(textLength: Int): Long {
    return when {
        textLength < 400 -> 0L
        textLength <= 2_000 -> 60L
        else -> 110L
    }
}


internal enum class ComposerPrimaryActionMode {
    STOP,
    SEND,
    JUMP_TO_BOTTOM,
    MIC,
    DISABLED
}

internal fun resolveComposerPrimaryActionMode(
    isStopActionActive: Boolean,
    canSubmit: Boolean,
    showJumpToBottom: Boolean,
    showWelcome: Boolean,
    isSending: Boolean,
    isSwarmRunning: Boolean,
    isEditing: Boolean,
    hasDraftText: Boolean,
    hasStagedAttachments: Boolean,
    canStartMic: Boolean = false
): ComposerPrimaryActionMode {
    return when {
        isStopActionActive -> ComposerPrimaryActionMode.STOP
        canSubmit -> ComposerPrimaryActionMode.SEND
        showJumpToBottom && !showWelcome && !isSending && !isSwarmRunning &&
            !isEditing && !hasDraftText && !hasStagedAttachments ->
            ComposerPrimaryActionMode.JUMP_TO_BOTTOM
        canStartMic && !isSending && !isSwarmRunning && !isEditing &&
            !hasDraftText && !hasStagedAttachments -> ComposerPrimaryActionMode.MIC
        else -> ComposerPrimaryActionMode.DISABLED
    }
}
