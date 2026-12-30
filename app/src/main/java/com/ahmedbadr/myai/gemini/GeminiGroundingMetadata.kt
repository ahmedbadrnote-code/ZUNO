package com.ahmedbadr.myai.gemini

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

enum class GroundingSourceKind(val wireValue: String) {
    WEB_SEARCH("web_search"),
    URL_CONTEXT("url_context")
}

data class GroundingSource(
    val title: String,
    val uri: String,
    val kind: GroundingSourceKind = GroundingSourceKind.WEB_SEARCH
)

data class GeminiGroundingMetadata(
    val sources: List<GroundingSource> = emptyList(),
    val searchQueries: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = sources.isEmpty() && searchQueries.isEmpty()

    fun merge(other: GeminiGroundingMetadata?): GeminiGroundingMetadata {
        if (other == null) return this
        val mergedSources = LinkedHashMap<String, GroundingSource>()
        (sources + other.sources).forEach { source ->
            if (mergedSources.size < MAX_SOURCES || source.uri in mergedSources) {
                mergedSources.putIfAbsent(source.uri, source)
            }
        }
        val mergedQueries = LinkedHashMap<String, String>()
        (searchQueries + other.searchQueries).forEach { query ->
            val trimmed = query.trim()
            val key = trimmed.lowercase()
            if (trimmed.isNotBlank() && (mergedQueries.size < MAX_SEARCH_QUERIES || key in mergedQueries)) {
                mergedQueries.putIfAbsent(key, trimmed)
            }
        }
        return GeminiGroundingMetadata(mergedSources.values.toList(), mergedQueries.values.toList())
    }

    companion object {
        const val METADATA_KIND = "grounding_v1"
        private const val MAX_SOURCES = 12
        private const val MAX_SEARCH_QUERIES = 6

        fun sanitizeHttpUrl(raw: String?): String? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme ?: return null
            if (!scheme.equals("http", true) && !scheme.equals("https", true)) return null
            if (uri.host.isNullOrBlank()) return null
            return trimmed
        }

        fun fallbackTitleForUrl(url: String): String {
            val host = runCatching { URI(url).host }
                .getOrNull()
                ?.removePrefix("www.")
                ?.takeIf { it.isNotBlank() }
            return host ?: "Web source"
        }

        fun extractFromCandidate(candidate: JSONObject?): GeminiGroundingMetadata? {
            if (candidate == null) return null
            val grounding = candidate.optJSONObject("groundingMetadata")
            val searchQueries = mutableListOf<String>()
            val webSources = mutableListOf<GroundingSource>()
            grounding?.optJSONArray("webSearchQueries")?.let { queries ->
                for (index in 0 until queries.length()) {
                    val query = queries.optString(index).trim()
                    if (query.isNotBlank()) searchQueries += query
                }
            }
            grounding?.optJSONArray("groundingChunks")?.let { chunks ->
                for (index in 0 until chunks.length()) {
                    val web = chunks.optJSONObject(index)?.optJSONObject("web") ?: continue
                    val safeUri = sanitizeHttpUrl(web.optString("uri")) ?: continue
                    val title = web.optString("title").trim().ifBlank { fallbackTitleForUrl(safeUri) }
                    webSources += GroundingSource(title, safeUri, GroundingSourceKind.WEB_SEARCH)
                }
            }

            val urlSources = mutableListOf<GroundingSource>()
            candidate.optJSONObject("urlContextMetadata")
                ?.let { metadata -> metadata.optJSONArray("urlMetadata") ?: metadata.optJSONArray("url_metadata") }
                ?.let { entries ->
                    for (index in 0 until entries.length()) {
                        val item = entries.optJSONObject(index) ?: continue
                        val status = item.optString("urlRetrievalStatus")
                            .ifBlank { item.optString("status") }
                        if (status.contains("FAILED", true) || status.contains("UNSAFE", true)) continue
                        val rawUrl = item.optString("retrievedUrl")
                            .ifBlank { item.optString("retrieved_url") }
                        val safeUri = sanitizeHttpUrl(rawUrl) ?: continue
                        urlSources += GroundingSource(
                            fallbackTitleForUrl(safeUri),
                            safeUri,
                            GroundingSourceKind.URL_CONTEXT
                        )
                    }
                }

            val result = GeminiGroundingMetadata().merge(
                GeminiGroundingMetadata(webSources, searchQueries)
            ).merge(GeminiGroundingMetadata(urlSources))
            return result.takeUnless { it.isEmpty }
        }

        fun encodeForMessageMetadata(metadata: GeminiGroundingMetadata?): String? {
            if (metadata == null || metadata.isEmpty) return null
            return JSONObject()
                .put("kind", METADATA_KIND)
                .put("searchQueries", JSONArray(metadata.searchQueries))
                .put("sources", JSONArray().apply {
                    metadata.sources.forEach { source ->
                        put(JSONObject()
                            .put("title", source.title)
                            .put("uri", source.uri)
                            .put("kind", source.kind.wireValue))
                    }
                })
                .toString()
        }

        fun decodeFromMessageMetadata(json: String?): GeminiGroundingMetadata? = runCatching {
            if (json.isNullOrBlank()) return null
            val root = JSONObject(json)
            if (root.optString("kind") != METADATA_KIND) return null
            val queries = root.optJSONArray("searchQueries")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optString(index).trim().takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            val sources = root.optJSONArray("sources")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val uri = sanitizeHttpUrl(item.optString("uri")) ?: return@mapNotNull null
                    val kind = GroundingSourceKind.entries.firstOrNull {
                        it.wireValue == item.optString("kind")
                    } ?: GroundingSourceKind.WEB_SEARCH
                    GroundingSource(
                        item.optString("title").trim().ifBlank { fallbackTitleForUrl(uri) },
                        uri,
                        kind
                    )
                }
            }.orEmpty()
            GeminiGroundingMetadata().merge(GeminiGroundingMetadata(sources, queries))
                .takeUnless { it.isEmpty }
        }.getOrNull()
    }
}
