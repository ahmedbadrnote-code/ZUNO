package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.data.repository.buildForkedConversationTitle
import com.ahmedbadr.myai.data.repository.buildForkedMessages
import com.ahmedbadr.myai.data.repository.splitMessagesForFork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationBranchAndCompactionTest {

    private fun message(
        id: String,
        role: String,
        content: String = id,
        createdAt: Long = 0L,
        attachmentsJson: String? = null,
        generationSettingsJson: String? = null,
        modelId: String? = "gemini-test",
        status: String = "complete"
    ) = CompactionSourceMessage(
        id = id,
        role = role,
        content = content,
        createdAt = createdAt,
        modelId = modelId,
        status = status,
        attachmentsJson = attachmentsJson,
        generationSettingsJson = generationSettingsJson
    )

    @Test
    fun splitMessagesForForkSplitsUserIntoComposerAndAssistantIntoPersistedPrefix() {
        val ordered = listOf(
            MessageEntity("u1", "c1", "user", "first", 1L),
            MessageEntity("m1", "c1", "model", "reply", 2L),
            MessageEntity("u2", "c1", "user", "draft", 3L)
        )

        val userSplit = splitMessagesForFork(ordered, "u2")
        assertEquals(listOf("u1", "m1"), userSplit.persistedPrefix.map { it.id })
        assertEquals("u2", userSplit.prefillUserMessage?.id)

        val modelSplit = splitMessagesForFork(ordered, "m1")
        assertEquals(listOf("u1", "m1"), modelSplit.persistedPrefix.map { it.id })
        assertNull(modelSplit.prefillUserMessage)
        assertThrows(IllegalArgumentException::class.java) {
            splitMessagesForFork(ordered, "missing")
        }
    }

    @Test
    fun buildForkedMessagesAssignsFreshIdsAndAppliesClonedAttachments() {
        val source = listOf(
            MessageEntity(
                id = "source-1",
                conversationId = "old-conversation",
                role = "user",
                content = "one",
                createdAt = 10L,
                modelId = "model-a",
                status = "complete",
                attachmentsJson = """["original-image"]""",
                generationSettingsJson = """{"temperature":0.5}"""
            ),
            MessageEntity(
                id = "source-2",
                conversationId = "old-conversation",
                role = "model",
                content = "two",
                createdAt = 20L,
                modelId = "model-b",
                status = "complete",
                attachmentsJson = """["original-document"]""",
                generationSettingsJson = """{"thinking":"high"}"""
            )
        )
        val generatedIds = listOf("new-1", "new-2").iterator()

        val forked = buildForkedMessages(
            sourceMessages = source,
            newConversationId = "new-conversation",
            clonedAttachmentsByMessageId = mapOf("source-1" to "cloned-image", "source-2" to null),
            idGenerator = { generatedIds.next() }
        )

        assertEquals(listOf("new-1", "new-2"), forked.map { it.id })
        assertTrue(forked.all { it.conversationId == "new-conversation" })
        assertNotEquals(source.map { it.id }, forked.map { it.id })
        assertEquals("cloned-image", forked[0].attachmentsJson)
        assertNull(forked[1].attachmentsJson)
        assertEquals(source[0].generationSettingsJson, forked[0].generationSettingsJson)
        assertEquals(source[1].content, forked[1].content)
        assertEquals(source[1].createdAt, forked[1].createdAt)
        assertEquals(source[1].modelId, forked[1].modelId)
        assertEquals(source[1].status, forked[1].status)

        val preservedIds = generateSequence(1) { it + 1 }.iterator()
        val preserved = buildForkedMessages(
            sourceMessages = source,
            newConversationId = "another-conversation",
            idGenerator = { "fresh-${preservedIds.next()}" }
        )
        assertEquals(source.map { it.attachmentsJson }, preserved.map { it.attachmentsJson })
    }

    @Test
    fun buildForkedConversationTitleKeepsExistingBranchSuffixAndAddsOneOtherwise() {
        assertEquals("Chat (Branch)", buildForkedConversationTitle("Chat"))
        assertEquals("Chat (Branch)", buildForkedConversationTitle("Chat (Branch)"))
        assertEquals("New conversation (Branch)", buildForkedConversationTitle("  "))
        assertTrue(buildForkedConversationTitle("x".repeat(600)).length <= 500)
    }

    @Test
    fun planConversationCompactionPreservesStrictUserModelPairsAndRequiresMinimumToSummarize() {
        val oneMessage = planConversationCompaction(
            listOf(message("U1", "user")),
            keepRecentVerbatim = true
        )
        assertFalse(oneMessage.canCompact)
        assertTrue(oneMessage.messagesToSummarize.isEmpty())
        assertTrue(oneMessage.preservedVerbatimMessages.isEmpty())
        assertEquals(
            "At least 2 messages are required to summarize and compact.",
            oneMessage.reasonIfUnavailable
        )

        val sixMessages = listOf(
            message("U1", "user"),
            message("M1", "model"),
            message("U2", "user"),
            message("M2", "assistant"),
            message("U3", "user"),
            message("M3", "model")
        )
        val plan = planConversationCompaction(sixMessages, keepRecentVerbatim = true)
        assertTrue(plan.canCompact)
        assertEquals(listOf("U1", "M1", "U2", "M2"), plan.messagesToSummarize.map { it.id })
        assertEquals(listOf("U3", "M3"), plan.preservedVerbatimMessages.map { it.id })

        val unpairedTrailingUser = listOf(
            message("U1", "user"),
            message("M1", "model"),
            message("U2", "user")
        )
        val unpairedPlan = planConversationCompaction(unpairedTrailingUser, keepRecentVerbatim = true)
        assertTrue(unpairedPlan.canCompact)
        assertEquals(unpairedTrailingUser.map { it.id }, unpairedPlan.messagesToSummarize.map { it.id })
        assertTrue(unpairedPlan.preservedVerbatimMessages.isEmpty())

        val minimumPair = listOf(message("U1", "user"), message("M1", "model"))
        val minimumPlan = planConversationCompaction(minimumPair, keepRecentVerbatim = true)
        assertTrue(minimumPlan.canCompact)
        assertEquals(minimumPair.map { it.id }, minimumPlan.messagesToSummarize.map { it.id })
        assertTrue(minimumPlan.preservedVerbatimMessages.isEmpty())
    }

    @Test
    fun buildCompactedMessageBlueprintsAssignsStrictlyAscendingTimestampsAfterSummaryAndAck() {
        val preserved = listOf(
            message("old-user", "user", createdAt = 100L, attachmentsJson = """["image"]"""),
            message("old-model", "assistant", createdAt = 200L, modelId = null)
        )
        val blueprints = buildCompactedMessageBlueprints(
            summaryText = "Useful summary",
            summarizedMessageCount = 8,
            preservedVerbatimMessages = preserved,
            activeModelId = "active-model",
            baseTimestampMillis = 5_000L
        )

        assertEquals(listOf(5_000L, 5_001L, 5_002L, 5_003L), blueprints.map { it.createdAt })
        assertEquals(listOf("user", "model", "user", "model"), blueprints.map { it.role })
        assertEquals("active-model", blueprints[0].modelId)
        assertEquals("active-model", blueprints[1].modelId)
        assertEquals("active-model", blueprints[3].modelId)
        assertEquals("old-user", blueprints[2].sourceMessageId)
        assertEquals("old-model", blueprints[3].sourceMessageId)
        assertEquals(preserved[0].attachmentsJson, blueprints[2].attachmentsJson)
        assertEquals("Useful summary", blueprints[0].content.substringAfter("\n\n"))
        assertEquals(COMPACTION_ACK_MESSAGE, blueprints[1].content)
        assertTrue(blueprints.all { it.status == "complete" })
        assertNull(blueprints[0].attachmentsJson)
        assertNull(blueprints[0].generationSettingsJson)
    }

    @Test
    fun buildCompactionTranscriptUsesAttachmentTagsAndRespectsMaxChars() {
        val tagged = message("u1", "user", content = "Please inspect this.", modelId = null).copy(
            attachmentTags = listOf("Image: photo.jpg", "Document: spec.pdf")
        )
        val transcript = buildCompactionTranscript(listOf(tagged))
        assertTrue(transcript.contains("User:\nPlease inspect this."))
        assertTrue(transcript.contains("[Image: photo.jpg]"))
        assertTrue(transcript.contains("[Document: spec.pdf]"))

        val oversized = (1..30).map { index ->
            message("m$index", if (index % 2 == 1) "user" else "model", content = "message-$index " + "x".repeat(80))
        }
        val compactTranscript = buildCompactionTranscript(oversized, maxChars = 300)
        assertTrue(compactTranscript.length <= 300)
        assertTrue(compactTranscript.contains("[... earlier middle messages omitted for length ...]"))
        assertTrue(compactTranscript.startsWith("User:"))
        assertTrue(compactTranscript.endsWith("x"))
        assertTrue(buildCompactionTranscript(oversized, maxChars = 10).length <= 256)
    }

    @Test
    fun buildCompactionPromptAndSummaryWrapperPreserveLanguageInstructionsAndRejectBlankSummary() {
        val prompt = buildCompactionPrompt("User:\nمرحبا")
        assertTrue(prompt.contains("exact same primary language"))
        assertTrue(prompt.contains("Goal & Context"))
        assertTrue(prompt.contains("Current State & Next Steps"))
        assertTrue(prompt.contains("--- BEGIN TRANSCRIPT ---"))
        assertTrue(prompt.contains("User:\nمرحبا"))

        val wrapped = wrapCompactedSummaryMessage("  Summary text  ", 4)
        assertTrue(wrapped.startsWith("[Compacted Context · Summarized 4 earlier messages]"))
        assertTrue(wrapped.endsWith("Summary text"))
        assertEquals("[Compacted Context · Existing]", wrapCompactedSummaryMessage("[Compacted Context · Existing]", 4))
        assertThrows(IllegalArgumentException::class.java) {
            wrapCompactedSummaryMessage("  ", 2)
        }
    }

    @Test
    fun buildUniqueBranchTitleStripsStackedSuffixesAvoidsDuplicatesAndRespectsMaxLength() {
        assertEquals(
            "Chat (Compact)",
            buildUniqueBranchTitle("Chat (Branch)", BranchTitleKind.COMPACT)
        )
        assertEquals(
            "Chat (Compact 3)",
            buildUniqueBranchTitle(
                "Chat (Compact)",
                BranchTitleKind.COMPACT,
                existingTitles = listOf("Chat (Compact)", "Chat (Compact 2)")
            )
        )
        assertEquals(
            "New conversation (Branch)",
            buildUniqueBranchTitle("   ", BranchTitleKind.BRANCH)
        )
        assertEquals(
            "Chat (Compact)",
            buildUniqueBranchTitle("Chat (Branch 4) (Compact 2)", BranchTitleKind.COMPACT)
        )
        assertTrue(
            buildUniqueBranchTitle("x".repeat(700), BranchTitleKind.BRANCH, maxLength = 500).length <= 500
        )
    }

    @Test
    fun selectRecommendedCompactionModelIdProtectsGemmaTpmAndHighTierRpd() {
        val candidates = listOf(
            CompactionModelOption("gemma-4-26b-a4b-it", tpmLimit = 16_000, rpdLimit = 14_400),
            CompactionModelOption("gemini-helium", tpmLimit = 250_000, rpdLimit = 20),
            CompactionModelOption("gemini-2.5-flash-lite", tpmLimit = 250_000, rpdLimit = 500)
        )
        assertEquals(
            "gemini-2.5-flash-lite",
            selectRecommendedCompactionModelId("gemma-4-26b-a4b-it", candidates)
        )
        assertEquals(
            "gemini-2.5-flash-lite",
            selectRecommendedCompactionModelId("gemini-helium", candidates)
        )
        assertEquals(
            "gemini-2.5-flash-lite",
            selectRecommendedCompactionModelId("gemini-2.5-flash-lite", candidates)
        )
        assertEquals("fallback", selectRecommendedCompactionModelId("fallback", emptyList<CompactionModelOption>()))
    }

    @Test
    fun shouldSuggestCompactionAndSavingsEstimateReflectFreeTierThresholds() {
        assertTrue(shouldSuggestCompaction(messageCount = 4, estimatedOrVerifiedTokens = 6_400, modelTpmLimit = 16_000))
        assertTrue(shouldSuggestCompaction(messageCount = 10, estimatedOrVerifiedTokens = 100, modelTpmLimit = 0))
        assertFalse(shouldSuggestCompaction(messageCount = 3, estimatedOrVerifiedTokens = 20_000, modelTpmLimit = 16_000))
        assertTrue(shouldSuggestCompaction(messageCount = 4, estimatedOrVerifiedTokens = 8_000, modelTpmLimit = 0))

        assertEquals(0, estimateTextTokens("   "))
        assertEquals(2, estimateTextTokens("  abcde  "))
        assertEquals(
            CompactionSavingsEstimate(beforeTokens = 1_000, afterTokens = 250, savedTokens = 750, savedPercent = 75),
            estimateCompactionSavings(1_000, 250)
        )
        assertEquals(
            CompactionSavingsEstimate(beforeTokens = 0, afterTokens = 0, savedTokens = 0, savedPercent = 0),
            estimateCompactionSavings(-10, -20)
        )
        assertEquals(0, estimateCompactionSavings(100, 200).savedTokens)
        assertEquals(99, estimateCompactionSavings(100, 0).savedPercent)
    }
}
