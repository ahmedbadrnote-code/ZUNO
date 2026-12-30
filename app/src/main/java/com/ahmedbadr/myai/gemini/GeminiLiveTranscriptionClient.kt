package com.ahmedbadr.myai.gemini

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streams microphone PCM to Gemini Transcribe Live 1.
 * The API key is supplied only when the user explicitly starts a session.
 * Never log the WebSocket URL: Gemini API-key authentication uses a query parameter.
 */
class GeminiLiveTranscriptionClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    fun start(apiKey: ByteArray, callbacks: Callbacks): LiveTranscriptionSession {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        val key = String(apiKey, StandardCharsets.UTF_8)
        val session = LiveTranscriptionSession(httpClient, key, callbacks)
        session.connect()
        return session
    }

    interface Callbacks {
        fun onConnecting()
        fun onDiagnostic(message: String)
        fun onReady()
        fun onInterim(text: String)
        fun onFinal(text: String, languageCode: String?)
        fun onStopped()
        fun onError(message: String)
        fun onError(message: String, httpStatus: Int?) { onError(message) }
        fun onError(
            message: String,
            httpStatus: Int?,
            retryAfterSeconds: Long?,
            isInvalidApiKey: Boolean,
            isDailyQuotaExceeded: Boolean
        ) { onError(message, httpStatus) }
    }

    companion object {
        const val MODEL_ID = "gemini-transcribe-live-1"
        const val SAMPLE_RATE = 16_000
        const val SESSION_LIMIT_MS = 10 * 60 * 1_000L

        internal fun buildWebSocketUrl(apiKey: String): String =
            HttpUrl.Builder()
                .scheme("https")
                .host("generativelanguage.googleapis.com")
                .addPathSegments("ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
                .addQueryParameter("key", apiKey)
                .build()
                .toString()

        internal fun buildSetupMessage(): String =
            JSONObject()
                .put(
                    "setup",
                    JSONObject()
                        .put("model", "models/$MODEL_ID")
                        .put(
                            "generationConfig",
                            JSONObject().put("responseModalities", org.json.JSONArray().put("TEXT"))
                        )
                        // Omit languageCodes to let Gemini detect the spoken language automatically.
                        .put("inputAudioTranscription", JSONObject())
                )
                .toString()

        internal fun buildAudioMessage(pcm: ByteArray, length: Int): String =
            JSONObject()
                .put(
                    "realtimeInput",
                    JSONObject().put(
                        "audio",
                        JSONObject()
                            .put("data", Base64.encodeToString(pcm, 0, length, Base64.NO_WRAP))
                            .put("mimeType", "audio/pcm;rate=$SAMPLE_RATE")
                    )
                )
                .toString()

        internal fun buildAudioStreamEndMessage(): String =
            JSONObject()
                .put("realtimeInput", JSONObject().put("audioStreamEnd", true))
                .toString()

        internal fun decodeServerFrame(bytes: ByteArray): String =
            String(bytes, StandardCharsets.UTF_8)

        internal fun parseServerMessage(json: String): ServerEvent {
            val root = JSONObject(json)
            if (root.has("error")) {
                val error = root.optJSONObject("error") ?: JSONObject()
                return ServerEvent.Error(
                    code = error.optInt("code", 0),
                    message = error.optString("message").ifBlank { "Gemini Live transcription failed" }
                )
            }
            if (root.has("setupComplete")) return ServerEvent.SetupComplete
            val content = root.optJSONObject("serverContent")
            if (content != null) {
                val interim = content.optJSONObject("interimInputTranscription")
                    ?.optString("text")
                    ?.takeIf { it.isNotBlank() }
                val final = content.optJSONObject("inputTranscription")
                val finalText = final?.optString("text")?.takeIf { it.isNotBlank() }
                val language = final?.optString("languageCode")?.takeIf { it.isNotBlank() }
                if (interim != null) return ServerEvent.Interim(interim)
                if (finalText != null) return ServerEvent.Final(finalText, language)
            }
            return ServerEvent.Other
        }

        private fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
    }
}

