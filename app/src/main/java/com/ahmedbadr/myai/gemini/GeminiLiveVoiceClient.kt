package com.ahmedbadr.myai.gemini

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import okio.ByteString.Companion.decodeBase64

/**
 * Native, full-duplex Gemini Live voice conversation.
 *
 * The API key is read only after the user confirms Start. It is never logged.
 * The app uses the existing encrypted vault; production deployments should
 * prefer Google's ephemeral-token flow rather than shipping a standard key.
 */
class GeminiLiveVoiceClient(
    private val appContext: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    fun start(apiKey: ByteArray, callbacks: Callbacks, chatContext: String? = null): LiveVoiceSession {
        require(apiKey.isNotEmpty()) { "API key is empty" }
        val key = String(apiKey, StandardCharsets.UTF_8)
        val session = LiveVoiceSession(appContext.applicationContext, httpClient, key, callbacks, chatContext)
        session.connect()
        return session
    }

    interface Callbacks {
        fun onConnecting()
        fun onReady()
        fun onStatus(status: VoiceStatus)
        fun onInputTranscript(text: String, interim: Boolean)
        fun onOutputTranscript(text: String)
        fun onTurnComplete()
        fun onSessionEnding()
        fun onError(message: String)
        fun onError(message: String, httpStatus: Int?) { onError(message) }
        fun onError(message: String, httpStatus: Int?, retryAfterSeconds: Long?) {
            onError(message, httpStatus)
        }
        fun onError(
            message: String,
            httpStatus: Int?,
            retryAfterSeconds: Long?,
            isInvalidApiKey: Boolean,
            isDailyQuotaExceeded: Boolean
        ) {
            onError(message, httpStatus, retryAfterSeconds)
        }
        fun onTokenUsage(totalTokens: Int) {}
        fun onStopped()
    }

    companion object {
        const val MODEL_ID = "gemini-3.8-live"
        const val INPUT_SAMPLE_RATE = 16_000
        const val OUTPUT_SAMPLE_RATE = 24_000
        const val CHUNK_MILLIS = 40
        const val ACTIVITY_HANDLING = "START_OF_ACTIVITY_INTERRUPTS"
        const val SESSION_LIMIT_MS = 9 * 60 * 1_000L + 30_000L
        const val SETUP_TIMEOUT_MS = 15_000L
        const val OUTPUT_FRAME_BYTES = OUTPUT_SAMPLE_RATE * 2 * CHUNK_MILLIS / 1_000
        const val OUTPUT_TRACK_BUFFER_FRAMES = 4
        const val PLAYBACK_QUEUE_CAPACITY = 3_000

        internal fun isBluetoothCommunicationDeviceType(type: Int): Boolean =
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    type == AudioDeviceInfo.TYPE_BLE_HEADSET)

        internal fun audioRoutingPriority(type: Int): Int = when {
            isBluetoothCommunicationDeviceType(type) -> 3
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                type == AudioDeviceInfo.TYPE_USB_HEADSET -> 2
            type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 1
            else -> 0
        }

        internal fun splitPlaybackPcm(pcm: ByteArray): List<ByteArray> {
            val alignedSize = pcm.size - (pcm.size % 2)
            if (alignedSize == 0) return emptyList()
            return buildList {
                var offset = 0
                while (offset < alignedSize) {
                    val end = minOf(offset + OUTPUT_FRAME_BYTES, alignedSize)
                    add(pcm.copyOfRange(offset, end))
                    offset = end
                }
            }
        }

        internal fun buildWebSocketUrl(apiKey: String): String =
            HttpUrl.Builder()
                .scheme("https")
                .host("generativelanguage.googleapis.com")
                .addPathSegments("ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
                .addQueryParameter("key", apiKey)
                .build()
                .toString()

        internal fun buildSetupMessage(chatContext: String? = null): String {
            val setup = JSONObject()
                .put("model", "models/$MODEL_ID")
                .put(
                    "generationConfig",
                    JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                )
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                GeminiLiveVoiceContextBuilder.buildSystemInstruction(chatContext = chatContext)
                            )
                        )
                    )
                )
                .put(
                    "realtimeInputConfig",
                    JSONObject().put("activityHandling", ACTIVITY_HANDLING)
                )
                .put("inputAudioTranscription", JSONObject())
                .put("outputAudioTranscription", JSONObject())
            return JSONObject().put("setup", setup).toString()
        }

        internal fun buildAudioMessage(pcm: ByteArray, length: Int): String {
            require(length in 1..pcm.size)
            return JSONObject()
                .put(
                    "realtimeInput",
                    JSONObject().put(
                        "audio",
                        JSONObject()
                            .put("data", ByteString.of(*pcm.copyOfRange(0, length)).base64())
                            .put("mimeType", "audio/pcm;rate=$INPUT_SAMPLE_RATE")
                    )
                )
                .toString()
        }

        internal fun buildAudioStreamEndMessage(): String =
            JSONObject().put(
                "realtimeInput",
                JSONObject().put("audioStreamEnd", true)
            ).toString()

        internal fun decodeServerFrame(bytes: ByteArray): String =
            String(bytes, StandardCharsets.UTF_8)

        internal fun parseServerMessage(json: String): List<VoiceServerEvent> {
            val root = JSONObject(json)
            if (root.has("error")) {
                val error = root.optJSONObject("error") ?: JSONObject()
                return listOf(
                    VoiceServerEvent.Error(
                        error.optInt("code", 0),
                        error.optString("message").ifBlank { "Gemini Live voice request failed." }
                    )
                )
            }

            val events = mutableListOf<VoiceServerEvent>()
            if (root.has("setupComplete")) events += VoiceServerEvent.SetupComplete

            val content = root.optJSONObject("serverContent")
            if (content != null) {
                val inputInterim = content.optJSONObject("interimInputTranscription")
                inputInterim?.optString("text")?.takeIf { it.isNotBlank() }?.let {
                    events += VoiceServerEvent.InputTranscript(it, true)
                }

                content.optJSONObject("inputTranscription")?.let { transcript ->
                    transcript.optString("text").takeIf { it.isNotBlank() }?.let {
                        events += VoiceServerEvent.InputTranscript(
                            it,
                            false,
                            transcript.optString("languageCode").takeIf { it.isNotBlank() }
                        )
                    }
                }
                content.optJSONObject("outputTranscription")?.let { transcript ->
                    transcript.optString("text").takeIf { it.isNotBlank() }?.let {
                        events += VoiceServerEvent.OutputTranscript(it)
                    }
                }

                val wasInterrupted = content.optBoolean("interrupted", false)

                val modelTurn = content.optJSONObject("modelTurn")
                val parts = modelTurn?.optJSONArray("parts")
                if (parts != null) {
                    for (index in 0 until parts.length()) {
                        val part = parts.optJSONObject(index) ?: continue
                        val inlineData = part.optJSONObject("inlineData") ?: continue
                        val encoded = inlineData.optString("data")
                        if (encoded.isNotBlank()) {
                            runCatching { encoded.decodeBase64()?.toByteArray() }
                                .getOrNull()
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { events += VoiceServerEvent.Audio(it) }
                        }
                    }
                }
                val interactionStatus = content.optString("interactionStatus")
                if (wasInterrupted) events += VoiceServerEvent.Interrupted
                if (content.optBoolean("turnComplete", false) && interactionStatus != "IN_PROGRESS") {
                    events += VoiceServerEvent.TurnComplete
                }
            }

            root.optJSONObject("inputTranscription")?.let { transcript ->
                transcript.optString("text").takeIf { it.isNotBlank() }?.let {
                    events += VoiceServerEvent.InputTranscript(
                        it,
                        false,
                        transcript.optString("languageCode").takeIf { it.isNotBlank() }
                    )
                }
            }
            root.optJSONObject("outputTranscription")?.let { transcript ->
                transcript.optString("text").takeIf { it.isNotBlank() }?.let {
                    events += VoiceServerEvent.OutputTranscript(it)
                }
            }

            if (root.has("goAway")) {
                events += VoiceServerEvent.GoAway(
                    root.optJSONObject("goAway")?.optString("timeLeft").orEmpty()
                )
            }
            root.optJSONObject("usageMetadata")?.let { usage ->
                val total = usage.optInt("totalTokenCount", 0)
                if (total > 0) events += VoiceServerEvent.TokenUsage(total)
            }
            if (events.isEmpty()) events += VoiceServerEvent.Other
            return events
        }

        private fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
    }
}

