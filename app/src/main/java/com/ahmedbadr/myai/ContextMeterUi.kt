package com.ahmedbadr.myai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens
import java.util.Locale

internal fun formatContextMeterTokens(tokens: Int): String = when {
    tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000f)
    tokens >= 10_000 -> "${tokens / 1_000}K"
    tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000f)
    else -> "$tokens"
}

@Composable
internal fun ChatContextMeterCard(
    breakdown: ContextMeterBreakdown,
    autoCompactEnabled: Boolean,
    isAutoCompacting: Boolean,
    poolPulseText: String? = null,
    statusMessage: String? = null,
    hasActiveCheckpoint: Boolean = false,
    canCompactNow: Boolean = false,
    onCompactNow: () -> Unit = {},
    onOpenCheckpoint: () -> Unit = {},
    showManualBranchAction: Boolean = false,
    onOpenManualBranch: () -> Unit = {},
    onDismissStatusMessage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val accentColor = when {
        breakdown.isOverCompactionThreshold -> Color(0xFFF87171)
        breakdown.isApproachingCompaction -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.primary
    }
    val borderColor = accentColor.copy(alpha = 0.30f)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isAutoCompacting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        color = accentColor,
                        strokeWidth = 1.75.dp
                    )
                } else {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                }
                Text(
                    if (isAutoCompacting) "Compacting earlier turns..."
                    else "Context ${breakdown.usedPercent}% · ${formatContextMeterTokens(breakdown.usedTokens)} / ${formatContextMeterTokens(breakdown.effectiveCeilingTokens)}" +
                        if (breakdown.isTpmConstrained) " TPM" else "",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                poolPulseText?.takeIf { it.isNotBlank() }?.let { pulse ->
                    Surface(
                        shape = ZunoDesignTokens.PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            pulse,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse context meter" else "Expand context meter",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
                    Canvas(
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(ZunoDesignTokens.PillShape)
                    ) {
                        drawRect(trackColor)
                        val bufferStartX = size.width * AUTO_COMPACT_TRIGGER_RATIO
                        drawRect(
                            color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                            topLeft = androidx.compose.ui.geometry.Offset(bufferStartX, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width - bufferStartX, size.height)
                        )
                        val hatchColor = Color(0xFFF59E0B).copy(alpha = 0.38f)
                        val spacing = 7.dp.toPx()
                        var x = bufferStartX - size.height
                        while (x < size.width) {
                            drawLine(
                                color = hatchColor,
                                start = androidx.compose.ui.geometry.Offset(x, size.height),
                                end = androidx.compose.ui.geometry.Offset(x + size.height, 0f),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Square
                            )
                            x += spacing
                        }
                        drawLine(
                            color = Color(0xFFF59E0B).copy(alpha = 0.65f),
                            start = androidx.compose.ui.geometry.Offset(bufferStartX, 0f),
                            end = androidx.compose.ui.geometry.Offset(bufferStartX, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                        val systemWidth = size.width * breakdown.systemAndAttachmentsFraction.coerceIn(0f, 1f)
                        val messageWidth = size.width * breakdown.messagesFraction.coerceAtLeast(0f)
                        drawRect(Color(0xFF818CF8), size = androidx.compose.ui.geometry.Size(systemWidth, size.height))
                        drawRect(
                            color = accentColor,
                            topLeft = androidx.compose.ui.geometry.Offset(systemWidth, 0f),
                            size = androidx.compose.ui.geometry.Size(messageWidth.coerceAtMost(size.width - systemWidth), size.height)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF818CF8)))
                        Text(
                            "System & files: ${formatContextMeterTokens(breakdown.systemAndAttachmentsTokens)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Box(Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                        Text(
                            "Messages: ${formatContextMeterTokens(breakdown.messagesTokens)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Text(
                            if (breakdown.usesMeasuredPromptAnchor) "Measured" else "Est.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Free before compact: ${formatContextMeterTokens(breakdown.freeBeforeCompactionTokens)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (breakdown.isTpmConstrained) "TPM-safe cap" else if (autoCompactEnabled) "Auto at 60%" else "Auto paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    statusMessage?.takeIf { it.isNotBlank() }?.let { message ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                message,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(onClick = onDismissStatusMessage, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, "Dismiss status", Modifier.size(16.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ZunoPrimaryButton(
                            text = if (isAutoCompacting) "Compacting..." else "Compact Now",
                            icon = Icons.Rounded.Compress,
                            enabled = canCompactNow && !isAutoCompacting,
                            onClick = onCompactNow,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        )
                        if (hasActiveCheckpoint) {
                            OutlinedButton(
                                onClick = onOpenCheckpoint,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.History, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(5.dp))
                                Text("Checkpoint (${breakdown.compactedMessageCount})", maxLines = 1)
                            }
                        }
                        if (showManualBranchAction) {
                            TextButton(onClick = onOpenManualBranch) {
                                Icon(Icons.Rounded.CallSplit, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Branch")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ContextCompactionDividerRow(
    compactedMessageCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(Modifier.weight(1f), color = ZunoDesignTokens.HairlineDivider)
        Surface(
            modifier = Modifier.clip(ZunoDesignTokens.PillShape).clickable(onClick = onClick),
            shape = ZunoDesignTokens.PillShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Rounded.Bolt, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Compacted $compactedMessageCount earlier messages · View / Edit",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(Modifier.weight(1f), color = ZunoDesignTokens.HairlineDivider)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContextCheckpointSheet(
    checkpoint: ContextCheckpoint,
    isBusy: Boolean = false,
    onSaveEditedSummary: (String) -> Unit,
    onUndoCheckpoint: () -> Unit,
    onDismiss: () -> Unit
) {
    var summaryDraft by remember(checkpoint.upToMessageId, checkpoint.updatedAtMillis) {
        mutableStateOf(checkpoint.summaryText)
    }
    var showUndoConfirm by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Context Checkpoint", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Compacted ${checkpoint.compactedMessageCount} earlier messages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close checkpoint")
                }
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Messages above the divider stay saved in your chat history for search, copy, and Markdown export. New requests send this checkpoint summary plus your latest messages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = summaryDraft,
                    onValueChange = { if (it.length <= 24_000) summaryDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Compacted context summary") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    minLines = 6,
                    maxLines = 14,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors(),
                    supportingText = { Text("${summaryDraft.length} chars") }
                )
            }
            HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    enabled = !isBusy,
                    onClick = { showUndoConfirm = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFF87171))
                ) {
                    Icon(Icons.Rounded.Undo, null, Modifier.size(17.dp))
                    Spacer(Modifier.size(5.dp))
                    Text("Undo")
                }
                ZunoPrimaryButton(
                    text = "Save",
                    enabled = !isBusy && summaryDraft.trim().isNotBlank() &&
                        summaryDraft.trim() != checkpoint.summaryText.trim(),
                    onClick = { onSaveEditedSummary(summaryDraft.trim()) }
                )
            }
        }
    }
    if (showUndoConfirm) {
        ZunoAlertDialog(
            onDismissRequest = { showUndoConfirm = false },
            title = if (checkpoint.previousCheckpoint != null) "Revert to previous checkpoint?" else "Undo context compaction?",
            icon = Icons.Rounded.Undo,
            isDestructive = true,
            text = {
                Text(
                    if (checkpoint.previousCheckpoint != null)
                        "The previous checkpoint will be restored. All original messages remain untouched in your local chat history."
                    else
                        "The active checkpoint will be removed. All original messages remain untouched in your local chat history."
                )
            },
            confirmButton = {
                ZunoDialogDestructiveButton("Undo") {
                    showUndoConfirm = false
                    onUndoCheckpoint()
                }
            },
            dismissButton = { ZunoDialogCancelButton { showUndoConfirm = false } }
        )
    }
}
