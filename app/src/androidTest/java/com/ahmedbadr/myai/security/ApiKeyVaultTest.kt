package com.ahmedbadr.myai.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApiKeyVaultTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun storesCiphertextAndReadsOriginalKeyAfterVaultRecreation() {
        val accountId = "vault-test-persist"
        val secret = "TEST_ONLY_NOT_A_REAL_API_KEY_123"
        val vault = ApiKeyVault(context)
        val input = secret.toCharArray()

        try {
            vault.store(accountId, input)
            assertTrue(input.all { it == '\u0000' })

            val encryptedFile = encryptedFile(accountId)
            assertTrue(encryptedFile.isFile)
            val storedBytes = encryptedFile.readBytes()
            assertFalse(
                String(storedBytes, StandardCharsets.ISO_8859_1).contains(secret)
            )

            val restored = ApiKeyVault(context).read(accountId)
            try {
                assertArrayEquals(secret.toByteArray(StandardCharsets.UTF_8), restored)
            } finally {
                restored.fill(0)
            }
        } finally {
            vault.delete(accountId)
        }
    }

    @Test
    fun eachAccountUsesAnIndependentKeystoreKeyAndCiphertext() {
        val firstId = "vault-test-account-a"
        val secondId = "vault-test-account-b"
        val vault = ApiKeyVault(context)
        try {
            vault.store(firstId, "FIRST_TEST_SECRET".toCharArray())
            vault.store(secondId, "SECOND_TEST_SECRET".toCharArray())

            assertNotEquals(vault.keyAliasFor(firstId), vault.keyAliasFor(secondId))
            val first = vault.read(firstId)
            val second = vault.read(secondId)
            try {
                assertArrayEquals("FIRST_TEST_SECRET".toByteArray(), first)
                assertArrayEquals("SECOND_TEST_SECRET".toByteArray(), second)
            } finally {
                first.fill(0)
                second.fill(0)
            }
        } finally {
            vault.delete(firstId)
            vault.delete(secondId)
        }
    }

    @Test
    fun modifiedCiphertextFailsAuthentication() {
        val accountId = "vault-test-tamper"
        val vault = ApiKeyVault(context)
        try {
            vault.store(accountId, "TAMPER_TEST_SECRET".toCharArray())
            val file = encryptedFile(accountId)
            val bytes = file.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
            FileOutputStream(file).use { it.write(bytes) }

            assertThrows(ApiKeyVault.CorruptApiKeyException::class.java) {
                vault.read(accountId)
            }
        } finally {
            vault.delete(accountId)
        }
    }

    @Test
    fun deletingAccountRemovesItsKeyAndCiphertext() {
        val accountId = "vault-test-delete"
        val vault = ApiKeyVault(context)
        vault.store(accountId, "DELETE_TEST_SECRET".toCharArray())
        val file = encryptedFile(accountId)

        vault.delete(accountId)

        assertFalse(file.exists())
        assertThrows(ApiKeyVault.MissingApiKeyException::class.java) {
            vault.read(accountId)
        }
    }

    private fun encryptedFile(accountId: String): File =
        File(File(context.noBackupFilesDir, "my-ai-api-keys"), "$accountId.bin")
}
