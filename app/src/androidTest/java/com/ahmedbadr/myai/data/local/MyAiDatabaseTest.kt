package com.ahmedbadr.myai.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.local.entity.ModelSettingsEntity
import com.ahmedbadr.myai.data.repository.LocalDataRepository
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyAiDatabaseTest {
    private var database: MyAiDatabase? = null
    private val databaseName = "my-ai-room-test-${UUID.randomUUID()}.db"

    @After
    fun tearDown() {
        database?.close()
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(databaseName)
    }

    @Test
    fun recordsSurviveReopenAndConversationDeleteCascadesToMessages() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val firstDatabase = openDatabase(context)
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = "conversation-1",
            title = "Persistence test",
            createdAt = now,
            updatedAt = now,
            selectedModelId = "test-model"
        )

        firstDatabase.conversationDao().insert(conversation)
        firstDatabase.messageDao().insert(
            MessageEntity(
                id = "message-1",
                conversationId = conversation.id,
                role = "user",
                content = "Local message",
                createdAt = now
            )
        )
        firstDatabase.modelSettingsDao().upsert(
            ModelSettingsEntity(
                modelId = "test-model",
                settingsJson = """{"temperature":0.4}""",
                updatedAt = now
            )
        )
        firstDatabase.apiAccountDao().upsert(
            ApiAccountEntity(
                id = "account-1",
                accountLabel = "Test account",
                projectLabel = "Test project",
                secureKeyAlias = "test-key-alias",
                isDefault = true,
                createdAt = now,
                updatedAt = now
            )
        )
        firstDatabase.close()
        database = null

        val reopenedDatabase = openDatabase(context)
        assertNotNull(reopenedDatabase.conversationDao().getById(conversation.id))
        assertEquals(
            "Local message",
            reopenedDatabase.messageDao()
                .observeForConversation(conversation.id).first().single().content
        )
        assertEquals(
            """{"temperature":0.4}""",
            reopenedDatabase.modelSettingsDao()
                .observeForModel("test-model").first()?.settingsJson
        )
        assertEquals(
            "Test account",
            reopenedDatabase.apiAccountDao().observeAll().first().single().accountLabel
        )

        reopenedDatabase.conversationDao().deleteById(conversation.id)
        assertEquals(
            0,
            reopenedDatabase.messageDao()
                .observeForConversation(conversation.id).first().size
        )
    }


    @Test
    fun editingUserMessageAtomicallyRemovesAllLaterTurns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = openDatabase(context)
        val repository = LocalDataRepository(db)
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = "edit-conversation",
            title = "Edit test",
            createdAt = now,
            updatedAt = now
        )
        db.conversationDao().insert(conversation)
        val original = listOf(
            MessageEntity("turn-1", conversation.id, "user", "Original question", now + 1),
            MessageEntity("turn-2", conversation.id, "model", "Old answer", now + 2),
            MessageEntity("turn-3", conversation.id, "user", "Follow-up", now + 3),
            MessageEntity("turn-4", conversation.id, "model", "Follow-up answer", now + 4)
        )
        db.messageDao().insertAll(original)

        val removed = repository.replaceMessageAndDeleteFollowing(
            messageId = "turn-1",
            content = "Corrected question",
            attachmentsJson = """[{"fileName":"kept.img"}]"""
        )

        assertEquals(listOf("turn-2", "turn-3", "turn-4"), removed.map { it.id })
        val remaining = db.messageDao().getForConversation(conversation.id)
        assertEquals(1, remaining.size)
        assertEquals("turn-1", remaining.single().id)
        assertEquals("Corrected question", remaining.single().content)
        assertEquals("""[{"fileName":"kept.img"}]""", remaining.single().attachmentsJson)
    }

    @Test
    fun regeneratingFromUserMessageDeletesOnlyLaterTurns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = openDatabase(context)
        val repository = LocalDataRepository(db)
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = "regenerate-conversation",
            title = "Regenerate test",
            createdAt = now,
            updatedAt = now
        )
        db.conversationDao().insert(conversation)
        db.messageDao().insertAll(
            listOf(
                MessageEntity("keep-user", conversation.id, "user", "Question", now + 1),
                MessageEntity("old-answer", conversation.id, "model", "Old answer", now + 2),
                MessageEntity("later-user", conversation.id, "user", "Later question", now + 3)
            )
        )

        val removed = repository.deleteMessagesAfter("keep-user")

        assertEquals(listOf("old-answer", "later-user"), removed.map { it.id })
        assertEquals(listOf("keep-user"), db.messageDao().getForConversation(conversation.id).map { it.id })
    }


    @Test
    fun memoriesCanBeAddedApprovedEditedAndDeletedIndependently() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = openDatabase(context)
        val repository = LocalDataRepository(db)

        repository.addMemory("Language", "I prefer Egyptian Arabic.")
        repository.addMemory("Project", "My AI is an Android app.", source = "suggested", status = "pending")

        val initial = repository.observeMemories().first()
        assertEquals(2, initial.size)
        assertEquals(1, initial.count { it.status == "active" })
        assertEquals(1, initial.count { it.status == "pending" })

        val suggestion = initial.single { it.status == "pending" }
        repository.acceptMemorySuggestion(suggestion.id)
        assertEquals(2, repository.activeMemories().size)

        val saved = repository.activeMemories().first { it.title == "Language" }
        repository.updateMemory(saved.id, "Preferred language", "Egyptian Arabic")
        assertEquals("Egyptian Arabic", repository.activeMemories().first { it.id == saved.id }.content)

        repository.deleteMemory(saved.id)
        assertEquals(1, repository.activeMemories().size)
        repository.deleteAllMemories()
        assertEquals(0, repository.observeMemories().first().size)
    }

    private fun openDatabase(context: Context): MyAiDatabase {
        return Room.databaseBuilder(
            context,
            MyAiDatabase::class.java,
            databaseName
        ).allowMainThreadQueries().build().also { database = it }
    }
}
