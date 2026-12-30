package com.ahmedbadr.myai.swarm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ahmedbadr.myai.gemini.estimateGeminiTextTokens
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

internal const val MAX_AGENT_DOCUMENTS = 6
internal const val MAX_AGENT_FILE_BYTES = 20L * 1024L * 1024L
internal const val MAX_AGENT_TOTAL_BYTES = 35L * 1024L * 1024L
internal const val MAX_EXTRACTED_CHARS_PER_DOC = 1_200_000
internal const val MAX_TOTAL_EXTRACTED_CHARS = 1_800_000
internal const val MAX_ZIP_ENTRIES = 120
internal const val MAX_ZIP_UNCOMPRESSED_BYTES = 8L * 1024L * 1024L

internal enum class AgentDocumentKind(val badge: String) {
    PDF("PDF"), DOCX("DOCX"), PPTX("PPTX"), ODT("ODT"), ZIP("ZIP"), CODE("CODE"), TEXT("TEXT")
}
internal data class SwarmDocumentSection(val label: String, val text: String)
internal data class SwarmExtractedDocument(
    val id: String, val displayName: String, val kind: AgentDocumentKind, val sizeBytes: Long,
    val sections: List<SwarmDocumentSection>, val totalChars: Int, val estimatedTokens: Int,
    val pageCount: Int? = null, val wasTruncated: Boolean = false, val warningNote: String? = null
)

internal fun classifyAgentDocumentKind(displayName: String, mimeType: String?): AgentDocumentKind? {
    val extension = displayName.substringAfterLast('.', "").lowercase()
    val mime = mimeType.orEmpty().substringBefore(';').trim().lowercase()
    return when {
        extension == "pdf" || mime == "application/pdf" -> AgentDocumentKind.PDF
        extension == "docx" || mime.contains("wordprocessingml") -> AgentDocumentKind.DOCX
        extension == "pptx" || mime.contains("presentationml") -> AgentDocumentKind.PPTX
        extension == "odt" || mime.contains("opendocument.text") -> AgentDocumentKind.ODT
        extension == "zip" || mime == "application/zip" || mime == "application/x-zip-compressed" -> AgentDocumentKind.ZIP
        extension in setOf("kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "c", "cpp", "h", "hpp", "go", "rs", "rb", "php", "swift", "dart", "sql", "sh", "bash", "html", "htm", "css", "scss", "xml", "json", "yaml", "yml", "gradle", "properties", "toml", "ini", "cfg") -> AgentDocumentKind.CODE
        extension in setOf("txt", "md", "markdown", "csv", "tsv", "log", "env") || mime.startsWith("text/") -> AgentDocumentKind.TEXT
        else -> null
    }
}

internal fun decodeTextWithBomDetection(bytes: ByteArray): String {
    val decoded = when {
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8)
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
        else -> bytes.toString(Charsets.UTF_8)
    }
    return decoded.replace("\r\n", "\n").replace('\r', '\n')
}

