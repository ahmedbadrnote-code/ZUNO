package com.ahmedbadr.myai.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiAccountRemovalStateTest {
    @Test
    fun preferenceCleanupMatchesOnlyTheExactAccountPrefix() {
        val keys = setOf(
            "state_account-1_chat",
            "state_account-1__account",
            "state_account-10_chat",
            "state_account-2_chat",
            "enabled"
        )

        assertEquals(
            setOf("state_account-1_chat", "state_account-1__account"),
            accountScopedPreferenceKeys(keys, "state_", "account-1")
        )
    }

    @Test
    fun cursorIsResetOnlyWhenItPointsAtTheRemovedAccount() {
        assertEquals(null, cursorAfterAccountRemoval("account-1", "account-1"))
        assertEquals("account-2", cursorAfterAccountRemoval("account-2", "account-1"))
        assertEquals(null, cursorAfterAccountRemoval(null, "account-1"))
    }
}
