package com.ahmedbadr.myai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.local.entity.ModelSettingsEntity
import com.ahmedbadr.myai.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isArchived ASC, updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getById(conversationId: String): ConversationEntity?

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    suspend fun getAll(): List<ConversationEntity>

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :conversationId")
    suspend fun rename(conversationId: String, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET selectedModelId = :selectedModelId WHERE id = :conversationId")
    suspend fun updateSelectedModel(conversationId: String, selectedModelId: String)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :conversationId AND title = 'New conversation'")
    suspend fun renameIfDefault(conversationId: String, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET isArchived = 0 WHERE isArchived != 0")
    suspend fun unarchiveAll()

    @Query("UPDATE conversations SET isArchived = :archived, updatedAt = :updatedAt WHERE id = :conversationId")
    suspend fun setArchived(conversationId: String, archived: Boolean, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(conversation: ConversationEntity)

    @Upsert
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :conversationId")
    suspend fun updateTimestamp(conversationId: String, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteById(conversationId: String)
}

@Dao
interface MessageDao {
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt ASC, id ASC"
    )
    fun observeForConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getById(messageId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE content LIKE :pattern ESCAPE '!' ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun searchByContent(pattern: String, limit: Int = 50): List<MessageEntity>

    @Query("UPDATE messages SET content = :content, attachmentsJson = :attachmentsJson, generationSettingsJson = :generationSettingsJson WHERE id = :messageId")
    suspend fun updateContent(messageId: String, content: String, attachmentsJson: String?, generationSettingsJson: String?)

    @Query("DELETE FROM messages WHERE id IN (:messageIds)")
    suspend fun deleteByIds(messageIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun getForConversation(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)
}

@Dao
interface ModelSettingsDao {
    @Query("SELECT * FROM model_settings WHERE modelId = :modelId LIMIT 1")
    fun observeForModel(modelId: String): Flow<ModelSettingsEntity?>

    @Query("SELECT * FROM model_settings ORDER BY modelId ASC")
    fun observeAll(): Flow<List<ModelSettingsEntity>>

    @Upsert
    suspend fun upsert(settings: ModelSettingsEntity)

    @Query("DELETE FROM model_settings WHERE modelId = :modelId")
    suspend fun deleteForModel(modelId: String)
}

@Dao
interface ApiAccountDao {
    @Query("SELECT * FROM api_accounts WHERE id = :accountId LIMIT 1")
    suspend fun getById(accountId: String): ApiAccountEntity?

    @Query("SELECT * FROM api_accounts ORDER BY isDefault DESC, createdAt ASC")
    fun observeAll(): Flow<List<ApiAccountEntity>>

    @Query("SELECT * FROM api_accounts ORDER BY isDefault DESC, createdAt ASC")
    suspend fun getAll(): List<ApiAccountEntity>

    @Upsert
    suspend fun upsert(account: ApiAccountEntity)

    @Query("UPDATE api_accounts SET isDefault = 0")
    suspend fun clearDefaultFlags()

    @Query("UPDATE api_accounts SET isDefault = 1 WHERE id = :accountId")
    suspend fun setDefaultById(accountId: String)

    @Query("DELETE FROM api_accounts WHERE id = :accountId")
    suspend fun deleteById(accountId: String)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY CASE status WHEN 'pending' THEN 0 ELSE 1 END, updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE status = 'active' ORDER BY updatedAt DESC")
    suspend fun getActive(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(memory: MemoryEntity)

    @Upsert
    suspend fun upsert(memory: MemoryEntity)

    @Query("UPDATE memories SET status = 'active', updatedAt = :updatedAt WHERE id = :id AND status = 'pending'")
    suspend fun accept(id: String, updatedAt: Long)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memories")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM memories WHERE content = :content")
    suspend fun countActiveByContent(content: String): Int
}