internal fun stripXmlToPlainText(
    xml: String,
    blockEndTags: Set<String> = setOf("p", "w:p", "a:p", "text:p", "text:h", "tr", "w:tr", "br", "w:br"),
    tabTags: Set<String> = setOf("tab", "w:tab", "tc", "w:tc")
): String {
    val out = StringBuilder(xml.length)
    var i = 0
    while (i < xml.length) {
        if (xml[i] == '<') {
            val end = xml.indexOf('>', i + 1)
            if (end < 0) break
            var tagBody = xml.substring(i + 1, end).trim()
            val closing = tagBody.startsWith("/")
            val selfClosing = tagBody.endsWith("/")
            if (closing) tagBody = tagBody.drop(1).trimStart()
            if (selfClosing) tagBody = tagBody.dropLast(1).trimEnd()
            val tag = tagBody.takeWhile { !it.isWhitespace() && it != '/' }
            if (tag in tabTags && (closing || selfClosing || tag == "tab" || tag == "w:tab")) {
                if (out.isNotEmpty() && out.last() != '\t') out.append('\t')
            } else if ((closing || selfClosing) && tag in blockEndTags) {
                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            }
            i = end + 1
        } else if (xml[i] == '&') {
            val end = xml.indexOf(';', i + 1)
            if (end in (i + 1)..(i + 12)) {
                val entity = xml.substring(i + 1, end)
                val replacement = when (entity) {
                    "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
                    else -> if (entity.startsWith("#x", true)) {
                        entity.substring(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
                    } else if (entity.startsWith("#")) {
                        entity.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
                    } else null
                }
                if (replacement != null) { out.append(replacement); i = end + 1 } else out.append(xml[i++])
            } else out.append(xml[i++])
        } else out.append(xml[i++])
    }
    val collapsed = StringBuilder(out.length)
    var newlineRun = 0
    for (c in out) {
        if (c == '\n') {
            newlineRun++
            if (newlineRun <= 2) collapsed.append(c)
        } else {
            newlineRun = 0
            collapsed.append(c)
        }
    }
    return collapsed.toString().trim()
}

private fun readZipEntryBounded(zip: ZipInputStream, remaining: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var countTotal = 0L
    while (true) {
        val count = zip.read(buffer)
        if (count < 0) break
        countTotal += count
        require(countTotal <= remaining) { "The document archive exceeds the safe uncompressed size limit." }
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

private fun sectionsFromText(text: String, linesPerSection: Int, lineLabels: Boolean): List<SwarmDocumentSection> =
    text.lines().chunked(linesPerSection).mapIndexed { index, lines ->
        val start = index * linesPerSection + 1
        val end = start + lines.size - 1
        SwarmDocumentSection(if (lineLabels) "Lines $start–$end" else "Section ${index + 1}", lines.joinToString("\n").trim())
    }.filter { it.text.isNotBlank() }

private fun makeExtracted(
    id: String, name: String, kind: AgentDocumentKind, size: Long, sections: List<SwarmDocumentSection>,
    truncated: Boolean = false, pageCount: Int? = null, warning: String? = null
): SwarmExtractedDocument {
    val text = sections.joinToString("\n") { it.text }
    return SwarmExtractedDocument(id, name, kind, size, sections, text.length, estimateGeminiTextTokens(text), pageCount, truncated, warning)
}

internal fun extractPlainTextDocument(
    id: String, displayName: String, kind: AgentDocumentKind, bytes: ByteArray,
    maxChars: Int = MAX_EXTRACTED_CHARS_PER_DOC
): SwarmExtractedDocument {
    val decoded = decodeTextWithBomDetection(bytes)
    require(decoded.isNotBlank()) { "The selected file contains no readable text." }
    val capped = decoded.take(maxChars.coerceAtLeast(0))
    require(capped.isNotBlank()) { "The selected file contains no readable text within the extraction limit." }
    return makeExtracted(id, displayName, kind, bytes.size.toLong(), sectionsFromText(capped, 160, true), capped.length < decoded.length)
}

private fun extractOfficeXml(
    id: String, name: String, bytes: ByteArray, wantedEntry: String, kind: AgentDocumentKind, maxChars: Int
): SwarmExtractedDocument {
    var text: String? = null
    var uncompressed = 0L
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        var entries = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            entries++
            require(entries <= MAX_ZIP_ENTRIES) { "The Office document contains too many archive entries." }
            if (!entry.isDirectory && entry.name == wantedEntry) {
                val data = readZipEntryBounded(zip, MAX_ZIP_UNCOMPRESSED_BYTES - uncompressed)
                uncompressed += data.size
                text = stripXmlToPlainText(decodeTextWithBomDetection(data))
                break
            }
            zip.closeEntry()
        }
    }
    val extracted = text.orEmpty()
    require(extracted.isNotBlank()) { "No readable document text was found in $name." }
    val capped = extracted.take(maxChars.coerceAtLeast(0))
    require(capped.isNotBlank()) { "No readable document text was found within the extraction limit." }
    return makeExtracted(id, name, kind, bytes.size.toLong(), sectionsFromText(capped, 120, false), capped.length < extracted.length)
}

internal fun extractDocxDocument(id: String, displayName: String, bytes: ByteArray, maxChars: Int = MAX_EXTRACTED_CHARS_PER_DOC): SwarmExtractedDocument =
    extractOfficeXml(id, displayName, bytes, "word/document.xml", AgentDocumentKind.DOCX, maxChars)

internal fun extractOdtDocument(id: String, displayName: String, bytes: ByteArray, maxChars: Int = MAX_EXTRACTED_CHARS_PER_DOC): SwarmExtractedDocument =
    extractOfficeXml(id, displayName, bytes, "content.xml", AgentDocumentKind.ODT, maxChars)

internal fun extractPptxDocument(
    id: String, displayName: String, bytes: ByteArray, maxChars: Int = MAX_EXTRACTED_CHARS_PER_DOC
): SwarmExtractedDocument {
    val slides = mutableListOf<Pair<Int, String>>()
    var totalBytes = 0L
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        var entries = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            entries++
            require(entries <= MAX_ZIP_ENTRIES) { "The PowerPoint document contains too many archive entries." }
            val name = entry.name
            if (!entry.isDirectory && name.startsWith("ppt/slides/slide") && name.endsWith(".xml")) {
                val digits = name.removePrefix("ppt/slides/slide").removeSuffix(".xml")
                val number = digits.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()
                if (number != null) {
                    val data = readZipEntryBounded(zip, MAX_ZIP_UNCOMPRESSED_BYTES - totalBytes)
                    totalBytes += data.size
                    val slideText = stripXmlToPlainText(decodeTextWithBomDetection(data)).trim()
                    if (slideText.isNotBlank()) slides += number to slideText
                }
            }
            zip.closeEntry()
        }
    }
    require(slides.isNotEmpty()) { "No readable slide text was found in $displayName." }
    var remaining = maxChars.coerceAtLeast(0)
    var truncated = false
    val sections = mutableListOf<SwarmDocumentSection>()
    for ((number, slideText) in slides.sortedBy { it.first }) {
        if (remaining <= 0) { truncated = true; break }
        val part = slideText.take(remaining)
        if (part.isNotBlank()) sections += SwarmDocumentSection("Slide $number", part)
        remaining -= part.length
        if (part.length < slideText.length) { truncated = true; break }
    }
    require(sections.isNotEmpty()) { "No readable slide text was found within the extraction limit." }
    return makeExtracted(id, displayName, AgentDocumentKind.PPTX, bytes.size.toLong(), sections, truncated)
}

