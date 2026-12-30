package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveVoiceLaunchStateTest {
    @Test
    fun foregroundExitClearsConnectingAndTemporaryConversation() {
        val before = LiveVoiceLaunchState(
            isConnecting = true,
            conversationId = "temporary-conversation"
        )

        val after = before.afterForegroundExit()

        assertEquals(
            LiveVoiceLaunchState(isConnecting = false, conversationId = null),
            after
        )
    }

    @Test
    fun foregroundExitDoesNotChangeAnAlreadyCleanState() {
        val before = LiveVoiceLaunchState(
            isConnecting = false,
            conversationId = null
        )

        assertEquals(before, before.afterForegroundExit())
    }
}
