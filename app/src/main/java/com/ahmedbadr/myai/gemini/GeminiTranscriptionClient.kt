package com.ahmedbadr.myai.gemini

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class UploadedGeminiFile(val name: String, val uri: String, val mimeType: String)

class GeminiTranscriptionException(
    val httpStatus: Int,
    message: String,
    val retryAfterSeconds: Long? = null,
    val errorReason: String? = null,
    val errorService: String? = null,
    val isDailyQuotaExceeded: Boolean = false
) : IOException(message)

/**
 * REST implementation of Gemini Files upload + Interactions transcription.
 * No API calls are made unless transcribe() is explicitly invoked by the user.
 */
class GeminiTranscriptionClient(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 180_000
) {
    suspend fun transcribe(
        apiKey: ByteArray,
        input: InputStream,
        fileSize: Long,
        fileName: String,
        mimeType: String,
        languageCode: String? = null,
        onTranscriptionRequest: (() -> Unit)? = null,
        onTokenUsage: ((Int) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        require(fileSize > 0L && fileSize <= MAX_FILE_BYTES) { "Audio file must be between 1 byte and 2 GB" }
        require(mimeType.lowercase().startsWith("audio/")) { "Choose a supported audio file" }
        val uploaded = upload(apiKey, input, fileSize, fileName, mimeType)
        try {
            createTranscription(apiKey, uploaded, languageCode, onTranscriptionRequest, onTokenUsage)
        } finally {
            runCatching { deleteRemoteFile(apiKey, uploaded.name) }
        }
    }

    private suspend fun upload(
        apiKey: ByteArray,
        input: InputStream,
        fileSize: Long,
        fileName: String,
        mimeType: String
    ): UploadedGeminiFile {
        val start = (URL(UPLOAD_URL).openConnection() as HttpURLConnection)
        val uploadUrl: String
        try {
            start.requestMethod = "POST"
            start.connectTimeout = connectTimeoutMs
            start.readTimeout = readTimeoutMs
            start.doOutput = true
            start.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            start.setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            start.setRequestProperty("X-Goog-Upload-Command", "start")
            start.setRequestProperty("X-Goog-Upload-Header-Content-Length", fileSize.toString())
            start.setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            start.setRequestProperty("Content-Type", "application/json")
            start.outputStream.use {
                it.write(JSONObject().put("file", JSONObject().put("display_name", fileName.take(120))).toString().toByteArray(StandardCharsets.UTF_8))
            }
            val status = start.responseCode
            if (status !in 200..299) throw apiError(start, status)
            uploadUrl = start.getHeaderField("X-Goog-Upload-URL")
                ?: throw IOException("Google did not return a resumable upload URL")
        } finally {
            start.disconnect()
        }

        val upload = (URL(uploadUrl).openConnection() as HttpURLConnection)
        try {
            upload.requestMethod = "POST"
            upload.connectTimeout = connectTimeoutMs
            upload.readTimeout = readTimeoutMs
            upload.doOutput = true
            upload.setFixedLengthStreamingMode(fileSize)
            upload.setRequestProperty("Content-Type", "application/octet-stream")
            upload.setRequestProperty("Content-Length", fileSize.toString())
            upload.setRequestProperty("X-Goog-Upload-Offset", "0")
            upload.setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
            upload.outputStream.use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    copied += count
                }
                if (copied != fileSize) throw IOException("Audio file changed while it was being uploaded")
            }
            val status = upload.responseCode
            val response = readBody(upload, status)
            if (status !in 200..299) throw apiError(upload, status, response)
            val file = JSONObject(response).optJSONObject("file")
                ?: throw IOException("Google returned invalid upload metadata")
            val name = file.optString("name")
            val uri = file.optString("uri")
            val returnedMime = file.optString("mimeType", mimeType)
            require(name.isNotBlank() && uri.isNotBlank()) { "Google returned incomplete upload metadata" }
            return UploadedGeminiFile(name, uri, returnedMime)
        } finally {
            upload.disconnect()
        }
    }

    private suspend fun createTranscription(
        apiKey: ByteArray,
        file: UploadedGeminiFile,
        languageCode: String?,
        onTranscriptionRequest: (() -> Unit)?,
        onTokenUsage: ((Int) -> Unit)?
    ): String {
        // Interactions REST expects a user_input step containing the audio content.
        val audioContent = JSONArray().put(
            JSONObject()
                .put("type", "audio")
                .put("uri", file.uri)
                .put("mime_type", file.mimeType)
        )
        val input = JSONArray().put(
            JSONObject()
                .put("type", "user_input")
                .put("content", audioContent)
        )
        val body = JSONObject()
            .put("model", MODEL_ID)
            .put("store", false)
            .put("background", false)
            .put("input", input)
        if (!languageCode.isNullOrBlank()) {
            body.put("generation_config", JSONObject().put(
                "transcription_config",
                JSONObject().put("language_codes", JSONArray().put(languageCode))
            ))
        }

        val connection = (URL(INTERACTIONS_URL).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.doOutput = true
            connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Api-Revision", API_REVISION)
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val response = readBody(connection, status)
            if (status !in 200..299) throw apiError(connection, status, response)
            onTranscriptionRequest?.invoke()
            parseTotalTokenCount(response)?.let { onTokenUsage?.invoke(it) }
            return extractTranscript(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun deleteRemoteFile(apiKey: ByteArray, name: String) {
        val connection = (URL("$BASE_URL/v1beta/$name").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "DELETE"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = 15_000
            connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private fun apiError(connection: HttpURLConnection, status: Int): GeminiTranscriptionException {
        val response = readBody(connection, status)
        return apiError(connection, status, response)
    }

    private fun apiError(
        connection: HttpURLConnection,
        status: Int,
        response: String
    ): GeminiTranscriptionException {
        val parsed = parseGeminiApiError(response)
        val retryAfter = retryAfterSeconds(connection) ?: parsed.retryDelaySeconds
        return GeminiTranscriptionException(
            status,
            errorMessage(response, status),
            retryAfter,
            parsed.reason,
            parsed.service,
            parsed.isDailyQuotaExceeded
        )
    }

    private fun retryAfterSeconds(connection: HttpURLConnection): Long? =
        parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))

    private fun readBody(connection: HttpURLConnection, status: Int): String {
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        return stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    private fun errorMessage(response: String, status: Int): String {
        val message = runCatching {
            JSONObject(response).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()
        return message.ifBlank { "Gemini transcription request failed (HTTP $status)" }
    }

    companion object {
        /**
         * Extracts only model-generated text from the raw Interactions REST response.
         * output_text is retained for compatibility with SDK-shaped responses; raw REST
         * responses expose model output in steps[].content[].
         */
        internal fun extractTranscript(response: String): String {
            val json = JSONObject(response)
            json.optString("output_text").takeIf { it.isNotBlank() }?.let { return it.trim() }

            val outputs = json.optJSONArray("outputs") ?: JSONArray()
            val legacyText = buildString {
                for (index in 0 until outputs.length()) {
                    val item = outputs.optJSONObject(index) ?: continue
                    if (item.optString("type") == "text") append(item.optString("text"))
                }
            }.trim()
            if (legacyText.isNotBlank()) return legacyText

            val steps = json.optJSONArray("steps") ?: JSONArray()
            val modelText = buildString {
                for (stepIndex in 0 until steps.length()) {
                    val step = steps.optJSONObject(stepIndex) ?: continue
                    if (step.optString("type") != "model_output") continue
                    val content = step.optJSONArray("content") ?: continue
                    for (contentIndex in 0 until content.length()) {
                        val item = content.optJSONObject(contentIndex) ?: continue
                        if (item.optString("type") == "text") append(item.optString("text"))
                    }
                }
            }.trim()
            if (modelText.isNotBlank()) return modelText

            val status = json.optString("status", "unknown")
            val stepCount = steps.length()
            throw IOException("Gemini interaction completed without transcript text (status=$status, steps=$stepCount)")
        }

        const val MODEL_ID = "gemini-transcribe-1"
        const val MAX_FILE_BYTES = 2L * 1024L * 1024L * 1024L
        private const val BASE_URL = "https://generativelanguage.googleapis.com"
        private const val UPLOAD_URL = "$BASE_URL/upload/v1beta/files"
        private const val INTERACTIONS_URL = "$BASE_URL/v1beta/interactions"
        private const val API_REVISION = "2026-05-20"
    }
}
