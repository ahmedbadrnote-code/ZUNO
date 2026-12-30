package com.ahmedbadr.myai

internal fun shouldContinueLiveHandshake(
    isForegroundStarted: Boolean,
    isCurrentAttempt: Boolean
): Boolean = isForegroundStarted && isCurrentAttempt

internal fun canStartTtsPlayback(
    hasAccount: Boolean,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean
): Boolean = hasAccount &&
    !isSending &&
    !isPreparingSend &&
    !isTranscribing &&
    !isAnalyzingAudio &&
    !isLiveTranscriptionActiveOrConnecting &&
    !isLiveVoiceActiveOrConnecting

internal fun canStartRecordedAudioTask(
    hasAccount: Boolean,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean
): Boolean = hasAccount &&
    !isSending &&
    !isPreparingSend &&
    !isTranscribing &&
    !isAnalyzingAudio &&
    !isLiveTranscriptionActiveOrConnecting &&
    !isLiveVoiceActiveOrConnecting

internal fun canStartBackupOperation(
    backupBusy: Boolean,
    isSending: Boolean,
    isPreparingSend: Boolean,
    isForking: Boolean,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isLiveTranscriptionActiveOrConnecting: Boolean,
    isLiveVoiceActiveOrConnecting: Boolean
): Boolean = !backupBusy &&
    !isSending &&
    !isPreparingSend &&
    !isForking &&
    !isTranscribing &&
    !isAnalyzingAudio &&
    !isLiveTranscriptionActiveOrConnecting &&
    !isLiveVoiceActiveOrConnecting

internal data class PostBackupImportTarget(
    val conversationId: String?,
    val restoredModelId: String?
)

internal fun resolvePostBackupImportTarget(
    importedConversationIds: List<String>,
    importedModelIdByConversationId: Map<String, String?>,
    currentSelectedConversationId: String?,
    isValidModelId: (String) -> Boolean
): PostBackupImportTarget {
    val targetConversationId = importedConversationIds.firstOrNull() ?: currentSelectedConversationId
    val restoredModelId = targetConversationId
        ?.let { importedModelIdByConversationId[it] }
        ?.takeIf(isValidModelId)
    return PostBackupImportTarget(
        conversationId = targetConversationId,
        restoredModelId = restoredModelId
    )
}
