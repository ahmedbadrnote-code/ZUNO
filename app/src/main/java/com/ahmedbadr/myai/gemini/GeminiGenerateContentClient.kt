package com.ahmedbadr.myai.gemini
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okio.ByteString

data class GeminiImagePart(
    val mimeType: String,
    val data: ByteArray
)

data class GeminiDocumentPart(
    val mimeType: String,
    val inlineData: ByteArray? = null,
    val fileUri: String? = null,
    val category: DocumentAttachmentCategory = DocumentAttachmentCategory.PDF
)

data class GeminiTurn(
    val role: String,
    val text: String,
    val images: List<GeminiImagePart> = emptyList(),
    val documents: List<GeminiDocumentPart> = emptyList(),
    val youtubeUrls: List<String> = emptyList()
)
internal data class GeminiGenerateDetailedResult(
    val text: String,
    val grounding: GeminiGroundingMetadata? = null,
    val finishReason: String? = null,
    val totalTokens: Int? = null,
    val blockedBySafety: Boolean = false
)

data class GeminiStreamEvent(
    val text: String = "",
    val usage: GeminiUsageMetadata? = null,
    val accountId: String? = null,
    val grounding: GeminiGroundingMetadata? = null,
    val finishReason: String? = null
)


class GeminiApiException(
    val httpStatus: Int,
    message: String,
    val retryAfterSeconds: Long? = null,
    val errorReason: String? = null,
    val errorService: String? = null,
    val isDailyQuotaExceeded: Boolean = false
) : Exception(message)

internal data class GeminiApiErrorMetadata(
    val reason: String?,
    val service: String?
)

/**
 * Minimal REST client for Gemini GenerateContent.
 *
 * The API key is supplied per request and is never persisted or logged here.
 * Callers own and must clear the supplied key byte array after this call.
 */
