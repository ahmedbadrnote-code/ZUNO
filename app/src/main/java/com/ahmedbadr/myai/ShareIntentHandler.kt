package com.ahmedbadr.myai

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore

enum class ShareMediaKind { IMAGE, AUDIO, DOCUMENT, UNSUPPORTED }

enum class SharedPromptPreset(val label: String, val instruction: String) {
    SUMMARIZE("Summarize", "Summarize this clearly in concise bullet points:"),
    TRANSLATE_AR("Translate (AR)", "Translate this naturally into clear Arabic:"),
    EXPLAIN("Explain", "Explain this clearly and simply:")
}

data class SharedStreamItem(val uri: Uri, val mimeType: String?)

data class IncomingSharePayload(
    val id: Long = System.nanoTime(),
    val text: String = "",
    val items: List<SharedStreamItem> = emptyList()
) {
    val isEmpty: Boolean get() = text.isBlank() && items.isEmpty()
}

const val MAX_SHARED_TEXT_CHARS = 50_000
const val MAX_SHARED_URIS = 6

fun combineSharedText(subject: String?, text: String?, maxChars: Int = MAX_SHARED_TEXT_CHARS): String {
    val cleanSubject = subject?.trim().orEmpty()
    val cleanText = text?.trim().orEmpty()
    if (cleanSubject.isBlank() && cleanText.isBlank()) return ""
    if (cleanSubject.isNotBlank() && cleanText.isBlank()) return cleanSubject.take(maxChars)
    if (cleanSubject.isBlank()) return cleanText.take(maxChars)
    if (cleanText.contains(cleanSubject, ignoreCase = true)) return cleanText.take(maxChars)
    return "$cleanSubject\n\n$cleanText".take(maxChars)
}

fun classifySharedMimeType(mimeType: String?): ShareMediaKind {
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    if (mime.isBlank() || mime == "*/*") return ShareMediaKind.UNSUPPORTED
    return when {
        mime.startsWith("image/") -> ShareMediaKind.IMAGE
        mime.startsWith("audio/") -> ShareMediaKind.AUDIO
        mime == "application/pdf" ||
            mime.startsWith("text/") ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime in GeminiDocumentAttachmentStore.OFFICE_MIME_TYPES -> ShareMediaKind.DOCUMENT
        else -> ShareMediaKind.UNSUPPORTED
    }
}

fun applySharedPromptPreset(preset: SharedPromptPreset, currentDraft: String): String {
    val trimmed = currentDraft.trim()
    if (trimmed.isBlank()) return "${preset.instruction}\n"
    if (currentDraft.startsWith(preset.instruction)) return currentDraft
    return "${preset.instruction}\n\n$trimmed"
}

fun extractIncomingShare(intent: Intent?, contentResolver: ContentResolver): IncomingSharePayload? {
    if (intent == null || (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE)) {
        return null
    }

    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
    var rawText = intent.getStringExtra(Intent.EXTRA_TEXT)
    val clipData = intent.clipData

    if (rawText == null && intent.action == Intent.ACTION_SEND &&
        intent.type?.substringBefore(';')?.trim()?.startsWith("text/") == true
    ) {
        rawText = (0 until (clipData?.itemCount ?: 0))
            .asSequence()
            .mapNotNull { index ->
                val item = clipData?.getItemAt(index) ?: return@mapNotNull null
                if (item.uri == null) item.text?.toString() else null
            }
            .firstOrNull()
    }

    val uris = LinkedHashSet<Uri>()
    if (intent.action == Intent.ACTION_SEND) {
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
        if (uris.isEmpty()) {
            for (index in 0 until (clipData?.itemCount ?: 0)) {
                clipData?.getItemAt(index)?.uri?.let(uris::add)
            }
        }
    } else {
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.forEach(uris::add)
        if (uris.isEmpty()) {
            for (index in 0 until (clipData?.itemCount ?: 0)) {
                clipData?.getItemAt(index)?.uri?.let(uris::add)
            }
        }
    }

    val items = uris.take(MAX_SHARED_URIS).map { uri ->
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: intent.type?.takeIf { it.isNotBlank() && it != "*/*" }
        SharedStreamItem(uri, mime)
    }
    val payload = IncomingSharePayload(text = combineSharedText(subject, rawText), items = items)
    return payload.takeUnless { it.isEmpty }
}