internal fun extractZipCodeArchive(
    id: String, displayName: String, bytes: ByteArray, maxChars: Int = MAX_EXTRACTED_CHARS_PER_DOC
): SwarmExtractedDocument {
    val sections = mutableListOf<SwarmDocumentSection>()
    val binaryExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "pdf", "mp3", "wav", "mp4", "mov", "class", "jar", "so", "dll", "exe", "bin", "zip", "7z", "gz")
    var uncompressed = 0L
    var totalChars = 0
    var entries = 0
    var truncated = false
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            entries++
            if (entries > MAX_ZIP_ENTRIES) { truncated = true; break }
            val name = entry.name.replace('\\', '/')
            val lower = name.lowercase()
            val extension = name.substringAfterLast('.', "").lowercase()
            val unsafe = name.contains("..") || name.startsWith("/") || name.startsWith("\\") ||
                listOf(".git/", "build/", "node_modules/", "__macosx/").any { lower.contains(it) }
            val kind = classifyAgentDocumentKind(name, null)
            if (entry.isDirectory || unsafe || extension in binaryExtensions || (kind != AgentDocumentKind.CODE && kind != AgentDocumentKind.TEXT)) {
                zip.closeEntry()
                continue
            }
            val data = readZipEntryBounded(zip, MAX_ZIP_UNCOMPRESSED_BYTES - uncompressed)
            uncompressed += data.size
            val decoded = decodeTextWithBomDetection(data)
            if (decoded.contains('\u0000')) { zip.closeEntry(); continue }
            val remaining = maxChars.coerceAtLeast(0) - totalChars
            if (remaining <= 0) { truncated = true; break }
            val part = decoded.take(remaining)
            if (part.isNotBlank()) { sections += SwarmDocumentSection(name, part); totalChars += part.length }
            if (part.length < decoded.length) truncated = true
            zip.closeEntry()
            if (truncated) break
        }
    }
    require(sections.isNotEmpty()) { "No readable text or source-code files were found inside $displayName." }
    return makeExtracted(id, displayName, AgentDocumentKind.ZIP, bytes.size.toLong(), sections, truncated)
}