class GeminiGenerateContentClient(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 90_000,
    private val streamReadTimeoutMs: Int = 180_000
) {
    suspend fun generate(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings = ModelCapabilityRegistry.defaultSettings(modelId),
        onRequestAccepted: (() -> Unit)? = null,
        onTokenUsage: ((Int) -> Unit)? = null,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags()
    ): String = withContext(Dispatchers.IO) {
        val requestBody = buildRequestBody(modelId, apiKey, turns, settings, featureFlags)
        val connection = (URL("$BASE_URL/$modelId:generateContent").openConnection() as HttpURLConnection)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { connection.disconnect() }
        }
        try {
            try {
                configure(connection, apiKey)
                connection.readTimeout = readTimeoutMs
                connection.outputStream.use { output ->
                    output.write(requestBody.toByteArray(StandardCharsets.UTF_8))
                }

                val status = connection.responseCode
                val responseText = readResponseBody(connection, status)
                if (status !in 200..299) {
                    throw apiException(connection, status, responseText)
                }
                onRequestAccepted?.invoke()
                parseTotalTokenCount(responseText)?.let { onTokenUsage?.invoke(it) }
                parseCompleteResponse(responseText)
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                throw error
            }
        } finally {
            cancelHandle?.dispose()
            connection.disconnect()
        }
    }

    internal suspend fun generateDetailed(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings = ModelCapabilityRegistry.defaultSettings(modelId),
        onRequestAccepted: (() -> Unit)? = null,
        onTokenUsage: ((Int) -> Unit)? = null,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags(),
        responseMimeType: String? = null
    ): GeminiGenerateDetailedResult = withContext(Dispatchers.IO) {
        val requestBody = buildRequestBody(modelId, apiKey, turns, settings, featureFlags, responseMimeType)
        val connection = (URL("$BASE_URL/$modelId:generateContent").openConnection() as HttpURLConnection)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { connection.disconnect() }
        }
        try {
            try {
                configure(connection, apiKey)
                connection.readTimeout = readTimeoutMs
                connection.outputStream.use { output ->
                    output.write(requestBody.toByteArray(StandardCharsets.UTF_8))
                }
                val status = connection.responseCode
                val responseText = readResponseBody(connection, status)
                if (status !in 200..299) throw apiException(connection, status, responseText)
                onRequestAccepted?.invoke()
                val parsed = parseDetailedResponse(responseText)
                parsed.totalTokens?.let { onTokenUsage?.invoke(it) }
                parsed
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                throw error
            }
        } finally {
            cancelHandle?.dispose()
            connection.disconnect()
        }
    }

    /**
     * Emits only user-visible text deltas from the official streamGenerateContent
     * SSE endpoint. The flow is cold: the request starts only when collected.
     * Cancellation closes the HTTP connection and propagates to the collector.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun stream(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings = ModelCapabilityRegistry.defaultSettings(modelId),
        onRequestAccepted: (() -> Unit)? = null,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags()
    ): Flow<GeminiStreamEvent> = callbackFlow {
        val requestBody = withContext(Dispatchers.IO) { buildRequestBody(modelId, apiKey, turns, settings, featureFlags) }
        val connection = (URL("$BASE_URL/$modelId:streamGenerateContent?alt=sse")
            .openConnection() as HttpURLConnection)

        val worker = launch(Dispatchers.IO) {
            try {
                configure(connection, apiKey)
                connection.readTimeout = streamReadTimeoutMs
                connection.setRequestProperty("Accept", "text/event-stream")
                connection.outputStream.use { output ->
                    output.write(requestBody.toByteArray(StandardCharsets.UTF_8))
                }

                val status = connection.responseCode
                if (status !in 200..299) {
                    throw apiException(connection, status, readResponseBody(connection, status))
                }
                onRequestAccepted?.invoke()

                var sawFinishReason = false
                var emittedText = false
                var lastFinishReason: String? = null
                val eventData = StringBuilder()

                suspend fun dispatchEvent() {
                    if (eventData.isEmpty()) return
                    val payload = eventData.toString()
                    eventData.setLength(0)
                    if (payload == "[DONE]") {
                        sawFinishReason = true
                        return
                    }
                    val chunk = GeminiStreamParser.parse(payload)
                    chunk.errorMessage?.let { throw IOException(it) }
                    if (chunk.text.isNotEmpty()) emittedText = true
                    if (chunk.finishReason != null) lastFinishReason = chunk.finishReason
                    if (chunk.text.isNotEmpty() || chunk.usage != null || chunk.grounding != null || chunk.finishReason != null) {
                        send(GeminiStreamEvent(
                            text = chunk.text,
                            usage = chunk.usage,
                            grounding = chunk.grounding,
                            finishReason = chunk.finishReason
                        ))
                    }
                    if (chunk.finished) sawFinishReason = true
                }

                BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) {
                            dispatchEvent()
                        } else if (line.startsWith("data:")) {
                            if (eventData.isNotEmpty()) eventData.append('\n')
                            eventData.append(line.substringAfter("data:").trimStart())
                        }
                        // SSE comments, event names, and IDs are intentionally ignored.
                    }
                    dispatchEvent()
                }

                if (!sawFinishReason) {
                    throw IOException("Gemini stream ended before the response was complete")
                }
                if (!emittedText) {
                    val blockedMessage = GeminiErrorExplainer.explainBlockedEmptyFinishReason(lastFinishReason)
                    throw IOException(blockedMessage ?: "Gemini returned no text")
                }
                close()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                close(error)
            } finally {
                connection.disconnect()
            }
        }

        awaitClose {
            worker.cancel()
            connection.disconnect()
        }
    }

    internal fun buildRequestBody(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags(),
        responseMimeType: String? = null
    ): String {
        require(MODEL_ID_PATTERN.matches(modelId)) { "Invalid Gemini model ID" }
        require(apiKey.isNotEmpty()) { "API key is empty" }
        require(turns.isNotEmpty()) { "Conversation has no messages" }
        val capability = ModelCapabilityRegistry.require(modelId)
        val effectiveFlags = ModelCapabilityRegistry.sanitizeFeatureFlags(modelId, featureFlags)
        val validatedSettings = ModelCapabilityRegistry.validate(modelId, settings)
        val totalYouTubeUrls = turns.sumOf { it.youtubeUrls.size }
        if (totalYouTubeUrls > 0) {
            require(capability.supportsYouTubeUrl) { "YouTube video understanding is not supported by this model" }
            require(totalYouTubeUrls <= MAX_YOUTUBE_URLS_PER_REQUEST) {
                "Up to $MAX_YOUTUBE_URLS_PER_REQUEST YouTube links can be analyzed per request"
            }
        }
        val imageParts = turns.flatMap { it.images }
        val documentParts = turns.flatMap { it.documents }
        require(documentParts.size <= GeminiDocumentAttachmentStore.MAX_DOCUMENTS_PER_REQUEST) {
            "Choose no more than two documents per request."
        }
        documentParts.forEach { doc ->
            val hasInlineData = doc.inlineData != null
            val hasFileUri = !doc.fileUri.isNullOrBlank()
            require(hasInlineData.xor(hasFileUri)) {
                "A document attachment must provide either inline data or a file URI."
            }
            if (doc.inlineData != null) {
                require(doc.inlineData.isNotEmpty() &&
                    doc.inlineData.size <= GeminiDocumentAttachmentStore.MAX_INLINE_DOCUMENT_BYTES) {
                    "A document attachment is empty or too large for inline upload."
                }
            }
            if (doc.category == DocumentAttachmentCategory.PDF || doc.mimeType == "application/pdf") {
                require(capability.supportsPdf) { "The selected model does not support PDF attachments." }
            }
            if (doc.category == DocumentAttachmentCategory.OFFICE ||
                doc.mimeType in GeminiDocumentAttachmentStore.OFFICE_MIME_TYPES) {
                require(capability.supportsOfficeDocuments) {
                    "The selected model does not support Office document attachments. Switch to Gemini 4 Hydrogen or Gemini Helium."
                }
            }
        }
        require(imageParts.size <= MAX_IMAGES_PER_REQUEST) { "Choose no more than four images per request." }
        require(imageParts.all { it.mimeType in SUPPORTED_IMAGE_MIME_TYPES && it.data.isNotEmpty() && it.data.size <= MAX_IMAGE_BYTES }) {
            "An image is empty, too large, or uses an unsupported image format."
        }
        require(imageParts.sumOf { it.data.size.toLong() } <= MAX_TOTAL_IMAGE_BYTES) {
            "The combined image size is too large. Reduce the number or size of images."
        }
        require(imageParts.isEmpty() || "image" in capability.inputTypes) {
            "The selected model does not support image input."
        }
        return JSONObject().apply {
            put("contents", JSONArray().apply {
                turns.forEach { turn ->
                    val role = when (turn.role.lowercase()) {
                        "user" -> "user"
                        "model", "assistant" -> "model"
                        else -> throw IllegalArgumentException("Unsupported conversation role")
                    }
                    require(turn.text.isNotBlank() || turn.images.isNotEmpty() || turn.documents.isNotEmpty() || turn.youtubeUrls.isNotEmpty()) {
                        "A conversation turn must contain text, an image, a document, or a YouTube URL."
                    }
                    put(JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().apply {
                            if (turn.text.isNotBlank()) put(JSONObject().put("text", turn.text))
                            turn.images.forEach { image ->
                                put(JSONObject().put("inlineData", JSONObject()
                                    .put("mimeType", image.mimeType)
                                    .put("data", ByteString.of(*image.data).base64())))
                            }
                            turn.documents.forEach { doc ->
                                if (doc.inlineData != null) {
                                    put(JSONObject().put("inlineData", JSONObject()
                                        .put("mimeType", doc.mimeType)
                                        .put("data", ByteString.of(*doc.inlineData).base64())))
                                } else {
                                    put(JSONObject().put("fileData", JSONObject()
                                        .put("mimeType", doc.mimeType)
                                        .put("fileUri", doc.fileUri)))
                                }
                            }
                            turn.youtubeUrls.forEach { rawUrl ->
                                val canonical = canonicalizeYouTubeUrl(rawUrl)
                                    ?: throw IllegalArgumentException("Unsupported YouTube URL")
                                put(JSONObject().put("fileData", JSONObject().put("fileUri", canonical)))
                            }
                        })
                    })
                }
            })
            if (capability.supportsSystemInstruction && validatedSettings.systemInstruction.isNotBlank()) {
                put("systemInstruction", JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", validatedSettings.systemInstruction))
                ))
            }
            if (capability.supportsSafetySettings && validatedSettings.safetySettings.isNotEmpty()) {
                put("safetySettings", JSONArray().apply {
                    validatedSettings.safetySettings.forEach { put(JSONObject().put("category", it.category).put("threshold", it.threshold)) }
                })
            }
            val tools = JSONArray()
            if (effectiveFlags.googleSearchEnabled) tools.put(JSONObject().put("google_search", JSONObject()))
            if (effectiveFlags.urlContextEnabled) tools.put(JSONObject().put("url_context", JSONObject()))
            if (tools.length() > 0) put("tools", tools)
            put("generationConfig", JSONObject().apply {
                responseMimeType?.trim()?.takeIf { it.isNotEmpty() }?.let { put("responseMimeType", it) }
                put("maxOutputTokens", validatedSettings.maxOutputTokens)
                if (capability.supportsThinking) {
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingLevel", validatedSettings.thinkingLevel.uppercase())
                        if (capability.supportsIncludeThoughts && validatedSettings.includeThoughts) {
                            put("includeThoughts", true)
                        }
                    })
                } else if (capability.supportsThinkingBudget) {
                    val thinkingConfig = JSONObject().apply {
                        validatedSettings.thinkingBudget?.let { put("thinkingBudget", it) }
                        if (capability.supportsIncludeThoughts && validatedSettings.includeThoughts) {
                            put("includeThoughts", true)
                        }
                    }
                    if (thinkingConfig.length() > 0) put("thinkingConfig", thinkingConfig)
                }
                if (capability.supportsSampling) {
                    put("temperature", validatedSettings.temperature)
                    put("topP", validatedSettings.topP)
                    put("topK", validatedSettings.topK)
                }
                if (capability.supportsStopSequences && validatedSettings.stopSequences.isNotEmpty()) {
                    put("stopSequences", JSONArray(validatedSettings.stopSequences))
                }
                if (capability.supportsSeed) validatedSettings.seed?.let { put("seed", it) }
                if (capability.supportsPenalties) {
                    validatedSettings.presencePenalty?.let { put("presencePenalty", it) }
                    validatedSettings.frequencyPenalty?.let { put("frequencyPenalty", it) }
                }
            })
        }.toString()
    }


    internal fun buildCountTokensRequestBody(
        modelId: String,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags()
    ): String {
        require(MODEL_ID_PATTERN.matches(modelId)) { "Invalid Gemini model ID" }
        val capability = ModelCapabilityRegistry.require(modelId)
        require(capability.supportsCountTokens) { "The selected model does not support token counting." }
        require(turns.isNotEmpty()) { "Conversation has no messages" }
        val validatedSettings = ModelCapabilityRegistry.validate(modelId, settings)
        val effectiveFlags = ModelCapabilityRegistry.sanitizeFeatureFlags(modelId, featureFlags)

        // Reuse the generateContent builder as the single source of truth for part validation
        // and serialization. The throwaway key is never transmitted and is cleared immediately.
        val validationKey = byteArrayOf(0)
        val generated = try {
            JSONObject(buildRequestBody(modelId, validationKey, turns, validatedSettings, effectiveFlags))
        } finally {
            validationKey.fill(0)
        }
        val contents = generated.getJSONArray("contents")
        val tools = generated.optJSONArray("tools") ?: JSONArray()
        val hasSystemInstruction = capability.supportsSystemInstruction &&
            validatedSettings.systemInstruction.isNotBlank()
        if (!hasSystemInstruction && tools.length() == 0) {
            return JSONObject().put("contents", contents).toString()
        }

        return JSONObject().put("generateContentRequest", JSONObject().apply {
            put("model", "models/$modelId")
            put("contents", contents)
            if (hasSystemInstruction) {
                put("systemInstruction", JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", validatedSettings.systemInstruction))
                ))
            }
            if (tools.length() > 0) put("tools", tools)
        }).toString()
    }

    internal fun parseCountTokensResponse(responseText: String): Int {
        val root = JSONObject(responseText)
        require(root.has("totalTokens")) { "Gemini countTokens response is missing totalTokens." }
        val totalTokens = root.getInt("totalTokens")
        require(totalTokens >= 0) { "Gemini countTokens returned a negative token count." }
        return totalTokens
    }

    suspend fun countTokens(
        modelId: String,
        apiKey: ByteArray,
        turns: List<GeminiTurn>,
        settings: ModelGenerationSettings,
        featureFlags: ChatFeatureFlags = ChatFeatureFlags()
    ): Int = withContext(Dispatchers.IO) {
        val requestBody = buildCountTokensRequestBody(modelId, turns, settings, featureFlags)
        val connection = (URL("$BASE_URL/$modelId:countTokens").openConnection() as HttpURLConnection)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { connection.disconnect() }
        }
        try {
            configure(connection, apiKey)
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.outputStream.use { output ->
                output.write(requestBody.toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            val responseText = readResponseBody(connection, status)
            if (status !in 200..299) throw apiException(connection, status, responseText)
            parseCountTokensResponse(responseText)
        } catch (error: IOException) {
            coroutineContext.ensureActive()
            throw error
        } finally {
            cancelHandle?.dispose()
            connection.disconnect()
        }
    }

    private fun configure(connection: HttpURLConnection, apiKey: ByteArray) {
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
    }

    private fun readResponseBody(connection: HttpURLConnection, status: Int): String =
        (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.let { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()

    private fun apiException(
        connection: HttpURLConnection,
        status: Int,
        responseText: String
    ): GeminiApiException {
        val errorMessage = runCatching {
            JSONObject(responseText).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty().ifBlank { "Gemini request failed (HTTP $status)" }
        val parsed = parseGeminiApiError(responseText)
        val retryAfter = parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
            ?: parsed.retryDelaySeconds
        return GeminiApiException(
            httpStatus = status,
            message = errorMessage,
            retryAfterSeconds = retryAfter,
            errorReason = parsed.reason,
            errorService = parsed.service,
            isDailyQuotaExceeded = parsed.isDailyQuotaExceeded
        )
    }

    internal fun parseCompleteGrounding(responseText: String): GeminiGroundingMetadata? = runCatching {
        GeminiGroundingMetadata.extractFromCandidate(
            JSONObject(responseText).optJSONArray("candidates")?.optJSONObject(0)
        )
    }.getOrNull()

    internal fun parseDetailedResponse(responseText: String): GeminiGenerateDetailedResult {
        val root = JSONObject(responseText)
        val totalTokens = parseTotalTokenCount(responseText)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason")
                ?.takeIf { it.isNotBlank() && it != "BLOCK_REASON_UNSPECIFIED" }
            if (blockReason != null) {
                return GeminiGenerateDetailedResult(
                    text = "",
                    grounding = null,
                    finishReason = blockReason,
                    totalTokens = totalTokens,
                    blockedBySafety = true
                )
            }
            throw IllegalStateException("Gemini returned no candidates")
        }
        val candidate = candidates.getJSONObject(0)
        val finishReason = candidate.optString("finishReason")
            .takeIf { it.isNotBlank() && it != "FINISH_REASON_UNSPECIFIED" }
        val grounding = GeminiGroundingMetadata.extractFromCandidate(candidate)
        val safetyFinishReasons = setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY")
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
        val text = buildString {
            if (parts != null) {
                for (index in 0 until parts.length()) {
                    val part = parts.optJSONObject(index) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val partText = part.optString("text")
                    if (partText.isNotEmpty()) append(partText)
                }
            }
        }
        if (text.isBlank()) {
            if (finishReason != null && finishReason.uppercase() in safetyFinishReasons) {
                return GeminiGenerateDetailedResult("", grounding, finishReason, totalTokens, true)
            }
            throw IllegalStateException(
                GeminiErrorExplainer.explainBlockedEmptyFinishReason(finishReason) ?: "Gemini returned no text"
            )
        }
        return GeminiGenerateDetailedResult(text, grounding, finishReason, totalTokens, false)
    }

    internal fun parseCompleteResponse(responseText: String): String {
        val root = JSONObject(responseText)
        val candidates = root.optJSONArray("candidates")
            ?: throw IllegalStateException("Gemini returned no candidates")
        if (candidates.length() == 0) {
            val reason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            throw IllegalStateException(reason.ifBlank { "Gemini returned an empty response" })
        }
        val candidate = candidates.getJSONObject(0)
        val finishReason = candidate.optString("finishReason").takeIf { it.isNotBlank() }
        val parts = candidate
            .optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw IllegalStateException(
                GeminiErrorExplainer.explainBlockedEmptyFinishReason(finishReason)
                    ?: "Gemini response did not contain text parts"
            )
        return buildString {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text")
                if (text.isNotEmpty()) append(text)
            }
        }.ifBlank {
            throw IllegalStateException(
                GeminiErrorExplainer.explainBlockedEmptyFinishReason(finishReason) ?: "Gemini returned no text"
            )
        }
    }

    internal companion object {
        const val MAX_YOUTUBE_URLS_PER_REQUEST = 2
        const val MAX_IMAGES_PER_REQUEST = 4
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        const val MAX_TOTAL_IMAGE_BYTES = 12 * 1024 * 1024
        val SUPPORTED_IMAGE_MIME_TYPES = setOf(
            "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"
        )
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        val MODEL_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,128}")

        internal fun parseApiErrorMetadata(responseText: String): GeminiApiErrorMetadata {
            val parsed = parseGeminiApiError(responseText)
            return GeminiApiErrorMetadata(parsed.reason, parsed.service)
        }
    }
}