internal sealed interface ServerEvent {
    data object SetupComplete : ServerEvent
    data class Interim(val text: String) : ServerEvent
    data class Final(val text: String, val languageCode: String?) : ServerEvent
    data class Error(val code: Int, val message: String) : ServerEvent
    data object Other : ServerEvent
}

class LiveTranscriptionSession internal constructor(
    private val httpClient: OkHttpClient,
    private var apiKey: String,
    private val callbacks: GeminiLiveTranscriptionClient.Callbacks
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopped = AtomicBoolean(false)
    private val finished = AtomicBoolean(false)
    private val ready = AtomicBoolean(false)
    private var socket: WebSocket? = null
    private var recorder: AudioRecord? = null
    private var captureJob: Job? = null
    private var sessionTimeoutJob: Job? = null
    private var setupTimeoutJob: Job? = null

    internal fun connect() {
        dispatch { callbacks.onConnecting() }
        val request = Request.Builder()
            .url(GeminiLiveTranscriptionClient.buildWebSocketUrl(apiKey))
            .build()
        apiKey = ""
        fun handleServerFrame(text: String, frameType: String) {
            val parsed = runCatching { JSONObject(text) }
            if (parsed.isFailure) {
                dispatch { callbacks.onDiagnostic("Server sent invalid JSON in $frameType frame (${text.length} characters).") }
                return
            }
            when (val event = runCatching {
                GeminiLiveTranscriptionClient.parseServerMessage(text)
            }.getOrElse { ServerEvent.Other }) {
                ServerEvent.SetupComplete -> {
                    setupTimeoutJob?.cancel()
                    startCapture()
                }
                is ServerEvent.Interim -> dispatch { callbacks.onInterim(event.text) }
                is ServerEvent.Final -> dispatch { callbacks.onFinal(event.text, event.languageCode) }
                is ServerEvent.Error -> fail(mapServerError(event.code, event.message), event.code)
                ServerEvent.Other -> Unit
            }
        }
        socket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val accepted = webSocket.send(GeminiLiveTranscriptionClient.buildSetupMessage())
                if (!accepted) {
                    fail("The WebSocket opened, but the Gemini setup message could not be queued.")
                } else {
                    // Start the setup timer only after the WebSocket handshake succeeds.
                    setupTimeoutJob = scope.launch {
                        delay(15_000)
                        if (!ready.get() && !stopped.get()) {
                            fail("WebSocket opened and setup was sent, but Gemini did not return setupComplete within 15 seconds.")
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerFrame(text, "text")
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // Gemini Live sends JSON protocol messages in binary WebSocket frames too.
                // Decode UTF-8 and feed them through exactly the same parser as text frames.
                handleServerFrame(
                    GeminiLiveTranscriptionClient.decodeServerFrame(bytes.toByteArray()),
                    "binary"
                )
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                setupTimeoutJob?.cancel()
                if (!stopped.get()) {
                    val cause = generateSequence(t as Throwable?) { it.cause }
                        .take(4)
                        .joinToString(" <- ") { error ->
                            "${error.javaClass.simpleName}: ${error.message ?: "(no detail)"}"
                        }
                    dispatch {
                        callbacks.onDiagnostic(
                            "WebSocket failure; HTTP status=${response?.code ?: "none"}; cause=$cause"
                        )
                    }
                    val status = response?.code
                    val errorBody = runCatching { response?.body?.string().orEmpty() }.getOrDefault("")
                    val parsed = parseGeminiApiError(errorBody)
                    val retryAfterSeconds = parseRetryAfterSeconds(response?.header("Retry-After"))
                        ?: parsed.retryDelaySeconds
                    val isInvalidApiKey = status != null &&
                        isInvalidApiKeyError(status, parsed.reason, parsed.service)
                    val message = when {
                        isInvalidApiKey -> "Google rejected access. Check the selected API account and Live API availability."
                        status == 429 -> "Gemini Transcribe Live 1 quota or rate limit reached. Try again later."
                        status == 503 -> "Gemini Live transcription is temporarily unavailable. Try again later."
                        else -> "Live transcription connection failed before a valid HTTP upgrade: $cause"
                    }
                    fail(message, status, retryAfterSeconds, isInvalidApiKey, parsed.isDailyQuotaExceeded)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!stopped.get()) {
                    val detail = reason.takeIf { it.isNotBlank() } ?: "No close reason was provided."
                    fail("Gemini closed the live transcription connection (code $code). $detail")
                } else {
                    finish()
                }
            }
        })
    }

    private fun startCapture() {
        setupTimeoutJob?.cancel()
        if (stopped.get() || !ready.compareAndSet(false, true)) return
        val minBuffer = AudioRecord.getMinBufferSize(
            GeminiLiveTranscriptionClient.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            fail("This device cannot initialize 16 kHz microphone capture.")
            return
        }
        val chunkBytes = GeminiLiveTranscriptionClient.SAMPLE_RATE * 2 * 100 / 1_000
        val bufferBytes = maxOf(minBuffer, chunkBytes * 2)
        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                GeminiLiveTranscriptionClient.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        } catch (error: Exception) {
            fail("Unable to initialize the microphone: " + (error.message ?: "audio hardware error"))
            return
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            fail("The microphone could not be initialized.")
            return
        }
        recorder = audioRecord
        try {
            audioRecord.startRecording()
        } catch (error: Exception) {
            audioRecord.release()
            recorder = null
            fail("Unable to start microphone capture: " + (error.message ?: "permission or device error"))
            return
        }
        dispatch { callbacks.onReady() }
        captureJob = scope.launch {
            val chunk = ByteArray(chunkBytes)
            try {
                while (isActive && !stopped.get()) {
                    val count = audioRecord.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        val sent = socket?.send(
                            GeminiLiveTranscriptionClient.buildAudioMessage(chunk, count)
                        ) ?: false
                        if (!sent) throw IOException("Live connection stopped accepting audio.")
                    } else if (count < 0) {
                        throw IOException("Microphone read failed (" + count + ").")
                    }
                }
            } catch (error: Exception) {
                if (!stopped.get()) {
                    dispatch { callbacks.onError("Microphone streaming failed: " + (error.message ?: "unknown error")) }
                    stop()
                }
            }
        }
        sessionTimeoutJob = scope.launch {
            delay(GeminiLiveTranscriptionClient.SESSION_LIMIT_MS)
            stop()
        }
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        sessionTimeoutJob?.cancel()
        setupTimeoutJob?.cancel()
        scope.launch {
            runCatching { recorder?.stop() }
            captureJob?.cancelAndJoin()
            recorder?.release()
            recorder = null
            socket?.send(GeminiLiveTranscriptionClient.buildAudioStreamEndMessage())
            delay(700)
            socket?.close(1000, "User stopped transcription")
            finish()
        }
    }

    private fun fail(
        message: String,
        httpStatus: Int? = null,
        retryAfterSeconds: Long? = null,
        isInvalidApiKey: Boolean = false,
        isDailyQuotaExceeded: Boolean = false
    ) {
        if (!stopped.compareAndSet(false, true)) return
        dispatch {
            callbacks.onError(
                message, httpStatus, retryAfterSeconds, isInvalidApiKey, isDailyQuotaExceeded
            )
        }
        socket?.cancel()
        finish()
    }

    private fun finish() {
        stopped.set(true)
        if (!finished.compareAndSet(false, true)) return
        scope.launch {
            runCatching { recorder?.stop() }
            captureJob?.cancelAndJoin()
            recorder?.release()
            recorder = null
            dispatch { callbacks.onStopped() }
            scope.cancel()
        }
    }

    private fun dispatch(block: () -> Unit) {
        mainHandler.post(block)
    }

    private fun mapServerError(code: Int, message: String): String =
        when (code) {
            401, 403 -> "Google rejected access to Gemini Transcribe Live 1. Check the selected API account."
            429 -> "Gemini Transcribe Live 1 quota or rate limit reached. Try again later."
            503 -> "Gemini Live transcription is temporarily unavailable. Try again later."
            else -> "Live transcription error (" + code + "): " + message
        }
}
