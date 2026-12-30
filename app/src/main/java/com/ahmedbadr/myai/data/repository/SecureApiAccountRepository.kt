package com.ahmedbadr.myai.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ahmedbadr.myai.data.local.MyAiDatabase
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.security.ApiKeyVault
import java.util.UUID

/**
 * Coordinates encrypted key storage with Room account metadata.
 * No API key is written to Room or emitted through account observation.
 */
class SecureApiAccountRepository(
    private val database: MyAiDatabase,
    private val keyVault: ApiKeyVault
) {
    suspend fun addAccount(
        accountLabel: String,
        projectLabel: String,
        apiKey: CharArray,
        makeDefault: Boolean = false
    ): ApiAccountEntity {
        try {
            require(accountLabel.isNotBlank()) { "Account label must not be blank" }
            require(projectLabel.isNotBlank()) { "Project label must not be blank" }

            val accountId = UUID.randomUUID().toString()
            val alias = keyVault.keyAliasFor(accountId)
            withContext(Dispatchers.IO) { keyVault.store(accountId, apiKey) }

            val now = System.currentTimeMillis()
            val account = ApiAccountEntity(
                id = accountId,
                accountLabel = accountLabel.trim(),
                projectLabel = projectLabel.trim(),
                secureKeyAlias = alias,
                isDefault = makeDefault,
                createdAt = now,
                updatedAt = now
            )

            try {
                database.withTransaction {
                    if (makeDefault) database.apiAccountDao().clearDefaultFlags()
                    database.apiAccountDao().upsert(account)
                }
            } catch (error: Exception) {
                runCatching { keyVault.delete(accountId) }
                throw error
            }
            return account
        } finally {
            apiKey.fill('\u0000')
        }
    }

    /**
     * Replaces the encrypted credential for an existing account without changing
     * its identity, labels, default status, or usage history.
     */
    suspend fun updateApiKey(accountId: String, apiKey: CharArray) {
        try {
            val account = database.apiAccountDao().getById(accountId)
                ?: throw NoSuchElementException("API account does not exist")
            require(account.secureKeyAlias == keyVault.keyAliasFor(accountId)) {
                "API account secure-key reference is invalid"
            }
            withContext(Dispatchers.IO) { keyVault.store(accountId, apiKey) }
        } finally {
            apiKey.fill('\u0000')
        }
    }

    /**
     * Returns API key bytes for a single request. The caller must zero the
     * returned array in a finally block immediately after request completion.
     */
    suspend fun readApiKey(accountId: String): ByteArray {
        val account = database.apiAccountDao().getById(accountId)
            ?: throw NoSuchElementException("API account does not exist")
        require(account.secureKeyAlias == keyVault.keyAliasFor(accountId)) {
            "API account secure-key reference is invalid"
        }
        return withContext(Dispatchers.IO) { keyVault.read(accountId) }
    }

    suspend fun deleteAccount(accountId: String) {
        val account = database.apiAccountDao().getById(accountId) ?: return
        require(account.secureKeyAlias == keyVault.keyAliasFor(accountId)) {
            "API account secure-key reference is invalid"
        }
        // Delete the encryption key first: any interrupted cleanup leaves only
        // unreadable ciphertext, never a usable API credential.
        withContext(Dispatchers.IO) { keyVault.delete(accountId) }
        database.withTransaction {
            val dao = database.apiAccountDao()
            dao.deleteById(accountId)
            if (account.isDefault) {
                dao.clearDefaultFlags()
                dao.getAll().firstOrNull()?.let { dao.setDefaultById(it.id) }
            }
        }
    }
}
