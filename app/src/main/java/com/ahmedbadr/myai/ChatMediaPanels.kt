package com.ahmedbadr.myai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoDestructiveButton
import com.ahmedbadr.myai.gemini.GeminiAudioUnderstandingClient
import com.ahmedbadr.myai.gemini.GeminiImageAttachmentStore
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.ModelCapability
import com.ahmedbadr.myai.gemini.StoredGeminiDocument
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import com.ahmedbadr.myai.gemini.VoiceStatus

internal fun appendLiveTranscript(current: String, next: String): String {
    if (next.isBlank()) return current
    return if (current.isBlank()) next else "$current\n$next"
}

/**
 * UI state to discard when Live Voice cannot proceed to session startup.
 * This does not represent or stop an already-started voice session.
 */
data class LiveVoiceLaunchState(
    val isConnecting: Boolean,
    val conversationId: String?
) {
    fun afterForegroundExit(): LiveVoiceLaunchState =
        copy(isConnecting = false, conversationId = null)
}

@Composable
private fun ZunoPanelCard(
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
internal fun SelectedImagesPanel(
    selectedImages: List<StoredGeminiImage>,
    imageStore: GeminiImageAttachmentStore,
    onRemoveImage: (Int, StoredGeminiImage) -> Unit
) {
    if (selectedImages.isNotEmpty()) {
        ZunoPanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Images to send (${selectedImages.size})", style = MaterialTheme.typography.titleSmall)
            }
            selectedImages.forEachIndexed { index, image ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageAttachmentThumbnail(image, imageStore, size = 56.dp, cornerRadius = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(image.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatBytes(image.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        modifier = Modifier.size(34.dp),
                        onClick = { onRemoveImage(index, image) }
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove image", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}


@Composable
internal fun SelectedDocumentsPanel(
    selectedDocuments: List<StoredGeminiDocument>,
    capability: ModelCapability,
    onRemoveDocument: (Int, StoredGeminiDocument) -> Unit
) {
    if (selectedDocuments.isNotEmpty()) {
        ZunoPanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Documents to send (${selectedDocuments.size})", style = MaterialTheme.typography.titleSmall)
            }
            selectedDocuments.forEachIndexed { index, doc ->
                val supported = GeminiDocumentAttachmentStore.isSupportedByCapability(doc, capability)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.width(44.dp).size(width = 44.dp, height = 36.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (supported) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                doc.category.badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (supported) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(doc.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatBytes(doc.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!supported) {
                            Text(
                                "Not supported by ${capability.displayName} — switch model or remove",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(
                        modifier = Modifier.size(34.dp),
                        onClick = { onRemoveDocument(index, doc) }
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove document", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectedAudioPanel(
    selectedAudioFile: AudioFileSelection?,
    audioInstruction: String,
    isTranscribing: Boolean,
    isAnalyzingAudio: Boolean,
    isSending: Boolean,
    isLiveVoiceConnecting: Boolean,
    hasLiveVoiceSession: Boolean,
    hasSelectedAccount: Boolean,
    audioAnalysisError: String?,
    audioAnalysisResult: String?,
    onAudioInstructionChange: (String) -> Unit,
    onTranscribe: () -> Unit,
    onAnalyze: () -> Unit,
    onRemoveAudio: () -> Unit,
    onAddAnalysisToChat: (String) -> Unit,
    onDiscardAnalysis: () -> Unit,
    onDismissAudioAnalysisError: () -> Unit = {}
) {
    val audioBusy = isTranscribing || isAnalyzingAudio
    val audioStatus = if (isTranscribing) {
        "Uploading audio and transcribing with Gemini Transcribe 1..."
    } else {
        "Uploading audio and analyzing with Gemini 3.5 Flash-Lite..."
    }
    if (selectedAudioFile != null) {
        val audioFile = selectedAudioFile
        ZunoPanelCard(highlighted = audioBusy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(audioFile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${formatBytes(audioFile.size)} · ${audioFile.mimeType} · up to 8 hours",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    modifier = Modifier.size(34.dp),
                    enabled = !audioBusy,
                    onClick = onRemoveAudio
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove audio", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = audioInstruction,
                onValueChange = { onAudioInstructionChange(it.take(GeminiAudioUnderstandingClient.MAX_INSTRUCTION_CHARS)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isAnalyzingAudio && !isTranscribing && !hasLiveVoiceSession && !isLiveVoiceConnecting,
                shape = RoundedCornerShape(14.dp),
                colors = zunoOutlinedTextFieldColors(),
                label = { Text("What should ZUNO do with this audio?") },
                supportingText = { Text("Ask a question, request a summary, translation, or key points.") },
                maxLines = 3
            )
            if (audioBusy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Text(audioStatus, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZunoPrimaryButton(
                    text = "Transcribe",
                    icon = Icons.Rounded.Description,
                    enabled = hasSelectedAccount && !audioBusy && !isSending && !hasLiveVoiceSession && !isLiveVoiceConnecting,
                    onClick = onTranscribe
                )
                FilledTonalButton(
                    enabled = hasSelectedAccount && !audioBusy && !isSending && !hasLiveVoiceSession && !isLiveVoiceConnecting && audioInstruction.isNotBlank(),
                    onClick = onAnalyze,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Analyze audio")
                }
            }
        }
    } else if (audioBusy) {
        ZunoPanelCard(highlighted = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Text(audioStatus, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    audioAnalysisError?.let { ZunoStatusBanner(message = it, tone = ZunoBannerTone.ERROR, onDismiss = onDismissAudioAnalysisError) }
    audioAnalysisResult?.let { result ->
        ZunoPanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Audio analysis", style = MaterialTheme.typography.titleSmall)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    result,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    maxLines = 24
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !isSending, onClick = { onAddAnalysisToChat(result) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add to chat")
                }
                TextButton(onClick = onDiscardAnalysis, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    Text("Discard")
                }
            }
        }
    }
}

@Composable
internal fun LiveTranscriptionPanel(
    hasLiveSession: Boolean,
    liveTranscript: String,
    liveTranscriptionError: String?,
    liveTranscriptionDiagnostic: String?,
    isLiveConnecting: Boolean,
    isLiveTranscribing: Boolean,
    liveLanguageCode: String?,
    liveInterim: String,
    isSending: Boolean,
    onStop: () -> Unit,
    onAddToChat: (String) -> Unit,
    onDiscard: () -> Unit,
    canReconnect: Boolean = false,
    onReconnect: () -> Unit = {}
) {
    if (hasLiveSession || isLiveConnecting || liveTranscript.isNotBlank() || liveTranscriptionError != null || liveTranscriptionDiagnostic != null) {
        ZunoPanelCard(highlighted = hasLiveSession) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val statusColor = when {
                    isLiveTranscribing -> MaterialTheme.colorScheme.error
                    isLiveConnecting -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                }
                Box(Modifier.size(8.dp).background(statusColor, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("Live transcription", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (!hasLiveSession) {
                    IconButton(modifier = Modifier.size(32.dp), onClick = onDiscard) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss transcription", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            when {
                isLiveConnecting -> Text("Connecting to Gemini Transcribe Live 1...", style = MaterialTheme.typography.bodySmall)
                isLiveTranscribing -> Text("Listening · Speak now · " + (liveLanguageCode ?: "detecting language"), style = MaterialTheme.typography.bodySmall)
                else -> Text("Stopped", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (liveInterim.isNotBlank() || liveTranscript.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        liveInterim.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), color = MaterialTheme.colorScheme.secondary)
                        }
                        liveTranscript.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), maxLines = 16)
                        }
                    }
                }
            }
            liveTranscriptionDiagnostic?.let { Text("Connection diagnostics: $it", style = MaterialTheme.typography.bodySmall) }
            liveTranscriptionError?.let {
                ZunoStatusBanner(
                    message = it,
                    tone = ZunoBannerTone.ERROR,
                    actionLabel = if (!hasLiveSession && !isLiveConnecting && canReconnect) "Reconnect" else null,
                    onAction = if (!hasLiveSession && !isLiveConnecting && canReconnect) onReconnect else null
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasLiveSession) {
                    ZunoDestructiveButton(
                        text = "Stop",
                        icon = Icons.Rounded.Stop,
                        onClick = onStop
                    )
                }
                if (liveTranscript.isNotBlank() && !hasLiveSession) {
                    Button(enabled = !isSending, onClick = { onAddToChat(liveTranscript) }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add to chat")
                    }
                    TextButton(onClick = onDiscard, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        Text("Discard")
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveVoicePanel(
    hasLiveVoiceSession: Boolean,
    liveVoiceInputText: String,
    liveVoiceAssistantText: String,
    liveVoiceError: String?,
    isLiveVoiceConnecting: Boolean,
    liveVoiceStatus: VoiceStatus,
    liveVoiceInputInterim: String,
    liveVoiceMuted: Boolean,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    onDismiss: () -> Unit = {},
    attachedContextMessageCount: Int = 0,
    canReconnect: Boolean = false,
    onReconnect: () -> Unit = {}
) {
    if (hasLiveVoiceSession || isLiveVoiceConnecting || liveVoiceInputText.isNotBlank() || liveVoiceAssistantText.isNotBlank() || liveVoiceError != null) {
        ZunoPanelCard(highlighted = hasLiveVoiceSession) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val statusColor = when {
                    isLiveVoiceConnecting || liveVoiceStatus == VoiceStatus.SPEAKING -> MaterialTheme.colorScheme.primary
                    liveVoiceStatus == VoiceStatus.LISTENING -> Color(0xFF34D399)
                    liveVoiceStatus == VoiceStatus.MUTED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                }
                Box(Modifier.size(8.dp).background(statusColor, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("Live voice · Gemini 3.8 Live", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (!hasLiveVoiceSession) {
                    IconButton(modifier = Modifier.size(32.dp), onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss live voice", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (attachedContextMessageCount > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (attachedContextMessageCount == 1) "Chat context · 1 msg" else "Chat context · $attachedContextMessageCount msgs",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Text(
                when {
                    isLiveVoiceConnecting -> "Connecting..."
                    liveVoiceStatus == VoiceStatus.LISTENING -> "Listening · Speak naturally"
                    liveVoiceStatus == VoiceStatus.SPEAKING -> "Gemini is speaking"
                    liveVoiceStatus == VoiceStatus.MUTED -> "Microphone muted"
                    liveVoiceStatus == VoiceStatus.STOPPING -> "Ending call..."
                    else -> "Stopped"
                },
                style = MaterialTheme.typography.bodySmall
            )
            if (liveVoiceInputInterim.isNotBlank() || liveVoiceInputText.isNotBlank() || liveVoiceAssistantText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (liveVoiceInputInterim.isNotBlank() || liveVoiceInputText.isNotBlank()) {
                            Text("You", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
                            val userTranscript = listOf(liveVoiceInputInterim, liveVoiceInputText).filter { it.isNotBlank() }.joinToString("\n").takeLast(900)
                            Text(userTranscript, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), maxLines = 5)
                        }
                        if (liveVoiceAssistantText.isNotBlank()) {
                            Text("Gemini", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            Text(liveVoiceAssistantText.takeLast(900), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), maxLines = 5)
                        }
                    }
                }
            }
            liveVoiceError?.let {
                ZunoStatusBanner(
                    message = it,
                    tone = ZunoBannerTone.ERROR,
                    actionLabel = if (!hasLiveVoiceSession && !isLiveVoiceConnecting && canReconnect) "Reconnect" else null,
                    onAction = if (!hasLiveVoiceSession && !isLiveVoiceConnecting && canReconnect) onReconnect else null
                )
            }
            if (hasLiveVoiceSession) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onToggleMute,
                        border = BorderStroke(
                            1.dp,
                            if (liveVoiceMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (liveVoiceMuted) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f) else Color.Transparent,
                            contentColor = if (liveVoiceMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            if (liveVoiceMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (liveVoiceMuted) "Unmute" else "Mute")
                    }
                    ZunoDestructiveButton(
                        text = "End call",
                        icon = Icons.Rounded.CallEnd,
                        onClick = onEndCall
                    )
                }
            }
        }
    }
}

@Composable
internal fun TranscriptionResultPanel(
    transcriptionError: String?,
    transcriptionResult: String?,
    isSending: Boolean,
    isTranscribing: Boolean,
    onAddToChat: (String) -> Unit,
    onDiscard: () -> Unit,
    onDismissTranscriptionError: () -> Unit = {}
) {
    transcriptionError?.let { ZunoStatusBanner(message = it, tone = ZunoBannerTone.ERROR, onDismiss = onDismissTranscriptionError) }
    transcriptionResult?.let { transcript ->
        ZunoPanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Transcription preview", style = MaterialTheme.typography.titleSmall)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    transcript,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    maxLines = 10
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !isSending && !isTranscribing, onClick = { onAddToChat(transcript) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add to chat")
                }
                TextButton(onClick = onDiscard, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    Text("Discard")
                }
            }
        }
    }
}
