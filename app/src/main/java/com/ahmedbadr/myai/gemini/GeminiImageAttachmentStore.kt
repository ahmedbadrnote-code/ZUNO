package com.ahmedbadr.myai.gemini

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class StoredGeminiImage(
    val fileName: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long
)

/**
 * Keeps selected chat images in app-private storage. Only small metadata is stored
 * in Room; image bytes are read when building a Gemini request.
 */
class GeminiImageAttachmentStore(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val directory = File(context.applicationContext.filesDir, "chat-images").apply {
        if (!exists() && !mkdirs()) throw IOException("Unable to create private image storage")
    }

    suspend fun saveFromUri(context: Context, uri: Uri): StoredGeminiImage = withContext(Dispatchers.IO) {
        val mime = resolver.getType(uri)?.lowercase()
            ?: throw IllegalArgumentException("The selected file has no recognized image type")
        require(mime in GeminiGenerateContentClient.SUPPORTED_IMAGE_MIME_TYPES) {
            "Choose a JPEG, PNG, WebP, HEIC, or HEIF image."
        }
        var displayName = "image"
        var reportedSize = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) reportedSize = cursor.getLong(sizeIndex)
            }
        }
        require(reportedSize == -1L || reportedSize in 1..GeminiGenerateContentClient.MAX_IMAGE_BYTES.toLong()) {
            "Each image must be larger than 0 bytes and no larger than 8 MB."
        }
        val target = File(directory, "${UUID.randomUUID()}.img")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("Unable to open the selected image")
            input.use { source ->
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= GeminiGenerateContentClient.MAX_IMAGE_BYTES) {
                            "The selected image exceeds the 8 MB app limit."
                        }
                        output.write(buffer, 0, count)
                    }
                    buffer.fill(0)
                    require(total > 0L) { "The selected image is empty." }
                    require(reportedSize == -1L || reportedSize == total) { "The image size changed while it was being imported." }
                }
            }
            StoredGeminiImage(target.name, mime, displayName.take(160), target.length())
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    fun restoreBackupImage(fileName: String, mimeType: String, displayName: String, bytes: ByteArray): StoredGeminiImage {
        require(fileName.matches(Regex("[0-9a-fA-F-]{36}\\.img"))) { "Invalid backup image filename." }
        require(mimeType in GeminiGenerateContentClient.SUPPORTED_IMAGE_MIME_TYPES) { "Unsupported image type in backup." }
        require(bytes.isNotEmpty() && bytes.size <= GeminiGenerateContentClient.MAX_IMAGE_BYTES) { "Backup image is empty or exceeds 8 MB." }
        val target = File(directory, fileName)
        require(!target.exists()) { "Backup image already exists in local storage." }
        try {
            target.writeBytes(bytes)
            return StoredGeminiImage(target.name, mimeType, displayName.take(160), target.length())
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    fun encodeMetadata(images: List<StoredGeminiImage>): String = JSONArray().apply {
        images.forEach { image ->
            put(JSONObject()
                .put("fileName", image.fileName)
                .put("mimeType", image.mimeType)
                .put("displayName", image.displayName)
                .put("sizeBytes", image.sizeBytes))
        }
    }.toString()

    fun decodeMetadata(json: String): List<StoredGeminiImage> {
        val array = JSONArray(json)
        val imageItems = (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            if (item.optString("kind") == "document") null else item
        }
        require(imageItems.size <= GeminiGenerateContentClient.MAX_IMAGES_PER_REQUEST) {
            "A message contains too many image attachments."
        }
        return imageItems.map { item ->
            val fileName = item.getString("fileName")
            require(fileName.matches(Regex("[0-9a-fA-F-]{36}\\.img"))) { "Invalid image attachment reference" }
            val mime = item.getString("mimeType")
            require(mime in GeminiGenerateContentClient.SUPPORTED_IMAGE_MIME_TYPES) { "Unsupported image type" }
            StoredGeminiImage(
                fileName = fileName,
                mimeType = mime,
                displayName = item.optString("displayName", "image").take(160),
                sizeBytes = item.getLong("sizeBytes")
            )
        }
    }

    fun read(image: StoredGeminiImage): ByteArray {
        val file = File(directory, image.fileName)
        require(file.parentFile?.canonicalFile == directory.canonicalFile) { "Invalid image attachment path" }
        require(file.isFile && file.length() in 1..GeminiGenerateContentClient.MAX_IMAGE_BYTES.toLong()) {
            "A saved image attachment is missing or invalid."
        }
        return file.readBytes()
    }

    /** Removes only old UUID image files that are not referenced by persisted messages. */
    suspend fun cleanupOrphanedImages(
        referencedFileNames: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
        minimumAgeMillis: Long = 24L * 60L * 60L * 1000L
    ): Int = withContext(Dispatchers.IO) {
        require(minimumAgeMillis >= 0L)
        val candidates = eligibleOrphanImageFiles(
            files = directory.listFiles()?.toList().orEmpty(),
            referencedNames = referencedFileNames,
            nowMillis = nowMillis,
            minimumAgeMillis = minimumAgeMillis
        )
        candidates.count { file -> runCatching { file.delete() }.getOrDefault(false) }
    }

    suspend fun cloneImages(images: List<StoredGeminiImage>): List<StoredGeminiImage> = withContext(Dispatchers.IO) {
        if (images.isEmpty()) emptyList() else cloneStoredImageFiles(directory, images)
    }

    suspend fun delete(images: List<StoredGeminiImage>) {
        deleteStoredImageFiles(directory, images)
    }
}

/**
 * Creates independent copies of stored image files for a forked conversation.
 * Any partially created copies are removed if cloning fails.
 */
internal fun cloneStoredImageFiles(
    directory: File,
    images: List<StoredGeminiImage>,
    uuidGenerator: () -> String = { UUID.randomUUID().toString() }
): List<StoredGeminiImage> {
    val createdFiles = mutableListOf<File>()
    val clonedImages = mutableListOf<StoredGeminiImage>()
    try {
        images.forEach { image ->
            val source = File(directory, image.fileName)
            require(source.parentFile?.canonicalFile == directory.canonicalFile) {
                "Invalid image attachment path"
            }
            require(
                source.isFile &&
                    source.length() in 1..GeminiGenerateContentClient.MAX_IMAGE_BYTES.toLong()
            ) {
                "A saved image attachment is missing or invalid."
            }

            val target = File(directory, "${uuidGenerator()}.img")
            require(target.parentFile?.canonicalFile == directory.canonicalFile) {
                "Invalid cloned image path"
            }
            if (!target.createNewFile()) {
                throw IOException("Unable to create a unique cloned image file.")
            }
            createdFiles += target
            source.inputStream().buffered().use { input ->
                target.outputStream().buffered().use { output -> input.copyTo(output) }
            }
            clonedImages += StoredGeminiImage(
                fileName = target.name,
                mimeType = image.mimeType,
                displayName = image.displayName,
                sizeBytes = target.length()
            )
        }
        return clonedImages
    } catch (error: Exception) {
        createdFiles.forEach { file -> runCatching { file.delete() } }
        throw error
    }
}
