package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatConcurrencyPolicyTest {

    @Test
    fun monotonicOperationGuardInvalidatesPreviousOperationsAndTracksCurrentId() {
        val guard = MonotonicOperationGuard()

        val first = guard.begin()
        val second = guard.begin()

        assertTrue(second > first)
        assertFalse(guard.isCurrent(first))
        assertTrue(guard.isCurrent(second))
        assertEquals(second, guard.current())

        val invalidated = guard.invalidate()

        assertTrue(invalidated > second)
        assertFalse(guard.isCurrent(second))
        assertTrue(guard.isCurrent(invalidated))
        assertEquals(invalidated, guard.current())
    }

    @Test
    fun canStartSendDraftAndCanStartForkRejectConcurrentInFlightStates() {
        assertTrue(
            canStartSendDraft(
                hasAccount = true,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                hasTextOrAttachments = true
            )
        )
        assertFalse(
            canStartSendDraft(
                hasAccount = false,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                hasTextOrAttachments = true
            )
        )
        assertFalse(
            canStartSendDraft(
                hasAccount = true,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                hasTextOrAttachments = false
            )
        )

        listOf(
            Triple(true, false, false),
            Triple(false, true, false),
            Triple(false, false, true)
        ).forEach { (isSending, isPreparingSend, isForking) ->
            assertFalse(
                canStartSendDraft(
                    hasAccount = true,
                    isSending = isSending,
                    isPreparingSend = isPreparingSend,
                    isForking = isForking,
                    hasTextOrAttachments = true
                )
            )
            assertFalse(
                canStartFork(
                    selectedConversationId = "conv-a",
                    isSending = isSending,
                    isPreparingSend = isPreparingSend,
                    isForking = isForking,
                    isTranscribing = false,
                    isAnalyzingAudio = false,
                    isLiveVoiceActiveOrConnecting = false
                )
            )
        }

        assertTrue(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = null,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = true,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = true,
                isLiveVoiceActiveOrConnecting = false
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = true
            )
        )

        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false,
                backupBusy = true
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false,
                isLiveTranscriptionActiveOrConnecting = true
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false,
                isCompacting = true
            )
        )
    }

    @Test
    fun filterItemsForConversationDropsStaleMessagesFromPreviousConversation() {
        data class ChatItem(val conversationId: String, val content: String)

        val previousConversationItems = listOf(
            ChatItem("conv-a", "old-1"),
            ChatItem("conv-a", "old-2")
        )
        val currentConversationItems = listOf(
            ChatItem("conv-b", "new-1"),
            ChatItem("conv-b", "new-2")
        )

        assertEquals(
            emptyList<ChatItem>(),
            filterItemsForConversation("conv-b", previousConversationItems) { it.conversationId }
        )
        assertSame(
            currentConversationItems,
            filterItemsForConversation("conv-b", currentConversationItems) { it.conversationId }
        )
        assertEquals(
            emptyList<ChatItem>(),
            filterItemsForConversation(null, currentConversationItems) { it.conversationId }
        )
        assertEquals(
            emptyList<ChatItem>(),
            filterItemsForConversation("conv-b", emptyList<ChatItem>()) { it.conversationId }
        )
    }

    @Test
    fun conversationDeleteDecisionsDetectActiveOrStreamingConversation() {
        assertTrue(
            shouldCancelGenerationOnConversationDelete(
                deletingConversationId = "conv-a",
                selectedConversationId = "conv-a",
                activeRetryConversationId = null
            )
        )
        assertTrue(
            shouldCancelGenerationOnConversationDelete(
                deletingConversationId = "conv-b",
                selectedConversationId = "conv-a",
                activeRetryConversationId = "conv-b"
            )
        )
        assertFalse(
            shouldCancelGenerationOnConversationDelete(
                deletingConversationId = "conv-c",
                selectedConversationId = "conv-a",
                activeRetryConversationId = "conv-b"
            )
        )
        assertFalse(shouldResetActiveChatUiOnConversationDelete("conv-b", "conv-a"))
        assertTrue(shouldResetActiveChatUiOnConversationDelete("conv-a", "conv-a"))
    }

    @Test
    fun nextAutoFollowAfterScrollEventPausesOnUserDragAndResumesAtBottom() {
        assertFalse(
            nextAutoFollowAfterScrollEvent(
                currentAutoFollow = true,
                isUserDragging = true,
                isScrollInProgress = true,
                isAwayFromBottom = true
            )
        )
        assertTrue(
            nextAutoFollowAfterScrollEvent(
                currentAutoFollow = true,
                isUserDragging = false,
                isScrollInProgress = true,
                isAwayFromBottom = true
            )
        )
        assertFalse(
            nextAutoFollowAfterScrollEvent(
                currentAutoFollow = false,
                isUserDragging = false,
                isScrollInProgress = true,
                isAwayFromBottom = false
            )
        )
        assertTrue(
            nextAutoFollowAfterScrollEvent(
                currentAutoFollow = false,
                isUserDragging = false,
                isScrollInProgress = false,
                isAwayFromBottom = false
            )
        )
        assertFalse(
            nextAutoFollowAfterScrollEvent(
                currentAutoFollow = false,
                isUserDragging = false,
                isScrollInProgress = false,
                isAwayFromBottom = true
            )
        )
    }
    @Test
    fun swarmRunBlocksChatSendAndForkGuards() {
        assertFalse(
            canStartSendDraft(
                hasAccount = true,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                hasTextOrAttachments = true,
                isSwarmRunning = true
            )
        )
        assertFalse(
            canStartFork(
                selectedConversationId = "conv-a",
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isTranscribing = false,
                isAnalyzingAudio = false,
                isLiveVoiceActiveOrConnecting = false,
                isSwarmRunning = true
            )
        )
    }

    @Test
    fun canStartSwarmRequiresAccountAndEveryOperationToBeIdle() {
        val idle = canStartSwarm(
            hasAccount = true,
            isSending = false,
            isPreparingSend = false,
            isForking = false,
            isCompacting = false,
            backupBusy = false,
            isLiveVoiceActiveOrConnecting = false,
            isLiveTranscriptionActiveOrConnecting = false,
            isAnalyzingAudio = false,
            isSwarmRunning = false
        )
        assertTrue(idle)
        assertFalse(
            canStartSwarm(
                hasAccount = false,
                isSending = false,
                isPreparingSend = false,
                isForking = false,
                isCompacting = false,
                backupBusy = false,
                isLiveVoiceActiveOrConnecting = false,
                isLiveTranscriptionActiveOrConnecting = false,
                isAnalyzingAudio = false,
                isSwarmRunning = false
            )
        )
        val blocked = listOf(
            canStartSwarm(true, true, false, false, false, false, false, false, false, false),
            canStartSwarm(true, false, true, false, false, false, false, false, false, false),
            canStartSwarm(true, false, false, true, false, false, false, false, false, false),
            canStartSwarm(true, false, false, false, true, false, false, false, false, false),
            canStartSwarm(true, false, false, false, false, true, false, false, false, false),
            canStartSwarm(true, false, false, false, false, false, true, false, false, false),
            canStartSwarm(true, false, false, false, false, false, false, true, false, false),
            canStartSwarm(true, false, false, false, false, false, false, false, true, false),
            canStartSwarm(true, false, false, false, false, false, false, false, false, true)
        )
        blocked.forEach { assertFalse(it) }
    }

    @Test
    fun canToggleWorkspaceWorldRejectsBusyStatesAndAllowsIdleState() {
        assertFalse(canToggleWorkspaceWorld(false, false, true, false, false, false, false, false))
        assertFalse(canToggleWorkspaceWorld(true, false, false, false, false, false, false, false))
        assertFalse(canToggleWorkspaceWorld(false, false, false, false, false, false, false, false, true))
        assertTrue(canToggleWorkspaceWorld(false, false, false, false, false, false, false, false))
    }

}
