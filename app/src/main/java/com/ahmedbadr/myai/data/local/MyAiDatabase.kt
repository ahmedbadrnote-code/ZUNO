package com.ahmedbadr.myai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ahmedbadr.myai.data.local.dao.ApiAccountDao
import com.ahmedbadr.myai.data.local.dao.ConversationDao
import com.ahmedbadr.myai.data.local.dao.MessageDao
import com.ahmedbadr.myai.data.local.dao.ModelSettingsDao
import com.ahmedbadr.myai.data.local.dao.MemoryDao
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.local.entity.ModelSettingsEntity
import com.ahmedbadr.myai.data.local.entity.MemoryEntity

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        ModelSettingsEntity::class,
        ApiAccountEntity::class,
        MemoryEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class MyAiDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun modelSettingsDao(): ModelSettingsDao
    abstract fun apiAccountDao(): ApiAccountDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        const val DATABASE_NAME = "my_ai_local.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE messages ADD COLUMN generationSettingsJson TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS memories (id TEXT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, category TEXT NOT NULL, source TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_memories_status_updatedAt ON memories(status, updatedAt)")
            }
        }

        @Volatile
        private var INSTANCE: MyAiDatabase? = null

        fun getInstance(context: Context): MyAiDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyAiDatabase::class.java,
                    DATABASE_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
