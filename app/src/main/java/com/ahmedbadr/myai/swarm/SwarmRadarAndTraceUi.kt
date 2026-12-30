package com.ahmedbadr.myai.swarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun SwarmLiveRadarCard(
    state: SwarmExecutionState,
    onSkipLane: (String) -> Unit,
    onStopRun: () -> Unit,
    modifier: Modifier = Modifier,
    pendingPlanDrafts: List<SwarmSubTask> = emptyList(),
    onUpdatePlanAngle: (index: Int, title: String, prompt: String) -> Unit = { _, _, _ -> },
    onRemovePlanAngle: (Int) -> Unit = {},
    onAddPlanAngle: () -> Unit = {},
    onApprovePlan: () -> Unit = {},
    onCancelPlan: () -> Unit = {}
) {
    val expandedLanes = remember(state.runId) { mutableStateMapOf<String, Boolean>() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF050505),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadarBadge(when (state.recipe) { SwarmRecipe.DEEP_RESEARCH -> "Deep Analysis"; SwarmRecipe.WAR_ROOM -> "War Room"; SwarmRecipe.BEST_OF_N -> "Best-of-N"; SwarmRecipe.CUSTOM_SQUAD -> state.customSquadName?.trim()?.ifBlank { null } ?: "Custom Squad"; SwarmRecipe.MAP_REDUCE -> state.documentSummaryLabel?.trim()?.ifBlank { null }?.let { "Map-Reduce · $it" } ?: "Map-Reduce" }, true)
                        RadarBadge(state.preset.name.replace('_', ' '), false)
                        if (state.phase == SwarmExecutionPhase.SOLVING) RadarBadge("Solving", true, tint = Color(0xFF64B5F6))
                        if (state.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL) RadarBadge("Review Plan", true, tint = Color(0xFFFFB74D))
                    }
                    Text(
                        state.statusLabel.ifBlank { state.phase.name.replace('_', ' ') },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (state.isRunning) {
                    Button(
                        onClick = onStopRun,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("Stop") }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    "${state.totalCalls} calls · ${state.totalTokens} tokens · ${state.plannedConcurrency}x parallel" +
                        (if (state.hedgedWinCount > 0) " · ${state.hedgedWinCount} hedged" else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (state.skippedFollowUpWave) {
                    RadarBadge("Wave 4 skipped · No gaps found", true, tint = Color(0xFF81C784))
                }
            }
            state.searchCapabilityWarning?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFCC80))
            }


            if (state.phase == SwarmExecutionPhase.AWAITING_PLAN_APPROVAL) {
                val validCount = pendingPlanDrafts.count { it.title.isNotBlank() || it.prompt.isNotBlank() }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF10100A),
                    shape = RoundedCornerShape(15.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB74D).copy(alpha = 0.7f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("Pre-Flight Plan Approval", style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold, color = Color(0xFFFFCC80))
                        Text("Planner finished (0 API keys locked). Edit, remove, or add angles before launching workers.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        pendingPlanDrafts.forEachIndexed { index, angle ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(), color = Color(0xFF080808),
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Angle ${index + 1}", modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        IconButton(onClick = { onRemovePlanAngle(index) }, enabled = pendingPlanDrafts.size > 1) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete angle")
                                        }
                                    }
                                    OutlinedTextField(value = angle.title,
                                        onValueChange = { onUpdatePlanAngle(index, it, angle.prompt) },
                                        modifier = Modifier.fillMaxWidth(), label = { Text("Title") },
                                        singleLine = true, textStyle = MaterialTheme.typography.bodySmall)
                                    OutlinedTextField(value = angle.prompt,
                                        onValueChange = { onUpdatePlanAngle(index, angle.title, it) },
                                        modifier = Modifier.fillMaxWidth(), label = { Text("Focus / Prompt") },
                                        maxLines = 3, textStyle = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedButton(onClick = onAddPlanAngle, enabled = pendingPlanDrafts.size < 6,
                            modifier = Modifier.fillMaxWidth()) { Text("+ Add angle") }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = onCancelPlan, modifier = Modifier.weight(1f)) { Text("Cancel") }
                            Button(onClick = onApprovePlan, enabled = validCount > 0,
                                modifier = Modifier.weight(1f)) { Text("Approve & Launch ($validCount)") }
                        }
                    }
                }
            }

            state.lanes.forEach { lane ->
                val expanded = expandedLanes[lane.laneId] == true
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF0D0D0D),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lane.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${formatRadarRoleLabel(lane.role)} · Wave ${lane.waveIndex} · ${lane.modelId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (lane.hedgedWin) HedgedLaneBadge()
                            if (lane.hedgedWin) HedgedLaneBadge()
                            RadarBadge(laneStatusLabel(lane.status), false, tint = laneStatusColor(lane.status))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            if (lane.accountLabel.isNotBlank()) RadarBadge(lane.accountLabel, false)
                            if (lane.durationMillis > 0L) {
                                Text("${lane.durationMillis} ms", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (lane.totalTokens > 0) {
                                Text("${lane.totalTokens} tokens", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.weight(1f))
                            if (lane.status == SwarmLaneStatus.COMPLETED && lane.outputText.isNotBlank()) {
                                TextButton(onClick = { expandedLanes[lane.laneId] = !expanded }) {
                                    Text(if (expanded) "Hide" else "Live Peek")
                                }
                            }
                            if (state.isRunning &&
                                lane.role in setOf(
                                    SwarmAgentRole.WEB_SEARCHER,
                                    SwarmAgentRole.VERIFIER,
                                    SwarmAgentRole.CRITIC,
                                    SwarmAgentRole.MAPPER,
                                    SwarmAgentRole.REDUCER
                                ) &&
                                lane.status in setOf(SwarmLaneStatus.RUNNING, SwarmLaneStatus.QUEUED)
                            ) {
                                TextButton(onClick = { onSkipLane(lane.laneId) }) { Text("Skip") }
                            }
                        }
                        if (expanded && lane.outputText.isNotBlank()) {
                            Surface(color = Color(0xFF151515), shape = RoundedCornerShape(9.dp)) {
                                Text(
                                    lane.outputText,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (lane.status in setOf(
                                SwarmLaneStatus.FAILED,
                                SwarmLaneStatus.FILTERED_SAFETY,
                                SwarmLaneStatus.SKIPPED
                            )
                        ) {
                            lane.errorNote?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SwarmPartialFindingsBanner(
    partialMarkdown: String,
    onSavePartial: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewText = partialMarkdown
        .lineSequence()
        .map { it.trim().trimStart('#', '-', '*').trim() }
        .filter { it.isNotBlank() && !it.equals("Partial findings", ignoreCase = true) }
        .take(2)
        .joinToString(" · ")
        .ifBlank { partialMarkdown.trim() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF080808),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Swarm stopped early · Partial findings ready",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                previewText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Dismiss") }
                Button(onClick = onSavePartial, shape = RoundedCornerShape(11.dp)) { Text("Save Partial") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwarmTraceViewerSheet(
    trace: SwarmRunTrace,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val expandedLanes = remember(trace.runId) { mutableStateMapOf<String, Boolean>() }
    val elapsedSeconds = String.format(
        Locale.US,
        "%.1fs",
        (trace.completedAtMillis - trace.startedAtMillis).coerceAtLeast(0L) / 1000.0
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF000000),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Swarm Run Trace", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${when (trace.recipe) { SwarmRecipe.DEEP_RESEARCH -> "Deep Analysis"; SwarmRecipe.WAR_ROOM -> "War Room"; SwarmRecipe.BEST_OF_N -> "Best-of-N"; SwarmRecipe.CUSTOM_SQUAD -> trace.customSquadName?.trim()?.ifBlank { null }?.let { "Squad · $it" } ?: "Custom Squad"; SwarmRecipe.MAP_REDUCE -> trace.documentSummaryLabel?.trim()?.ifBlank { null }?.let { "Map-Reduce · $it" } ?: "Map-Reduce" }} · ${trace.preset.name.replace('_', ' ')}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${trace.totalCalls} calls · ${trace.totalTokens} tokens · $elapsedSeconds" +
                    (if (trace.hedgedWinCount > 0) " · ${trace.hedgedWinCount} hedged" else ""),
                style = MaterialTheme.typography.labelMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (trace.skippedFollowUpWave) RadarBadge("Wave 4 Skipped", true, tint = Color(0xFF81C784))
                if (trace.partialSynthesis) RadarBadge("Partial Synthesis", true, tint = Color(0xFFFFCC80))
            }

            Text("Agent Lanes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            trace.lanes.forEach { lane ->
                val expanded = expandedLanes[lane.laneId] == true
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { expandedLanes[lane.laneId] = !expanded },
                    color = Color(0xFF0D0D0D),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lane.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${formatRadarRoleLabel(lane.role)} · ${lane.modelId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            RadarBadge(laneStatusLabel(lane.status), false, tint = laneStatusColor(lane.status))
                        }
                        if (lane.accountLabel.isNotBlank()) {
                            Text("Account: ${lane.accountLabel}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            "${lane.durationMillis} ms · ${lane.totalTokens} tokens",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        lane.errorNote?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (expanded && lane.outputText.isNotBlank()) {
                            Text(lane.outputText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Text("Verified Sources", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            trace.verifiedSources.forEach { source ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(source.url) },
                    color = Color(0xFF101010),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("[${source.index}] ${source.title}", style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold)
                        Text(source.domain, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Text(source.url, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun HedgedLaneBadge() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            "Hedged",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1
        )
    }
}

@Composable
internal fun RadarBadge(label: String, emphasized: Boolean, tint: Color? = null) {
    Surface(
        color = (tint ?: if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .copy(alpha = if (emphasized) 0.16f else 0.5f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, (tint ?: MaterialTheme.colorScheme.outlineVariant).copy(alpha = 0.45f))
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = tint ?: if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun laneStatusLabel(status: SwarmLaneStatus): String = when (status) {
    SwarmLaneStatus.QUEUED -> "Queued"
    SwarmLaneStatus.RUNNING -> "Running"
    SwarmLaneStatus.COMPLETED -> "Done"
    SwarmLaneStatus.FILTERED_SAFETY -> "Filtered by Safety"
    SwarmLaneStatus.SKIPPED -> "Skipped"
    SwarmLaneStatus.FAILED -> "Failed"
}

@Composable
internal fun laneStatusColor(status: SwarmLaneStatus): Color = when (status) {
    SwarmLaneStatus.COMPLETED -> Color(0xFF81C784)
    SwarmLaneStatus.RUNNING -> Color(0xFF64B5F6)
    SwarmLaneStatus.FAILED, SwarmLaneStatus.FILTERED_SAFETY -> Color(0xFFEF9A9A)
    SwarmLaneStatus.SKIPPED -> Color(0xFFFFCC80)
    SwarmLaneStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant
}


private fun formatRadarRoleLabel(role: SwarmAgentRole): String = when (role) {
    SwarmAgentRole.WEB_SEARCHER -> "ANALYST"
    SwarmAgentRole.MAPPER -> "MAPPER"
    SwarmAgentRole.REDUCER -> "REDUCER"
    SwarmAgentRole.CONTESTANT -> "SOLVER"
    SwarmAgentRole.SPECIALIST -> "SPECIALIST"
    else -> role.name.replace('_', ' ')
}
