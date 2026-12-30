package com.ahmedbadr.myai

import androidx.compose.runtime.snapshotFlow

import androidx.compose.runtime.rememberUpdatedState

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.animation.core.tween

import androidx.compose.animation.core.rememberInfiniteTransition

import androidx.compose.animation.core.infiniteRepeatable

import androidx.compose.animation.core.animateFloat

import androidx.compose.animation.core.RepeatMode

import kotlinx.coroutines.delay

import com.ahmedbadr.myai.gemini.StoredGeminiDocument

import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description

import androidx.compose.material.icons.rounded.Image

import androidx.compose.material.icons.rounded.BrokenImage


import androidx.compose.ui.unit.LayoutDirection

import androidx.compose.ui.platform.LocalLayoutDirection

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.Brush

import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.text.selection.SelectionContainer

import androidx.compose.foundation.text.selection.DisableSelection

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.background

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.BitmapFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.gemini.GeminiImageAttachmentStore
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.GroundingSourceKind
import com.ahmedbadr.myai.gemini.GeminiDocumentAttachmentStore
import com.ahmedbadr.myai.gemini.StoredGeminiImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow

internal fun shouldOfferCompactUserToggle(content: String, maxLines: Int = 8, longCharThreshold: Int = 360): Boolean {
    return if (content.isBlank()) false
    else content.lines().size > maxLines || content.length > longCharThreshold
}

private sealed class ThumbnailState {
    data object Loading : ThumbnailState()
    data class Ready(val bitmap: android.graphics.Bitmap) : ThumbnailState()
    data object Failed : ThumbnailState()
}

