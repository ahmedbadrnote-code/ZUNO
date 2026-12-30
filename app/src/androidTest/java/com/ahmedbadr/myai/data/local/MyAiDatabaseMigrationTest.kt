package com.ahmedbadr.myai.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyAiDatabaseMigrationTest {
    private val databaseName = "my-ai-room-migration-${UUID.randomUUID()}.db"
    private var roomDatabase: MyAiDatabase? = null
    private var legacyHelper: SupportSQLiteOpenHelper? = null

    @After
    fun tearDown() {
        roomDatabase?.close()
        legacyHelper?.close()
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(databaseName)
    }

    @Test
    fun migration1To2AddsNullableGenerationSettingsAndPreservesMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = openLegacyDatabase(context, version = 1)
        insertConversationAndMessage(database, version = 1)

        MyAiDatabase.MIGRATION_1_2.migrate(database)

        val columns = mutableSetOf<String>()
        database.query("PRAGMA table_info(messages)").use { cursor ->
            val nameColumn = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) columns += cursor.getString(nameColumn)
        }
        assertTrue("generationSettingsJson must be added", "generationSettingsJson" in columns)
        database.query("SELECT content FROM messages WHERE id = 'message-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Original message", cursor.getString(0))
        }
    }

    @Test
    fun migration2To3CreatesMemoriesTableAndIndexWithoutChangingExistingRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = openLegacyDatabase(context, version = 2)
        insertConversationAndMessage(database, version = 2)

        MyAiDatabase.MIGRATION_2_3.migrate(database)

        assertSchemaObjectExists(database, "table", "memories")
        assertSchemaObjectExists(database, "index", "index_memories_status_updatedAt")
        database.query(
            "SELECT generationSettingsJson FROM messages WHERE id = 'message-1'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("{\"temperature\":0.4}", cursor.getString(0))
        }
    }

    @Test
    fun migration1To2To3PreservesConversationAndMessageData() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacyDatabase = openLegacyDatabase(context, version = 1)
        insertConversationAndMessage(legacyDatabase, version = 1)
        legacyHelper?.close()
        legacyHelper = null

        val migrated = Room.databaseBuilder(context, MyAiDatabase::class.java, databaseName)
            .addMigrations(MyAiDatabase.MIGRATION_1_2, MyAiDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
            .also { roomDatabase = it }

        assertEquals("Legacy conversation", migrated.conversationDao().getById("conversation-1")?.title)
        val message = migrated.messageDao().observeForConversation("conversation-1").first().single()
        assertEquals("Original message", message.content)
        assertEquals(null, message.generationSettingsJson)
        assertEquals(
            "{\"temperature\":0.4}",
            migrated.modelSettingsDao().observeForModel("model-a").first()?.settingsJson
        )
        assertEquals("Primary", migrated.apiAccountDao().observeAll().first().single().accountLabel)

        val memoriesTableExists = migrated.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'memories'"
        ).use { it.moveToFirst() }
        assertTrue(memoriesTableExists)
    }

    private fun openLegacyDatabase(context: Context, version: Int): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                createLegacySchema(db, version)
            }

            override fun onUpgrade(
                db: SupportSQLiteDatabase,
                oldVersion: Int,
                newVersion: Int
            ) {
                error("Unexpected legacy test database upgrade: $oldVersion -> $newVersion")
            }
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(callback)
                .build()
        )
        legacyHelper = helper
        return helper.writableDatabase
    }

    private fun createLegacySchema(db: SupportSQLiteDatabase, version: Int) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS conversations (" +
                "id TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, selectedModelId TEXT, isArchived INTEGER NOT NULL, " +
                "PRIMARY KEY(id))"
        )
        val generationSettingsColumn =
            if (version >= 2) ", generationSettingsJson TEXT" else ""
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS messages (" +
                "id TEXT NOT NULL, conversationId TEXT NOT NULL, role TEXT NOT NULL, " +
                "content TEXT NOT NULL, createdAt INTEGER NOT NULL, modelId TEXT, " +
                "status TEXT NOT NULL, attachmentsJson TEXT" +
                generationSettingsColumn +
                ", PRIMARY KEY(id), FOREIGN KEY(conversationId) REFERENCES conversations(id) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_messages_conversationId_createdAt " +
                "ON messages(conversationId, createdAt)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS model_settings (" +
                "modelId TEXT NOT NULL, settingsJson TEXT NOT NULL, updatedAt INTEGER NOT NULL, " +
                "PRIMARY KEY(modelId))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS api_accounts (" +
                "id TEXT NOT NULL, accountLabel TEXT NOT NULL, projectLabel TEXT NOT NULL, " +
                "secureKeyAlias TEXT NOT NULL, isDefault INTEGER NOT NULL, createdAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, PRIMARY KEY(id))"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_api_accounts_accountLabel ON api_accounts(accountLabel)"
        )
    }

    private fun insertConversationAndMessage(db: SupportSQLiteDatabase, version: Int) {
        db.execSQL(
            "INSERT INTO conversations " +
                "(id, title, createdAt, updatedAt, selectedModelId, isArchived) " +
                "VALUES (?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("conversation-1", "Legacy conversation", 10L, 20L, "model-a", 0)
        )
        if (version >= 2) {
            db.execSQL(
                "INSERT INTO messages " +
                    "(id, conversationId, role, content, createdAt, modelId, status, attachmentsJson, generationSettingsJson) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(
                    "message-1", "conversation-1", "user", "Original message", 15L,
                    "model-a", "complete", null, "{\"temperature\":0.4}"
                )
            )
        } else {
            db.execSQL(
                "INSERT INTO messages " +
                    "(id, conversationId, role, content, createdAt, modelId, status, attachmentsJson) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(
                    "message-1", "conversation-1", "user", "Original message", 15L,
                    "model-a", "complete", null
                )
            )
        }
        db.execSQL(
            "INSERT INTO model_settings (modelId, settingsJson, updatedAt) VALUES (?, ?, ?)",
            arrayOf<Any?>("model-a", "{\"temperature\":0.4}", 20L)
        )
        db.execSQL(
            "INSERT INTO api_accounts " +
                "(id, accountLabel, projectLabel, secureKeyAlias, isDefault, createdAt, updatedAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("account-1", "Primary", "Project", "alias-1", 1, 10L, 20L)
        )
    }

    private fun assertSchemaObjectExists(
        db: SupportSQLiteDatabase,
        type: String,
        name: String
    ) {
        db.query(
            "SELECT name FROM sqlite_master WHERE type = '$type' AND name = '$name'"
        ).use { cursor ->
            assertTrue("$type $name should exist", cursor.moveToFirst())
        }
    }
}