internal sealed interface VoiceServerEvent {
    data object SetupComplete : VoiceServerEvent
    data class Audio(val pcm: ByteArray) : VoiceServerEvent
    data class InputTranscript(
        val text: String,
        val interim: Boolean,
        val languageCode: String? = null
    ) : VoiceServerEvent
    data class OutputTranscript(val text: String) : VoiceServerEvent
    data object Interrupted : VoiceServerEvent
    data object TurnComplete : VoiceServerEvent
    data class GoAway(val timeLeft: String) : VoiceServerEvent
    data class TokenUsage(val totalTokens: Int) : VoiceServerEvent
    data class Error(val code: Int, val message: String) : VoiceServerEvent
    data object Other : VoiceServerEvent
}

enum class VoiceStatus {
    CONNECTING,
    LISTENING,
    SPEAKING,
    MUTED,
    STOPPING,
    STOPPED
}

class LiveVoiceSession internal constructor(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private var apiKey: String,
    private val callbacks: GeminiLiveVoiceClient.Callbacks,
    private val chatContext: String? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioLifecycle = LiveVoiceAudioLifecycle()
    private val finished = AtomicBoolean(false)
    private val ready = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private val currentStatus = AtomicReference(VoiceStatus.CONNECTING)
    private data class QueuedPcm(val bytes: ByteArray, val generation: Long)
    private val playbackQueue = ArrayBlockingQueue<QueuedPcm>(
        GeminiLiveVoiceClient.PLAYBACK_QUEUE_CAPACITY
    )
    private val playbackGeneration = AtomicLong(0)
    private val audioLock = Any()
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int? = null
    private var previousSpeakerphoneOn: Boolean? = null
    private val audioDeviceCallbackRegistered = AtomicBoolean(false)
    private var communicationDeviceSelected = false
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            updateCommunicationRouteAsync()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            updateCommunicationRouteAsync()
        }
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            stop()
        }
    }

    private var socket: WebSocket? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var setupTimeoutJob: Job? = null
    private var sessionTimeoutJob: Job? = null

    internal fun connect() {
        dispatch { callbacks.onConnecting() }
        val request = Request.Builder()
            .url(GeminiLiveVoiceClient.buildWebSocketUrl(apiKey))
            .build()
        apiKey = ""
        socket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!webSocket.send(GeminiLiveVoiceClient.buildSetupMessage(chatContext))) {
                    fail("Unable to send Gemini Live setup.")
                    return
                }
                setupTimeoutJob = scope.launch {
                    delay(GeminiLiveVoiceClient.SETUP_TIMEOUT_MS)
                    if (!ready.get() && !audioLifecycle.isStopped()) {
                        fail("Gemini did not complete voice setup within 15 seconds.")
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerFrame(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerFrame(GeminiLiveVoiceClient.decodeServerFrame(bytes.toByteArray()))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (audioLifecycle.isStopped()) return
                val status = response?.code
                val errorBody = runCatching { response?.body?.string().orEmpty() }.getOrDefault("")
                val parsed = parseGeminiApiError(errorBody)
                val retryAfterSeconds = parseRetryAfterSeconds(response?.header("Retry-After"))
                    ?: parsed.retryDelaySeconds
                val isInvalidApiKey = status != null &&
                    isInvalidApiKeyError(status, parsed.reason, parsed.service)
                val message = when {
                    isInvalidApiKey -> "Google rejected access to Gemini Live. Check the selected API account and model availability."
                    status == 409 -> "Gemini Live could not allocate a session. Wait briefly and try again."
                    status == 429 -> "Gemini Live project quota or rate limit reached. Try again later."
                    status == 503 -> "Gemini Live is temporarily unavailable. Try again later."
                    else -> "Gemini Live connection failed. Check your internet connection and try again."
                }
                fail(message, status, retryAfterSeconds, isInvalidApiKey, parsed.isDailyQuotaExceeded)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!audioLifecycle.isStopped()) {
                    val detail = reason.takeIf { it.isNotBlank() }
                    fail(
                        if (code == 1008) {
                            "Gemini ended the voice session because of a server policy or session limit. Start a new call."
                        } else {
                            "Gemini closed the voice connection (code $code)." +
                                if (detail == null) "" else " $detail"
                        }
                    )
                }
            }
        })
    }

    private fun handleServerFrame(json: String) {
        val events = runCatching { GeminiLiveVoiceClient.parseServerMessage(json) }
            .getOrElse {
                fail("Gemini sent an unreadable voice response.")
                return
            }
        for (event in events) {
            if (audioLifecycle.isStopped()) return
            when (event) {
                VoiceServerEvent.SetupComplete -> startAudio()
                is VoiceServerEvent.Audio -> enqueuePlayback(event.pcm)
                is VoiceServerEvent.InputTranscript ->
                    dispatch { callbacks.onInputTranscript(event.text, event.interim) }
                is VoiceServerEvent.OutputTranscript ->
                    dispatch { callbacks.onOutputTranscript(event.text) }
                VoiceServerEvent.Interrupted -> interruptPlayback()
                VoiceServerEvent.TurnComplete -> {
                    setStatus(if (muted.get()) VoiceStatus.MUTED else VoiceStatus.LISTENING)
                    dispatch { callbacks.onTurnComplete() }
                }
                is VoiceServerEvent.GoAway -> {
                    setStatus(VoiceStatus.STOPPING)
                    dispatch { callbacks.onSessionEnding() }
                    stop()
                }
                is VoiceServerEvent.TokenUsage ->
                    dispatch { callbacks.onTokenUsage(event.totalTokens) }
                is VoiceServerEvent.Error -> fail(mapServerError(event.code, event.message), event.code)
                VoiceServerEvent.Other -> Unit
            }
        }
    }

    private fun startAudio() {
        setupTimeoutJob?.cancel()
        if (audioLifecycle.isStopped() || !ready.compareAndSet(false, true)) return

        scope.launch {
            audioLifecycle.withActiveLock {
                try {
                    if (audioLifecycle.isStopped()) return@withActiveLock
                    if (!audioLifecycle.runIfActive {
                            previousAudioMode = audioManager.mode
                            audioLifecycle.markAudioConfigured()
                            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                        }) return@withActiveLock
                    registerAudioDeviceCallback()
                    updateCommunicationRoute()
                    @Suppress("DEPRECATION")
                    val focusResult = audioLifecycle.valueIfActive {
                        audioManager.requestAudioFocus(
                            focusListener,
                            AudioManager.STREAM_VOICE_CALL,
                            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                        )
                    } ?: return@withActiveLock
                    if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        throw IOException("Audio focus is unavailable because another app is using the call audio channel.")
                    }
                    if (audioLifecycle.isStopped()) return@withActiveLock

                    val chunkBytes = GeminiLiveVoiceClient.INPUT_SAMPLE_RATE * 2 *
                        GeminiLiveVoiceClient.CHUNK_MILLIS / 1_000
                    val record = createRecorder(chunkBytes)
                    if (audioLifecycle.isStopped()) {
                        runCatching { record.release() }
                        releaseRecorderEffects()
                        return@withActiveLock
                    }
                    recorder = record

                    val outputMin = AudioTrack.getMinBufferSize(
                        GeminiLiveVoiceClient.OUTPUT_SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (outputMin <= 0) throw IOException("24 kHz audio playback is unavailable.")
                    val track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(GeminiLiveVoiceClient.OUTPUT_SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(
                            maxOf(
                                outputMin,
                                GeminiLiveVoiceClient.OUTPUT_FRAME_BYTES *
                                    GeminiLiveVoiceClient.OUTPUT_TRACK_BUFFER_FRAMES
                            )
                        )
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        track.release()
                        throw IOException("The speaker could not be initialized.")
                    }
                    if (audioLifecycle.isStopped()) {
                        runCatching { track.release() }
                        return@withActiveLock
                    }
                    player = track

                    if (!audioLifecycle.runIfActive { track.play() }) return@withActiveLock
                    if (!audioLifecycle.runIfActive { record.startRecording() }) return@withActiveLock
                    val jobsStarted = audioLifecycle.runIfActive {
                        playbackJob = scope.launch { playbackLoop(track) }
                        captureJob = scope.launch { captureLoop(record, chunkBytes) }
                        setStatus(VoiceStatus.LISTENING)
                        dispatch {
                            if (!audioLifecycle.isStopped()) callbacks.onReady()
                        }
                        sessionTimeoutJob = scope.launch {
                            delay(GeminiLiveVoiceClient.SESSION_LIMIT_MS)
                            stop()
                        }
                    }
                    if (!jobsStarted) return@withActiveLock
                } catch (error: Exception) {
                    if (!audioLifecycle.isStopped()) {
                        fail(error.message ?: "Unable to start live audio.")
                    }
                }
            }
        }
    }

    private fun createRecorder(chunkBytes: Int): AudioRecord {
        val inputMin = AudioRecord.getMinBufferSize(
            GeminiLiveVoiceClient.INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (inputMin <= 0) throw IOException("16 kHz microphone capture is unavailable.")
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            GeminiLiveVoiceClient.INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(inputMin, chunkBytes * 4)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IOException("The microphone could not be initialized.")
        }
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        return record
    }

    private fun releaseRecorderEffects() {
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
    }

    private suspend fun captureLoop(record: AudioRecord, chunkBytes: Int) {
        val buffer = ByteArray(chunkBytes)
        try {
            while (scope.isActive && !audioLifecycle.isStopped() && !muted.get()) {
                val count = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (count > 0) {
                    if (!muted.get()) {
                        val sent = socket?.send(
                            GeminiLiveVoiceClient.buildAudioMessage(buffer, count)
                        ) ?: false
                        if (!sent) throw IOException("Gemini stopped accepting microphone audio.")
                    }
                } else if (count < 0 && !audioLifecycle.isStopped() && !muted.get()) {
                    throw IOException("Microphone read failed ($count).")
                }
            }
        } catch (error: Exception) {
            if (!audioLifecycle.isStopped() && !muted.get()) fail("Microphone streaming failed. Check microphone permission and audio settings.")
        } finally {
            buffer.fill(0)
        }
    }

    private suspend fun playbackLoop(track: AudioTrack) {
        try {
            while (scope.isActive && !audioLifecycle.isStopped()) {
                val queued = playbackQueue.poll(100, TimeUnit.MILLISECONDS) ?: continue
                val chunk = queued.bytes
                try {
                    var offset = 0
                    while (offset < chunk.size && !audioLifecycle.isStopped() &&
                        queued.generation == playbackGeneration.get()
                    ) {
                        val written = synchronized(audioLock) {
                            if (audioLifecycle.isStopped() ||
                                queued.generation != playbackGeneration.get()
                            ) {
                                null
                            } else {
                                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                    track.play()
                                }
                                track.write(
                                    chunk,
                                    offset,
                                    chunk.size - offset,
                                    AudioTrack.WRITE_NON_BLOCKING
                                )
                            }
                        }
                        if (written == null || audioLifecycle.isStopped() ||
                            queued.generation != playbackGeneration.get()
                        ) break
                        if (written < 0) throw IOException("Speaker playback failed ($written).")
                        if (written == 0) {
                            delay(10)
                            continue
                        }
                        offset += written
                    }
                } finally {
                    chunk.fill(0)
                }
            }
        } catch (error: Exception) {
            if (!audioLifecycle.isStopped()) fail("Audio playback failed. Check your device audio output.")
        }
    }

    private fun enqueuePlayback(pcm: ByteArray) {
        if (pcm.isEmpty() || audioLifecycle.isStopped()) {
            pcm.fill(0)
            return
        }
        setStatus(VoiceStatus.SPEAKING)
        val generation = playbackGeneration.get()
        val frames = GeminiLiveVoiceClient.splitPlaybackPcm(pcm)
        pcm.fill(0)
        for (frame in frames) {
            if (audioLifecycle.isStopped() || generation != playbackGeneration.get()) {
                frame.fill(0)
                continue
            }
            val queued = QueuedPcm(frame, generation)
            if (!playbackQueue.offer(queued)) {
                playbackQueue.poll()?.bytes?.fill(0)
                playbackQueue.offer(queued)
            }
        }
    }

    private fun clearPlaybackQueue() {
        val drained = ArrayList<QueuedPcm>()
        playbackQueue.drainTo(drained)
        drained.forEach { it.bytes.fill(0) }
    }

    private fun interruptPlayback() {
        playbackGeneration.incrementAndGet()
        clearPlaybackQueue()
        synchronized(audioLock) {
            runCatching {
                player?.pause()
                player?.flush()
            }
        }
        setStatus(if (muted.get()) VoiceStatus.MUTED else VoiceStatus.LISTENING)
    }

    fun setMuted(mute: Boolean) {
        if (!ready.get() || audioLifecycle.isStopped()) return
        val transition = scope.launch {
            audioLifecycle.withActiveLock {
                if (audioLifecycle.isStopped() || muted.get() == mute) return@withActiveLock
                if (mute) {
                    muted.set(true)
                    socket?.send(GeminiLiveVoiceClient.buildAudioStreamEndMessage())
                    setStatus(VoiceStatus.MUTED)
                    val activeRecorder = recorder
                    runCatching { activeRecorder?.stop() }
                    captureJob?.join()
                    captureJob = null
                    runCatching { activeRecorder?.release() }
                    if (recorder === activeRecorder) recorder = null
                    releaseRecorderEffects()
                } else {
                    val chunkBytes = GeminiLiveVoiceClient.INPUT_SAMPLE_RATE * 2 *
                        GeminiLiveVoiceClient.CHUNK_MILLIS / 1_000
                    val nextRecorder = createRecorder(chunkBytes)
                    if (audioLifecycle.isStopped()) {
                        runCatching { nextRecorder.release() }
                        releaseRecorderEffects()
                        return@withActiveLock
                    }
                    try {
                        if (!audioLifecycle.runIfActive { nextRecorder.startRecording() }) {
                            runCatching { nextRecorder.release() }
                            releaseRecorderEffects()
                            return@withActiveLock
                        }
                        val published = audioLifecycle.runIfActive {
                            recorder = nextRecorder
                            muted.set(false)
                            captureJob = scope.launch { captureLoop(nextRecorder, chunkBytes) }
                            setStatus(VoiceStatus.LISTENING)
                        }
                        if (!published) {
                            runCatching { nextRecorder.stop() }
                            runCatching { nextRecorder.release() }
                            releaseRecorderEffects()
                            return@withActiveLock
                        }
                    } catch (error: Exception) {
                        runCatching { nextRecorder.release() }
                        releaseRecorderEffects()
                        throw error
                    }
                }
            }
        }
        transition.invokeOnCompletion { error ->
            if (error != null && !audioLifecycle.isStopped()) {
                fail("Unable to change microphone mute state. End the call and try again.")
            }
        }
    }

    fun stop() {
        if (!audioLifecycle.markStopped()) return
        setStatus(VoiceStatus.STOPPING)
        sessionTimeoutJob?.cancel()
        setupTimeoutJob?.cancel()
        scope.launch {
            audioLifecycle.withCleanupLock {
                cleanupAudioResources()
            }
            if (ready.get()) {
                socket?.send(GeminiLiveVoiceClient.buildAudioStreamEndMessage())
                delay(250)
            }
            socket?.close(1000, "Live voice ended")
            finish()
        }
    }

    private fun registerAudioDeviceCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (audioDeviceCallbackRegistered.compareAndSet(false, true)) {
            audioManager.registerAudioDeviceCallback(
                audioDeviceCallback,
                Handler(Looper.getMainLooper())
            )
        }
    }

    private fun updateCommunicationRouteAsync() {
        if (audioLifecycle.isStopped()) return
        scope.launch {
            audioLifecycle.withActiveLock {
                if (!audioLifecycle.isStopped()) {
                    runCatching { updateCommunicationRoute() }
                }
            }
        }
    }

    private fun updateCommunicationRoute() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val availableSinks = audioManager.availableCommunicationDevices.filter { it.isSink }
            val target = availableSinks
                .filter { GeminiLiveVoiceClient.audioRoutingPriority(it.type) >= 2 }
                .maxByOrNull { GeminiLiveVoiceClient.audioRoutingPriority(it.type) }

            if (target != null) {
                if (audioManager.communicationDevice?.id != target.id) {
                    communicationDeviceSelected = audioManager.setCommunicationDevice(target)
                } else {
                    communicationDeviceSelected = true
                }
                return
            }

            val hasWiredOutput = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (hasWiredOutput) {
                if (communicationDeviceSelected) {
                    audioManager.clearCommunicationDevice()
                    communicationDeviceSelected = false
                }
                return
            }

            val speaker = availableSinks.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
            if (speaker != null) {
                if (audioManager.communicationDevice?.id != speaker.id) {
                    communicationDeviceSelected = audioManager.setCommunicationDevice(speaker)
                } else {
                    communicationDeviceSelected = true
                }
            } else if (communicationDeviceSelected) {
                audioManager.clearCommunicationDevice()
                communicationDeviceSelected = false
            }
            return
        }

        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasExternalHeadset = outputs.any {
            GeminiLiveVoiceClient.isBluetoothCommunicationDeviceType(it.type) ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (previousSpeakerphoneOn == null) {
            @Suppress("DEPRECATION")
            previousSpeakerphoneOn = audioManager.isSpeakerphoneOn
        }
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = !hasExternalHeadset
    }

    private suspend fun cleanupAudioResources() {
        runCatching { recorder?.stop() }
        synchronized(audioLock) {
            runCatching { player?.pause() }
            runCatching { player?.flush() }
        }
        captureJob?.cancelAndJoin()
        captureJob = null
        playbackJob?.cancelAndJoin()
        playbackJob = null
        runCatching { recorder?.release() }
        recorder = null
        releaseRecorderEffects()
        clearPlaybackQueue()
        synchronized(audioLock) {
            runCatching { player?.pause() }
            runCatching { player?.flush() }
            runCatching { player?.release() }
            player = null
        }
        restoreAudio()
    }

    private fun restoreAudio() {
        if (!audioLifecycle.consumeAudioConfigured()) return
        if (audioDeviceCallbackRegistered.compareAndSet(true, false)) {
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
            communicationDeviceSelected = false
        } else {
            previousSpeakerphoneOn?.let { speakerphoneOn ->
                runCatching {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = speakerphoneOn
                }
            }
        }
        previousSpeakerphoneOn = null
        runCatching {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
        previousAudioMode?.let { mode ->
            runCatching { audioManager.mode = mode }
        }
        previousAudioMode = null
    }

    private fun fail(
        message: String,
        httpStatus: Int? = null,
        retryAfterSeconds: Long? = null,
        isInvalidApiKey: Boolean = false,
        isDailyQuotaExceeded: Boolean = false
    ) {
        if (!audioLifecycle.markStopped()) return
        dispatch {
            callbacks.onError(
                message, httpStatus, retryAfterSeconds, isInvalidApiKey, isDailyQuotaExceeded
            )
        }
        socket?.cancel()
        setupTimeoutJob?.cancel()
        sessionTimeoutJob?.cancel()
        scope.launch {
            audioLifecycle.withCleanupLock {
                cleanupAudioResources()
            }
            finish()
        }
    }

    private fun finish() {
        if (!finished.compareAndSet(false, true)) return
        setStatus(VoiceStatus.STOPPED)
        dispatch { callbacks.onStopped() }
        scope.cancel()
    }

    private fun setStatus(status: VoiceStatus) {
        if (currentStatus.getAndSet(status) != status) {
            dispatch { callbacks.onStatus(status) }
        }
    }

    private fun dispatch(block: () -> Unit) {
        mainHandler.post(block)
    }

    private fun mapServerError(code: Int, message: String): String =
        when (code) {
            401, 403 -> "Google rejected access to Gemini Live. Check the selected API account."
            409 -> "Gemini Live could not allocate a session. Wait briefly and try again."
            429 -> "Gemini Live quota or rate limit reached. Check AI Studio, then try later."
            503 -> "Gemini Live is temporarily unavailable. Try again later."
            else -> "Gemini Live error ($code): $message"
        }
}
