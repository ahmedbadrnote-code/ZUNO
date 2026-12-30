package com.ahmedbadr.myai.gemini

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class DocumentAttachmentCategory(val wireValue: String, val badgeLabel: String) {
    PDF("pdf", "PDF"), OFFICE("office", "DOC"), TEXT("text", "TXT")
}

data class StoredGeminiDocument(
    val fileName: String, val mimeType: String, val displayName: String,
    val sizeBytes: Long, val category: DocumentAttachmentCategory
)

class GeminiDocumentAttachmentStore(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val directory = File(context.applicationContext.filesDir, "chat-documents").apply {
        if (!exists() && !mkdirs()) throw IOException("Unable to create private document storage")
    }

    companion object {
    const val MAX_DOCUMENTS_PER_REQUEST = 2
        const val MAX_BINARY_DOCUMENT_BYTES = 15 * 1024 * 1024
        const val MAX_INLINE_DOCUMENT_BYTES = 4 * 1024 * 1024
        const val MAX_TOTAL_DOCUMENT_BYTES = 20 * 1024 * 1024
        const val MAX_TEXT_DOCUMENT_BYTES = 512 * 1024
        const val MAX_EXTRACTED_TEXT_CHARS = 120_000
    
        val PDF_MIME_TYPES = setOf("application/pdf")
        val OFFICE_MIME_TYPES = setOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/msword",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.ms-powerpoint",
            "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet",
            "application/vnd.oasis.opendocument.presentation"
        )
        val TEXT_MIME_TYPES = setOf(
            "text/plain", "text/markdown", "text/csv", "text/tab-separated-values", "text/html",
            "text/css", "text/xml", "text/javascript", "application/json", "application/xml",
            "application/javascript", "application/x-yaml", "text/yaml"
        )
        val TEXT_FILE_EXTENSIONS = setOf(
            "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml", "kt", "kts",
            "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss", "sql", "log",
            "sh", "bash", "c", "cpp", "h", "hpp", "go", "rs", "rb", "php", "swift", "dart",
            "gradle", "properties", "toml", "ini", "cfg", "env"
        )
        val OFFICE_EXTENSION_TO_MIME = mapOf(
            "docx" to OFFICE_MIME_TYPES.elementAt(0), "doc" to "application/msword",
            "xlsx" to OFFICE_MIME_TYPES.elementAt(2), "xls" to "application/vnd.ms-excel",
            "pptx" to OFFICE_MIME_TYPES.elementAt(4), "ppt" to "application/vnd.ms-powerpoint",
            "odt" to "application/vnd.oasis.opendocument.text",
            "ods" to "application/vnd.oasis.opendocument.spreadsheet",
            "odp" to "application/vnd.oasis.opendocument.presentation"
        )
    
        fun supportedPickerMimeTypes(capability: ModelCapability): Array<String> = buildList {
            addAll(listOf("text/*", "application/json", "application/xml"))
            if (capability.supportsPdf) add("application/pdf")
            if (capability.supportsOfficeDocuments) addAll(OFFICE_MIME_TYPES)
            add("application/octet-stream")
        }.distinct().toTypedArray()
    
        fun isSupportedByCapability(document: StoredGeminiDocument, capability: ModelCapability): Boolean =
            when (document.category) {
                DocumentAttachmentCategory.TEXT -> true
                DocumentAttachmentCategory.PDF -> capability.supportsPdf
                DocumentAttachmentCategory.OFFICE -> capability.supportsOfficeDocuments
            }
    
        fun resolveDocumentType(reportedMime: String?, displayName: String): Pair<DocumentAttachmentCategory, String>? {
            val mime = reportedMime?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (mime in PDF_MIME_TYPES || ext == "pdf") return DocumentAttachmentCategory.PDF to "application/pdf"
            if (mime in OFFICE_MIME_TYPES) return DocumentAttachmentCategory.OFFICE to mime!!
            OFFICE_EXTENSION_TO_MIME[ext]?.let { return DocumentAttachmentCategory.OFFICE to it }
            if (mime?.startsWith("text/") == true || mime in TEXT_MIME_TYPES) {
                return DocumentAttachmentCategory.TEXT to (mime ?: "text/plain")
            }
            if (ext in TEXT_FILE_EXTENSIONS) return DocumentAttachmentCategory.TEXT to "text/plain"
            return null
        }
    
        fun encodeCombinedMetadata(images: List<StoredGeminiImage>, documents: List<StoredGeminiDocument>): String? {
            if (images.isEmpty() && documents.isEmpty()) return null
            return JSONArray().apply {
                images.forEach { image ->
                    put(JSONObject().put("fileName", image.fileName).put("mimeType", image.mimeType)
                        .put("displayName", image.displayName).put("sizeBytes", image.sizeBytes))
                }
                documents.forEach { doc ->
                    put(JSONObject().put("kind", "document").put("fileName", doc.fileName)
                        .put("mimeType", doc.mimeType).put("displayName", doc.displayName)
                        .put("sizeBytes", doc.sizeBytes).put("category", doc.category.wireValue))
                }
            }.toString()
        }
    
        fun decodeDocumentMetadata(json: String): List<StoredGeminiDocument> {
            val array = JSONArray(json)
            val docs = (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                if (item.optString("kind") != "document") return@mapNotNull null
                val name = item.optString("fileName")
                require(name.matches(Regex("[0-9a-fA-F-]{36}\\.doc"))) { "Invalid document attachment reference" }
                val category = DocumentAttachmentCategory.entries.firstOrNull { it.wireValue == item.optString("category") }
                    ?: throw IllegalArgumentException("Invalid document attachment category")
                val size = item.optLong("sizeBytes", -1L)
                require(size > 0L) { "Invalid document attachment size" }
                StoredGeminiDocument(name, item.optString("mimeType"),
                    item.optString("displayName", "document").take(160), size, category)
            }
            require(docs.size <= MAX_DOCUMENTS_PER_REQUEST) { "A message contains too many document attachments." }
            return docs
        }

        private fun maxBytesFor(category: DocumentAttachmentCategory): Long =
            if (category == DocumentAttachmentCategory.TEXT) MAX_TEXT_DOCUMENT_BYTES.toLong()
            else MAX_BINARY_DOCUMENT_BYTES.toLong()
    }

    suspend fun saveFromUri(context: Context, uri: Uri, capability: ModelCapability): StoredGeminiDocument =
            withContext(Dispatchers.IO) {
                var name = "document"
                var reportedSize = -1L
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0) name = cursor.getString(ni) ?: name
                        if (si >= 0 && !cursor.isNull(si)) reportedSize = cursor.getLong(si)
                    }
                }
                name = name.take(160)
                val resolved = GeminiDocumentAttachmentStore.resolveDocumentType(resolver.getType(uri), name)
                    ?: throw IllegalArgumentException("Choose a supported PDF, Office, text, or code document.")
                val (category, mime) = resolved
                val candidate = StoredGeminiDocument("", mime, name, 1L, category)
                require(GeminiDocumentAttachmentStore.isSupportedByCapability(candidate, capability)) {
                    "The active model does not support this document type."
                }
                val limit = if (category == DocumentAttachmentCategory.TEXT) 512L * 1024 else 15L * 1024 * 1024
                require(reportedSize == -1L || reportedSize in 1..limit) {
                    "The selected document is empty or exceeds the size limit."
                }
                val target = File(directory, "${UUID.randomUUID()}.doc")
                try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open the selected document")
                    var total = 0L
                    input.use { source ->
                        target.outputStream().buffered().use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= limit) { "The selected document exceeds the size limit." }
                                output.write(buffer, 0, count)
                            }
                            buffer.fill(0)
                        }
                    }
                    require(total > 0L) { "The selected document is empty." }
                    require(reportedSize == -1L || reportedSize == total) {
                        "The document size changed while it was being imported."
                    }
                    val stored = StoredGeminiDocument(target.name, mime, name, total, category)
                    if (category == DocumentAttachmentCategory.TEXT) decodeUtf8TextAttachment(target.readBytes())
                    stored
                } catch (error: Exception) {
                    target.delete()
                    throw error
                }
            }
    
    fun restoreBackupDocument(
        fileName: String,
        mimeType: String,
        displayName: String,
        category: DocumentAttachmentCategory,
        bytes: ByteArray
    ): StoredGeminiDocument {
        require(fileName.matches(Regex("[0-9a-fA-F-]{36}\\.doc"))) { "Invalid backup document filename." }
        val maxBytes = if (category == DocumentAttachmentCategory.TEXT) {
            MAX_TEXT_DOCUMENT_BYTES
        } else {
            MAX_BINARY_DOCUMENT_BYTES
        }
        require(bytes.isNotEmpty() && bytes.size <= maxBytes) {
            "Backup document is empty or exceeds the size limit."
        }
        when (category) {
            DocumentAttachmentCategory.PDF -> require(mimeType in PDF_MIME_TYPES) { "Invalid backup PDF MIME type." }
            DocumentAttachmentCategory.OFFICE -> require(mimeType in OFFICE_MIME_TYPES) { "Invalid backup Office MIME type." }
            DocumentAttachmentCategory.TEXT -> {
                require(mimeType.isNotBlank()) { "Backup text document MIME type is blank." }
                decodeUtf8TextAttachment(bytes)
            }
        }
        val target = File(directory, fileName)
        require(target.parentFile?.canonicalFile == directory.canonicalFile) { "Invalid backup document path." }
        require(!target.exists()) { "Backup document already exists in local storage." }
        try {
            target.writeBytes(bytes)
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return StoredGeminiDocument(target.name, mimeType, displayName.take(160), target.length(), category)
    }

        fun resolveFile(document: StoredGeminiDocument): File {
            val file = File(directory, document.fileName)
            require(file.parentFile?.canonicalFile == directory.canonicalFile) { "Invalid document attachment path" }
            require(file.isFile && file.length() in 1..maxBytesFor(document.category)) {
                "A saved document attachment is missing or invalid."
            }
            return file
        }
    
        fun readBytes(document: StoredGeminiDocument): ByteArray {
            val file = resolveFile(document)
            require(file.length() == document.sizeBytes) {
                "A saved document attachment is missing or invalid."
            }
            return file.readBytes()
        }
    
        fun readTextContent(document: StoredGeminiDocument): String {
            require(document.category == DocumentAttachmentCategory.TEXT) { "The selected attachment is not a text document." }
            return decodeUtf8TextAttachment(readBytes(document))
        }
    
        suspend fun cloneDocuments(documents: List<StoredGeminiDocument>): List<StoredGeminiDocument> =
            withContext(Dispatchers.IO) {
                if (documents.isEmpty()) emptyList() else cloneStoredDocumentFiles(directory, documents)
            }
    
        suspend fun delete(documents: List<StoredGeminiDocument>) = withContext(Dispatchers.IO) {
            documents.forEach { doc ->
                val file = File(directory, doc.fileName)
                if (file.parentFile?.canonicalFile == directory.canonicalFile &&
                    file.name.matches(Regex("[0-9a-fA-F-]{36}\\.doc"))) runCatching { file.delete() }
            }
        }
    
        suspend fun cleanupOrphanedDocuments(
            referencedFileNames: Set<String>, nowMillis: Long = System.currentTimeMillis(),
            minimumAgeMillis: Long = 24L * 60L * 60L * 1000L
        ): Int = withContext(Dispatchers.IO) {
            require(minimumAgeMillis >= 0L)
            directory.listFiles().orEmpty().count { file ->
                file.isFile && file.name.matches(Regex("[0-9a-fA-F-]{36}\\.doc")) &&
                    file.name !in referencedFileNames && nowMillis - file.lastModified() >= minimumAgeMillis && file.delete()
            }
        }
    }
    

