package com.ahmedbadr.myai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAndBackupPolicyTest {

    @Test
    fun shouldContinueLiveHandshakeRequiresForegroundAndCurrentAttempt() {
        assertTrue(shouldContinueLiveHandshake(isForegroundStarted = true, isCurrentAttempt = true))
        assertFalse(shouldContinueLiveHandshake(isForegroundStarted = true, isCurrentAttempt = false))
        assertFalse(shouldContinueLiveHandshake(isForegroundStarted = false, isCurrentAttempt = true))
        assertFalse(shouldContinueLiveHandshake(isForegroundStarted = false, isCurrentAttempt = false))
    }

    @Test
    fun canStartTtsPlaybackRejectsActiveAudioAndGenerationTasks() {
        fun allowed(
            hasAccount: Boolean = true,
            isSending: Boolean = false,
            isPreparingSend: Boolean = false,
            isTranscribing: Boolean = false,
            isAnalyzingAudio: Boolean = false,
            isLiveTranscriptionActiveOrConnecting: Boolean = false,
            isLiveVoiceActiveOrConnecting: Boolean = false
        ) = canStartTtsPlayback(
            hasAccount,
            isSending,
            isPreparingSend,
            isTranscribing,
            isAnalyzingAudio,
            isLiveTranscriptionActiveOrConnecting,
            isLiveVoiceActiveOrConnecting
        )

        assertTrue(allowed())
        assertFalse(allowed(hasAccount = false))
        assertFalse(allowed(isSending = true))
        assertFalse(allowed(isPreparingSend = true))
        assertFalse(allowed(isTranscribing = true))
        assertFalse(allowed(isAnalyzingAudio = true))
        assertFalse(allowed(isLiveTranscriptionActiveOrConnecting = true))
        assertFalse(allowed(isLiveVoiceActiveOrConnecting = true))
    }

    @Test
    fun canStartRecordedAudioTaskPreventsDoubleStartAndConflicts() {
        fun allowed(
            hasAccount: Boolean = true,
            isSending: Boolean = false,
            isPreparingSend: Boolean = false,
            isTranscribing: Boolean = false,
            isAnalyzingAudio: Boolean = false,
            isLiveTranscriptionActiveOrConnecting: Boolean = false,
            isLiveVoiceActiveOrConnecting: Boolean = false
        ) = canStartRecordedAudioTask(
            hasAccount,
            isSending,
            isPreparingSend,
            isTranscribing,
            isAnalyzingAudio,
            isLiveTranscriptionActiveOrConnecting,
            isLiveVoiceActiveOrConnecting
        )

        assertTrue(allowed())
        assertFalse(allowed(hasAccount = false))
        assertFalse(allowed(isSending = true))
        assertFalse(allowed(isPreparingSend = true))
        assertFalse(allowed(isTranscribing = true))
        assertFalse(allowed(isAnalyzingAudio = true))
        assertFalse(allowed(isLiveTranscriptionActiveOrConnecting = true))
        assertFalse(allowed(isLiveVoiceActiveOrConnecting = true))
    }

    @Test
    fun canStartBackupOperationBlocksConcurrentBackupOrActiveTasks() {
        fun allowed(
            backupBusy: Boolean = false,
            isSending: Boolean = false,
            isPreparingSend: Boolean = false,
            isForking: Boolean = false,
            isTranscribing: Boolean = false,
            isAnalyzingAudio: Boolean = false,
            isLiveTranscriptionActiveOrConnecting: Boolean = false,
            isLiveVoiceActiveOrConnecting: Boolean = false
        ) = canStartBackupOperation(
            backupBusy,
            isSending,
            isPreparingSend,
            isForking,
            isTranscribing,
            isAnalyzingAudio,
            isLiveTranscriptionActiveOrConnecting,
            isLiveVoiceActiveOrConnecting
        )

        assertTrue(allowed())
        assertFalse(allowed(backupBusy = true))
        assertFalse(allowed(isSending = true))
        assertFalse(allowed(isPreparingSend = true))
        assertFalse(allowed(isForking = true))
        assertFalse(allowed(isTranscribing = true))
        assertFalse(allowed(isAnalyzingAudio = true))
        assertFalse(allowed(isLiveTranscriptionActiveOrConnecting = true))
        assertFalse(allowed(isLiveVoiceActiveOrConnecting = true))
    }

    @Test
    fun resolvePostBackupImportTargetSelectsFirstImportedConversationAndValidModel() {
        val target = resolvePostBackupImportTarget(
            importedConversationIds = listOf("conversation-first", "conversation-second"),
            importedModelIdByConversationId = mapOf(
                "conversation-first" to "gemini-3.8-pro",
                "conversation-second" to "gemini-3.8-flash"
            ),
            currentSelectedConversationId = "currently-selected",
            isValidModelId = { it.startsWith("gemini-") }
        )

        assertEquals("conversation-first", target.conversationId)
        assertEquals("gemini-3.8-pro", target.restoredModelId)
    }

    @Test
    fun resolvePostBackupImportTargetIgnoresInvalidOrUnknownModelId() {
        val invalidModelTarget = resolvePostBackupImportTarget(
            importedConversationIds = listOf("imported"),
            importedModelIdByConversationId = mapOf("imported" to "unknown-model"),
            currentSelectedConversationId = "currently-selected",
            isValidModelId = { it.startsWith("gemini-") }
        )
        val missingModelTarget = resolvePostBackupImportTarget(
            importedConversationIds = listOf("without-model-entry"),
            importedModelIdByConversationId = emptyMap(),
            currentSelectedConversationId = null,
            isValidModelId = { it.startsWith("gemini-") }
        )

        assertEquals("imported", invalidModelTarget.conversationId)
        assertEquals(null, invalidModelTarget.restoredModelId)
        assertEquals("without-model-entry", missingModelTarget.conversationId)
        assertEquals(null, missingModelTarget.restoredModelId)
    }

    @Test
    fun resolvePostBackupImportTargetFallsBackToCurrentConversationWhenImportIsEmpty() {
        val target = resolvePostBackupImportTarget(
            importedConversationIds = emptyList(),
            importedModelIdByConversationId = mapOf("currently-selected" to "gemini-3.8-pro"),
            currentSelectedConversationId = "currently-selected",
            isValidModelId = { it.startsWith("gemini-") }
        )

        assertEquals("currently-selected", target.conversationId)
        assertEquals("gemini-3.8-pro", target.restoredModelId)
    }
}
