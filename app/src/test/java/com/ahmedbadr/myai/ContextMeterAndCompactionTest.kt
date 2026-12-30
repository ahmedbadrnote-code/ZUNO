package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextMeterAndCompactionTest {
    private fun message(
        id: String,
        role: String = if (id.startsWith("u")) "user" else "model",
        content: String = "Message $id",
        attachmentsJson: String? = null
    ) = MessageEntity(
        id = id,
        conversationId = "conversation-1",
        role = role,
        content = content,
        createdAt = id.filter { it.isDigit() }.toLongOrNull() ?: 1L,
        status = "complete",
        attachmentsJson = attachmentsJson
    )

    private fun turns(count: Int, start: Int = 1): List<CompactionSourceMessage> =
        (start until start + count).map { index ->
            CompactionSourceMessage(
                id = if (index % 2 == 1) "u$index" else "m$index",
                role = if (index % 2 == 1) "user" else "model",
                content = "Turn $index",
                createdAt = index.toLong(),
                modelId = "gemini-3.5-flash-lite",
                status = "complete"
            )
        }

    @Test
    fun practicalWorkingCeilingHonorsUserSelectionAndGemma4TpmCap() {
        val highTpm = ModelCapabilityRegistry.chatModels.first { it.id == "gemini-3.5-flash-lite" }
        assertEquals(64_000, resolveEffectiveWorkingCeiling(highTpm, 64_000).effectiveCeilingTokens)
        assertEquals(128_000, resolveEffectiveWorkingCeiling(highTpm, 128_000).effectiveCeilingTokens)
        assertEquals(200_000, resolveEffectiveWorkingCeiling(highTpm, 200_000).effectiveCeilingTokens)
        assertEquals(128_000, sanitizeWorkingCeiling(12_345))
        assertEquals(128_000, sanitizeWorkingCeiling(-1))

        val gemma = ModelCapabilityRegistry.chatModels.first { it.id == "gemma-4-26b-a4b-it" }
        val constrained = resolveEffectiveWorkingCeiling(gemma, 128_000)
        assertEquals(16_000, constrained.effectiveCeilingTokens)
        assertEquals(16_000, constrained.tpmLimit)
        assertTrue(constrained.isTpmConstrained)
    }

    @Test
    fun contextMeterBreakdownComputesFourSegmentsExcludesCompactedAttachmentsAndUsesPromptAnchor() {
        val capability = ModelCapabilityRegistry.chatModels.first { it.id == "gemini-3.5-flash-lite" }
        val image = """[{"kind":"image","fileName":"picture.webp"}]"""
        val messages = listOf(
            message("u1", attachmentsJson = image),
            message("m2"),
            message("u3", attachmentsJson = image),
            message("m4")
        )
        val checkpoint = ContextCheckpoint(
            upToMessageId = "m2",
            compactedMessageCount = 2,
            summaryText = "Earlier context summary",
            updatedAtMillis = 10L
        )
        val record = ConversationContextRecord(
            conversationId = "conversation-1",
            checkpoint = checkpoint,
            lastMeasuredPromptTokens = 25_000,
            lastMeasuredMessageId = "u3",
            updatedAtMillis = 11L
        )
        val anchored = computeContextMeterBreakdown(
            messages = messages,
            record = record,
            draft = "",
            systemInstruction = "",
            activeMemoryText = "",
            stagedImageCount = 0,
            stagedDocuments = emptyList<StoredGeminiDocument>(),
            capability = capability,
            selectedWorkingCeiling = 64_000
        )
        val uncheckpointed = computeContextMeterBreakdown(
            messages = messages,
            record = null,
            draft = "",
            systemInstruction = "",
            activeMemoryText = "",
            stagedImageCount = 0,
            stagedDocuments = emptyList<StoredGeminiDocument>(),
            capability = capability,
            selectedWorkingCeiling = 64_000
        )
        assertEquals(0.40f, anchored.compactionBufferFraction, 0.0001f)
        assertEquals(2, anchored.activeMessageCount)
        assertEquals(2, anchored.compactedMessageCount)
        assertTrue(anchored.systemAndAttachmentsTokens < uncheckpointed.systemAndAttachmentsTokens)
        assertTrue(anchored.usesMeasuredPromptAnchor)
        assertTrue(anchored.systemAndAttachmentsFraction >= 0f)
        assertTrue(anchored.messagesFraction >= 0f)
        assertTrue(anchored.freeBeforeCompactionFraction >= 0f)

        val warning = computeContextMeterBreakdown(
            messages = emptyList(),
            record = null,
            draft = "x".repeat(72_000),
            systemInstruction = "",
            activeMemoryText = "",
            stagedImageCount = 0,
            stagedDocuments = emptyList<StoredGeminiDocument>(),
            capability = capability,
            selectedWorkingCeiling = 64_000
        )
        val over = computeContextMeterBreakdown(
            messages = emptyList(),
            record = null,
            draft = "x".repeat(80_000),
            systemInstruction = "",
            activeMemoryText = "",
            stagedImageCount = 0,
            stagedDocuments = emptyList<StoredGeminiDocument>(),
            capability = capability,
            selectedWorkingCeiling = 64_000
        )
        assertTrue(warning.isApproachingCompaction)
        assertFalse(warning.isOverCompactionThreshold)
        assertTrue(over.isOverCompactionThreshold)
    }

    @Test
    fun rollingCompactionPlanPreservesRecentTailPairsAndSupportsIncrementalMerge() {
        val firstBatch = turns(8)
        val first = planRollingCompaction(firstBatch, activeCheckpoint = null)
        assertTrue(first.canCompact)
        assertEquals(4, first.newMessagesToCompact.size)
        assertEquals(4, first.preservedRecentTail.size)
        assertEquals("m4", first.targetUpToMessageId)
        assertNull(first.previousSummary)

        val checkpoint = ContextCheckpoint(
            upToMessageId = "m4",
            compactedMessageCount = 4,
            summaryText = "First rolling summary",
            updatedAtMillis = 100L
        )
        val secondBatch = firstBatch + turns(8, start = 9)
        val second = planRollingCompaction(secondBatch, activeCheckpoint = checkpoint)
        assertTrue(second.canCompact)
        assertEquals("First rolling summary", second.previousSummary)
        assertEquals(listOf("u5", "m6", "u7", "m8", "u9", "m10", "u11", "m12"), second.newMessagesToCompact.map { it.id })
        assertEquals(listOf("u13", "m14", "u15", "m16"), second.preservedRecentTail.map { it.id })

        val tooFew = planRollingCompaction(turns(1), activeCheckpoint = null)
        assertFalse(tooFew.canCompact)
    }

    @Test
    fun mutationInvalidationAndForkRemappingProtectHistoryIntegrity() {
        val messages = listOf(message("u1"), message("m2"), message("u3"), message("m4"), message("u5"))
        val previous = ContextCheckpointSnapshot("m2", 2, "Previous", 20L)
        val active = ContextCheckpoint("m4", 4, "Active", 40L, previousCheckpoint = previous)
        val record = ConversationContextRecord(
            conversationId = "conversation-1",
            checkpoint = active,
            lastMeasuredPromptTokens = 18_000,
            lastMeasuredMessageId = "u5",
            updatedAtMillis = 50L
        )

        val editedCompacted = invalidateCheckpointForMutation(record, messages, editedMessageId = "u1")
        assertNull(editedCompacted?.checkpoint)
        val editedAfterPreviousBoundary = invalidateCheckpointForMutation(record, messages, editedMessageId = "u3")
        assertEquals("m2", editedAfterPreviousBoundary?.checkpoint?.upToMessageId)
        val deletedPastBoundary = invalidateCheckpointForMutation(record, listOf(message("u1"), message("m2"), message("u3")))
        assertEquals("m2", deletedPastBoundary?.checkpoint?.upToMessageId)
        val deletedPastBothBoundaries = invalidateCheckpointForMutation(record, listOf(message("u1"), message("u3")))
        assertNull(deletedPastBothBoundaries?.checkpoint)
        val editedAfterBoundary = invalidateCheckpointForMutation(record, messages, editedMessageId = "u5")
        assertEquals("m4", editedAfterBoundary?.checkpoint?.upToMessageId)
        assertNull(editedAfterBoundary?.lastMeasuredPromptTokens)
        assertNull(editedAfterBoundary?.lastMeasuredMessageId)

        val forked = messages.mapIndexed { index, old -> old.copy(id = "fork-$index", conversationId = "forked") }
        val remapped = remapCheckpointForFork(record, messages, forked, "forked")
        assertEquals("fork-3", remapped?.checkpoint?.upToMessageId)
        assertEquals("fork-1", remapped?.checkpoint?.previousCheckpoint?.upToMessageId)
        assertNull(remapped?.lastMeasuredPromptTokens)
        assertNull(remapCheckpointForFork(record, messages, forked.take(3), "short-fork"))
    }

    @Test
    fun autoCompactionBackoffAppliesExponentialCooldownAndResetsOnSuccessOrClear() {
        val tracker = AutoCompactionBackoffTracker(baseDelayMillis = 60_000L, maxDelayMillis = 240_000L)
        val start = 1_000_000L
        assertTrue(tracker.canAttempt("c", start))
        tracker.recordFailure("c", start)
        assertFalse(tracker.canAttempt("c", start + 59_999L))
        assertTrue(tracker.canAttempt("c", start + 60_000L))
        tracker.recordFailure("c", start + 60_000L)
        assertFalse(tracker.canAttempt("c", start + 179_999L))
        assertTrue(tracker.canAttempt("c", start + 180_000L))
        tracker.recordFailure("c", start + 180_000L)
        assertTrue(tracker.canAttempt("c", start + 420_000L))
        tracker.recordFailure("c", start + 420_000L)
        assertFalse(tracker.canAttempt("c", start + 659_999L))
        assertTrue(tracker.canAttempt("c", start + 660_000L))
        tracker.recordSuccess("c")
        assertTrue(tracker.canAttempt("c", start))
        tracker.recordFailure("c", start)
        tracker.clear("c")
        assertTrue(tracker.canAttempt("c", start))
    }

    @Test
    fun contextCheckpointStoreSavesLoadsUndoesAndCleansOrphansAtomically() {
        val directory = Files.createTempDirectory("zuno-context-checkpoints")
        try {
            val store = ContextCheckpointStore(directory.toFile()) { 500L }
            val first = ContextCheckpoint("m2", 2, "First summary", 100L)
            val firstRecord = store.saveCheckpoint("keep", first, clearPromptAnchor = true)
            assertNotNull(firstRecord)
            assertEquals(first, store.loadRecord("keep")?.checkpoint)

            val anchored = store.recordPromptTokenAnchor("keep", 12_000, "m3")
            assertEquals(first, anchored?.checkpoint)
            assertEquals(12_000, anchored?.lastMeasuredPromptTokens ?: -1)

            val second = ContextCheckpoint(
                upToMessageId = "m4",
                compactedMessageCount = 4,
                summaryText = "Second summary",
                updatedAtMillis = 200L,
                previousCheckpoint = ContextCheckpointSnapshot("m2", 2, "First summary", 100L)
            )
            assertNotNull(store.saveCheckpoint("keep", second, clearPromptAnchor = true))
            val undone = store.undoCheckpoint("keep")
            assertEquals("m2", undone?.checkpoint?.upToMessageId)
            assertEquals("First summary", undone?.checkpoint?.summaryText)
            assertNull(undone?.lastMeasuredPromptTokens)
            assertNull(store.undoCheckpoint("keep"))

            store.saveCheckpoint("keep", first, clearPromptAnchor = true)
            store.saveRecord(ConversationContextRecord("gone", checkpoint = first))
            store.saveRecord(
                ConversationContextRecord(
                    "dangling",
                    checkpoint = ContextCheckpoint(
                        "missing-boundary", 4, "Dangling active",
                        300L, ContextCheckpointSnapshot("m2", 2, "Fallback", 200L)
                    )
                )
            )
            store.saveRecord(ConversationContextRecord("deleted-boundary", checkpoint = ContextCheckpoint("missing", 1, "No fallback", 1L)))

            val staleTemp = directory.resolve("checkpoint_stale.json.tmp")
            staleTemp.toFile().writeText("partial")
            Files.setLastModifiedTime(staleTemp, FileTime.fromMillis(1L))

            val deleted = store.cleanupOrphanedCheckpoints(
                validConversationIds = setOf("keep", "dangling", "deleted-boundary"),
                validMessageIds = setOf("m2", "m3", "m4"),
                staleTmpAgeMillis = 100L
            )
            assertTrue(deleted >= 3)
            assertNull(store.loadRecord("gone"))
            assertNull(store.loadRecord("deleted-boundary"))
            assertEquals("m2", store.loadRecord("dangling")?.checkpoint?.upToMessageId)
            assertFalse(Files.exists(staleTemp))

            assertTrue(store.deleteCheckpointForConversation("keep"))
            assertNull(store.loadRecord("keep"))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
