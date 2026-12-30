package com.ahmedbadr.myai.gemini

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageAttachmentLifecycleTest {
    private fun image(name: String) = StoredGeminiImage(
        fileName = name,
        mimeType = "image/jpeg",
        displayName = name,
        sizeBytes = 128L
    )

    @Test
    fun removingAnOriginalAttachmentFromEditDraftDoesNotDeleteItsFile() {
        val original = image("original.img")

        assertFalse(shouldDeleteImageWhenRemovedFromDraft(original, setOf(original.fileName)))
    }

    @Test
    fun removingANewAttachmentFromEditDraftDeletesItsFile() {
        val added = image("added.img")

        assertTrue(shouldDeleteImageWhenRemovedFromDraft(added, setOf("original.img")))
    }

    @Test
    fun discardingEditDeletesOnlyNewImagesAndKeepsOriginalAttachments() {
        val original = image("original.img")
        val added = image("added.img")

        assertEquals(
            listOf(added),
            imagesToDeleteWhenDraftIsDiscarded(listOf(original, added), setOf(original.fileName))
        )
    }

    @Test
    fun discardingNormalDraftDeletesAllSelectedImages() {
        val first = image("first.img")
        val second = image("second.img")

        assertEquals(
            listOf(first, second),
            imagesToDeleteWhenDraftIsDiscarded(listOf(first, second), emptySet())
        )
    }

    @Test
    fun failedEditSaveNeverSchedulesOriginalAttachmentsForDeletion() {
        val original = image("original.img")

        assertTrue(
            imagesToDeleteAfterEditSave(
                saveSucceeded = false,
                candidates = listOf(original),
                stillReferencedNames = emptySet()
            ).isEmpty()
        )
    }

    @Test
    fun successfulEditSaveDeletesOnlyAttachmentsNoLongerReferenced() {
        val old = image("old.img")
        val stillUsed = image("still-used.img")

        assertEquals(
            listOf(old),
            imagesToDeleteAfterEditSave(
                saveSucceeded = true,
                candidates = listOf(old, stillUsed),
                stillReferencedNames = setOf(stillUsed.fileName)
            )
        )
    }

    @Test
    fun discardCleanupDoesNotReturnDuplicateFiles() {
        val added = image("added.img")

        assertEquals(
            listOf(added),
            imagesToDeleteWhenDraftIsDiscarded(listOf(added, added), emptySet())
        )
    }
    @Test
    fun orphanSweepKeepsReferencedRecentAndUnexpectedFiles() {
        val directory = Files.createTempDirectory("zuno-image-cleanup").toFile()
        try {
            val referenced = File(directory, "11111111-1111-1111-1111-111111111111.img").apply { writeText("keep") }
            val orphan = File(directory, "22222222-2222-2222-2222-222222222222.img").apply { writeText("remove") }
            val recent = File(directory, "33333333-3333-3333-3333-333333333333.img").apply { writeText("recent") }
            val unexpected = File(directory, "notes.img").apply { writeText("unknown") }
            val now = System.currentTimeMillis()
            referenced.setLastModified(now - 48L * 60L * 60L * 1000L)
            orphan.setLastModified(now - 48L * 60L * 60L * 1000L)
            recent.setLastModified(now - 60L * 60L * 1000L)

            val selected = eligibleOrphanImageFiles(
                files = directory.listFiles()?.toList().orEmpty(),
                referencedNames = setOf(referenced.name),
                nowMillis = now,
                minimumAgeMillis = 24L * 60L * 60L * 1000L
            )

            assertEquals(listOf(orphan), selected)
            assertTrue(referenced.exists())
            assertTrue(recent.exists())
            assertTrue(unexpected.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun imageDeletionDeletesOnlyFilesInsideItsDirectory() = runBlocking {
        val directory = Files.createTempDirectory("zuno-image-delete").toFile()
        try {
            val target = File(directory, "44444444-4444-4444-4444-444444444444.img")
            target.writeText("image")
            deleteStoredImageFiles(directory, listOf(image(target.name)))
            assertFalse(target.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun databaseDeleteCompletesBeforeImageCleanupRuns() = runBlocking {
        val events = mutableListOf<String>()
        val result = deletePersistedRecordThenCleanup(
            deleteRecord = {
                events += "database"
                listOf("message-1")
            },
            cleanup = { messages ->
                assertEquals(listOf("message-1"), messages)
                events += "files"
            }
        )

        assertEquals(listOf("message-1"), result)
        assertEquals(listOf("database", "files"), events)
    }

    @Test
    fun failedDatabaseDeleteDoesNotRunImageCleanup() = runBlocking {
        var cleanupCalled = false
        try {
            deletePersistedRecordThenCleanup<List<String>>(
                deleteRecord = { throw IllegalStateException("database failure") },
                cleanup = { cleanupCalled = true }
            )
        } catch (_: IllegalStateException) {
            // Expected: filesystem cleanup must not run after a failed database operation.
        }
        assertFalse(cleanupCalled)
    }
}
