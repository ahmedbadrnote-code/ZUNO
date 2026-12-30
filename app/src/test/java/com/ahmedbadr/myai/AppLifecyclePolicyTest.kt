package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLifecyclePolicyTest {
    @Test
    fun accountHydrationHidesNoAccountAndNoApiKeyWarningsBeforeRoomEmits() {
        val state = resolveAccountHydrationUiState(
            persistedAccountId = null,
            loadedAccountIds = null,
            defaultAccountId = null,
            currentSelectedAccountId = null
        )

        assertFalse(state.isHydrated)
        assertEquals(null, state.effectiveSelectedAccountId)
        assertFalse(state.shouldShowNoAccountPrompt)
        assertFalse(state.shouldShowNoApiKeyWarning)
        assertFalse(state.shouldPersistSelectedAccountId)
    }

    @Test
    fun accountHydrationResolvesEffectiveAccountSynchronouslyAndSkipsRedundantPersist() {
        val existingSelection = resolveAccountHydrationUiState(
            persistedAccountId = "a1",
            loadedAccountIds = listOf("a1", "a2"),
            defaultAccountId = "a2",
            currentSelectedAccountId = "a1"
        )

        assertTrue(existingSelection.isHydrated)
        assertEquals("a1", existingSelection.effectiveSelectedAccountId)
        assertFalse(existingSelection.shouldShowNoAccountPrompt)
        assertFalse(existingSelection.shouldShowNoApiKeyWarning)
        assertFalse(existingSelection.shouldPersistSelectedAccountId)

        val defaultSelection = resolveAccountHydrationUiState(
            persistedAccountId = null,
            loadedAccountIds = listOf("a1", "a2"),
            defaultAccountId = "a2",
            currentSelectedAccountId = null
        )

        assertEquals("a2", defaultSelection.effectiveSelectedAccountId)
        assertFalse(defaultSelection.shouldShowNoApiKeyWarning)
        assertTrue(defaultSelection.shouldPersistSelectedAccountId)
    }

    @Test
    fun accountHydrationShowsEmptyWarningsAtomicallyWhenRoomReturnsEmpty() {
        val state = resolveAccountHydrationUiState(
            persistedAccountId = "stale-account",
            loadedAccountIds = emptyList(),
            defaultAccountId = null,
            currentSelectedAccountId = null
        )

        assertTrue(state.isHydrated)
        assertEquals(null, state.effectiveSelectedAccountId)
        assertTrue(state.shouldShowNoAccountPrompt)
        assertTrue(state.shouldShowNoApiKeyWarning)
        assertTrue(state.shouldPersistSelectedAccountId)
    }

    @Test
    fun processDeathReconciliationClearsOrphanEditDraftAndOrphanSearchButPreservesNormalDraft() {
        val orphanEdit = resolveProcessDeathReconciliation(
            selectedConversationId = null,
            editingMessageId = null,
            savedDraftWasEditing = true,
            inChatSearchOpen = false,
            inChatSearchQuery = ""
        )
        assertTrue(orphanEdit.shouldClearDraft)

        val rotationWithViewModel = resolveProcessDeathReconciliation(
            selectedConversationId = "c1",
            editingMessageId = "m1",
            savedDraftWasEditing = true,
            inChatSearchOpen = false,
            inChatSearchQuery = ""
        )
        assertFalse(rotationWithViewModel.shouldClearDraft)

        val normalDraft = resolveProcessDeathReconciliation(
            selectedConversationId = null,
            editingMessageId = null,
            savedDraftWasEditing = false,
            inChatSearchOpen = false,
            inChatSearchQuery = ""
        )
        assertFalse(normalDraft.shouldClearDraft)

        val orphanSearch = resolveProcessDeathReconciliation(
            selectedConversationId = null,
            editingMessageId = null,
            savedDraftWasEditing = false,
            inChatSearchOpen = true,
            inChatSearchQuery = ""
        )
        assertTrue(orphanSearch.shouldResetInChatSearch)

        val searchInConversation = resolveProcessDeathReconciliation(
            selectedConversationId = "c1",
            editingMessageId = null,
            savedDraftWasEditing = false,
            inChatSearchOpen = true,
            inChatSearchQuery = "needle"
        )
        assertFalse(searchInConversation.shouldResetInChatSearch)
    }

    @Test
    fun incomingShareGuardBlocksPreparingSendLiveConnectingAndEditingMessage() {
        fun reason(
            isSending: Boolean = false,
            isPreparingSend: Boolean = false,
            isTranscribing: Boolean = false,
            isAnalyzingAudio: Boolean = false,
            isLiveTranscriptionActiveOrConnecting: Boolean = false,
            isLiveVoiceActiveOrConnecting: Boolean = false,
            isEditingMessage: Boolean = false
        ) = incomingShareBlockReason(
            isSending = isSending,
            isPreparingSend = isPreparingSend,
            isTranscribing = isTranscribing,
            isAnalyzingAudio = isAnalyzingAudio,
            isLiveTranscriptionActiveOrConnecting = isLiveTranscriptionActiveOrConnecting,
            isLiveVoiceActiveOrConnecting = isLiveVoiceActiveOrConnecting,
            isEditingMessage = isEditingMessage
        )

        assertEquals(IncomingShareBlockReason.ACTIVE_TASK, reason(isPreparingSend = true))
        assertEquals(
            IncomingShareBlockReason.ACTIVE_TASK,
            reason(isLiveVoiceActiveOrConnecting = true)
        )
        assertEquals(
            IncomingShareBlockReason.ACTIVE_TASK,
            reason(isLiveTranscriptionActiveOrConnecting = true)
        )
        assertEquals(
            IncomingShareBlockReason.EDITING_MESSAGE,
            reason(isEditingMessage = true)
        )
        assertEquals(
            IncomingShareBlockReason.ACTIVE_TASK,
            reason(isPreparingSend = true, isEditingMessage = true)
        )
        assertEquals(null, reason())

        assertEquals(
            "Finish or stop the current task before sharing into ZUNO.",
            incomingShareBlockMessage(IncomingShareBlockReason.ACTIVE_TASK)
        )
        assertEquals(
            "Finish or cancel editing the current message before sharing into ZUNO.",
            incomingShareBlockMessage(IncomingShareBlockReason.EDITING_MESSAGE)
        )
        assertFalse(shouldConsumeIncomingShare(wasCancelled = true))
        assertTrue(shouldConsumeIncomingShare(wasCancelled = false))
    }
}
