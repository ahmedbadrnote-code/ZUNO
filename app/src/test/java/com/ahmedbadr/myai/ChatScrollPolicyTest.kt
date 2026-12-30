package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollPolicyTest {
    @Test
    fun welcomeEmptyStateIsShownForAnyIdleEmptyChatIncludingSelectedConversation() {
        assertTrue(shouldShowWelcomeEmptyState(0, null, "", isSending = false))
        assertTrue(shouldShowWelcomeEmptyState(0, "conversation-1", "", isSending = false))
        assertFalse(shouldShowWelcomeEmptyState(0, null, "", isSending = true))
        assertFalse(shouldShowWelcomeEmptyState(0, null, "First token", isSending = false))
        assertFalse(shouldShowWelcomeEmptyState(1, null, "", isSending = false))
        assertFalse(shouldShowWelcomeEmptyState(0, null, "", isSending = false, isSwarmRunning = true))
        assertFalse(shouldShowWelcomeEmptyState(1, null, "", isSending = false, isSwarmRunning = true))
        assertFalse(shouldShowWelcomeEmptyState(0, null, "First token", isSending = false, isSwarmRunning = true))
    }

    @Test
    fun topBarNewChatActionAppearsOnlyWhenChatHasActivityOrSwarmIsRunning() {
        assertFalse(shouldShowTopBarNewChatAction(messageCount = 0, streamingText = "", isSending = false))
        assertFalse(shouldShowTopBarNewChatAction(messageCount = 0, streamingText = "", isSending = false, isSwarmRunning = false))
        assertTrue(shouldShowTopBarNewChatAction(messageCount = 1))
        assertTrue(shouldShowTopBarNewChatAction(messageCount = 0, streamingText = "token"))
        assertTrue(shouldShowTopBarNewChatAction(messageCount = 0, isSending = true))
        assertTrue(shouldShowTopBarNewChatAction(messageCount = 0, isSwarmRunning = true))
    }

    @Test
    fun totalItemCountAndBottomIndexAccountForWelcomeMessagesAndStreaming() {
        assertEquals(0, chatTotalLazyItemCount(0, showWelcome = false, showStreaming = false))
        assertEquals(null, resolveChatBottomItemIndex(0, showWelcome = false, showStreaming = false))

        assertEquals(1, chatTotalLazyItemCount(0, showWelcome = false, showStreaming = true))
        assertEquals(0, resolveChatBottomItemIndex(0, showWelcome = false, showStreaming = true))

        assertEquals(6, chatTotalLazyItemCount(5, showWelcome = false, showStreaming = true))
        assertEquals(5, resolveChatBottomItemIndex(5, showWelcome = false, showStreaming = true))

        assertEquals(5, chatTotalLazyItemCount(5, showWelcome = false, showStreaming = false))
        assertEquals(4, resolveChatBottomItemIndex(5, showWelcome = false, showStreaming = false))
    }

    @Test
    fun negativeMessageCountIsClampedWhenCalculatingTotalItems() {
        assertEquals(2, chatTotalLazyItemCount(-3, showWelcome = true, showStreaming = true))
        assertEquals(0, resolveChatBottomItemIndex(-3, showWelcome = true, showStreaming = false))
    }

    @Test
    fun autoFollowRequiresStreamingAndEveryFollowGuardToAllowIt() {
        assertTrue(
            shouldAutoFollowStreaming(
                isStreamingOrSending = true,
                autoFollowEnabled = true,
                inChatSearchOpen = false,
                hasPendingJump = false,
                hasHighlightedMessage = false
            )
        )

        assertFalse(
            shouldAutoFollowStreaming(
                isStreamingOrSending = false,
                autoFollowEnabled = true,
                inChatSearchOpen = false,
                hasPendingJump = false,
                hasHighlightedMessage = false
            )
        )
        assertFalse(
            shouldAutoFollowStreaming(
                isStreamingOrSending = true,
                autoFollowEnabled = false,
                inChatSearchOpen = false,
                hasPendingJump = false,
                hasHighlightedMessage = false
            )
        )
        assertFalse(
            shouldAutoFollowStreaming(
                isStreamingOrSending = true,
                autoFollowEnabled = true,
                inChatSearchOpen = true,
                hasPendingJump = false,
                hasHighlightedMessage = false
            )
        )
        assertFalse(
            shouldAutoFollowStreaming(
                isStreamingOrSending = true,
                autoFollowEnabled = true,
                inChatSearchOpen = false,
                hasPendingJump = true,
                hasHighlightedMessage = false
            )
        )
        assertFalse(
            shouldAutoFollowStreaming(
                isStreamingOrSending = true,
                autoFollowEnabled = true,
                inChatSearchOpen = false,
                hasPendingJump = false,
                hasHighlightedMessage = true
            )
        )
    }

    @Test
    fun jumpToBottomButtonTracksItemsBelowViewportAndMeaningfulLastItemOverflow() {
        assertFalse(
            shouldShowJumpToBottomButton(
                totalItemCount = 5,
                canScrollForward = false,
                lastVisibleItemIndex = 4
            )
        )
        assertTrue(
            shouldShowJumpToBottomButton(
                totalItemCount = 5,
                canScrollForward = true,
                lastVisibleItemIndex = 2
            )
        )
        assertFalse(
            shouldShowJumpToBottomButton(
                totalItemCount = 5,
                canScrollForward = true,
                lastVisibleItemIndex = 4,
                lastItemOverflowPx = 40
            )
        )
        assertTrue(
            shouldShowJumpToBottomButton(
                totalItemCount = 5,
                canScrollForward = true,
                lastVisibleItemIndex = 4,
                lastItemOverflowPx = 240
            )
        )
    }

    @Test
    fun jumpToBottomButtonRejectsEmptyOrUnknownViewportAndClampsThreshold() {
        assertFalse(
            shouldShowJumpToBottomButton(
                totalItemCount = 0,
                canScrollForward = true,
                lastVisibleItemIndex = 0,
                lastItemOverflowPx = 500
            )
        )
        assertFalse(
            shouldShowJumpToBottomButton(
                totalItemCount = 5,
                canScrollForward = true,
                lastVisibleItemIndex = null,
                lastItemOverflowPx = 500
            )
        )
        assertTrue(
            shouldShowJumpToBottomButton(
                totalItemCount = 1,
                canScrollForward = true,
                lastVisibleItemIndex = 0,
                lastItemOverflowPx = 0,
                minOverflowPx = -1
            )
        )
    }

    @Test
    fun streamingMarkdownThrottleUsesShortMediumAndLongCadences() {
        assertEquals(0L, streamingMarkdownThrottleMillis(0))
        assertEquals(0L, streamingMarkdownThrottleMillis(399))
        assertEquals(60L, streamingMarkdownThrottleMillis(400))
        assertEquals(60L, streamingMarkdownThrottleMillis(2_000))
        assertEquals(110L, streamingMarkdownThrottleMillis(2_001))
        assertEquals(110L, streamingMarkdownThrottleMillis(10_000))
    }
    @Test
    fun composerPrimaryActionStopAlwaysWinsInChatAndAgentWorlds() {
        // Chat streaming remains stoppable even when the user is scrolled up with an empty draft.
        assertEquals(
            ComposerPrimaryActionMode.STOP,
            resolveComposerPrimaryActionMode(
                isStopActionActive = true,
                canSubmit = false,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = true,
                isSwarmRunning = false,
                isEditing = false,
                hasDraftText = false,
                hasStagedAttachments = false
            )
        )
        // Agent Swarm running remains stoppable under the same empty-draft, scrolled-up state.
        assertEquals(
            ComposerPrimaryActionMode.STOP,
            resolveComposerPrimaryActionMode(
                isStopActionActive = true,
                canSubmit = false,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = false,
                isSwarmRunning = true,
                isEditing = false,
                hasDraftText = false,
                hasStagedAttachments = false
            )
        )
    }

    @Test
    fun composerPrimaryActionValidSubmitAlwaysWinsOverJumpInBothWorlds() {
        // Chat text submit.
        assertEquals(
            ComposerPrimaryActionMode.SEND,
            resolveComposerPrimaryActionMode(
                isStopActionActive = false,
                canSubmit = true,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = false,
                isSwarmRunning = false,
                isEditing = false,
                hasDraftText = true,
                hasStagedAttachments = false
            )
        )
        // Chat attachment submit.
        assertEquals(
            ComposerPrimaryActionMode.SEND,
            resolveComposerPrimaryActionMode(
                isStopActionActive = false,
                canSubmit = true,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = false,
                isSwarmRunning = false,
                isEditing = false,
                hasDraftText = false,
                hasStagedAttachments = true
            )
        )
        // Agent launch.
        assertEquals(
            ComposerPrimaryActionMode.SEND,
            resolveComposerPrimaryActionMode(
                isStopActionActive = false,
                canSubmit = true,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = false,
                isSwarmRunning = false,
                isEditing = false,
                hasDraftText = true,
                hasStagedAttachments = false
            )
        )
    }

    @Test
    fun composerPrimaryActionJumpsOnlyWhenScrolledUpAndEveryGuardIsClear() {
        assertEquals(
            ComposerPrimaryActionMode.JUMP_TO_BOTTOM,
            resolveComposerPrimaryActionMode(
                isStopActionActive = false,
                canSubmit = false,
                showJumpToBottom = true,
                showWelcome = false,
                isSending = false,
                isSwarmRunning = false,
                isEditing = false,
                hasDraftText = false,
                hasStagedAttachments = false
            )
        )
    }

    @Test
    fun composerPrimaryActionDisablesJumpWhenAnyGuardBlocksIt() {
        val blockedModes = listOf(
            resolveComposerPrimaryActionMode(false, false, false, false, false, false, false, false, false),
            resolveComposerPrimaryActionMode(false, false, true, true, false, false, false, false, false),
            resolveComposerPrimaryActionMode(false, false, true, false, true, false, false, false, false),
            resolveComposerPrimaryActionMode(false, false, true, false, false, true, false, false, false),
            resolveComposerPrimaryActionMode(false, false, true, false, false, false, true, false, false),
            resolveComposerPrimaryActionMode(false, false, true, false, false, false, false, true, false),
            resolveComposerPrimaryActionMode(false, false, true, false, false, false, false, false, true)
        )
        blockedModes.forEach { mode ->
            assertEquals(ComposerPrimaryActionMode.DISABLED, mode)
        }
    }

    @Test
    fun composerPrimaryActionMicAppearsOnWelcomeAndAtChatBottomWhenAllowed() {
        assertEquals(ComposerPrimaryActionMode.MIC, resolveComposerPrimaryActionMode(
            false, false, false, true, false, false, false, false, false, canStartMic = true
        ))
        assertEquals(ComposerPrimaryActionMode.MIC, resolveComposerPrimaryActionMode(
            false, false, false, false, false, false, false, false, false, canStartMic = true
        ))
    }

    @Test
    fun composerPrimaryActionMicIsDisabledWhenUnavailableOrEditing() {
        val blocked = listOf(
            resolveComposerPrimaryActionMode(false, false, false, true, false, false, false, false, false, canStartMic = false),
            resolveComposerPrimaryActionMode(false, false, false, false, false, false, false, false, false, canStartMic = false),
            resolveComposerPrimaryActionMode(false, false, false, false, false, false, true, false, false, canStartMic = true)
        )
        blocked.forEach { assertEquals(ComposerPrimaryActionMode.DISABLED, it) }
    }

    @Test
    fun composerPrimaryActionPriorityIsStopThenSendThenJumpThenMic() {
        assertEquals(ComposerPrimaryActionMode.STOP,
            resolveComposerPrimaryActionMode(true, true, true, false, true, true, true, true, true, canStartMic = true))
        assertEquals(ComposerPrimaryActionMode.SEND,
            resolveComposerPrimaryActionMode(false, true, true, false, false, false, false, true, false, canStartMic = true))
        assertEquals(ComposerPrimaryActionMode.JUMP_TO_BOTTOM,
            resolveComposerPrimaryActionMode(false, false, true, false, false, false, false, false, false, canStartMic = true))
        assertEquals(ComposerPrimaryActionMode.MIC,
            resolveComposerPrimaryActionMode(false, false, false, false, false, false, false, false, false, canStartMic = true))
    }


    @Test
    fun compactionDividerAddsExactlyOneLazyItemToTotalAndBottomIndex() {
        assertEquals(
            chatTotalLazyItemCount(7, showWelcome = false, showStreaming = true) + 1,
            chatTotalLazyItemCount(7, showWelcome = false, showStreaming = true, hasCompactionDivider = true)
        )
        assertEquals(
            resolveChatBottomItemIndex(7, showWelcome = false, showStreaming = true)!! + 1,
            resolveChatBottomItemIndex(7, showWelcome = false, showStreaming = true, hasCompactionDivider = true)
        )
        assertEquals(
            chatTotalLazyItemCount(3, showWelcome = true, showStreaming = false) + 1,
            chatTotalLazyItemCount(3, showWelcome = true, showStreaming = false, hasCompactionDivider = true)
        )
        assertEquals(
            resolveChatBottomItemIndex(3, showWelcome = true, showStreaming = false)!! + 1,
            resolveChatBottomItemIndex(3, showWelcome = true, showStreaming = false, hasCompactionDivider = true)
        )
    }

    @Test
    fun messageLazyIndexAccountsForWelcomeAndCompactionBoundary() {
        assertEquals(0, resolveMessageLazyItemIndex(0, showWelcome = false, compactionDividerAfterMessageIndex = 2))
        assertEquals(2, resolveMessageLazyItemIndex(2, showWelcome = false, compactionDividerAfterMessageIndex = 2))
        assertEquals(4, resolveMessageLazyItemIndex(3, showWelcome = false, compactionDividerAfterMessageIndex = 2))
        assertEquals(5, resolveMessageLazyItemIndex(3, showWelcome = true, compactionDividerAfterMessageIndex = 2))
        assertEquals(4, resolveMessageLazyItemIndex(3, showWelcome = true, compactionDividerAfterMessageIndex = null))
        assertEquals(-1, resolveMessageLazyItemIndex(-1, showWelcome = false, compactionDividerAfterMessageIndex = 2))
        assertEquals(-1, resolveMessageLazyItemIndex(-5, showWelcome = true, compactionDividerAfterMessageIndex = 2))
    }

}
