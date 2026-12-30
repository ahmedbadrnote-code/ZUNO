package com.ahmedbadr.myai.gemini

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class GeminiTtsException(
    val httpStatus: Int,
    message: String,
    val retryAfterSeconds: Long? = null,
    val errorReason: String? = null,
    val errorService: String? = null,
    val isDailyQuotaExceeded: Boolean = false
) : IOException(message)

/**
 * Explicit, single-speaker Gemini TTS request. No request is made until the
 * user taps Read aloud and confirms the upload in the UI.
 */
class GeminiTtsClient(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 180_000
) {
    suspend fun synthesize(
        apiKey: ByteArray,
        text: String,
        voice: String = DEFAULT_VOICE,
        style: String? = null,
        onRequestAccepted: (() -> Unit)? = null,
        onTokenUsage: ((Int) -> Unit)? = null
    ): ByteArray = withContext(Dispatchers.IO) {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        val cleanText = validatedText(text)
        require(VOICE_PATTERN.matches(voice)) { "Invalid TTS voice" }

        val body = buildRequestBody(cleanText, voice, style)
        val connection = (URL(INTERACTIONS_URL).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.doOutput = true
            connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }

            val status = connection.responseCode
            val response = readBody(connection, status)
            if (status !in 200..299) {
                val message = runCatching {
                    JSONObject(response).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "Gemini speech generation failed (HTTP $status)" }
                val parsed = parseGeminiApiError(response)
                val retryAfter = parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
                    ?: parsed.retryDelaySeconds
                throw GeminiTtsException(
                    status,
                    message,
                    retryAfter,
                    parsed.reason,
                    parsed.service,
                    parsed.isDailyQuotaExceeded
                )
            }
            onRequestAccepted?.invoke()
            parseTotalTokenCount(response)?.let { onTokenUsage?.invoke(it) }
            extractAudio(response)
        } finally {
            connection.disconnect()
        }
    }

    internal fun buildRequestBody(text: String, voice: String, style: String?): String {
        val textPart = JSONObject().put("type", "text").put("text", text)
        if (!style.isNullOrBlank()) {
            textPart.put(
                "annotations",
                JSONArray().put(
                    JSONObject()
                        .put("type", "speech_metadata")
                        .put("style", style.trim().take(MAX_STYLE_CHARS))
                )
            )
        }
        return JSONObject()
            .put("model", MODEL_ID)
            .put(
                "input",
                JSONArray().put(
                    JSONObject()
                        .put("type", "user_input")
                        .put("content", JSONArray().put(textPart))
                )
            )
            .put("response_format", JSONObject().put("type", "audio"))
            .put(
                "generation_config",
                JSONObject().put(
                    "speech_config",
                    JSONArray().put(JSONObject().put("voice", voice))
                )
            )
            .toString()
    }

    companion object {
        const val MODEL_ID = "gemini-3.8-flash-lite-tts"
        const val DEFAULT_VOICE = "Kore"
        val VOICE_OPTIONS: List<Pair<String, String>> = listOf(
            "Kore" to "Kore (Default · Firm)",
            "Puck" to "Puck (Upbeat)",
            "Charon" to "Charon (Informative)",
            "Fenrir" to "Fenrir (Excitable)",
            "Aoede" to "Aoede (Breezy)",
            "Zephyr" to "Zephyr (Bright)",
            "Leda" to "Leda (Youthful)",
            "Orus" to "Orus (Firm)"
        )
        private val SUPPORTED_VOICE_IDS: Set<String> = VOICE_OPTIONS.map { it.first }.toSet()

        fun resolveVoice(voice: String?): String =
            voice?.trim()?.takeIf { it in SUPPORTED_VOICE_IDS } ?: DEFAULT_VOICE
        const val MAX_TEXT_CHARS = 6_000
        const val MAX_STYLE_CHARS = 240

        internal fun validatedText(text: String): String {
            val cleanText = text.trim()
            require(cleanText.isNotEmpty()) { "Text to speak is empty" }
            require(cleanText.length <= MAX_TEXT_CHARS) { "Text is too long for one speech request" }
            return cleanText
        }

        private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
        private val VOICE_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")

        internal fun extractAudio(response: String, decode: (String) -> ByteArray = { Base64.decode(it, Base64.DEFAULT) }): ByteArray {
            val root = JSONObject(response)
            val steps = root.optJSONArray("steps") ?: JSONArray()
            for (stepIndex in steps.length() - 1 downTo 0) {
                val step = steps.optJSONObject(stepIndex) ?: continue
                if (step.optString("type") != "model_output") continue
                val content = step.optJSONArray("content") ?: continue
                for (contentIndex in content.length() - 1 downTo 0) {
                    val item = content.optJSONObject(contentIndex) ?: continue
                    if (item.optString("type") != "audio") continue
                    val encoded = item.optString("data")
                    if (encoded.isBlank()) continue
                    val decoded = runCatching { decode(encoded) }
                        .getOrElse { throw IOException("Gemini returned invalid audio data", it) }
                    if (decoded.isEmpty()) throw IOException("Gemini returned empty audio data")
                    return decoded
                }
            }
            throw IOException("Gemini completed speech generation but returned no audio data")
        }

        private fun readBody(connection: HttpURLConnection, status: Int): String {
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            return stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        }
    }
}
