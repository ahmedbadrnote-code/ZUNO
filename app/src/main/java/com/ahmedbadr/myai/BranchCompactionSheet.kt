package com.ahmedbadr.myai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BranchCompactionSheet(
    state: BranchCompactionSheetState,
    hasAccount: Boolean,
    activeModelDisplayName: String,
    recommendedSummarizerDisplayName: String,
    plannedSummarizedCount: Int,
    plannedPreservedCount: Int,
    preservedVerbatimTokens: Int,
    onSelectMode: (BranchSheetMode) -> Unit,
    onToggleKeepRecentVerbatim: (Boolean) -> Unit,
    onToggleUseRecommendedSummarizer: (Boolean) -> Unit,
    onGenerateSummary: () -> Unit,
    onCancelGeneration: () -> Unit,
    onSummaryDraftChange: (String) -> Unit,
    onCreateFullBranch: () -> Unit,
    onCreateCompactBranch: () -> Unit,
    onDismiss: () -> Unit
) {
    val latestIsCreating by rememberUpdatedState(state.isCreatingBranch)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target -> !latestIsCreating || target != SheetValue.Hidden }
    )
    ModalBottomSheet(
        onDismissRequest = { if (!state.isCreatingBranch) onDismiss() },
        sheetState = sheetState,
        containerColor = Color(0xFF000000),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .imePadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.CallSplit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Branch Conversation", modifier = Modifier.weight(1f).padding(start = 10.dp),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss, enabled = !state.isCreatingBranch) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ModeCard("Full Branch", "Instant · 0 API calls", state.mode == BranchSheetMode.FULL,
                    !state.isCreatingBranch && state.status != CompactionGenerationStatus.GENERATING,
                    Modifier.weight(1f)) { onSelectMode(BranchSheetMode.FULL) }
                ModeCard("Compact Branch", "Summarize · Save tokens", state.mode == BranchSheetMode.COMPACT,
                    !state.isCreatingBranch && state.status != CompactionGenerationStatus.GENERATING,
                    Modifier.weight(1f)) { onSelectMode(BranchSheetMode.COMPACT) }
            }
            if (state.mode == BranchSheetMode.FULL) {
                Text(
                    if (state.targetIsUserMessage)
                        "Copies earlier history into a new branch and loads your message into the composer ready to edit & send."
                    else "Copies full conversation history up to this reply (${state.messageCountToBranch} messages) into a new branch.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.errorMessage?.takeIf { it.isNotBlank() }?.let { ErrorBanner(it) }
                Button(onClick = onCreateFullBranch, enabled = !state.isCreatingBranch, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.isCreatingBranch) "Creating branch..." else "Create Full Branch")
                }
            } else {
                if (!state.canCompact) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                        Text(state.compactUnavailableReason ?: "At least 2 messages are required to summarize and compact.",
                            modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(if (plannedPreservedCount > 0)
                    "Summarizes $plannedSummarizedCount earlier messages · keeps last $plannedPreservedCount verbatim"
                else "Summarizes $plannedSummarizedCount messages",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingSwitch("Keep last 2 messages verbatim", state.keepRecentVerbatim,
                    state.canCompact && !state.isCreatingBranch, onToggleKeepRecentVerbatim)
                if (state.recommendedSummarizerModelId != state.activeModelId) {
                    SettingSwitch("Use $recommendedSummarizerDisplayName to summarize", state.useRecommendedSummarizer,
                        state.canCompact && !state.isCreatingBranch, onToggleUseRecommendedSummarizer,
                        "Protects quota · new branch stays on $activeModelDisplayName")
                }
                when (state.status) {
                    CompactionGenerationStatus.IDLE -> {
                        if (!hasAccount) Text("Add an API key in Settings to summarize.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = onGenerateSummary, enabled = state.canCompact && hasAccount && !state.isCreatingBranch,
                            modifier = Modifier.fillMaxWidth()) { Text("Generate Summary") }
                    }
                    CompactionGenerationStatus.GENERATING -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Summarizing ${state.summarizedMessageCount.coerceAtLeast(plannedSummarizedCount)} messages...",
                                modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = onCancelGeneration) { Text("Cancel") }
                        }
                    }
                    CompactionGenerationStatus.ERROR -> {
                        ErrorBanner(state.errorMessage ?: "Unable to summarize conversation.")
                        Button(onClick = onGenerateSummary, enabled = state.canCompact && hasAccount && !state.isCreatingBranch,
                            modifier = Modifier.fillMaxWidth()) { Text("Retry Summary") }
                    }
                    CompactionGenerationStatus.READY -> {
                        val liveAfterTokens = estimateTextTokens(state.summaryDraft) +
                            estimateTextTokens(COMPACTION_ACK_MESSAGE) + preservedVerbatimTokens
                        val savings = estimateCompactionSavings(beforeTokens = state.beforeTokens, afterTokens = liveAfterTokens)
                        Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                            shape = RoundedCornerShape(50), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))) {
                            Text("~${savings.beforeTokens} → ~${savings.afterTokens} tokens (-${savings.savedPercent}%)",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedTextField(value = state.summaryDraft, onValueChange = onSummaryDraftChange,
                            enabled = !state.isCreatingBranch, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Handoff summary (editable)") }, minLines = 5, maxLines = 12)
                        state.errorMessage?.takeIf { it.isNotBlank() }?.let { ErrorBanner(it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = onGenerateSummary, enabled = !state.isCreatingBranch && hasAccount) {
                                Text("Regenerate")
                            }
                            Button(onClick = onCreateCompactBranch,
                                enabled = !state.isCreatingBranch && state.summaryDraft.isNotBlank(),
                                modifier = Modifier.weight(1f)) {
                                Text(if (state.isCreatingBranch) "Creating..." else "Create Compact Branch")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(title: String, subtitle: String, selected: Boolean, enabled: Boolean,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = modifier,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))) {
        Text(message, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall)
    }
}
