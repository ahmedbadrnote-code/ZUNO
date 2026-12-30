package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.security.ApiKeyVault
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiChatRepositoryPolicyTest {
    @Test
    fun skipsOnlyMissingOrCorruptStoredCredentials() {
        assertTrue(
            isRecoverableApiKeyReadFailure(
                ApiKeyVault.MissingApiKeyException("missing")
            )
        )
        assertTrue(
            isRecoverableApiKeyReadFailure(
                ApiKeyVault.CorruptApiKeyException("corrupt")
            )
        )
    }

    @Test
    fun doesNotTreatCancellationOrUnrelatedFailuresAsCredentialRotation() {
        assertFalse(isRecoverableApiKeyReadFailure(CancellationException("cancelled")))
        assertFalse(isRecoverableApiKeyReadFailure(NoSuchElementException("account missing")))
        assertFalse(isRecoverableApiKeyReadFailure(IllegalArgumentException("invalid account reference")))
        assertFalse(isRecoverableApiKeyReadFailure(IllegalStateException("database unavailable")))
        assertFalse(isRecoverableApiKeyReadFailure(IllegalStateException("unexpected failure")))
    }
}
