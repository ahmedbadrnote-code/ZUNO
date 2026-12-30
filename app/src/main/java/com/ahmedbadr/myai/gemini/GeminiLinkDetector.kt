package com.ahmedbadr.myai.gemini

import java.net.URI

data class DetectedDraftLinks(
    val youtubeUrls: List<String> = emptyList(),
    val webUrls: List<String> = emptyList()
) {
    val hasYouTube: Boolean get() = youtubeUrls.isNotEmpty()
    val hasWebLinks: Boolean get() = webUrls.isNotEmpty()
    val isEmpty: Boolean get() = youtubeUrls.isEmpty() && webUrls.isEmpty()
}

fun extractYouTubeVideoId(rawUrl: String): String? {
    val safe = GeminiGroundingMetadata.sanitizeHttpUrl(rawUrl) ?: return null
    val uri = runCatching { URI(safe) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val supportedHosts = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be"
    )
    if (host !in supportedHosts) return null

    val path = uri.path.orEmpty()
    val candidate = when {
        host == "youtu.be" -> path.split('/').firstOrNull { it.isNotBlank() }
        path == "/watch" || path.startsWith("/watch") -> {
            uri.rawQuery.orEmpty().split('&')
                .firstOrNull { it.substringBefore('=') == "v" }
                ?.substringAfter('=', "")
        }
        path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
        path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
        path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
        else -> null
    }?.substringBefore('?')?.substringBefore('#')

    return candidate?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
}

fun canonicalizeYouTubeUrl(rawUrl: String): String? =
    extractYouTubeVideoId(rawUrl)?.let { "https://www.youtube.com/watch?v=$it" }

fun detectLinksInText(
    text: String,
    maxYouTube: Int = 2,
    maxWeb: Int = 5
): DetectedDraftLinks {
    val youtubeUrls = LinkedHashSet<String>()
    val webUrls = LinkedHashSet<String>()
    val urlPattern = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    val trailingPunctuation = ".,;:!?)]}'\"،؛"

    urlPattern.findAll(text).forEach { match ->
        val cleaned = match.value.trimEnd { it in trailingPunctuation }
        val safe = GeminiGroundingMetadata.sanitizeHttpUrl(cleaned) ?: return@forEach
        val youtube = canonicalizeYouTubeUrl(safe)
        if (youtube != null) {
            if (youtubeUrls.size < maxYouTube) youtubeUrls += youtube
        } else {
            if (webUrls.size < maxWeb) webUrls += safe
        }
    }
    return DetectedDraftLinks(youtubeUrls.toList(), webUrls.toList())
}