internal fun formatAgentDocumentSummaryLabel(documents: List<SwarmExtractedDocument>): String? = when (documents.size) {
    0 -> null
    1 -> documents.first().displayName
    else -> "${documents.first().displayName} +${documents.size - 1} files"
}

internal object AgentDocumentIntake {
    private val pdfBoxInitialized = AtomicBoolean(false)

    private fun ensurePdfBoxInitialized(context: Context) {
        if (pdfBoxInitialized.compareAndSet(false, true)) PDFBoxResourceLoader.init(context.applicationContext)
    }

    fun extractFromUri(context: Context, uri: Uri): SwarmExtractedDocument {
        var displayName = "document"
        var reportedSize = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) reportedSize = cursor.getLong(sizeIndex)
            }
        }
        val kind = classifyAgentDocumentKind(displayName, context.contentResolver.getType(uri))
            ?: throw IllegalArgumentException("Unsupported document type: $displayName")
        require(reportedSize < 0L || reportedSize <= MAX_AGENT_FILE_BYTES) { "Each document must be 20 MB or smaller." }
        val id = uri.toString().hashCode().toUInt().toString(16)
        if (kind == AgentDocumentKind.PDF) {
            ensurePdfBoxInitialized(context)
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("The selected PDF could not be opened.")
            input.use { stream ->
                try {
                    PDDocument.load(stream).use { doc ->
                        val sections = mutableListOf<SwarmDocumentSection>()
                        var chars = 0
                        var truncated = false
                        for (page in 1..doc.numberOfPages) {
                            val pageText = PDFTextStripper().apply { startPage = page; endPage = page; sortByPosition = true }.getText(doc).trim()
                            if (pageText.isBlank()) continue
                            val remaining = MAX_EXTRACTED_CHARS_PER_DOC - chars
                            if (remaining <= 0) { truncated = true; break }
                            val part = pageText.take(remaining)
                            sections += SwarmDocumentSection("Page $page", part)
                            chars += part.length
                            if (part.length < pageText.length) { truncated = true; break }
                        }
                        require(sections.isNotEmpty()) { "This PDF contains no selectable text layer (it appears to be scanned images)." }
                        return makeExtracted(id, displayName, kind, reportedSize.coerceAtLeast(0L), sections, truncated, doc.numberOfPages,
                            if (truncated) "PDF text was capped at the per-document extraction limit." else null)
                    }
                } catch (_: InvalidPasswordException) {
                    throw IllegalArgumentException("This PDF is password-protected and cannot be read.")
                }
            }
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("The selected document could not be opened.")
        val bytes = input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_AGENT_FILE_BYTES) { "Each document must be 20 MB or smaller." }
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
        return when (kind) {
            AgentDocumentKind.DOCX -> extractDocxDocument(id, displayName, bytes)
            AgentDocumentKind.PPTX -> extractPptxDocument(id, displayName, bytes)
            AgentDocumentKind.ODT -> extractOdtDocument(id, displayName, bytes)
            AgentDocumentKind.ZIP -> extractZipCodeArchive(id, displayName, bytes)
            AgentDocumentKind.CODE, AgentDocumentKind.TEXT -> extractPlainTextDocument(id, displayName, kind, bytes)
            AgentDocumentKind.PDF -> error("PDF intake must use the isolated PDFBox path.")
        }
    }
}
