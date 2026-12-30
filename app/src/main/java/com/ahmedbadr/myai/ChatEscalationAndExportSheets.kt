package com.ahmedbadr.myai

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoSecondaryButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ahmedbadr.myai.swarm.CustomSquad
import com.ahmedbadr.myai.swarm.SwarmRecipe
import com.ahmedbadr.myai.swarm.CustomSquadPattern
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EscalateToAgentSheet(
    targetMessageId: String,
    targetQuestionPreview: String,
    targetReplyPreview: String,
    priorTurnsCount: Int,
    defaultRecipe: SwarmRecipe,
    canLaunch: Boolean,
    availableCustomSquads: List<CustomSquad> = emptyList<CustomSquad>(),
    defaultCustomSquadId: String? = null,
    onDismiss: () -> Unit,
    onLaunch: (SwarmRecipe, String, CustomSquad?) -> Unit,
    targetReplyFullText: String = targetReplyPreview,
    targetReplyAgentLabel: String? = null,
    readyKeysCount: Int = 1
) {
    var selectedRecipe by remember(targetMessageId, defaultRecipe) { mutableStateOf(defaultRecipe) }
    var selectedCustomSquadId by remember(targetMessageId, defaultCustomSquadId) {
        mutableStateOf(defaultCustomSquadId ?: availableCustomSquads.firstOrNull()?.id)
    }
    val activeSquad = availableCustomSquads.firstOrNull { it.id == selectedCustomSquadId }
        ?: availableCustomSquads.firstOrNull()
    var focusNote by remember(targetMessageId) { mutableStateOf("") }
    val replyBody = targetReplyFullText.ifBlank { targetReplyPreview }
    var replyExpanded by remember(targetMessageId) { mutableStateOf(false) }
    var replyHasOverflow by remember(targetMessageId, replyBody) { mutableStateOf(false) }
    val effectiveCanLaunch = canLaunch && readyKeysCount > 0 &&
        (selectedRecipe != SwarmRecipe.CUSTOM_SQUAD || activeSquad != null)
    val launchLabel = when (selectedRecipe) {
        SwarmRecipe.WAR_ROOM -> "Launch War Room"
        SwarmRecipe.DEEP_RESEARCH -> "Launch Deep Analysis"
        SwarmRecipe.BEST_OF_N -> "Launch Best-of-N"
        SwarmRecipe.CUSTOM_SQUAD -> activeSquad?.let { "Launch ${it.name}" } ?: "Launch Custom Squad"
        SwarmRecipe.MAP_REDUCE -> "Launch Map-Reduce"
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(modifier = Modifier.fillMaxWidth().imePadding()) {
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Escalate to Agent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (targetQuestionPreview.isNotBlank()) {
                            Text(
                                "Your question",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                targetQuestionPreview,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Target reply",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            targetReplyAgentLabel?.takeIf { it.isNotBlank() }?.let { agentLabel ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        agentLabel,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Text(
                            replyBody,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = if (replyExpanded) 14 else 3,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (it.hasVisualOverflow) replyHasOverflow = true }
                        )
                        if (replyHasOverflow || replyExpanded || replyBody.length > 160 || replyBody.contains('\n')) {
                            Text(
                                if (replyExpanded) "Show less" else "Show more",
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                                    replyExpanded = !replyExpanded
                                }.padding(vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedRecipe == SwarmRecipe.WAR_ROOM,
                        onClick = { selectedRecipe = SwarmRecipe.WAR_ROOM },
                        label = { Text("War Room") }
                    )
                    FilterChip(
                        selected = selectedRecipe == SwarmRecipe.DEEP_RESEARCH,
                        onClick = { selectedRecipe = SwarmRecipe.DEEP_RESEARCH },
                        label = { Text("Deep Analysis") }
                    )
                    FilterChip(
                        selected = selectedRecipe == SwarmRecipe.BEST_OF_N,
                        onClick = { selectedRecipe = SwarmRecipe.BEST_OF_N },
                        label = { Text("Best-of-N") }
                    )
                    FilterChip(
                        selected = selectedRecipe == SwarmRecipe.CUSTOM_SQUAD,
                        onClick = { selectedRecipe = SwarmRecipe.CUSTOM_SQUAD },
                        enabled = availableCustomSquads.isNotEmpty(),
                        label = { Text("My Squad") }
                    )
                }
                if (selectedRecipe == SwarmRecipe.CUSTOM_SQUAD && availableCustomSquads.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        availableCustomSquads.forEach { squad ->
                            FilterChip(
                                selected = squad.id == activeSquad?.id,
                                onClick = { selectedCustomSquadId = squad.id },
                                label = { Text(squad.name) }
                            )
                        }
                    }
                }
                Text(
                    when (selectedRecipe) {
                        SwarmRecipe.WAR_ROOM ->
                            "Challenge the reply, verify claims, and catch flaws against your original question."
                        SwarmRecipe.DEEP_RESEARCH ->
                            "Explore missed angles of your question deeply, building on this reply without repeating it."
                        SwarmRecipe.BEST_OF_N ->
                            "Re-answer your question with parallel solvers using this reply as reference context."
                        SwarmRecipe.CUSTOM_SQUAD ->
                            activeSquad?.description?.ifBlank { null }
                                ?: "Run your custom multi-agent squad on this reply."
                        SwarmRecipe.MAP_REDUCE ->
                            "Split large documents into parallel Map chunks and Tree Reduce synthesis."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selectedRecipe == SwarmRecipe.CUSTOM_SQUAD) {
                    if (activeSquad != null) {
                        Text(
                            "${activeSquad.members.size} members · " +
                                if (activeSquad.pattern == CustomSquadPattern.LEAD_AND_CRITICS) {
                                    "Lead + Critics"
                                } else {
                                    "Parallel Specialists"
                                },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (availableCustomSquads.isEmpty()) {
                        Text(
                            "No custom squads yet — create one from Agent -> Squads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedTextField(
                    value = focusNote,
                    onValueChange = { if (it.length <= 600) focusNote = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Focus instruction (optional)") },
                    placeholder = { Text("What should the agents pay special attention to?") },
                    minLines = 1,
                    maxLines = 3,
                    shape = MaterialTheme.shapes.medium
                )
            }
            HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    (if (targetQuestionPreview.isNotBlank()) {
                        "Includes original question + target reply"
                    } else {
                        "Includes target reply"
                    }) + when {
                        priorTurnsCount == 1 -> " · 1 prior message"
                        priorTurnsCount > 1 -> " · $priorTurnsCount prior messages"
                        else -> ""
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (readyKeysCount <= 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            "No ready API keys available — check API & Quota in Settings.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ZunoSecondaryButton(onClick = onDismiss) { Text("Cancel", maxLines = 1) }
                    ZunoPrimaryButton(
                        onClick = {
                            onLaunch(
                                selectedRecipe,
                                focusNote.trim(),
                                if (selectedRecipe == SwarmRecipe.CUSTOM_SQUAD) activeSquad else null
                            )
                        },
                        enabled = effectiveCanLaunch,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(launchLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarkdownExportSheet(
    fileName: String, subtitle: String, hasTrace: Boolean, traceCount: Int,
    onDismiss: () -> Unit, onSaveFile: (includeTrace: Boolean) -> Unit,
    onShareFile: (includeTrace: Boolean) -> Unit
) {
    var includeTrace by remember(fileName, hasTrace) { mutableStateOf(true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Export Markdown (.md)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(fileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (hasTrace) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Include Agent Swarm Trace", style = MaterialTheme.typography.bodyMedium)
                        Text("Collapsible <details> section for Obsidian & Notion · $traceCount trace(s)",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = includeTrace, onCheckedChange = { includeTrace = it })
                }
            }
            ZunoPrimaryButton(text = "Save .md file", onClick = { onSaveFile(includeTrace) },
                modifier = Modifier.fillMaxWidth())
            ZunoSecondaryButton(onClick = { onShareFile(includeTrace) }, modifier = Modifier.fillMaxWidth()) {
                Text("Share .md file")
            }
        }
    }
}

internal fun writeMarkdownFileToCache(context: Context, fileName: String, markdownContent: String): Uri {
    val safeName = buildSafeMarkdownFileName(fileName)
    val exportDirectory = File(context.cacheDir, "exports")
    if (!exportDirectory.exists() && !exportDirectory.mkdirs()) {
        throw IllegalStateException("Unable to create Markdown export cache.")
    }
    runCatching {
        val cutoff = System.currentTimeMillis() - 6L * 60L * 60L * 1000L
        exportDirectory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
    }
    val targetFile = File(exportDirectory, safeName)
    require(targetFile.canonicalFile.parentFile == exportDirectory.canonicalFile) {
        "Invalid Markdown export file name."
    }
    targetFile.writeBytes(markdownContent.toByteArray(Charsets.UTF_8))
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
}

internal fun launchShareMarkdownIntent(context: Context, fileName: String, uri: Uri) {
    val safeName = buildSafeMarkdownFileName(fileName)
    runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            clipData = ClipData.newRawUri(safeName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Markdown file"))
    }.onFailure { error ->
        Toast.makeText(context, error.message ?: "Unable to share Markdown file.", Toast.LENGTH_LONG).show()
    }
}
