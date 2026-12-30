package com.ahmedbadr.myai.gemini

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class UploadedGeminiDocumentFile(
    val name: String,
    val uri: String,
    val mimeType: String
)

/** Minimal client for Gemini's resumable Files API. API keys are request-scoped only. */
class GeminiFilesClient(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 120_000
) {
    suspend fun upload(
        apiKey: ByteArray,
        file: File,
        displayName: String,
        mimeType: String
    ): UploadedGeminiDocumentFile = withContext(Dispatchers.IO) {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        require(file.isFile && file.length() > 0L) { "The document file is missing or empty." }
        require(displayName.isNotBlank() && mimeType.isNotBlank()) { "Document metadata is incomplete." }

        val start = (URL(UPLOAD_URL).openConnection() as HttpURLConnection)
        var uploadUrl: String? = null
        try {
            start.requestMethod = "POST"
            start.connectTimeout = connectTimeoutMs
            start.readTimeout = readTimeoutMs
            start.doOutput = true
            start.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            start.setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            start.setRequestProperty("X-Goog-Upload-Command", "start")
            start.setRequestProperty("X-Goog-Upload-Header-Content-Length", file.length().toString())
            start.setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            start.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = JSONObject().put("file", JSONObject().put("display_name", displayName)).toString()
            start.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            val status = start.responseCode
            val response = readResponse(start, status)
            if (status !in 200..299) throw apiException(start, status, response)
            uploadUrl = start.getHeaderField("X-Goog-Upload-URL")
                ?: throw IOException("Gemini did not return a resumable upload URL.")
        } finally {
            start.disconnect()
        }

        val endpoint = URL(uploadUrl)
        require(endpoint.protocol == "https" &&
            endpoint.host.endsWith("googleapis.com", ignoreCase = true)) {
            "Gemini returned an invalid resumable upload URL."
        }
        val finish = (endpoint.openConnection() as HttpURLConnection)
        try {
            finish.requestMethod = "POST"
            finish.connectTimeout = connectTimeoutMs
            finish.readTimeout = readTimeoutMs
            finish.doOutput = true
            finish.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
            finish.setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
            finish.setRequestProperty("X-Goog-Upload-Offset", "0")
            finish.setRequestProperty("Content-Type", mimeType)
            finish.setFixedLengthStreamingMode(file.length())
            file.inputStream().buffered().use { input ->
                finish.outputStream.buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    buffer.fill(0)
                }
            }
            currentCoroutineContext().ensureActive()
            val status = finish.responseCode
            val response = readResponse(finish, status)
            if (status !in 200..299) throw apiException(finish, status, response)
            val uploaded = JSONObject(response).optJSONObject("file")
                ?: throw IOException("Gemini returned an invalid uploaded-file response.")
            val name = uploaded.optString("name")
            val uri = uploaded.optString("uri")
            val returnedMime = uploaded.optString("mimeType").ifBlank { mimeType }
            require(name.startsWith("files/") && uri.isNotBlank()) {
                "Gemini returned incomplete uploaded-file metadata."
            }
            UploadedGeminiDocumentFile(name, uri, returnedMime)
        } finally {
            finish.disconnect()
        }
    }

    suspend fun deleteQuietly(apiKey: ByteArray, fileName: String) {
        if (!fileName.startsWith("files/") ||
            !fileName.matches(Regex("files/[A-Za-z0-9._/-]+")) ||
            apiKey.isEmpty()
        ) return
        runCatching {
            withContext(Dispatchers.IO) {
                val connection = URL("$FILES_BASE_URL/$fileName")
                    .openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "DELETE"
                    connection.connectTimeout = connectTimeoutMs
                    connection.readTimeout = readTimeoutMs
                    connection.setRequestProperty("x-goog-api-key", String(apiKey, StandardCharsets.UTF_8))
                    connection.responseCode
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    private fun readResponse(connection: HttpURLConnection, status: Int): String =
        (if (status in 200..299) connection.inputStream else connection.errorStream)?.use { stream ->
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
        }.orEmpty()

    private fun apiException(
        connection: HttpURLConnection,
        status: Int,
        responseText: String
    ): GeminiApiException {
        val message = runCatching {
            JSONObject(responseText).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty().ifBlank { "Gemini Files request failed (HTTP $status)" }
        val parsed = parseGeminiApiError(responseText)
        val retryAfter = parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
            ?: parsed.retryDelaySeconds
        return GeminiApiException(
            httpStatus = status,
            message = message,
            retryAfterSeconds = retryAfter,
            errorReason = parsed.reason,
            errorService = parsed.service,
            isDailyQuotaExceeded = parsed.isDailyQuotaExceeded
        )
    }

    private companion object {
        const val UPLOAD_URL = "https://generativelanguage.googleapis.com/upload/v1beta/files"
        const val FILES_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}
