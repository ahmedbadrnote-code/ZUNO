package com.ahmedbadr.myai.gemini

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahmedbadr.myai.data.local.MyAiDatabase
import com.ahmedbadr.myai.data.repository.SecureApiAccountRepository
import com.ahmedbadr.myai.security.ApiKeyVault
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartApiPoolRecoveryTest {
    @Test
    fun replacingCredentialClears401ButPreservesModelQuotaCooldown() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(
            context,
            MyAiDatabase::class.java
        ).allowMainThreadQueries().build()
        val vault = ApiKeyVault(context)
        val repository = SecureApiAccountRepository(database, vault)
        val pool = SmartApiPool(context)
        var accountId: String? = null

        try {
            val account = repository.addAccount(
                accountLabel = "Recovery test",
                projectLabel = "Recovery project",
                apiKey = "OLD_TEST_CREDENTIAL".toCharArray()
            )
            accountId = account.id

            pool.recordFailure(account.id, "chat-model", httpStatus = 401)
            pool.recordFailure(
                account.id,
                "audio-model",
                httpStatus = 429,
                retryAfterSeconds = 600L
            )

            val beforeUpdate = System.currentTimeMillis()
            assertTrue(pool.blockedUntil(account.id, "chat-model") > beforeUpdate)
            assertTrue(pool.blockedUntil(account.id, "audio-model") > beforeUpdate)

            repository.updateApiKey(account.id, "NEW_TEST_CREDENTIAL".toCharArray())

            assertTrue(pool.clearInvalidApiKeyBlock(account.id))
            assertEquals(0L, SmartApiPool(context).blockedUntil(account.id, "chat-model"))
            assertTrue(SmartApiPool(context).blockedUntil(account.id, "audio-model") > beforeUpdate)
            assertFalse(pool.clearInvalidApiKeyBlock(account.id))
            assertEquals(2, pool.snapshot(account.id, "audio-model").failures)

            val restoredKey = repository.readApiKey(account.id)
            try {
                assertArrayEquals("NEW_TEST_CREDENTIAL".toByteArray(), restoredKey)
            } finally {
                restoredKey.fill(0)
            }
        } finally {
            accountId?.let { id ->
                runCatching { repository.deleteAccount(id) }
                context.getSharedPreferences("smart_api_pool", Context.MODE_PRIVATE)
                    .edit()
                    .remove("state_${id}__account")
                    .remove("state_${id}_chat-model")
                    .remove("state_${id}_audio-model")
                    .apply()
            }
            database.close()
        }
    }
}