internal fun cloneStoredDocumentFiles(
        directory: File, documents: List<StoredGeminiDocument>,
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ): List<StoredGeminiDocument> {
        val created = mutableListOf<File>()
        val copies = mutableListOf<StoredGeminiDocument>()
        try {
            documents.forEach { doc ->
                val source = File(directory, doc.fileName)
                require(source.parentFile?.canonicalFile == directory.canonicalFile) { "Invalid document attachment path" }
                val limit = if (doc.category == DocumentAttachmentCategory.TEXT) 512L * 1024 else 15L * 1024 * 1024
                require(source.isFile && source.length() in 1..limit && source.length() == doc.sizeBytes) {
                    "A saved document attachment is missing or invalid."
                }
                val target = File(directory, "${uuidGenerator()}.doc")
                require(target.parentFile?.canonicalFile == directory.canonicalFile) { "Invalid cloned document path" }
                if (!target.createNewFile()) throw IOException("Unable to create a unique cloned document file.")
                created += target
                source.inputStream().buffered().use { input ->
                    target.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                copies += doc.copy(fileName = target.name, sizeBytes = target.length())
            }
            return copies
        } catch (error: Exception) {
            created.forEach { runCatching { it.delete() } }
            throw error
        }
    }
    
    internal fun decodeUtf8TextAttachment(
        bytes: ByteArray, maxChars: Int = GeminiDocumentAttachmentStore.MAX_EXTRACTED_TEXT_CHARS
    ): String {
        require(maxChars >= 0) { "Maximum text length must not be negative." }
        require(bytes.take(4096).none { it == 0.toByte() }) { "The selected text document appears to be a binary file." }
        val offset = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = try {
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (error: Exception) {
            throw IllegalArgumentException("The selected text document is not valid UTF-8.", error)
        }
        return if (decoded.length > maxChars) decoded.take(maxChars) + "\n[Truncated due to size limit]" else decoded
}
