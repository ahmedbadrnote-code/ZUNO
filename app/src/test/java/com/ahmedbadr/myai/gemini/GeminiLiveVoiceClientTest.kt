package com.ahmedbadr.myai.gemini

import android.media.AudioDeviceInfo
import android.os.Build
import org.json.JSONObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.decodeBase64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveVoiceClientTest {

    @Test
    fun setupUsesAudioOnlyGemini38LiveAndBothTranscriptSideChannels() {
        val setup = JSONObject(GeminiLiveVoiceClient.buildSetupMessage()).getJSONObject("setup")
        assertEquals("models/gemini-3.8-live", setup.getString("model"))
        assertEquals(
            "AUDIO",
            setup.getJSONObject("generationConfig")
                .getJSONArray("responseModalities")
                .getString(0)
        )
        assertEquals(1, setup.getJSONObject("generationConfig").getJSONArray("responseModalities").length())
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
        val realtimeInputConfig = setup.getJSONObject("realtimeInputConfig")
        assertEquals(
            "START_OF_ACTIVITY_INTERRUPTS",
            realtimeInputConfig.getString("activityHandling")
        )
        assertFalse(realtimeInputConfig.has("automaticActivityDetection"))
        assertFalse(setup.has("tools"))
        assertFalse(setup.has("thinkingConfig"))
    }

    @Test
    fun websocketUrlEncodesApiKeyAsQueryParameter() {
        val url = GeminiLiveVoiceClient.buildWebSocketUrl("key with+symbols")
        assertTrue(url.startsWith("https://generativelanguage.googleapis.com/ws/"))
        assertTrue(url.contains("key=key%20with%2Bsymbols"))
        assertFalse(url.contains("key with+symbols"))
    }

    @Test
    fun outputTrackBufferProvidesOneHundredSixtyMillisecondsOfHeadroom() {
        assertEquals(4, GeminiLiveVoiceClient.OUTPUT_TRACK_BUFFER_FRAMES)
        assertEquals(
            160,
            GeminiLiveVoiceClient.OUTPUT_TRACK_BUFFER_FRAMES *
                GeminiLiveVoiceClient.CHUNK_MILLIS
        )
        assertEquals(
            7_680,
            GeminiLiveVoiceClient.OUTPUT_FRAME_BYTES *
                GeminiLiveVoiceClient.OUTPUT_TRACK_BUFFER_FRAMES
        )
    }

    @Test
    fun microphoneChunksAreFortyMillisecondsOfPcm16MonoAtSixteenKhz() {
        val bytes = ByteArray(
            GeminiLiveVoiceClient.INPUT_SAMPLE_RATE * 2 *
                GeminiLiveVoiceClient.CHUNK_MILLIS / 1_000
        ) { it.toByte() }
        val message = JSONObject(
            GeminiLiveVoiceClient.buildAudioMessage(bytes, bytes.size)
        ).getJSONObject("realtimeInput").getJSONObject("audio")

        assertEquals("audio/pcm;rate=16000", message.getString("mimeType"))
        assertEquals(bytes.size, message.getString("data").decodeBase64()!!.size)
        assertEquals(1_280, bytes.size)
    }

    @Test
    fun audioStreamEndUsesRealtimeInputUnionField() {
        val root = JSONObject(GeminiLiveVoiceClient.buildAudioStreamEndMessage())
        assertEquals(1, root.length())
        assertTrue(root.getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
    }

    @Test
    fun parsesSetupCompleteFromTextFrame() {
        assertEquals(
            listOf(VoiceServerEvent.SetupComplete),
            GeminiLiveVoiceClient.parseServerMessage("""{"setupComplete":{}}""")
        )
    }

    @Test
    fun parsesBinaryUtf8ServerFrame() {
        val json = GeminiLiveVoiceClient.decodeServerFrame(
            """{"setupComplete":{}}""".toByteArray(Charsets.UTF_8)
        )
        assertEquals(
            listOf(VoiceServerEvent.SetupComplete),
            GeminiLiveVoiceClient.parseServerMessage(json)
        )
    }

    @Test
    fun parsesAllPartsAndBothTranscriptionChannelsInOneServerEvent() {
        val events = GeminiLiveVoiceClient.parseServerMessage(
            """{
                "serverContent": {
                    "inputTranscription": {"text":"أهلاً","languageCode":"ar-EG"},
                    "outputTranscription": {"text":"أهلاً بك"},
                    "modelTurn": {
                        "parts": [
                            {"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AQIDBA=="}},
                            {"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"BQYHCA=="}}
                        ]
                    },
                    "turnComplete": true
                }
            }"""
        )

        assertTrue(events.contains(VoiceServerEvent.InputTranscript("أهلاً", false, "ar-EG")))
        assertTrue(events.contains(VoiceServerEvent.OutputTranscript("أهلاً بك")))
        assertTrue(events.contains(VoiceServerEvent.TurnComplete))
        val audio = events.filterIsInstance<VoiceServerEvent.Audio>()
        assertEquals(2, audio.size)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), audio[0].pcm)
        assertArrayEquals(byteArrayOf(5, 6, 7, 8), audio[1].pcm)
    }

    @Test
    fun parsesInterimInputAndInterruptionTogether() {
        val events = GeminiLiveVoiceClient.parseServerMessage(
            """{"serverContent":{"interimInputTranscription":{"text":"hello"},"interrupted":true}}"""
        )
        assertTrue(events.contains(VoiceServerEvent.InputTranscript("hello", true)))
        assertTrue(events.contains(VoiceServerEvent.Interrupted))
    }

    @Test
    fun interruptionEventFollowsAudioPartsSoTheClientCanFlushThem() {
        val events = GeminiLiveVoiceClient.parseServerMessage(
            """{"serverContent":{"interrupted":true,"modelTurn":{"parts":[{"inlineData":{"data":"AQIDBA=="}}]}}}"""
        )
        val audioIndex = events.indexOfFirst { it is VoiceServerEvent.Audio }
        val interruptIndex = events.indexOf(VoiceServerEvent.Interrupted)
        assertTrue(audioIndex >= 0)
        assertTrue(interruptIndex > audioIndex)
    }

    @Test
    fun parsesTopLevelTranscriptionMessagesAndGoAway() {
        val input = GeminiLiveVoiceClient.parseServerMessage(
            """{"inputTranscription":{"text":"hello","languageCode":"en-US"}}"""
        )
        assertEquals(
            listOf(VoiceServerEvent.InputTranscript("hello", false, "en-US")),
            input
        )
        val output = GeminiLiveVoiceClient.parseServerMessage(
            """{"outputTranscription":{"text":"Hi there"}}"""
        )
        assertEquals(listOf(VoiceServerEvent.OutputTranscript("Hi there")), output)
        val goAway = GeminiLiveVoiceClient.parseServerMessage(
            """{"goAway":{"timeLeft":"2s"}}"""
        )
        assertEquals(listOf(VoiceServerEvent.GoAway("2s")), goAway)
    }

    @Test
    fun doesNotFinalizeTurnWhileInteractionIsStillInProgress() {
        val events = GeminiLiveVoiceClient.parseServerMessage(
            """{"serverContent":{"turnComplete":true,"interactionStatus":"IN_PROGRESS"}}"""
        )
        assertFalse(events.contains(VoiceServerEvent.TurnComplete))
    }

    @Test
    fun finalizesTurnWhenInteractionIsIdle() {
        val events = GeminiLiveVoiceClient.parseServerMessage(
            """{"serverContent":{"turnComplete":true,"interactionStatus":"IDLE"}}"""
        )
        assertTrue(events.contains(VoiceServerEvent.TurnComplete))
    }

    @Test
    fun parsesStructuredHttpStyleServerErrors() {
        val codes = listOf(401, 403, 409, 429, 503)
        codes.forEach { code ->
            val event = GeminiLiveVoiceClient.parseServerMessage(
                """{"error":{"code":$code,"message":"failure"}}"""
            )
            assertEquals(listOf(VoiceServerEvent.Error(code, "failure")), event)
        }
    }

    @Test
    fun parsesLiveVoiceTotalTokenUsageAndIgnoresZeroUsage() {
        assertEquals(
            listOf(VoiceServerEvent.TokenUsage(321)),
            GeminiLiveVoiceClient.parseServerMessage("""{"usageMetadata":{"totalTokenCount":321}}""")
        )
        assertEquals(
            listOf(VoiceServerEvent.Other),
            GeminiLiveVoiceClient.parseServerMessage("""{"usageMetadata":{"totalTokenCount":0}}""")
        )
    }

    @Test
    fun retryAfterParserAcceptsSecondsAndRejectsInvalidHeaders() {
        assertEquals(120L, parseRetryAfterSeconds("120"))
        assertEquals(1L, parseRetryAfterSeconds("0"))
        assertEquals(null, parseRetryAfterSeconds(null))
        assertEquals(null, parseRetryAfterSeconds("not-a-date"))
    }

    @Test
    fun recognizesOnlyBluetoothCommunicationOutputTypes() {
        assertTrue(
            GeminiLiveVoiceClient.isBluetoothCommunicationDeviceType(
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            )
        )
        assertFalse(
            GeminiLiveVoiceClient.isBluetoothCommunicationDeviceType(
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            )
        )
        assertFalse(
            GeminiLiveVoiceClient.isBluetoothCommunicationDeviceType(
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue(
                GeminiLiveVoiceClient.isBluetoothCommunicationDeviceType(
                    AudioDeviceInfo.TYPE_BLE_HEADSET
                )
            )
        }
    }

    @Test
    fun audioRoutingPriorityIsBluetoothThenWiredUsbThenSpeakerThenNone() {
        assertEquals(
            3,
            GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        )
        assertEquals(
            2,
            GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        )
        assertEquals(
            2,
            GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        )
        assertEquals(
            2,
            GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_USB_HEADSET)
        )
        assertEquals(
            1,
            GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        )
        assertEquals(0, GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
        assertEquals(0, GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_UNKNOWN))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertEquals(
                3,
                GeminiLiveVoiceClient.audioRoutingPriority(AudioDeviceInfo.TYPE_BLE_HEADSET)
            )
        }
    }

    @Test
    fun audioRestorationIsSkippedBeforeConfigurationAndConsumedOnlyOnce() {
        val lifecycle = LiveVoiceAudioLifecycle()
        assertFalse(lifecycle.consumeAudioConfigured())
        lifecycle.markAudioConfigured()
        assertTrue(lifecycle.consumeAudioConfigured())
        assertFalse(lifecycle.consumeAudioConfigured())
    }

    @Test
    fun ignoresUnknownServerFieldsAndRejectsMalformedJsonAtCallerBoundary() {
        assertEquals(
            listOf(VoiceServerEvent.Other),
            GeminiLiveVoiceClient.parseServerMessage("""{"newFutureField":{"x":1}}""")
        )
        val failure = runCatching {
            GeminiLiveVoiceClient.parseServerMessage("""{"serverContent":""")
        }
        assertTrue(failure.isFailure)
    }

    @Test
    fun outputPcmIsSplitIntoFortyMillisecondFramesWithoutLosingSamples() {
        val pcm = ByteArray(5_000) { (it % 127).toByte() }
        val frames = GeminiLiveVoiceClient.splitPlaybackPcm(pcm)

        assertEquals(listOf(1_920, 1_920, 1_160), frames.map { it.size })
        assertArrayEquals(pcm.copyOfRange(0, 1_920), frames[0])
        assertArrayEquals(pcm.copyOfRange(1_920, 3_840), frames[1])
        assertArrayEquals(pcm.copyOfRange(3_840, 5_000), frames[2])
    }

    @Test
    fun playbackQueueBuffersAtLeast120SecondsOfAudio() {
        assertTrue(
            GeminiLiveVoiceClient.PLAYBACK_QUEUE_CAPACITY *
                GeminiLiveVoiceClient.CHUNK_MILLIS >= 120_000
        )
    }

    @Test
    fun sessionTimingAndQueueAreBoundedForRealtimeUse() {
        assertEquals(40, GeminiLiveVoiceClient.CHUNK_MILLIS)
        assertEquals(1_280, GeminiLiveVoiceClient.INPUT_SAMPLE_RATE * 2 *
            GeminiLiveVoiceClient.CHUNK_MILLIS / 1_000)
        assertEquals(3_000, GeminiLiveVoiceClient.PLAYBACK_QUEUE_CAPACITY)
        assertEquals(1_920, GeminiLiveVoiceClient.OUTPUT_FRAME_BYTES)
        assertEquals(570_000L, GeminiLiveVoiceClient.SESSION_LIMIT_MS)
    }
    @Test
    fun stopWaitsForInFlightAudioStartupAndBlocksQueuedTransitions() = runBlocking {
        val lifecycle = LiveVoiceAudioLifecycle()
        val startupEntered = CompletableDeferred<Unit>()
        val finishStartup = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        val startup = launch {
            lifecycle.withActiveLock {
                events += "startup-entered"
                startupEntered.complete(Unit)
                finishStartup.await()
                if (!lifecycle.isStopped()) events += "ready"
            }
        }
        startupEntered.await()

        val queuedMute = launch {
            lifecycle.withActiveLock { events += "mute-started" }
        }
        val queuedUnmute = launch {
            lifecycle.withActiveLock { events += "unmute-started" }
        }

        assertTrue(lifecycle.markStopped())
        assertFalse(lifecycle.markStopped())
        val cleanup = launch {
            lifecycle.withCleanupLock { events += "cleanup" }
        }

        finishStartup.complete(Unit)
        joinAll(startup, queuedMute, queuedUnmute, cleanup)

        assertEquals(listOf("startup-entered", "cleanup"), events)
    }

    @Test
    fun activeAudioTransitionsAreSerializedBeforeCleanup() = runBlocking {
        val lifecycle = LiveVoiceAudioLifecycle()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        val first = launch {
            lifecycle.withActiveLock {
                events += "first-start"
                firstEntered.complete(Unit)
                releaseFirst.await()
                events += "first-end"
            }
        }
        firstEntered.await()
        val second = launch {
            lifecycle.withActiveLock { events += "second" }
        }
        val cleanup = launch {
            lifecycle.withCleanupLock { events += "cleanup" }
        }

        releaseFirst.complete(Unit)
        joinAll(first, second, cleanup)

        assertEquals(listOf("first-start", "first-end", "second", "cleanup"), events)
    }



}
