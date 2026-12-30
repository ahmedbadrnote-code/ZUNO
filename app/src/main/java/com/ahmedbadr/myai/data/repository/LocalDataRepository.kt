package com.ahmedbadr.myai.data.repository

import androidx.room.withTransaction
import com.ahmedbadr.myai.BranchTitleKind
import com.ahmedbadr.myai.CompactedMessageBlueprint
import com.ahmedbadr.myai.buildUniqueBranchTitle
import com.ahmedbadr.myai.data.backup.BackupConversation
import com.ahmedbadr.myai.data.backup.ChatBackup
import com.ahmedbadr.myai.data.local.MyAiDatabase
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.local.entity.ModelSettingsEntity
import com.ahmedbadr.myai.data.local.entity.MemoryEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * Local-only persistence boundary. This repository performs no network requests.
 */
class LocalDataRepository(
    private val database: MyAiDatabase
) {
    fun observeConversations(): Flow<List<ConversationEntity>> =
        database.conversationDao().observeAll()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        database.messageDao().observeForConversation(conversationId)

    suspend fun searchMessages(query: String, limit: Int = 50): List<MessageSearchHit> {
        val trimmed = query.trim()
        val pattern = buildSqlLikePattern(trimmed) ?: return emptyList()
        val safeLimit = limit.coerceIn(1, 200)
        val matchedMessages = database.messageDao().searchByContent(pattern, safeLimit)
        if (matchedMessages.isEmpty()) return emptyList()

        val titlesById = database.conversationDao().getAll().associate { it.id to it.title }
        return matchedMessages
            .filter { it.content.contains(trimmed, ignoreCase = true) }
            .map { msg ->
                MessageSearchHit(
                    conversationId = msg.conversationId,
                    conversationTitle = titlesById[msg.conversationId]?.ifBlank { "New conversation" }
                        ?: "New conversation",
                    messageId = msg.id,
                    role = msg.role,
                    snippet = buildSearchSnippet(msg.content, trimmed),
                    createdAt = msg.createdAt
                )
            }
    }

    fun observeModelSettings(modelId: String): Flow<ModelSettingsEntity?> =
        database.modelSettingsDao().observeForModel(modelId)

    fun observeAllModelSettings(): Flow<List<ModelSettingsEntity>> =
        database.modelSettingsDao().observeAll()

    fun observeApiAccounts(): Flow<List<ApiAccountEntity>> =
        database.apiAccountDao().observeAll()

    fun observeMemories(): Flow<List<MemoryEntity>> = database.memoryDao().observeAll()

    suspend fun activeMemories(): List<MemoryEntity> = database.memoryDao().getActive()

    suspend fun addMemory(title: String, content: String, source: String = "manual", status: String = "active") {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().take(80)
        val cleanContent = content.trim().take(1000)
        require(cleanTitle.isNotBlank() && cleanContent.isNotBlank()) { "Memory title and content are required." }
        require(source in setOf("manual", "suggested") && status in setOf("active", "pending"))
        if (database.memoryDao().countActiveByContent(cleanContent) > 0) return
        database.memoryDao().insert(MemoryEntity(UUID.randomUUID().toString(), cleanTitle, cleanContent, "General", source, status, now, now))
    }

    suspend fun updateMemory(id: String, title: String, content: String) {
        val existing = database.memoryDao().getActive().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Memory no longer exists.")
        val cleanTitle = title.trim().take(80)
        val cleanContent = content.trim().take(1000)
        require(cleanTitle.isNotBlank() && cleanContent.isNotBlank())
        database.memoryDao().upsert(existing.copy(title = cleanTitle, content = cleanContent, updatedAt = System.currentTimeMillis()))
    }

    suspend fun acceptMemorySuggestion(id: String) = database.memoryDao().accept(id, System.currentTimeMillis())
    suspend fun deleteMemory(id: String) = database.memoryDao().delete(id)
    suspend fun deleteAllMemories() = database.memoryDao().deleteAll()

    suspend fun snapshotConversations(): List<BackupConversation> = database.conversationDao().getAll().map { conversation ->
        BackupConversation(conversation, database.messageDao().getForConversation(conversation.id))
    }

    suspend fun importConversations(backup: ChatBackup) {
        database.withTransaction {
            backup.conversations.forEach { item ->
                database.conversationDao().insert(item.conversation)
                if (item.messages.isNotEmpty()) database.messageDao().insertAll(item.messages)
            }
        }
    }

    suspend fun renameConversation(conversationId: String, title: String) {
        val safeTitle = title.trim().take(500)
        require(safeTitle.isNotBlank()) { "Conversation title cannot be empty." }
        database.conversationDao().rename(conversationId, safeTitle, System.currentTimeMillis())
    }

    suspend fun updateConversationModel(conversationId: String, selectedModelId: String) {
        database.conversationDao().updateSelectedModel(conversationId, selectedModelId)
    }

    /**
     * Gives default-titled conversations a local title from their first user message.
     * Existing user-defined titles are never overwritten.
     */
    suspend fun ensureGeneratedConversationTitles(conversationIds: List<String>) {
        if (conversationIds.isEmpty()) return
        val dao = database.conversationDao()
        val messages = database.messageDao()
        conversationIds.forEach { conversationId ->
            val conversation = dao.getById(conversationId)
                ?.takeIf { it.title == "New conversation" } ?: return@forEach
            val firstUserMessage = messages.getForConversation(conversation.id)
                .firstOrNull { it.role == "user" } ?: return@forEach
            generatedConversationTitle(firstUserMessage.content)?.let { title ->
                dao.renameIfDefault(conversation.id, title, System.currentTimeMillis())
            }
        }
    }

    suspend fun unarchiveAllConversations() {
        database.conversationDao().unarchiveAll()
    }

    suspend fun setConversationArchived(conversationId: String, archived: Boolean) {
        database.conversationDao().setArchived(conversationId, archived, System.currentTimeMillis())
    }

    suspend fun createConversation(
        title: String = "New conversation",
        selectedModelId: String? = null
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val conversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            selectedModelId = selectedModelId
        )
        database.conversationDao().insert(conversation)
        return conversation
    }

    suspend fun appendMessage(
        conversationId: String,
        role: String,
        content: String,
        modelId: String? = null,
        status: String = "complete",
        attachmentsJson: String? = null,
        generationSettingsJson: String? = null
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = role,
            content = content,
            createdAt = now,
            modelId = modelId,
            status = status,
            attachmentsJson = attachmentsJson,
            generationSettingsJson = generationSettingsJson
        )

        database.withTransaction {
            val conversation = database.conversationDao().getById(conversationId)
                ?: throw IllegalArgumentException("Conversation does not exist: $conversationId")
            database.messageDao().insert(message)
            if (role == "user" && conversation.title == "New conversation") {
                generatedConversationTitle(content)?.let { title ->
                    database.conversationDao().renameIfDefault(conversationId, title, now)
                }
            } else {
                database.conversationDao().updateTimestamp(conversationId, now)
            }
        }
        return message
    }

    /** Replaces one user turn and atomically removes every later turn in that conversation. */
    suspend fun replaceMessageAndDeleteFollowing(
        messageId: String,
        content: String,
        attachmentsJson: String?,
        generationSettingsJson: String? = null
    ): List<MessageEntity> = database.withTransaction {
        val current = database.messageDao().getById(messageId)
            ?: throw IllegalArgumentException("Message no longer exists.")
        require(current.role == "user") { "Only user messages can be edited." }
        val ordered = database.messageDao().getForConversation(current.conversationId)
        val index = ordered.indexOfFirst { it.id == messageId }
        require(index >= 0) { "Message no longer exists in this conversation." }
        val removed = ordered.drop(index + 1)
        database.messageDao().updateContent(messageId, content.trim(), attachmentsJson, generationSettingsJson)
        if (removed.isNotEmpty()) database.messageDao().deleteByIds(removed.map { it.id })
        database.conversationDao().updateTimestamp(current.conversationId, System.currentTimeMillis())
        removed
    }

    /** Removes every turn after a chosen user message, for response regeneration. */
    suspend fun deleteMessagesAfter(messageId: String): List<MessageEntity> = database.withTransaction {
        val current = database.messageDao().getById(messageId)
            ?: throw IllegalArgumentException("Message no longer exists.")
        require(current.role == "user") { "Regeneration must start from a user message." }
        val ordered = database.messageDao().getForConversation(current.conversationId)
        val index = ordered.indexOfFirst { it.id == messageId }
        require(index >= 0) { "Message no longer exists in this conversation." }
        val removed = ordered.drop(index + 1)
        if (removed.isNotEmpty()) database.messageDao().deleteByIds(removed.map { it.id })
        database.conversationDao().updateTimestamp(current.conversationId, System.currentTimeMillis())
        removed
    }

    suspend fun getMessagesUpTo(
        conversationId: String,
        upToMessageId: String
    ): Pair<ConversationEntity, List<MessageEntity>> {
        val conversation = database.conversationDao().getById(conversationId)
            ?: throw IllegalArgumentException("Conversation no longer exists.")
        val ordered = database.messageDao().getForConversation(conversationId)
        val index = ordered.indexOfFirst { it.id == upToMessageId }
        require(index >= 0) { "Message no longer exists in this conversation." }
        return conversation to ordered.take(index + 1)
    }

    internal suspend fun getForkSource(
        conversationId: String,
        targetMessageId: String
    ): Pair<ConversationEntity, ForkSplitResult> {
        val conversation = database.conversationDao().getById(conversationId)
            ?: throw IllegalArgumentException("Conversation no longer exists.")
        val ordered = database.messageDao().getForConversation(conversationId)
        return conversation to splitMessagesForFork(ordered, targetMessageId)
    }

    suspend fun createForkedConversation(
        sourceConversation: ConversationEntity,
        sourceMessages: List<MessageEntity>,
        clonedAttachmentsByMessageId: Map<String, String?> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis(),
        existingTitles: Collection<String> = emptyList()
    ): ConversationEntity {
        val forkedConversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = buildUniqueBranchTitle(sourceConversation.title, BranchTitleKind.BRANCH, existingTitles),
            createdAt = nowMillis,
            updatedAt = nowMillis,
            selectedModelId = sourceConversation.selectedModelId,
            isArchived = false
        )
        val forkedMessages = buildForkedMessages(
            sourceMessages = sourceMessages,
            newConversationId = forkedConversation.id,
            clonedAttachmentsByMessageId = clonedAttachmentsByMessageId
        )
        database.withTransaction {
            database.conversationDao().insert(forkedConversation)
            if (forkedMessages.isNotEmpty()) {
                database.messageDao().insertAll(forkedMessages)
            }
        }
        return forkedConversation
    }

    internal suspend fun createCompactedConversation(
        sourceConversation: ConversationEntity,
        blueprints: List<CompactedMessageBlueprint>,
        clonedAttachmentsBySourceMessageId: Map<String, String?> = emptyMap(),
        existingTitles: Collection<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): ConversationEntity {
        require(blueprints.isNotEmpty()) { "Compacted conversation must include at least one message." }
        val compactedConversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = buildUniqueBranchTitle(sourceConversation.title, BranchTitleKind.COMPACT, existingTitles),
            createdAt = nowMillis,
            updatedAt = nowMillis,
            selectedModelId = sourceConversation.selectedModelId,
            isArchived = false
        )
        val compactedMessages = blueprints.map { blueprint ->
            MessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = compactedConversation.id,
                role = blueprint.role,
                content = blueprint.content,
                createdAt = blueprint.createdAt,
                modelId = blueprint.modelId,
                status = blueprint.status,
                attachmentsJson = if (
                    blueprint.sourceMessageId != null &&
                    clonedAttachmentsBySourceMessageId.containsKey(blueprint.sourceMessageId)
                ) {
                    clonedAttachmentsBySourceMessageId[blueprint.sourceMessageId]
                } else {
                    blueprint.attachmentsJson
                },
                generationSettingsJson = blueprint.generationSettingsJson
            )
        }
        database.withTransaction {
            database.conversationDao().insert(compactedConversation)
            database.messageDao().insertAll(compactedMessages)
        }
        return compactedConversation
    }

    suspend fun saveModelSettings(modelId: String, settingsJson: String) {
        database.modelSettingsDao().upsert(
            ModelSettingsEntity(
                modelId = modelId,
                settingsJson = settingsJson,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun resetModelSettings(modelId: String) {
        database.modelSettingsDao().deleteForModel(modelId)
    }

    suspend fun deleteConversation(conversationId: String): List<MessageEntity> = database.withTransaction {
        // Capture attachment metadata and commit the Room deletion before any file is removed.
        val messages = database.messageDao().getForConversation(conversationId)
        database.conversationDao().deleteById(conversationId)
        messages
    }
}

 
/** Builds a short title entirely on-device; this never calls the model/API. */
private fun generatedConversationTitle(message: String): String? {
    val normalized = message.replace(Regex("\\s+"), " ").trim().trimStart('-', '•', '#', ' ')
    if (normalized.isBlank()) return null
    val firstSentence = normalized.split(Regex("(?<=[.!؟?])\\s+"))
        .firstOrNull { it.isNotBlank() }
        ?.trim()
        .orEmpty()
    val source = firstSentence.ifBlank { normalized }
    val shortened = if (source.length > 48) source.take(47).trimEnd() + "…" else source
    return shortened.takeIf { it.isNotBlank() && it != "New conversation" }
}

/** Returns only conversations whose default title may still need generation. */
internal fun defaultTitleConversationIds(conversations: List<ConversationEntity>): List<String> =
    conversations.asSequence()
        .filter { it.title == "New conversation" }
        .map { it.id }
        .toList()


/** Builds a distinct branch title while respecting the persisted title limit. */
internal fun buildForkedConversationTitle(originalTitle: String): String =
    buildUniqueBranchTitle(originalTitle, BranchTitleKind.BRANCH)

/** Splits a fork at the selected message, keeping user drafts out of persisted history. */
internal data class ForkSplitResult(
    val persistedPrefix: List<MessageEntity>,
    val prefillUserMessage: MessageEntity?
)

internal fun splitMessagesForFork(
    ordered: List<MessageEntity>,
    targetMessageId: String
): ForkSplitResult {
    val index = ordered.indexOfFirst { it.id == targetMessageId }
    require(index >= 0) { "Message no longer exists in this conversation." }
    val target = ordered[index]
    return if (target.role == "user") {
        ForkSplitResult(
            persistedPrefix = ordered.take(index),
            prefillUserMessage = target
        )
    } else {
        ForkSplitResult(
            persistedPrefix = ordered.take(index + 1),
            prefillUserMessage = null
        )
    }
}

/** Copies a message prefix into a new conversation without reusing message IDs. */
internal fun buildForkedMessages(
    sourceMessages: List<MessageEntity>,
    newConversationId: String,
    clonedAttachmentsByMessageId: Map<String, String?> = emptyMap(),
    idGenerator: () -> String = { UUID.randomUUID().toString() }
): List<MessageEntity> = sourceMessages.map { source ->
    MessageEntity(
        id = idGenerator(),
        conversationId = newConversationId,
        role = source.role,
        content = source.content,
        createdAt = source.createdAt,
        modelId = source.modelId,
        status = source.status,
        attachmentsJson = if (clonedAttachmentsByMessageId.containsKey(source.id)) {
            clonedAttachmentsByMessageId[source.id]
        } else {
            source.attachmentsJson
        },
        generationSettingsJson = source.generationSettingsJson
    )
}
