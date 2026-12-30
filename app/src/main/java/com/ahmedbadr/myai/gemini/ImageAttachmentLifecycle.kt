package com.ahmedbadr.myai.gemini

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val UUID_IMAGE_FILE_NAME = Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.img")

/** Selects only stale, app-generated UUID image files that are no longer referenced. */
internal fun eligibleOrphanImageFiles(
    files: List<File>,
    referencedNames: Set<String>,
    nowMillis: Long,
    minimumAgeMillis: Long
): List<File> {
    require(minimumAgeMillis >= 0L)
    val oldestEligibleTime = nowMillis - minimumAgeMillis
    return files.filter { file ->
        file.isFile &&
            UUID_IMAGE_FILE_NAME.matches(file.name) &&
            file.name !in referencedNames &&
            file.lastModified() > 0L &&
            file.lastModified() <= oldestEligibleTime
    }
}

/** Executes filesystem cleanup only after the persistent record deletion has succeeded. */
internal suspend fun <T> deletePersistedRecordThenCleanup(
    deleteRecord: suspend () -> T,
    cleanup: suspend (T) -> Unit
): T {
    val deletedRecord = deleteRecord()
    cleanup(deletedRecord)
    return deletedRecord
}

/**
 * Returns only newly imported draft images. Images already attached to the message being
 * edited remain owned by the persisted message until the edit is successfully saved.
 */
internal fun imagesToDeleteWhenDraftIsDiscarded(
    selectedImages: List<StoredGeminiImage>,
    originalImageNames: Set<String>
): List<StoredGeminiImage> =
    selectedImages.filterNot { it.fileName in originalImageNames }
        .distinctBy { it.fileName }

/** Original attachments must remain on disk while an edit is only a draft. */
internal fun shouldDeleteImageWhenRemovedFromDraft(
    image: StoredGeminiImage,
    originalImageNames: Set<String>
): Boolean = image.fileName !in originalImageNames

/**
 * Persisted attachments are eligible for cleanup only after the message replacement succeeds.
 * Returning no candidates on failure keeps the original message's files intact.
 */
internal fun imagesToDeleteAfterEditSave(
    saveSucceeded: Boolean,
    candidates: List<StoredGeminiImage>,
    stillReferencedNames: Set<String>
): List<StoredGeminiImage> {
    if (!saveSucceeded) return emptyList()
    return candidates.filterNot { it.fileName in stillReferencedNames }
        .distinctBy { it.fileName }
}


/** Performs image-file deletion off the caller (usually UI) dispatcher. */
internal suspend fun deleteStoredImageFiles(
    directory: File,
    images: List<StoredGeminiImage>
) = withContext(Dispatchers.IO) {
    val canonicalDirectory = directory.canonicalFile
    images.forEach { image ->
        val file = File(directory, image.fileName)
        if (file.parentFile?.canonicalFile == canonicalDirectory) {
            runCatching { file.delete() }
        }
    }
}
