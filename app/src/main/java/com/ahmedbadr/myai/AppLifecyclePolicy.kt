package com.ahmedbadr.myai

internal data class AccountHydrationUiState(
    val isHydrated: Boolean,
    val effectiveSelectedAccountId: String?,
    val shouldShowNoAccountPrompt: Boolean,
    val shouldShowNoApiKeyWarning: Boolean,
    val shouldPersistSelectedAccountId: Boolean
)

internal fun resolveAccountHydrationUiState(
    persistedAccountId: String?,
    loadedAccountIds: List<String>?,
    defaultAccountId: String?,
    currentSelectedAccountId: String?
): AccountHydrationUiState {
    if (loadedAccountIds == null) {
        return AccountHydrationUiState(
            isHydrated = false,
            effectiveSelectedAccountId = currentSelectedAccountId ?: persistedAccountId,
            shouldShowNoAccountPrompt = false,
            shouldShowNoApiKeyWarning = false,
            shouldPersistSelectedAccountId = false
        )
    }

    val effectiveId = when {
        currentSelectedAccountId != null && currentSelectedAccountId in loadedAccountIds ->
            currentSelectedAccountId
        defaultAccountId != null && defaultAccountId in loadedAccountIds -> defaultAccountId
        else -> loadedAccountIds.firstOrNull()
    }
    val noAccounts = loadedAccountIds.isEmpty()
    return AccountHydrationUiState(
        isHydrated = true,
        effectiveSelectedAccountId = effectiveId,
        shouldShowNoAccountPrompt = noAccounts,
        shouldShowNoApiKeyWarning = noAccounts || effectiveId == null,
        shouldPersistSelectedAccountId = effectiveId != persistedAccountId
    )
}

internal data class ProcessDeathReconciliation(
    val shouldClearDraft: Boolean,
    val shouldResetInChatSearch: Boolean
)

internal fun resolveProcessDeathReconciliation(
    selectedConversationId: String?,
    editingMessageId: String?,
    savedDraftWasEditing: Boolean,
    inChatSearchOpen: Boolean,
    inChatSearchQuery: String
): ProcessDeathReconciliation = ProcessDeathReconciliation(
    shouldClearDraft = savedDraftWasEditing && editingMessageId == null,
    shouldResetInChatSearch = selectedConversationId == null &&
        (inChatSearchOpen || inChatSearchQuery.isNotEmpty())
)

internal enum class IncomingShareBlockReason {
    ACTIVE_TASK,
    EDITING_MESSAGE
}

internal fun incomingShareBlockReason(
    isSending: Boolean,
    isPreparingSend: Boolean,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean,
    isEditingMessage: Boolean
): IncomingShareBlockReason? {
    if (
        isSending || isPreparingSend || isTranscribing || isAnalyzingAudio ||
        isLiveTranscriptionActiveOrConnecting || isLiveVoiceActiveOrConnecting
    ) {
        return IncomingShareBlockReason.ACTIVE_TASK
    }
    return if (isEditingMessage) IncomingShareBlockReason.EDITING_MESSAGE else null
}

internal fun incomingShareBlockMessage(reason: IncomingShareBlockReason): String =
    when (reason) {
        IncomingShareBlockReason.ACTIVE_TASK ->
            "Finish or stop the current task before sharing into ZUNO."
        IncomingShareBlockReason.EDITING_MESSAGE ->
            "Finish or cancel editing the current message before sharing into ZUNO."
    }

internal fun shouldConsumeIncomingShare(wasCancelled: Boolean): Boolean = !wasCancelled