@Composable
internal fun ImageAttachmentThumbnail(
    image: StoredGeminiImage,
    store: GeminiImageAttachmentStore,
    size: Dp = 104.dp,
    cornerRadius: Dp = 12.dp,
    onClick: (() -> Unit)? = null
) {
    val targetSizePx = (size.value * LocalDensity.current.density).toInt().coerceAtLeast(1)
    val state by produceState<ThumbnailState>(
        initialValue = ThumbnailState.Loading,
        image.fileName,
        targetSizePx
    ) {
        value = withContext(Dispatchers.IO) {
            var bytes: ByteArray? = null
            try {
                bytes = store.read(image)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    ThumbnailState.Failed
                } else {
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = calculateThumbnailInSampleSize(
                            bounds.outWidth,
                            bounds.outHeight,
                            targetSizePx,
                            targetSizePx
                        )
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        ?.let(ThumbnailState::Ready) ?: ThumbnailState.Failed
                }
            } catch (error: Exception) {
                ThumbnailState.Failed
            } finally {
                bytes?.fill(0)
            }
        }
    }
    val thumbnailShape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = Modifier.size(size)
            .clip(thumbnailShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                thumbnailShape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        when (val current = state) {
            ThumbnailState.Loading -> Icon(
                Icons.Rounded.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            )
            is ThumbnailState.Ready -> Image(
                bitmap = current.bitmap.asImageBitmap(),
                contentDescription = image.displayName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            ThumbnailState.Failed -> Icon(
                Icons.Rounded.BrokenImage,
                contentDescription = image.displayName,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun GroundingSourcesSection(grounding: GeminiGroundingMetadata, onOpenUrl: (String) -> Unit) {
    if (grounding.sources.isEmpty()) return
    Column(
        Modifier.padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                "Sources (${grounding.sources.size})",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (grounding.searchQueries.isNotEmpty()) {
            Text(
                grounding.searchQueries.take(2).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            grounding.sources.forEach { source ->
                Surface(
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onOpenUrl(source.uri) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            if (source.kind == GroundingSourceKind.URL_CONTEXT) Icons.Rounded.Link else Icons.Rounded.Public,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            source.title,
                            modifier = Modifier.widthIn(max = 170.dp),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MessageBubble(
    message: MessageEntity,
    imageStore: GeminiImageAttachmentStore,
    canSpeak: Boolean,
    isGeneratingSpeech: Boolean,
    isPlayingSpeech: Boolean,
    canEdit: Boolean,
    canRegenerate: Boolean,
    onCopy: (String) -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onShare: (String) -> Unit,
    onReadAloud: () -> Unit,
    onStopSpeech: () -> Unit,
    compactUserMessages: Boolean = true,
    canFork: Boolean = false,
    onFork: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    isSearchMatch: Boolean = false,
    isActiveSearchMatch: Boolean = false,
    documentStore: GeminiDocumentAttachmentStore? = null,
    highlightQuery: String = "",
    hasSwarmTrace: Boolean = false,
    onInspectSwarm: () -> Unit = {},
    canEscalateToAgent: Boolean = false,
    onEscalateToAgent: () -> Unit = {},
    onExportMarkdown: () -> Unit = {}
) {
    val isUser = message.role == "user"
    val escalationMetadata = if (isUser) remember(message.generationSettingsJson) {
        decodeUserEscalationMetadata(message.generationSettingsJson)
    } else null
    val grounding = if (isUser) null else remember(message.generationSettingsJson) {
        GeminiGroundingMetadata.decodeFromMessageMetadata(message.generationSettingsJson)
    }
    var previewImage by remember { mutableStateOf<StoredGeminiImage?>(null) }
    var previewDocument by remember { mutableStateOf<StoredGeminiDocument?>(null) }
    val images = remember(message.attachmentsJson) {
        if (message.attachmentsJson.isNullOrBlank()) {
            emptyList<StoredGeminiImage>()
        } else {
            runCatching { imageStore.decodeMetadata(message.attachmentsJson) }
                .getOrDefault(emptyList<StoredGeminiImage>())
        }
    }
    val documents = remember(message.attachmentsJson) {
        if (message.attachmentsJson.isNullOrBlank()) {
            emptyList<StoredGeminiDocument>()
        } else {
            runCatching { GeminiDocumentAttachmentStore.decodeDocumentMetadata(message.attachmentsJson) }
                .getOrDefault(emptyList<StoredGeminiDocument>())
        }
    }
    val activeHighlightQuery = if (isSearchMatch || isActiveSearchMatch) highlightQuery else ""
    var copiedMessage by remember(message.id, message.content) { mutableStateOf(false) }
    LaunchedEffect(copiedMessage) {
        if (copiedMessage) {
            delay(1500)
            copiedMessage = false
        }
    }

    @Composable
    fun MessageAttachments() {
        if (images.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                images.forEach { image ->
                    ImageAttachmentThumbnail(
                        image = image,
                        store = imageStore,
                        onClick = { previewImage = image }
                    )
                }
            }
        }
        if (documents.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                documents.forEach { doc ->
                    Surface(
                        modifier = if (documentStore != null) {
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable { previewDocument = doc }
                        } else Modifier,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    doc.category.badgeLabel,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                doc.displayName,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                formatBytes(doc.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun MessageBody(modifier: Modifier, includeAttachments: Boolean = true) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (includeAttachments) MessageAttachments()

            if (isUser && escalationMetadata != null) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.28f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        )
                    ) {
                        Text(
                            formatEscalationBadgeText(escalationMetadata),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (message.content.isNotBlank()) {
                if (!isUser || !compactUserMessages) {
                    SelectionContainer {
                        MarkdownMessage(
                            markdown = message.content,
                            textColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                            secondaryTextColor = if (isUser) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                            } else MaterialTheme.colorScheme.onSurfaceVariant,
                            highlightQuery = activeHighlightQuery,
                            onOpenUrl = onOpenUrl
                        )
                    }
                } else {
                    var isExpanded by rememberSaveable(message.id) { mutableStateOf(false) }
                    var hasVisualOverflow by remember(message.id, message.content) { mutableStateOf(false) }
                    val canToggle = hasVisualOverflow || shouldOfferCompactUserToggle(message.content)
                    val isRtl = remember(message.content) { isRtlDominantText(message.content) }
                    if (!isExpanded) {
                        SelectionContainer {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                            ) {
                                Box {
                                    Text(
                                        text = message.content,
                                        maxLines = 8,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
                                        ),
                                        onTextLayout = { result ->
                                            if (result.hasVisualOverflow) hasVisualOverflow = true
                                        }
                                    )
                                    if (canToggle) {
                                        Box(
                                            Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(24.dp)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            Color.Transparent,
                                                            MaterialTheme.colorScheme.primaryContainer
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        SelectionContainer {
                            MarkdownMessage(
                                markdown = message.content,
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                secondaryTextColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                                highlightQuery = activeHighlightQuery,
                                onOpenUrl = onOpenUrl
                            )
                        }
                    }
                    if (canToggle) {
                        DisableSelection {
                            Row(
                                modifier = Modifier.clip(RoundedCornerShape(50))
                                    .clickable { isExpanded = !isExpanded }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp
                                        else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isExpanded) "Collapse" else "Show all",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (grounding != null && grounding.sources.isNotEmpty()) {
                DisableSelection {
                    GroundingSourcesSection(grounding = grounding, onOpenUrl = onOpenUrl)
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (isUser && (images.isNotEmpty() || documents.isNotEmpty())) {
            Column(
                modifier = Modifier.widthIn(max = 310.dp).padding(
                    bottom = if (message.content.isNotBlank()) 4.dp else 0.dp
                ),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MessageAttachments()
            }
        }
        when {
            isUser && (message.content.isNotBlank() || (images.isEmpty() && documents.isEmpty())) -> Surface(
                modifier = Modifier.widthIn(max = 310.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(
                    topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp
                ),
                border = when {
                    isActiveSearchMatch -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    isSearchMatch -> BorderStroke(
                        1.25.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    )
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                }
            ) {
                MessageBody(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    includeAttachments = false
                )
            }
            !isUser && (isActiveSearchMatch || isSearchMatch) -> Surface(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(
                    alpha = if (isActiveSearchMatch) 0.11f else 0.06f
                ),
                border = BorderStroke(
                    if (isActiveSearchMatch) 1.5.dp else 1.dp,
                    MaterialTheme.colorScheme.primary.copy(
                        alpha = if (isActiveSearchMatch) 0.85f else 0.45f
                    )
                )
            ) {
                MessageBody(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), includeAttachments = true)
            }
            else -> if (!isUser) {
                MessageBody(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    includeAttachments = true
                )
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MessageActionIconButton(
                imageVector = if (copiedMessage) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                description = if (copiedMessage) "Copied" else "Copy message",
                enabled = message.content.isNotBlank(),
                tintOverride = if (copiedMessage) Color(0xFF34D399) else null,
                onClick = {
                    onCopy(message.content)
                    copiedMessage = true
                }
            )
            if (isUser) {
                MessageActionIconButton(
                    imageVector = Icons.Rounded.Edit,
                    description = "Edit message",
                    enabled = canEdit,
                    onClick = onEdit
                )
            }
            if (!isUser) {
                MessageActionIconButton(
                    imageVector = Icons.Rounded.Refresh,
                    description = "Regenerate response",
                    enabled = canRegenerate,
                    onClick = onRegenerate
                )
            }
            MessageActionIconButton(
                imageVector = Icons.Rounded.Share,
                description = "Share message",
                enabled = message.content.isNotBlank(),
                onClick = { onShare(message.content) }
            )
            MessageActionIconButton(
                imageVector = Icons.Rounded.CallSplit,
                description = "Branch from here",
                enabled = canFork,
                onClick = onFork
            )
            if (!isUser && hasSwarmTrace) {
                MessageActionIconButton(
                    imageVector = Icons.Rounded.Analytics,
                    description = "Inspect Swarm",
                    enabled = true,
                    onClick = onInspectSwarm
                )
            }
            if (!isUser) {
                MessageActionIconButton(
                    imageVector = Icons.Rounded.AutoAwesome,
                    description = "Escalate to Agent",
                    enabled = canEscalateToAgent && message.content.isNotBlank(),
                    onClick = onEscalateToAgent
                )
                MessageActionIconButton(
                    imageVector = Icons.Rounded.Description,
                    description = "Export Markdown (.md)",
                    enabled = message.content.isNotBlank(),
                    onClick = onExportMarkdown
                )
            }
            if (!isUser) {
                MessageActionIconButton(
                    imageVector = if (isPlayingSpeech || isGeneratingSpeech) Icons.Rounded.Stop
                        else Icons.Rounded.VolumeUp,
                    description = when {
                        isGeneratingSpeech -> "Stop speech generation"
                        isPlayingSpeech -> "Stop reading"
                        else -> "Read aloud"
                    },
                    enabled = canSpeak || isGeneratingSpeech || isPlayingSpeech,
                    selected = isPlayingSpeech || isGeneratingSpeech,
                    onClick = if (isPlayingSpeech || isGeneratingSpeech) onStopSpeech else onReadAloud
                )
            }
        }
    }

    previewImage?.let { image ->
        ImageAttachmentLightboxDialog(
            image = image,
            imageStore = imageStore,
            onDismiss = { previewImage = null }
        )
    }
    previewDocument?.let { doc ->
        documentStore?.let { store ->
            DocumentAttachmentPreviewDialog(
                document = doc,
                documentStore = store,
                onDismiss = { previewDocument = null }
            )
        }
    }
}

@Composable
internal fun StreamingBubble(
    text: String,
    isStreaming: Boolean,
    isSaved: Boolean,
    grounding: GeminiGroundingMetadata? = null,
    onOpenUrl: (String) -> Unit = {}
) {
    val latestText by rememberUpdatedState(text)
    var renderedText by remember { mutableStateOf(text) }

    LaunchedEffect(isStreaming) {
        if (!isStreaming) {
            renderedText = latestText
            return@LaunchedEffect
        }
        var lastEmitAtMs = 0L
        snapshotFlow { latestText }.collect { incoming ->
            if (incoming.isEmpty()) {
                renderedText = ""
                lastEmitAtMs = 0L
            } else {
                val throttleMs = streamingMarkdownThrottleMillis(incoming.length)
                val now = android.os.SystemClock.uptimeMillis()
                val waitMs = throttleMs - (now - lastEmitAtMs)
                if (waitMs > 0L) delay(waitMs)
                renderedText = latestText
                lastEmitAtMs = android.os.SystemClock.uptimeMillis()
            }
        }
    }
    LaunchedEffect(text, isStreaming) {
        if (!isStreaming) renderedText = text
    }

    Column(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isStreaming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = when {
                    isStreaming -> "Gemini is responding..."
                    isSaved -> "Partial response saved"
                    else -> "Partial response (not saved)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (isStreaming) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (renderedText.isNotEmpty()) {
            MarkdownMessage(renderedText, onOpenUrl = onOpenUrl)
            if (isStreaming) {
                val pulseTransition = rememberInfiniteTransition(label = "streaming-pulse")
                val pulseAlpha by pulseTransition.animateFloat(
                    initialValue = 0.28f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 650),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "streaming-pulse-alpha"
                )
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isRtlDominantText(renderedText)) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier.size(8.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha))
                    )
                }
            }
        }
        if (grounding != null && grounding.sources.isNotEmpty()) {
            DisableSelection {
                GroundingSourcesSection(grounding, onOpenUrl)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageActionIconButton(
    imageVector: ImageVector,
    description: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState()
    ) {
        IconButton(
            modifier = Modifier.size(34.dp),
            onClick = onClick,
            enabled = enabled
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = description,
                modifier = Modifier.size(17.dp),
                tint = tintOverride ?: if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.78f else 0.32f)
            )
        }
    }
}

internal fun calculateThumbnailInSampleSize(
    width: Int,
    height: Int,
    requestedWidth: Int,
    requestedHeight: Int
): Int {
    if (width <= 0 || height <= 0) return 1
    val targetWidth = requestedWidth.coerceAtLeast(1)
    val targetHeight = requestedHeight.coerceAtLeast(1)
    var sampleSize = 1
    val halfWidth = width / 2
    val halfHeight = height / 2
    while (
        halfWidth / sampleSize >= targetWidth &&
        halfHeight / sampleSize >= targetHeight &&
        sampleSize <= Int.MAX_VALUE / 2
    ) {
        sampleSize *= 2
    }
    return sampleSize
}



/**
 * Builds the preceding-user-turn lookup once in O(n), rather than rescanning
 * every message prefix while LazyColumn composes individual rows.
 */
internal fun previousUserMessagesByMessageId(
    messages: List<MessageEntity>
): Map<String, MessageEntity> {
    val previousUsers = HashMap<String, MessageEntity>()
    var latestUserMessage: MessageEntity? = null

    messages.forEach { message ->
        if (message.role == "user") {
            latestUserMessage = message
        } else {
            latestUserMessage?.let { previousUsers[message.id] = it }
        }
    }
    return previousUsers
}
