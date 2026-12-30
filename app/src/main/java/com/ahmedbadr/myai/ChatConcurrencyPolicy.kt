package com.ahmedbadr.myai

import java.util.concurrent.atomic.AtomicLong

/**
 * Provides monotonically increasing ownership tokens for single-flight operations.
 *
 * Starting or invalidating an operation makes every previously issued token stale.
 */
internal class MonotonicOperationGuard {
    private val sequence = AtomicLong(0L)

    fun begin(): Long = sequence.incrementAndGet()

    fun invalidate(): Long = sequence.incrementAndGet()

    fun current(): Long = sequence.get()

    fun isCurrent(operationId: Long): Boolean = operationId == sequence.get()
}

internal fun canStartSendDraft(
    hasAccount: Boolean,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isForking: Boolean,
    hasTextOrAttachments: Boolean,
    isSwarmRunning: Boolean = false
): Boolean =
    hasAccount && !isSending && !isPreparingSend && !isForking &&
        hasTextOrAttachments && !isSwarmRunning

internal fun canStartFork(
    selectedConversationId: String?,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isForking: Boolean,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean,
    backupBusy: Boolean = false,
    isLiveTranscriptionActiveOrConnecting: Boolean = false,
    isCompacting: Boolean = false,
    isSwarmRunning: Boolean = false
): Boolean =
    selectedConversationId != null &&
        !isSending &&
        !isPreparingSend &&
        !isForking &&
        !isTranscribing &&
        !isAnalyzingAudio &&
        !isLiveVoiceActiveOrConnecting &&
        !backupBusy &&
        !isLiveTranscriptionActiveOrConnecting &&
        !isCompacting &&
        !isSwarmRunning

internal fun canStartSwarm(
    hasAccount: Boolean,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isForking: Boolean,
    isCompacting: Boolean,
    backupBusy: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isAnalyzingAudio: Boolean,
    isSwarmRunning: Boolean
): Boolean =
    hasAccount &&
        !isSending &&
        !isPreparingSend &&
        !isForking &&
        !isCompacting &&
        !backupBusy &&
        !isLiveVoiceActiveOrConnecting &&
        !isLiveTranscriptionActiveOrConnecting &&
        !isAnalyzingAudio &&
        !isSwarmRunning

internal fun canToggleWorkspaceWorld(
    isSending: Boolean,
    isPreparingSend: Boolean,
    isSwarmRunning: Boolean,
    isForking: Boolean,
    isCompacting: Boolean,
    backupBusy: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isAnalyzingAudio: Boolean = false
): Boolean =
    !isSending &&
        !isPreparingSend &&
        !isSwarmRunning &&
        !isForking &&
        !isCompacting &&
        !backupBusy &&
        !isLiveVoiceActiveOrConnecting &&
        !isLiveTranscriptionActiveOrConnecting &&
        !isAnalyzingAudio

internal fun <T> filterItemsForConversation(
    selectedConversationId: String?,
    emittedItems: List<T>,
    conversationIdOf: (T) -> String
): List<T> {
    if (selectedConversationId == null || emittedItems.isEmpty()) return emptyList()
    if (emittedItems.all { conversationIdOf(it) == selectedConversationId }) return emittedItems
    return emittedItems.filter { conversationIdOf(it) == selectedConversationId }
}

internal fun shouldCancelGenerationOnConversationDelete(
    deletingConversationId: String,
    selectedConversationId: String?,
    activeRetryConversationId: String?
): Boolean =
    deletingConversationId == selectedConversationId ||
        deletingConversationId == activeRetryConversationId

internal fun shouldResetActiveChatUiOnConversationDelete(
    deletingConversationId: String,
    selectedConversationId: String?
): Boolean = deletingConversationId == selectedConversationId

internal fun nextAutoFollowAfterScrollEvent(
    currentAutoFollow: Boolean,
    isUserDragging: Boolean,
    isScrollInProgress: Boolean,
    isAwayFromBottom: Boolean
): Boolean = when {
    isUserDragging -> false
    !isScrollInProgress && !isAwayFromBottom -> true
    else -> currentAutoFollow
}
