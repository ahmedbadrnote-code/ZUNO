package com.ahmedbadr.myai.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores API keys as AES-GCM ciphertext in the app's no-backup directory.
 * AES keys are generated and retained by Android Keystore; they are never exported.
 *
 * The caller transfers ownership of [apiKey] to [store]. Its characters are
 * overwritten before this method returns, including on failure.
 */
class ApiKeyVault(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.noBackupFilesDir, DIRECTORY_NAME)

    init {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Unable to initialize secure storage")
        }
        if (!directory.isDirectory) {
            throw IOException("Secure storage path is not a directory")
        }
    }

    fun keyAliasFor(accountId: String): String {
        validateAccountId(accountId)
        return KEY_ALIAS_PREFIX + accountId
    }

    fun store(accountId: String, apiKey: CharArray) {
        var plaintext: ByteArray? = null
        var ciphertext: ByteArray? = null
        var iv: ByteArray? = null
        var alias: String? = null
        var createdKey = false

        try {
            validateAccountId(accountId)
            require(apiKey.isNotEmpty()) { "API key must not be empty" }
            val keyAlias = keyAliasFor(accountId)
            alias = keyAlias
            val plainBytes = encodeAndClear(apiKey)
            plaintext = plainBytes
            require(plainBytes.size <= MAX_CIPHERTEXT_BYTES - GCM_TAG_LENGTH_BYTES) {
                "API key is larger than the supported secure-storage limit"
            }
            val keyStore = loadKeyStore()
            val existingKey = keyStore.getKey(keyAlias, null) as? SecretKey
            val key = existingKey ?: generateKey(keyAlias).also { createdKey = true }

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(accountId.toByteArray(StandardCharsets.UTF_8))
            val nonce = cipher.iv
            val encryptedBytes = cipher.doFinal(plainBytes)
            iv = nonce
            ciphertext = encryptedBytes

            writeEncryptedFile(accountId, nonce, encryptedBytes)
        } catch (error: Exception) {
            if (createdKey) {
                alias?.let { keyAlias -> runCatching { deleteKey(keyAlias) } }
            }
            throw error
        } finally {
            apiKey.fill('\u0000')
            plaintext?.fill(0)
            ciphertext?.fill(0)
            iv?.fill(0)
        }
    }

    /**
     * Returns UTF-8 key bytes. The caller must overwrite the returned array
     * with zeros as soon as the API request has finished.
     */
    fun read(accountId: String): ByteArray {
        validateAccountId(accountId)
        val alias = keyAliasFor(accountId)
        val key = loadKeyStore().getKey(alias, null) as? SecretKey
            ?: throw MissingApiKeyException("The secure key for this account is unavailable")

        val atomicFile = AtomicFile(fileFor(accountId))
        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            val encryptedParts = DataInputStream(BufferedInputStream(atomicFile.openRead())).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) {
                    throw CorruptApiKeyException("The encrypted key file has an unknown format")
                }
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) {
                    throw CorruptApiKeyException("The encrypted key file version is unsupported")
                }
                val ivLength = input.readUnsignedByte()
                if (ivLength != GCM_IV_LENGTH) {
                    throw CorruptApiKeyException("The encrypted key file is invalid")
                }
                val nonce = ByteArray(ivLength)
                input.readFully(nonce)
                val ciphertextLength = input.readInt()
                if (ciphertextLength < GCM_TAG_LENGTH_BYTES || ciphertextLength > MAX_CIPHERTEXT_BYTES) {
                    nonce.fill(0)
                    throw CorruptApiKeyException("The encrypted key file is invalid")
                }
                val encrypted = ByteArray(ciphertextLength)
                input.readFully(encrypted)
                if (input.read() != -1) {
                    nonce.fill(0)
                    encrypted.fill(0)
                    throw CorruptApiKeyException("The encrypted key file contains trailing data")
                }
                nonce to encrypted
            }
            iv = encryptedParts.first
            ciphertext = encryptedParts.second

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, encryptedParts.first))
            cipher.updateAAD(accountId.toByteArray(StandardCharsets.UTF_8))
            return cipher.doFinal(encryptedParts.second)
        } catch (error: AEADBadTagException) {
            throw CorruptApiKeyException("The encrypted key failed integrity verification", error)
        } catch (error: CorruptApiKeyException) {
            throw error
        } catch (error: Exception) {
            throw CorruptApiKeyException("Unable to read the encrypted key", error)
        } finally {
            iv?.fill(0)
            ciphertext?.fill(0)
        }
    }

    fun delete(accountId: String) {
        validateAccountId(accountId)
        AtomicFile(fileFor(accountId)).delete()
        deleteKey(keyAliasFor(accountId))
    }

    private fun writeEncryptedFile(accountId: String, iv: ByteArray, ciphertext: ByteArray) {
        val atomicFile = AtomicFile(fileFor(accountId))
        val output = atomicFile.startWrite()
        try {
            val data = DataOutputStream(BufferedOutputStream(output))
            data.write(MAGIC)
            data.writeByte(FORMAT_VERSION)
            data.writeByte(iv.size)
            data.write(iv)
            data.writeInt(ciphertext.size)
            data.write(ciphertext)
            data.flush()
            atomicFile.finishWrite(output)
        } catch (error: Exception) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    private fun fileFor(accountId: String): File =
        File(directory, "$accountId.bin")

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun generateKey(alias: String): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(AES_KEY_SIZE_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    private fun deleteKey(alias: String) {
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    private fun encodeAndClear(chars: CharArray): ByteArray {
        val encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(encoded.remaining())
        encoded.get(bytes)
        if (encoded.hasArray()) encoded.array().fill(0)
        return bytes
    }

    private fun validateAccountId(accountId: String) {
        require(ACCOUNT_ID_PATTERN.matches(accountId)) { "Invalid account identifier" }
    }

    class MissingApiKeyException(message: String) : IllegalStateException(message)

    class CorruptApiKeyException(
        message: String,
        cause: Throwable? = null
    ) : IllegalStateException(message, cause)

    private companion object {
        const val DIRECTORY_NAME = "my-ai-api-keys"
        const val KEY_ALIAS_PREFIX = "myai_api_key_v1_"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val AES_KEY_SIZE_BITS = 256
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH_BITS = 128
        const val GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8
        const val FORMAT_VERSION = 1
        const val MAX_CIPHERTEXT_BYTES = 65_536
        val MAGIC = byteArrayOf(0x4D, 0x59, 0x41, 0x49) // "MYAI"
        val ACCOUNT_ID_PATTERN = Regex("[A-Za-z0-9_-]{1,80}")
    }
}
