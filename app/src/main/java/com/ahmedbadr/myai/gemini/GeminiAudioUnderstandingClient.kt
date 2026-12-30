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

/**
 * Uploads one user-selected audio file and asks Gemini to understand it.
 * No network request occurs until analyze() is explicitly called.
 */
class GeminiAudioUnderstandingClient(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 240_000
) {
    suspend fun analyze(
        apiKey: ByteArray,
        input: InputStream,
        fileSize: Long,
        fileName: String,
        mimeType: String,
        instruction: String,
        onModelRequest: (() -> Unit)? = null,
        onTokenUsage: ((Int) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        require(fileSize in 1..MAX_FILE_BYTES) { "Audio file must be between 1 byte and 2 GB" }
        require(mimeType.lowercase().startsWith("audio/")) { "Choose a supported audio file" }
        require(instruction.isNotBlank() && instruction.length <= MAX_INSTRUCTION_CHARS) {
            "Enter an instruction of up to $MAX_INSTRUCTION_CHARS characters"
        }
        val uploaded = upload(apiKey, input, fileSize, fileName, mimeType)
        try {
            requestAnalysis(
                apiKey,
                uploaded,
                buildLanguageAwareInstruction(instruction),
                onModelRequest,
                onTokenUsage
            )
        } finally {
            runCatching { deleteRemoteFile(apiKey, uploaded.name) }
        }
    }

    private suspend fun upload(
        apiKey: ByteArray, input: InputStream, fileSize: Long, fileName: String, mimeType: String
    ): UploadedGeminiFile {
        val start = URL(UPLOAD_URL).openConnection() as HttpURLConnection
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
                it.write(JSONObject().put("file", JSONObject().put("display_name", fileName.take(120)))
                    .toString().toByteArray(StandardCharsets.UTF_8))
            }
            val status = start.responseCode
            if (status !in 200..299) throw apiError(start, status)
            uploadUrl = start.getHeaderField("X-Goog-Upload-URL")
                ?: throw IOException("Google did not return a resumable upload URL")
        } finally { start.disconnect() }

        val upload = URL(uploadUrl).openConnection() as HttpURLConnection
        try {
            upload.requestMethod = "POST"
            upload.connectTimeout = connectTimeoutMs
            upload.readTimeout = readTimeoutMs
            upload.doOutput = true
            upload.setFixedLengthStreamingMode(fileSize)
            upload.setRequestProperty("Content-Type", "application/octet-stream")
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
                if (copied != fileSize) throw IOException("Audio file changed while being uploaded")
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
        } finally { upload.disconnect() }
    }

    private fun requestAnalysis(
        apiKey: ByteArray,
        file: UploadedGeminiFile,
        instruction: String,
        onModelRequest: (() -> Unit)?,
        onTokenUsage: ((Int) -> Unit)?
    ): String {
        val part = JSONObject().put(
            "fileData",
            JSONObject().put("mimeType", file.mimeType).put("fileUri", file.uri)
        )
        val body = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("role", "user").put(
                    "parts",
                    JSONArray().put(part).put(JSONObject().put("text", instruction))
                )
            ))
            .put("generationConfig", JSONObject().put("maxOutputTokens", MAX_OUTPUT_TOKENS))

        val connection = URL(GENERATE_CONTENT_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.doOutput = true
            connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use {
                it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            val response = readBody(connection, status)
            if (status !in 200..299) throw apiError(connection, status, response)
            onModelRequest?.invoke()
            parseTotalTokenCount(response)?.let { onTokenUsage?.invoke(it) }
            return extractText(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun deleteRemoteFile(apiKey: ByteArray, name: String) {
        val connection = URL("$BASE_URL/v1beta/$name").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "DELETE"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = 15_000
            connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            connection.responseCode
        } finally { connection.disconnect() }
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
        val message = runCatching { JSONObject(response).optJSONObject("error")?.optString("message") }
            .getOrNull().orEmpty()
        return message.ifBlank { "Gemini audio analysis failed (HTTP $status)" }
    }

    companion object {
        // Selected from the user's Free Tier snapshot: 500 RPD, the highest eligible daily quota shown.
        const val MODEL_ID = "gemini-3.5-flash-lite"

        internal fun audioAnalysisPrivacyDisclosure(modelId: String): String =
            "The selected audio file and your instruction will be uploaded to Google model $modelId for analysis. " +
                "Free Tier content may be used by Google to improve products. " +
                "ZUNO requests deletion of the uploaded file after analysis. " +
                "Continue only if you are comfortable sharing this recording."
        const val MAX_FILE_BYTES = 2L * 1024L * 1024L * 1024L
        const val MAX_OUTPUT_TOKENS = 8_192
        const val MAX_INSTRUCTION_CHARS = 2_000

        /**
         * Keeps the answer in the recording's dominant spoken language unless the user
         * explicitly asks for another output language.
         */
        internal fun buildLanguageAwareInstruction(userInstruction: String): String =
            userInstruction.trim() + "\n\n" +
                "MANDATORY OUTPUT-LANGUAGE RULE: First identify the dominant language of the words " +
                "actually spoken in the audio. Then write every part of the answer, including the " +
                "summary, headings, labels, and bullet points, in that identified spoken language. " +
                "The spoken audio is the source of truth for output language. The language used by " +
                "this instruction or by the app interface must NOT determine the answer language. " +
                "A request such as 'summarize this recording' does not request English; it requests " +
                "a summary in the language spoken in the recording. For example, English speech must " +
                "produce an English summary, Arabic speech an Arabic summary, and Spanish speech a " +
                "Spanish summary. Never answer in an unrelated third language. Do not translate the " +
                "summary into another language unless the user explicitly names that output language. " +
                "If multiple languages are spoken, use the language spoken most throughout the audio " +
                "and preserve meaningful quoted phrases in their original languages. Before finalizing, " +
                "check that the answer language matches the dominant spoken language and rewrite it " +
                "in that language if it does not. " +
                "Only an explicit output-language request from the user may override this rule."
        private const val BASE_URL = "https://generativelanguage.googleapis.com"
        private const val UPLOAD_URL = "$BASE_URL/upload/v1beta/files"
        private const val GENERATE_CONTENT_URL =
            "$BASE_URL/v1beta/models/$MODEL_ID:generateContent"

        internal fun extractText(response: String): String {
            val json = JSONObject(response)
            val candidates = json.optJSONArray("candidates") ?: JSONArray()
            val text = buildString {
                for (i in 0 until candidates.length()) {
                    val candidate = candidates.optJSONObject(i) ?: continue
                    val content = candidate.optJSONObject("content") ?: continue
                    val parts = content.optJSONArray("parts") ?: continue
                    for (j in 0 until parts.length()) {
                        val part = parts.optJSONObject(j) ?: continue
                        val value = part.optString("text")
                        if (value.isNotBlank()) append(value)
                    }
                }
            }.trim()
            if (text.isBlank()) throw IOException("Gemini returned no analysis text")
            return text
        }
    }
}
