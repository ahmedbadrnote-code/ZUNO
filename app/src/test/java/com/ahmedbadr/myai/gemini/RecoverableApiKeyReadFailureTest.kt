package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.security.ApiKeyVault
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoverableApiKeyReadFailureTest {
    @Test
    fun missingKeyIsRecoverableForAccountFailover() {
        assertTrue(
            isRecoverableApiKeyReadFailure(
                ApiKeyVault.MissingApiKeyException("missing")
            )
        )
    }

    @Test
    fun corruptKeyIsRecoverableForAccountFailover() {
        assertTrue(
            isRecoverableApiKeyReadFailure(
                ApiKeyVault.CorruptApiKeyException("corrupt")
            )
        )
    }

    @Test
    fun unrelatedFailuresAreNotSwallowedAsRecoverable() {
        assertFalse(isRecoverableApiKeyReadFailure(IllegalStateException("database failure")))
    }
}
