package com.ahmedbadr.myai

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Plays a generated WAV from app cache and removes it when playback ends,
 * is stopped, or the owner is disposed.
 */
class TtsAudioPlayer(context: Context) {
    private val cacheDir = context.applicationContext.cacheDir
    private val lock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var audioFile: File? = null
    private var playbackGeneration = 0

    init {
        cacheDir.listFiles { file -> file.name.startsWith("myai-tts-") && file.name.endsWith(".wav") }
            ?.forEach { runCatching { it.delete() } }
    }

    suspend fun play(
        wavBytes: ByteArray,
        onStarted: () -> Unit,
        onCompleted: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val generation = synchronized(lock) {
            releaseCurrentLocked()
            ++playbackGeneration
        }
        if (wavBytes.isEmpty()) {
            wavBytes.fill(0)
            onError(IOException("Generated audio is empty"))
            return
        }

        var createdFile: File? = null
        try {
            createdFile = withContext(Dispatchers.IO) {
                try {
                    val file = File.createTempFile("myai-tts-", ".wav", cacheDir)
                    file.writeBytes(wavBytes)
                    file
                } finally {
                    wavBytes.fill(0)
                }
            }

            synchronized(lock) {
                if (generation != playbackGeneration) {
                    runCatching { createdFile?.delete() }
                    return
                }
                audioFile = createdFile
                val player = MediaPlayer()
                mediaPlayer = player
                player.setDataSource(createdFile!!.absolutePath)
                player.setOnPreparedListener {
                    val started = synchronized(lock) {
                        if (generation == playbackGeneration && mediaPlayer === it) {
                            it.start()
                            true
                        } else false
                    }
                    if (started) onStarted()
                }
                player.setOnCompletionListener {
                    val shouldNotify = synchronized(lock) {
                        if (generation == playbackGeneration) {
                            releaseCurrentLocked()
                            true
                        } else false
                    }
                    if (shouldNotify) onCompleted()
                }
                player.setOnErrorListener { _, what, extra ->
                    val shouldNotify = synchronized(lock) {
                        if (generation == playbackGeneration) {
                            releaseCurrentLocked()
                            true
                        } else false
                    }
                    if (shouldNotify) onError(IOException("Audio playback failed ($what/$extra)"))
                    true
                }
                player.prepareAsync()
            }
        } catch (cancelled: CancellationException) {
            synchronized(lock) {
                if (generation == playbackGeneration) releaseCurrentLocked()
                else runCatching { createdFile?.delete() }
            }
            throw cancelled
        } catch (error: Exception) {
            val shouldNotify = synchronized(lock) {
                if (generation == playbackGeneration) {
                    releaseCurrentLocked()
                    true
                } else {
                    runCatching { createdFile?.delete() }
                    false
                }
            }
            if (shouldNotify) onError(error)
        }
    }

    fun stop() {
        synchronized(lock) {
            playbackGeneration++
            releaseCurrentLocked()
        }
    }

    fun release() {
        synchronized(lock) {
            playbackGeneration++
            releaseCurrentLocked()
        }
    }

    private fun releaseCurrentLocked() {
        mediaPlayer?.let { player ->
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        mediaPlayer = null
        audioFile?.let { runCatching { it.delete() } }
        audioFile = null
    }
}
