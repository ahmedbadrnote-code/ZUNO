package com.ahmedbadr.myai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.DpOffset
import com.ahmedbadr.myai.gemini.VoiceStatus

import androidx.compose.material.icons.rounded.ArrowDownward

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.Crossfade

import androidx.compose.foundation.BorderStroke
import com.ahmedbadr.myai.gemini.formatCompactTokenCount
import com.ahmedbadr.myai.gemini.TokenBudgetSeverity
import com.ahmedbadr.myai.gemini.PreFlightTokenState
import androidx.compose.ui.draw.clip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.swarm.CustomSquad
import com.ahmedbadr.myai.swarm.CustomSquadPattern
import com.ahmedbadr.myai.swarm.SwarmConfig
import com.ahmedbadr.myai.swarm.SwarmExtractedDocument
import com.ahmedbadr.myai.swarm.SwarmMapReducePlan
import com.ahmedbadr.myai.swarm.MAX_AGENT_DOCUMENTS
import com.ahmedbadr.myai.swarm.SwarmPreFlightEstimate
import com.ahmedbadr.myai.swarm.SwarmPreset
import com.ahmedbadr.myai.swarm.SwarmRecipe
import com.ahmedbadr.myai.swarm.SWARM_PRESET_DISPLAY_ORDER
import com.ahmedbadr.myai.swarm.swarmPresetVisuals
import com.ahmedbadr.myai.swarm.WorkspaceWorld
import com.ahmedbadr.myai.ui.components.ZunoElevatedDropdownMenu
import com.ahmedbadr.myai.ui.components.ZunoGroupedModelDropdownMenu
import androidx.compose.foundation.layout.widthIn
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens

internal fun resolveAgentComposerPlaceholder(recipe: SwarmRecipe, activeSquadName: String?): String = when (recipe) {
    SwarmRecipe.DEEP_RESEARCH -> "Ask Deep Analysis..."
    SwarmRecipe.WAR_ROOM -> "Stress-test in War Room..."
    SwarmRecipe.BEST_OF_N -> "Compare answers in Best-of-N..."
    SwarmRecipe.CUSTOM_SQUAD -> activeSquadName?.trim()?.takeIf { it.isNotEmpty() }?.let { "Ask $it..." } ?: "Ask your squad..."
    SwarmRecipe.MAP_REDUCE -> "Ask about your attached documents..."
}

internal fun abbreviateSquadChipLabel(squadName: String?, maxChars: Int = 11): String {
    val clean = squadName?.trim().orEmpty()
    if (clean.isEmpty()) return "Squads"
    if (clean.length <= maxChars) return clean
    return clean.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
}

internal fun formatAgentTopBarTelemetry(estimate: SwarmPreFlightEstimate): String {
    if (estimate.readyKeysCount <= 0) return "No keys ready"
    return "~${estimate.estimatedCalls} calls · ${estimate.maxParallelLanes}x · ${estimate.readyKeysCount} keys"
}

internal data class SwarmComposerUiState(
    internal val world: WorkspaceWorld = WorkspaceWorld.CHAT,
    internal val canToggleWorld: Boolean = true,
    internal val onSelectWorld: (WorkspaceWorld) -> Unit = {},
    internal val config: SwarmConfig = SwarmConfig(),
    internal val onSelectRecipe: (SwarmRecipe) -> Unit = {},
    internal val onToggleRequirePlanApproval: () -> Unit = {},
    internal val onCyclePreset: () -> Unit = {},
    internal val onOpenAgentSettings: () -> Unit = {},
    internal val selectedCustomSquadName: String? = null,
    internal val onOpenCustomSquads: () -> Unit = {},
    internal val preFlightEstimate: SwarmPreFlightEstimate = SwarmPreFlightEstimate(0, 1, 2, 0),
    internal val isSwarmRunning: Boolean = false,
    internal val canLaunchSwarm: Boolean = false,
    internal val onLaunchOrStopSwarm: () -> Unit = {},
    internal val attachedDocuments: List<SwarmExtractedDocument> = emptyList<SwarmExtractedDocument>(),
    internal val isExtractingDocument: Boolean = false,
    internal val documentIntakeError: String? = null,
    internal val mapReducePlan: SwarmMapReducePlan? = null,
    internal val onAttachDocuments: () -> Unit = {},
    internal val onRemoveAttachedDocument: (String) -> Unit = {},
    internal val onClearAttachedDocuments: () -> Unit = {},
    internal val onDismissDocumentError: () -> Unit = {}
)

@Composable
internal fun ChatTopBar(
    selectedModelId: String,
    modelMenuExpanded: Boolean,
    onModelMenuExpandedChange: (Boolean) -> Unit = {},
    onSelectModel: (String) -> Unit,
    accountStatus: String,
    isStreaming: Boolean,
    hasAccount: Boolean,
    controlsEnabled: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    showNewChatAction: Boolean = false,
    onNewChat: () -> Unit = {},
    showInChatSearchAction: Boolean = false,
    inChatSearchActive: Boolean = false,
    onToggleInChatSearch: () -> Unit = {},
    showNoAccountWarning: Boolean = !hasAccount,
    isAgentWorld: Boolean = false,
    isSwarmRunning: Boolean = false,
    swarmPreset: SwarmPreset = SwarmPreset.BALANCED,
    onSelectSwarmPreset: (SwarmPreset) -> Unit = {},
    swarmPreFlightEstimate: SwarmPreFlightEstimate? = null,
    onPresetMenuExpandedChange: (Boolean) -> Unit = {}
) {
    var presetMenuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(isAgentWorld) {
        if (!isAgentWorld && presetMenuExpanded) {
            presetMenuExpanded = false
            onPresetMenuExpandedChange(false)
        }
    }
    DisposableEffect(Unit) {
        onDispose { onModelMenuExpandedChange(false); onPresetMenuExpandedChange(false) }
    }
    val selectedModel = ModelCapabilityRegistry.find(selectedModelId)
    val isActivelyRunning = isStreaming || isSwarmRunning
    val statusColor = when {
        isActivelyRunning -> MaterialTheme.colorScheme.primary
        showNoAccountWarning -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (controlsEnabled) 0.65f else 0.25f)
            )
        ) {
            IconButton(enabled = controlsEnabled, onClick = onOpenDrawer) {
                Icon(
                    Icons.Rounded.Menu,
                    contentDescription = "Open navigation drawer",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (controlsEnabled) 1f else 0.4f)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "ZUNO",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (isAgentWorld) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f))) {
                        Text("AGENT", modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
                Surface(modifier = Modifier.size(6.dp), shape = CircleShape, color = statusColor) {}
                when {
                    isSwarmRunning -> Text("Running...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    isStreaming -> Text("Streaming...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    showNoAccountWarning -> Text("No API key", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 1)
                }
            }
            AnimatedContent(targetState = isAgentWorld,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "topBarWorldSlot") { agentMode ->
                if (!agentMode) {
                    Box {
                        Surface(modifier = Modifier.clickable(enabled = controlsEnabled) { onModelMenuExpandedChange(true) },
                            shape = ZunoDesignTokens.PillShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))) {
                            Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(selectedModel?.displayName ?: selectedModelId, style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Choose chat model",
                                    modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        ZunoGroupedModelDropdownMenu(expanded = modelMenuExpanded,
                            onDismissRequest = { onModelMenuExpandedChange(false) }, selectedModelId = selectedModelId,
                            models = ModelCapabilityRegistry.chatModels.map { it.id to it.displayName }, onSelectModel = onSelectModel)
                    }
                } else {
                    val presetVisuals = swarmPresetVisuals(swarmPreset)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            Surface(modifier = Modifier.clickable(enabled = controlsEnabled) {
                                presetMenuExpanded = true
                                onPresetMenuExpandedChange(true)
                            }, shape = ZunoDesignTokens.PillShape,
                                color = presetVisuals.accentColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, presetVisuals.accentColor.copy(alpha = 0.72f))) {
                                Row(Modifier.padding(start = 9.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(presetVisuals.icon, null, Modifier.size(14.dp), tint = presetVisuals.accentColor)
                                    Text(presetVisuals.label.uppercase(), style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold, color = presetVisuals.accentColor, maxLines = 1)
                                    Icon(Icons.Rounded.KeyboardArrowDown, "Choose agent power tier",
                                        Modifier.size(16.dp), tint = presetVisuals.accentColor.copy(alpha = 0.9f))
                                }
                            }
                            ZunoElevatedDropdownMenu(expanded = presetMenuExpanded,
                                onDismissRequest = { presetMenuExpanded = false; onPresetMenuExpandedChange(false) },
                                modifier = Modifier.widthIn(min = 248.dp, max = 300.dp)) {
                                SWARM_PRESET_DISPLAY_ORDER.forEach { preset ->
                                    val visuals = swarmPresetVisuals(preset)
                                    val selected = preset == swarmPreset
                                    DropdownMenuItem(text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(visuals.label, style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) visuals.accentColor else MaterialTheme.colorScheme.onSurface)
                                            Text(visuals.autoPolicyCaption, style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                        }
                                    }, onClick = {
                                        presetMenuExpanded = false
                                        onPresetMenuExpandedChange(false)
                                        onSelectSwarmPreset(preset)
                                    }, leadingIcon = { Icon(visuals.icon, null, Modifier.size(18.dp), tint = visuals.accentColor) },
                                        trailingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null) }) else null)
                                }
                            }
                        }
                        swarmPreFlightEstimate?.let { estimate ->
                            val isZeroKeys = estimate.readyKeysCount <= 0
                            val telemetryText = "· " + formatAgentTopBarTelemetry(estimate)
                            Text(telemetryText, style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isZeroKeys) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isZeroKeys) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (showInChatSearchAction) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    if (inChatSearchActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (controlsEnabled) 0.65f else 0.25f)
                )
            ) {
                IconButton(enabled = controlsEnabled, onClick = onToggleInChatSearch) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "Search in chat",
                        tint = (if (inChatSearchActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            .copy(alpha = if (controlsEnabled) 1f else 0.4f)
                    )
                }
            }
        }
        if (showNewChatAction) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (controlsEnabled) 0.65f else 0.25f)
                )
            ) {
                IconButton(enabled = controlsEnabled, onClick = onNewChat) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "New chat",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = if (controlsEnabled) 1f else 0.4f)
                    )
                }
            }
        }
        Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (controlsEnabled) 0.65f else 0.25f))) {
            IconButton(enabled = controlsEnabled, onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Open settings",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (controlsEnabled) 1f else 0.4f))
            }
        }
    }
}

@Composable
internal fun InChatSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    activeMatchIndex: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("Find in this chat...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, textDirection = TextDirection.Content),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                )
            }
            if (query.isNotBlank()) {
                Text(
                    text = if (matchCount == 0) "0/0" else "${activeMatchIndex + 1}/$matchCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (matchCount == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(modifier = Modifier.size(32.dp), enabled = matchCount > 0, onClick = onPrevious) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", modifier = Modifier.size(20.dp))
            }
            IconButton(modifier = Modifier.size(32.dp), enabled = matchCount > 0, onClick = onNext) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", modifier = Modifier.size(20.dp))
            }
            IconButton(modifier = Modifier.size(32.dp), onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close search", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun NoApiAccountCard(enabled: Boolean, onOpenSettings: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.secondary)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Add a Gemini API key to get started", style = MaterialTheme.typography.titleSmall)
                Text("Open Settings to add an API account and choose a model.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(enabled = enabled, onClick = onOpenSettings) { Text("Open Settings") }
            }
        }
    }
}

@Composable
internal fun InterruptedResponseCard(
    enabled: Boolean,
    onRetry: () -> Unit,
    subtitle: String = "The last reply was not completed. Retry the saved message without duplicating it."
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Response interrupted", style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(enabled = enabled, onClick = onRetry) { Text("Retry") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatWelcomeEmptyState(
    modifier: Modifier = Modifier,
    isLiveVoiceActive: Boolean = false,
    liveVoiceStatus: VoiceStatus = VoiceStatus.STOPPED,
    canStartLiveVoice: Boolean = false,
    canUseAudioToText: Boolean = false,
    supportsUrlContext: Boolean = false,
    canAddImage: Boolean = false,
    onStartLiveVoice: () -> Unit = {},
    onAudioToText: () -> Unit = {},
    onAnalyzeUrl: () -> Unit = {},
    onAddImage: () -> Unit = {},
    isAgentWorld: Boolean = false,
    activeAgentRecipe: SwarmRecipe = SwarmRecipe.DEEP_RESEARCH,
    activeCustomSquad: CustomSquad? = null
) {
    val robotSize by animateDpAsState(
        targetValue = if (isLiveVoiceActive) 236.dp else 210.dp,
        label = "welcomeRobotSize"
    )
    val auraAlpha by animateFloatAsState(
        targetValue = if (!isLiveVoiceActive) 0f else when (liveVoiceStatus) {
            VoiceStatus.CONNECTING -> 0.62f
            VoiceStatus.LISTENING -> 0.46f
            VoiceStatus.SPEAKING -> 0.78f
            VoiceStatus.MUTED -> 0.24f
            VoiceStatus.STOPPING, VoiceStatus.STOPPED -> 0f
        },
        label = "liveVoiceAuraAlpha"
    )
    val auraColor = when (liveVoiceStatus) {
        VoiceStatus.CONNECTING, VoiceStatus.LISTENING -> Color(0xFF2F9BFF)
        VoiceStatus.SPEAKING -> Color(0xFF4D83FF)
        VoiceStatus.MUTED -> MaterialTheme.colorScheme.error
        VoiceStatus.STOPPING, VoiceStatus.STOPPED -> MaterialTheme.colorScheme.primary
    }
    val outerAuraColor = if (liveVoiceStatus == VoiceStatus.SPEAKING) Color(0xFF2F9BFF) else auraColor
    val pulseStart = when (liveVoiceStatus) {
        VoiceStatus.CONNECTING, VoiceStatus.SPEAKING -> 0.94f
        VoiceStatus.LISTENING -> 0.98f
        VoiceStatus.MUTED, VoiceStatus.STOPPING, VoiceStatus.STOPPED -> 1f
    }
    val pulseEnd = when (liveVoiceStatus) {
        VoiceStatus.CONNECTING, VoiceStatus.SPEAKING -> 1.06f
        VoiceStatus.LISTENING -> 1.02f
        VoiceStatus.MUTED, VoiceStatus.STOPPING, VoiceStatus.STOPPED -> 1f
    }
    val pulseDuration = if (liveVoiceStatus == VoiceStatus.SPEAKING) 560 else 1_800
    val auraTransition = rememberInfiniteTransition(label = "liveVoiceAura")
    val auraPulse by auraTransition.animateFloat(
        initialValue = pulseStart,
        targetValue = pulseEnd,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveVoiceAuraPulse"
    )
    val statusCaption = when (liveVoiceStatus) {
        VoiceStatus.CONNECTING -> "Connecting live voice..."
        VoiceStatus.LISTENING -> "Listening..."
        VoiceStatus.SPEAKING -> "ZUNO is speaking..."
        VoiceStatus.MUTED -> "Microphone muted"
        VoiceStatus.STOPPING -> "Ending session..."
        VoiceStatus.STOPPED -> "Live voice ended"
    }
    val hasQuickStarts = canStartLiveVoice || canUseAudioToText || supportsUrlContext || canAddImage

    Column(
        modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (isLiveVoiceActive) {
            Box(
                modifier = Modifier.size(260.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(252.dp).graphicsLayer {
                        scaleX = auraPulse
                        scaleY = auraPulse
                        alpha = auraAlpha
                    },
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, outerAuraColor.copy(alpha = if (liveVoiceStatus == VoiceStatus.MUTED) 0.45f else 0.72f))
                ) {}
                Surface(
                    modifier = Modifier.size(220.dp).graphicsLayer {
                        scaleX = auraPulse
                        scaleY = auraPulse
                        alpha = auraAlpha * 0.72f
                    },
                    shape = CircleShape,
                    color = auraColor.copy(alpha = 0.045f),
                    border = BorderStroke(
                        2.dp,
                        (if (liveVoiceStatus == VoiceStatus.MUTED) MaterialTheme.colorScheme.error else auraColor)
                            .copy(alpha = if (liveVoiceStatus == VoiceStatus.MUTED) 0.22f else 0.42f)
                    )
                ) {}
                Image(
                    painter = painterResource(id = R.drawable.zuno_robot),
                    contentDescription = "ZUNO AI assistant",
                    modifier = Modifier.size(robotSize),
                    contentScale = ContentScale.Fit
                )
            }
        } else if (isAgentWorld) {
            Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
                Surface(Modifier.size(224.dp), shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.055f),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f))) {}
                Box(Modifier.size(210.dp).background(
                    Brush.radialGradient(listOf(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f), Color.Transparent)), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Image(painter = painterResource(id = R.drawable.zuno_robot), contentDescription = "ZUNO AI assistant",
                        modifier = Modifier.size(robotSize), contentScale = ContentScale.Fit)
                }
                Surface(Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 26.dp), shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.padding(6.dp).size(14.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        } else {
            Image(painter = painterResource(id = R.drawable.zuno_robot), contentDescription = "ZUNO AI assistant",
                modifier = Modifier.size(robotSize), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.height(12.dp))
        if (isAgentWorld && !isLiveVoiceActive) {
            val agentTitle = when (activeAgentRecipe) {
                SwarmRecipe.WAR_ROOM -> "ZUNO · War Room"
                SwarmRecipe.DEEP_RESEARCH -> "ZUNO · Deep Analysis"
                SwarmRecipe.BEST_OF_N -> "ZUNO · Best-of-N"
                SwarmRecipe.CUSTOM_SQUAD -> activeCustomSquad?.name?.ifBlank { "Custom Squad" } ?: "Custom Squad"
                SwarmRecipe.MAP_REDUCE -> "ZUNO · Parallel Map-Reduce"
            }
            val agentSubtitle = when (activeAgentRecipe) {
                SwarmRecipe.WAR_ROOM -> "Stress-test a plan, code, or tough decision from multiple angles"
                SwarmRecipe.DEEP_RESEARCH -> "Multi-step structured research and deep comparison"
                SwarmRecipe.BEST_OF_N -> "Generate multiple candidates and synthesize the strongest answer"
                SwarmRecipe.CUSTOM_SQUAD -> activeCustomSquad?.description?.ifBlank { "Custom multi-agent specialist squad" } ?: "Custom multi-agent specialist squad"
                SwarmRecipe.MAP_REDUCE -> "Analyze large PDFs, documents, or code dumps in parallel across your API pool"
            }
            if (activeAgentRecipe == SwarmRecipe.CUSTOM_SQUAD) {
                Surface(shape = ZunoDesignTokens.PillShape, color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)) {
                    Text(activeCustomSquad?.badge?.ifBlank { "SQUAD" } ?: "SQUAD",
                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(agentTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(agentSubtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (activeAgentRecipe == SwarmRecipe.CUSTOM_SQUAD && activeCustomSquad != null) {
                Spacer(Modifier.height(8.dp))
                val patternLabel = if (activeCustomSquad.pattern == CustomSquadPattern.LEAD_AND_CRITICS) "Lead + Critics" else "Parallel Specialists"
                Surface(shape = ZunoDesignTokens.PillShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text("${activeCustomSquad.members.size} members · $patternLabel",
                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Text("Welcome to ZUNO", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(6.dp))
            Text("How can I help you today?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f))
        }
        if (isLiveVoiceActive) {
            Spacer(Modifier.height(10.dp))
            Text(
                statusCaption,
                style = MaterialTheme.typography.labelMedium,
                color = if (liveVoiceStatus == VoiceStatus.MUTED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
            )
        } else if (hasQuickStarts && !isAgentWorld) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canStartLiveVoice) WelcomeQuickStartChip("Start live voice", Icons.Rounded.Mic, onStartLiveVoice)
                if (canUseAudioToText) WelcomeQuickStartChip("Summarize audio", Icons.Rounded.GraphicEq, onAudioToText)
                if (supportsUrlContext) WelcomeQuickStartChip("Analyze a URL", Icons.Rounded.Link, onAnalyzeUrl)
                if (canAddImage) WelcomeQuickStartChip("Analyze an image", Icons.Rounded.Image, onAddImage)
            }
        }
    }
}

@Composable
private fun WelcomeQuickStartChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clip(ZunoDesignTokens.PillShape).clickable(onClick = onClick),
        shape = ZunoDesignTokens.PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f))
        }
    }
}

@Composable
internal fun RetryAndPartialActionsRow(showSavePartial: Boolean, onSavePartial: () -> Unit, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showSavePartial) androidx.compose.material3.OutlinedButton(onClick = onSavePartial) { Text("Save partial") }
        Button(onClick = onRetry) { Text("Retry") }
    }
}

internal enum class ZunoBannerTone { ERROR, WARNING, SUCCESS }

@Composable
internal fun ZunoStatusBanner(
    message: String,
    tone: ZunoBannerTone = ZunoBannerTone.ERROR,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val accentColor = when (tone) {
        ZunoBannerTone.ERROR -> MaterialTheme.colorScheme.error
        ZunoBannerTone.WARNING -> Color(0xFFF59E0B)
        ZunoBannerTone.SUCCESS -> Color(0xFF34D399)
    }
    val containerColor = when (tone) {
        ZunoBannerTone.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.24f)
        ZunoBannerTone.WARNING -> Color(0xFFF59E0B).copy(alpha = 0.14f)
        ZunoBannerTone.SUCCESS -> Color(0xFF34D399).copy(alpha = 0.14f)
    }
    val borderColor = when (tone) {
        ZunoBannerTone.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        ZunoBannerTone.WARNING -> Color(0xFFF59E0B).copy(alpha = 0.45f)
        ZunoBannerTone.SUCCESS -> Color(0xFF34D399).copy(alpha = 0.45f)
    }
    val icon = when (tone) {
        ZunoBannerTone.ERROR -> Icons.Rounded.ErrorOutline
        ZunoBannerTone.WARNING -> Icons.Rounded.WarningAmber
        ZunoBannerTone.SUCCESS -> Icons.Rounded.CheckCircle
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.padding(top = 1.dp).size(18.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (onDismiss != null) {
                    IconButton(modifier = Modifier.size(26.dp), onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                OutlinedButton(
                    onClick = onAction,
                    enabled = actionEnabled,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun ChatComposer(
    isEditing: Boolean, onCancelEdit: () -> Unit,
    toolsExpanded: Boolean, onToolsExpandedChange: (Boolean) -> Unit,
    canOpenTools: Boolean, canStartLiveTranscription: Boolean, canStartLiveVoice: Boolean,
    supportsImageInput: Boolean, canAddImage: Boolean, canUseAudioToText: Boolean,
    onLiveTranscription: () -> Unit, onLiveVoice: () -> Unit, onAddImage: () -> Unit, onAudioToText: () -> Unit,
    draft: String, onDraftChange: (String) -> Unit, canEditText: Boolean,
    canSend: Boolean, isSending: Boolean, onSendOrStop: () -> Unit,
    supportsPdfInput: Boolean = false,
    supportsOfficeInput: Boolean = false,
    canAddDocument: Boolean = false,
    onAddPdf: () -> Unit = {},
    onAddOfficeDocument: () -> Unit = {},
    onAddTextDocument: () -> Unit = {},
    supportsGoogleSearch: Boolean = false,
    supportsUrlContext: Boolean = false,
    googleSearchEnabled: Boolean = false,
    urlContextEnabled: Boolean = false,
    onToggleGoogleSearch: () -> Unit = {},
    onToggleUrlContext: () -> Unit = {},
    tokenState: PreFlightTokenState? = null,
    canVerifyTokens: Boolean = false,
    onVerifyTokens: () -> Unit = {},
    supportsYouTubeUrl: Boolean = false,
    detectedYouTubeCount: Int = 0,
    youtubeUnderstandingEnabled: Boolean = true,
    onToggleYouTubeUnderstanding: () -> Unit = {},
    detectedWebUrlCount: Int = 0,
    canAttachLiveVoiceContext: Boolean = false,
    liveVoiceAttachChatContext: Boolean = true,
    onToggleLiveVoiceAttachChatContext: () -> Unit = {},
    showSharedPresets: Boolean = false,
    onApplySharedPreset: (SharedPromptPreset) -> Unit = {},
    onDismissSharedPresets: () -> Unit = {},
    showCompactAction: Boolean = false,
    canCompact: Boolean = false,
    onCompact: () -> Unit = {},
    swarmUiState: SwarmComposerUiState? = null,
    showJumpToBottom: Boolean = false,
    showWelcome: Boolean = false,
    hasStagedAttachments: Boolean = false,
    onJumpToBottom: () -> Unit = {},
    hasSelectedAudio: Boolean = false,
    contextMeterBreakdown: ContextMeterBreakdown? = null,
    autoCompactEnabled: Boolean = true,
    isAutoCompacting: Boolean = false,
    autoCompactionStatusMessage: String? = null,
    poolPulseText: String? = null,
    hasActiveCheckpoint: Boolean = false,
    canCompactContextNow: Boolean = false,
    onCompactContextNow: () -> Unit = {},
    onOpenContextCheckpoint: () -> Unit = {},
    onDismissAutoCompactionStatus: () -> Unit = {}
) {
    val inAgentWorld = swarmUiState?.world == WorkspaceWorld.AGENT
    if (swarmUiState != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(WorkspaceWorld.CHAT, WorkspaceWorld.AGENT).forEach { world ->
                        val active = swarmUiState.world == world
                        val accent = if (world == WorkspaceWorld.AGENT) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.primary
                        Surface(
                            modifier = Modifier.clip(ZunoDesignTokens.PillShape).clickable(
                                enabled = swarmUiState.canToggleWorld && !active
                            ) { swarmUiState.onSelectWorld(world) },
                            shape = ZunoDesignTokens.PillShape,
                            color = if (active) {
                                if (world == WorkspaceWorld.AGENT) MaterialTheme.colorScheme.tertiaryContainer
                                else ZunoDesignTokens.CtaPrimaryContainer
                            } else Color.Transparent,
                            border = if (active) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (world == WorkspaceWorld.AGENT) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    if (world == WorkspaceWorld.CHAT) "Chat" else "Agent",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active && world == WorkspaceWorld.CHAT) ZunoDesignTokens.CtaPrimaryContent
                                        else if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                            alpha = if (swarmUiState.canToggleWorld) 1f else 0.45f
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (inAgentWorld && swarmUiState != null) {
        var deepMenuExpanded by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable
                fun AgentChip(label: String, onClick: () -> Unit, selected: Boolean = false,
                    trailing: @Composable (() -> Unit)? = null) {
                    Surface(Modifier.clip(ZunoDesignTokens.PillShape).clickable(onClick = onClick),
                        shape = ZunoDesignTokens.PillShape,
                        color = if (selected) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = if (selected) 0.75f else 0.35f))) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                            trailing?.invoke()
                        }
                    }
                }
                Box {
                    AgentChip("Deep", {
                        if (swarmUiState.config.recipe != SwarmRecipe.DEEP_RESEARCH) swarmUiState.onSelectRecipe(SwarmRecipe.DEEP_RESEARCH)
                        else deepMenuExpanded = true
                    }, swarmUiState.config.recipe == SwarmRecipe.DEEP_RESEARCH) {
                        if (swarmUiState.config.requirePlanApproval)
                            Surface(Modifier.size(5.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {}
                        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ZunoElevatedDropdownMenu(expanded = deepMenuExpanded, onDismissRequest = { deepMenuExpanded = false }) {
                        DropdownMenuItem(text = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Review plan", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Pause after Wave 1 to edit angles", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }, leadingIcon = {
                            Icon(if (swarmUiState.config.requirePlanApproval) Icons.Rounded.CheckCircle else Icons.Rounded.Visibility,
                                null, tint = if (swarmUiState.config.requirePlanApproval) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }, trailingIcon = {
                            val enabled = swarmUiState.config.requirePlanApproval
                            Surface(shape = ZunoDesignTokens.PillShape,
                                color = if (enabled) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Text(if (enabled) "ON" else "OFF", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                    color = if (enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }, onClick = { swarmUiState.onToggleRequirePlanApproval(); deepMenuExpanded = false })
                    }
                }
                AgentChip("War Room", { swarmUiState.onSelectRecipe(SwarmRecipe.WAR_ROOM) }, swarmUiState.config.recipe == SwarmRecipe.WAR_ROOM)
                AgentChip("Best-of-N", { swarmUiState.onSelectRecipe(SwarmRecipe.BEST_OF_N) }, swarmUiState.config.recipe == SwarmRecipe.BEST_OF_N)
                AgentChip(if (swarmUiState.config.recipe == SwarmRecipe.CUSTOM_SQUAD)
                    abbreviateSquadChipLabel(swarmUiState.selectedCustomSquadName, 11) else "Squads",
                    swarmUiState.onOpenCustomSquads, swarmUiState.config.recipe == SwarmRecipe.CUSTOM_SQUAD) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(modifier = Modifier.matchParentSize()) {
                Box(modifier = Modifier.align(Alignment.CenterEnd).width(16.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))))
            }
        }
        if (swarmUiState.attachedDocuments.isNotEmpty() ||
            swarmUiState.isExtractingDocument ||
            !swarmUiState.documentIntakeError.isNullOrBlank()
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (swarmUiState.isExtractingDocument) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.75.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Text("Extracting document text locally...", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                swarmUiState.documentIntakeError?.takeIf { it.isNotBlank() }?.let { error ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = swarmUiState.onDismissDocumentError)
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.error)
                        Text(error, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss document error",
                            modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                    }
                }
                if (swarmUiState.attachedDocuments.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Surface(shape = ZunoDesignTokens.PillShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer) {
                                    Text("Map-Reduce", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary)
                                }
                                swarmUiState.mapReducePlan?.let { plan ->
                                    val planSummary = "${plan.chunks.size} chunks · ~${plan.estimatedTotalCalls} calls · ${plan.plannedConcurrency}x" +
                                        if (plan.wasBudgetTruncated) " · capped" else ""
                                    Text(planSummary, modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                } ?: Spacer(Modifier.weight(1f))
                                if (!swarmUiState.isSwarmRunning) {
                                    Text("Clear", modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = swarmUiState.onClearAttachedDocuments)
                                        .padding(horizontal = 3.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                swarmUiState.attachedDocuments.forEach { doc ->
                                    Surface(shape = RoundedCornerShape(11.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                                        Row(modifier = Modifier.padding(start = 8.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text(doc.kind.badge, style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                                            Text(doc.displayName, modifier = Modifier.widthIn(max = 140.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis)
                                            val docEstimate = doc.pageCount?.let { "${it}p" }
                                                ?: formatContextMeterTokens(doc.estimatedTokens)
                                            Text(docEstimate, style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            IconButton(modifier = Modifier.size(22.dp),
                                                enabled = !swarmUiState.isSwarmRunning,
                                                onClick = { swarmUiState.onRemoveAttachedDocument(doc.id) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Remove ${doc.displayName}",
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        modifier = Modifier.fillMaxSize(),
                        enabled = !swarmUiState.isSwarmRunning,
                        onClick = swarmUiState.onOpenAgentSettings
                    ) {
                        Icon(
                            Icons.Rounded.AutoFixHigh,
                            contentDescription = "Agent settings",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                Box(Modifier.weight(1f).padding(horizontal = 5.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                    val effectivePlaceholderRecipe = if (swarmUiState.attachedDocuments.isNotEmpty())
                        SwarmRecipe.MAP_REDUCE else swarmUiState.config.recipe
                    val placeholder = resolveAgentComposerPlaceholder(effectivePlaceholderRecipe, swarmUiState.selectedCustomSquadName)
                    if (draft.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = canEditText && !swarmUiState.isSwarmRunning,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                        minLines = 1,
                        maxLines = 5
                    )
                }
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = if (swarmUiState.attachedDocuments.isNotEmpty()) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                    } else Color.Transparent,
                    border = if (swarmUiState.attachedDocuments.isNotEmpty()) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                    } else null
                ) {
                    IconButton(
                        modifier = Modifier.fillMaxSize(),
                        enabled = !swarmUiState.isSwarmRunning &&
                            !swarmUiState.isExtractingDocument &&
                            swarmUiState.attachedDocuments.size < MAX_AGENT_DOCUMENTS,
                        onClick = swarmUiState.onAttachDocuments
                    ) {
                        Icon(
                            Icons.Rounded.AttachFile,
                            contentDescription = "Attach documents for Agent Map-Reduce",
                            modifier = Modifier.size(20.dp),
                            tint = if (swarmUiState.attachedDocuments.isNotEmpty()) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (!swarmUiState.isSwarmRunning && !swarmUiState.isExtractingDocument) 0.9f else 0.4f
                                )
                            }
                        )
                    }
                }
                val hasAgentDocs = swarmUiState.attachedDocuments.isNotEmpty()
                val launchEnabled = swarmUiState.canLaunchSwarm && (draft.isNotBlank() || hasAgentDocs)
                val agentActionMode = resolveComposerPrimaryActionMode(
                    isStopActionActive = swarmUiState.isSwarmRunning,
                    canSubmit = launchEnabled,
                    showJumpToBottom = showJumpToBottom,
                    showWelcome = showWelcome,
                    isSending = isSending,
                    isSwarmRunning = swarmUiState.isSwarmRunning,
                    isEditing = isEditing,
                    hasDraftText = draft.isNotBlank(),
                    hasStagedAttachments = hasStagedAttachments || hasAgentDocs
                )
                val agentColor = when (agentActionMode) {
                    ComposerPrimaryActionMode.STOP -> MaterialTheme.colorScheme.error
                    ComposerPrimaryActionMode.SEND -> MaterialTheme.colorScheme.tertiary
                    ComposerPrimaryActionMode.JUMP_TO_BOTTOM ->
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f)
                    ComposerPrimaryActionMode.MIC -> MaterialTheme.colorScheme.surfaceContainerHighest
                    ComposerPrimaryActionMode.DISABLED -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val agentContentColor = when (agentActionMode) {
                    ComposerPrimaryActionMode.STOP -> MaterialTheme.colorScheme.onError
                    ComposerPrimaryActionMode.SEND -> MaterialTheme.colorScheme.onTertiary
                    ComposerPrimaryActionMode.JUMP_TO_BOTTOM -> MaterialTheme.colorScheme.tertiary
                    ComposerPrimaryActionMode.MIC -> MaterialTheme.colorScheme.primary
                    ComposerPrimaryActionMode.DISABLED ->
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                }
                val agentBorder = if (agentActionMode == ComposerPrimaryActionMode.JUMP_TO_BOTTOM) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
                } else null
                val agentEnabled = agentActionMode != ComposerPrimaryActionMode.DISABLED
                val agentClick = when (agentActionMode) {
                    ComposerPrimaryActionMode.STOP, ComposerPrimaryActionMode.SEND ->
                        swarmUiState.onLaunchOrStopSwarm
                    ComposerPrimaryActionMode.JUMP_TO_BOTTOM -> onJumpToBottom
                    ComposerPrimaryActionMode.MIC, ComposerPrimaryActionMode.DISABLED -> ({})
                }
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = agentColor,
                    contentColor = agentContentColor,
                    border = agentBorder
                ) {
                    IconButton(
                        modifier = Modifier.fillMaxSize(),
                        enabled = agentEnabled,
                        onClick = agentClick
                    ) {
                        Crossfade(targetState = agentActionMode, label = "agentPrimaryActionIcon") { mode ->
                            val (imageVector, description) = when (mode) {
                                ComposerPrimaryActionMode.STOP -> Icons.Rounded.Stop to "Stop Swarm"
                                ComposerPrimaryActionMode.JUMP_TO_BOTTOM ->
                                    Icons.Rounded.ArrowDownward to "Jump to latest message"
                                ComposerPrimaryActionMode.SEND, ComposerPrimaryActionMode.MIC,
                                ComposerPrimaryActionMode.DISABLED -> Icons.Rounded.AutoAwesome to "Launch Swarm"
                            }
                            Icon(
                                imageVector = imageVector,
                                contentDescription = description,
                                modifier = Modifier.size(20.dp),
                                tint = agentContentColor
                            )
                        }
                    }
                }
            }
        }
    } else {
    val chatActionMode = resolveComposerPrimaryActionMode(
        isStopActionActive = isSending,
        canSubmit = canSend,
        showJumpToBottom = showJumpToBottom,
        showWelcome = showWelcome,
        isSending = isSending,
        isSwarmRunning = swarmUiState?.isSwarmRunning == true,
        isEditing = isEditing,
        hasDraftText = draft.isNotBlank(),
        hasStagedAttachments = hasStagedAttachments,
        canStartMic = canStartLiveVoice && !hasSelectedAudio
    )
    val chatArrowRotation by animateFloatAsState(
        targetValue = if (chatActionMode == ComposerPrimaryActionMode.JUMP_TO_BOTTOM) 180f else 0f,
        label = "chatPrimaryActionRotation"
    )
    val showYouTubeChip = supportsYouTubeUrl && detectedYouTubeCount > 0
    val showWebUrlSuggestionChip = supportsUrlContext && !urlContextEnabled && detectedWebUrlCount > 0
    if (!showWelcome && contextMeterBreakdown != null) {
        ChatContextMeterCard(
            breakdown = contextMeterBreakdown,
            autoCompactEnabled = autoCompactEnabled,
            isAutoCompacting = isAutoCompacting,
            poolPulseText = poolPulseText,
            statusMessage = autoCompactionStatusMessage,
            hasActiveCheckpoint = hasActiveCheckpoint,
            canCompactNow = canCompactContextNow,
            onCompactNow = onCompactContextNow,
            onOpenCheckpoint = onOpenContextCheckpoint,
            showManualBranchAction = showCompactAction && canCompact,
            onOpenManualBranch = onCompact,
            onDismissStatusMessage = onDismissAutoCompactionStatus
        )
    }
    if (isEditing) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Editing message · later replies will be replaced",
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onCancelEdit) { Text("Cancel") }
            }
        }
    }
    if (showSharedPresets) {
        SharedContentPresetStrip(onApplyPreset = onApplySharedPreset, onDismiss = onDismissSharedPresets)
    }
    if ((supportsGoogleSearch && googleSearchEnabled) || (supportsUrlContext && urlContextEnabled) || (tokenState != null && contextMeterBreakdown == null) || showYouTubeChip || showWebUrlSuggestionChip || (showCompactAction && contextMeterBreakdown == null)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (supportsGoogleSearch && googleSearchEnabled) {
                Surface(
                    modifier = Modifier.clickable(onClick = onToggleGoogleSearch),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Google Search", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Icon(Icons.Rounded.Close, contentDescription = "Disable Google Search", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (supportsUrlContext && urlContextEnabled) {
                Surface(
                    modifier = Modifier.clickable(onClick = onToggleUrlContext),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("URL Context", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Icon(Icons.Rounded.Close, contentDescription = "Disable URL Context", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (showYouTubeChip) {
                YouTubeLinkChip(
                    count = detectedYouTubeCount,
                    enabled = youtubeUnderstandingEnabled,
                    onToggle = onToggleYouTubeUnderstanding
                )
            }
            if (showWebUrlSuggestionChip) {
                WebLinkSuggestionChip(
                    count = detectedWebUrlCount,
                    onEnableUrlContext = onToggleUrlContext
                )
            }
            if (contextMeterBreakdown == null) {
                tokenState?.let { state ->
                    TokenBudgetPill(state = state, canVerify = canVerifyTokens, onVerify = onVerifyTokens)
                }
                if (showCompactAction) CompactContextPill(enabled = canCompact, onClick = onCompact)
            }
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (canOpenTools) 1f else 0.45f)
                ) {
                    IconButton(modifier = Modifier.fillMaxSize(), enabled = canOpenTools, onClick = { onToolsExpandedChange(true) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Open tools", modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canOpenTools) 1f else 0.4f))
                    }
                }
                ZunoElevatedDropdownMenu(
                    expanded = toolsExpanded,
                    onDismissRequest = { onToolsExpandedChange(false) },
                    offset = DpOffset(0.dp, (-12).dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("Live transcription") },
                        leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                        enabled = canStartLiveTranscription,
                        onClick = onLiveTranscription
                    )
                    DropdownMenuItem(
                        text = { Text("Live voice") },
                        leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                        enabled = canStartLiveVoice,
                        onClick = onLiveVoice
                    )
                    if (canAttachLiveVoiceContext) {
                        DropdownMenuItem(
                            text = { Text(if (liveVoiceAttachChatContext) "Voice chat context (On)" else "Voice chat context (Off)") },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = if (liveVoiceAttachChatContext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = if (liveVoiceAttachChatContext) {
                                {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else null,
                            enabled = canOpenTools,
                            onClick = {
                                onToolsExpandedChange(false)
                                onToggleLiveVoiceAttachChatContext()
                            }
                        )
                    }
                    if (supportsImageInput) DropdownMenuItem(
                        text = { Text("Add image") },
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                        enabled = canAddImage,
                        onClick = onAddImage
                    )
                    if (supportsPdfInput) DropdownMenuItem(
                        text = { Text("Add PDF") },
                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                        enabled = canAddDocument,
                        onClick = onAddPdf
                    )
                    if (supportsOfficeInput) DropdownMenuItem(
                        text = { Text("Add Office doc") },
                        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                        enabled = canAddDocument,
                        onClick = onAddOfficeDocument
                    )
                    DropdownMenuItem(
                        text = { Text("Add text / code") },
                        leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                        enabled = canAddDocument,
                        onClick = onAddTextDocument
                    )
                    if (supportsGoogleSearch) DropdownMenuItem(
                        text = { Text(if (googleSearchEnabled) "Google Search (On)" else "Google Search") },
                        leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, tint = if (googleSearchEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingIcon = if (googleSearchEnabled) { { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) } } else null,
                        enabled = canOpenTools,
                        onClick = { onToolsExpandedChange(false); onToggleGoogleSearch() }
                    )
                    if (supportsUrlContext) DropdownMenuItem(
                        text = { Text(if (urlContextEnabled) "URL Context (On)" else "URL Context") },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = if (urlContextEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingIcon = if (urlContextEnabled) { { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) } } else null,
                        enabled = canOpenTools,
                        onClick = { onToolsExpandedChange(false); onToggleUrlContext() }
                    )
                    DropdownMenuItem(
                        text = { Text("Audio to text") },
                        leadingIcon = { Icon(Icons.Rounded.AudioFile, contentDescription = null) },
                        enabled = canUseAudioToText,
                        onClick = onAudioToText
                    )
                }
            }
            Box(Modifier.weight(1f).padding(horizontal = 5.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (draft.isEmpty()) Text("Type your message...", style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canEditText,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    minLines = 1,
                    maxLines = 5
                )
            }
            val sendColor = when (chatActionMode) {
                ComposerPrimaryActionMode.STOP -> MaterialTheme.colorScheme.error
                ComposerPrimaryActionMode.SEND -> ZunoDesignTokens.CtaPrimaryContainer
                ComposerPrimaryActionMode.JUMP_TO_BOTTOM ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                ComposerPrimaryActionMode.MIC -> MaterialTheme.colorScheme.surfaceContainerHighest
                ComposerPrimaryActionMode.DISABLED -> MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val sendContentColor = when (chatActionMode) {
                ComposerPrimaryActionMode.STOP -> Color.White
                ComposerPrimaryActionMode.SEND -> ZunoDesignTokens.CtaPrimaryContent
                ComposerPrimaryActionMode.JUMP_TO_BOTTOM -> MaterialTheme.colorScheme.primary
                ComposerPrimaryActionMode.MIC -> MaterialTheme.colorScheme.primary
                ComposerPrimaryActionMode.DISABLED ->
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            }
            val sendBorder = when (chatActionMode) {
                ComposerPrimaryActionMode.MIC ->
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ComposerPrimaryActionMode.JUMP_TO_BOTTOM ->
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                else -> null
            }
            val sendEnabled = chatActionMode != ComposerPrimaryActionMode.DISABLED
            val sendClick = when (chatActionMode) {
                ComposerPrimaryActionMode.STOP, ComposerPrimaryActionMode.SEND -> onSendOrStop
                ComposerPrimaryActionMode.MIC -> onLiveVoice
                ComposerPrimaryActionMode.JUMP_TO_BOTTOM -> onJumpToBottom
                ComposerPrimaryActionMode.DISABLED -> ({})
            }
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = sendColor,
                contentColor = sendContentColor,
                border = sendBorder
            ) {
                IconButton(
                    modifier = Modifier.fillMaxSize(),
                    enabled = sendEnabled,
                    onClick = sendClick
                ) {
                    AnimatedContent(
                        targetState = when (chatActionMode) {
                            ComposerPrimaryActionMode.STOP -> "stop"
                            ComposerPrimaryActionMode.MIC -> "mic"
                            else -> "arrow"
                        },
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.82f, animationSpec = tween(150))) togetherWith
                                (fadeOut(tween(120)) + scaleOut(targetScale = 0.82f, animationSpec = tween(120)))
                        },
                        label = "chatPrimaryIcon"
                    ) { iconMode ->
                        when (iconMode) {
                            "stop" -> Icon(
                                Icons.Rounded.Stop,
                                contentDescription = "Stop response",
                                modifier = Modifier.size(20.dp),
                                tint = sendContentColor
                            )
                            "mic" -> Icon(
                                Icons.Rounded.Mic,
                                contentDescription = "Start live voice",
                                modifier = Modifier.size(20.dp),
                                tint = sendContentColor
                            )
                            else -> Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = if (chatActionMode == ComposerPrimaryActionMode.JUMP_TO_BOTTOM)
                                    "Jump to latest message" else "Send message",
                                modifier = Modifier.size(20.dp).graphicsLayer {
                                    rotationZ = chatArrowRotation
                                },
                                tint = sendContentColor
                            )
                        }
                    }
                }
            }
        }
    }
    }
}


@Composable
private fun TokenBudgetPill(
    state: PreFlightTokenState,
    canVerify: Boolean,
    onVerify: () -> Unit
) {
    val amberAccent = Color(0xFFFBBF24)
    val accentColor = when {
        state.errorMessage != null -> MaterialTheme.colorScheme.error
        state.severity == TokenBudgetSeverity.CRITICAL -> MaterialTheme.colorScheme.error
        state.severity == TokenBudgetSeverity.WARNING -> amberAccent
        else -> MaterialTheme.colorScheme.primary
    }
    val containerColor = when {
        state.errorMessage != null || state.severity == TokenBudgetSeverity.CRITICAL ->
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        state.severity == TokenBudgetSeverity.WARNING -> Color(0xFFF59E0B).copy(alpha = 0.14f)
        state.isVerified -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = when {
        state.errorMessage != null || state.severity == TokenBudgetSeverity.CRITICAL ->
            MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
        state.severity == TokenBudgetSeverity.WARNING -> amberAccent.copy(alpha = 0.55f)
        state.isVerified -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    }
    val prefix = if (state.isVerified && !state.includesLargeFileEstimate) "" else "~"
    val cueText = when {
        state.isVerifying -> "Checking"
        state.errorMessage != null -> "Retry"
        state.isVerified && state.includesLargeFileEstimate -> "Est+"
        state.isVerified -> "Exact"
        canVerify -> "Check"
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.clip(RoundedCornerShape(50))
            .clickable(enabled = canVerify && !state.isVerifying, onClick = onVerify)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                state.isVerifying -> CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = accentColor
                )
                state.errorMessage != null || state.severity == TokenBudgetSeverity.CRITICAL ->
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(14.dp), tint = accentColor)
                state.isVerified ->
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp), tint = accentColor)
                else ->
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(14.dp), tint = accentColor)
            }
            Text(
                text = "$prefix${formatCompactTokenCount(state.tokenCount)} / ${formatCompactTokenCount(state.ceilingTokens)} ${state.ceilingLabel}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (state.severity == TokenBudgetSeverity.NORMAL && state.errorMessage == null)
                    MaterialTheme.colorScheme.onSurface else accentColor,
                maxLines = 1
            )
            Box(
                Modifier.width(26.dp).height(4.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Box(
                    Modifier.fillMaxHeight()
                        .fillMaxWidth(state.usageRatio.coerceIn(0.06f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(accentColor)
                )
            }
            if (cueText != null) {
                Text(
                    text = cueText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = accentColor,
                    maxLines = 1
                )
            }
        }
    }
}


@Composable
private fun YouTubeLinkChip(count: Int, enabled: Boolean, onToggle: () -> Unit) {
    val youtubeAccent = Color(0xFFEF4444)
    val containerColor = if (enabled) youtubeAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = if (enabled) youtubeAccent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val iconTint = if (enabled) youtubeAccent else MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    val label = when {
        !enabled -> if (count == 1) "YouTube (link only)" else "YouTube ($count · link only)"
        count == 1 -> "YouTube · ~300 tok/s"
        else -> "YouTube ($count) · ~300 tok/s"
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onToggle)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp), tint = iconTint)
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = textColor, maxLines = 1)
            if (enabled) {
                Icon(Icons.Rounded.Close, contentDescription = "Send YouTube link as plain text", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WebLinkSuggestionChip(count: Int, onEnableUrlContext: () -> Unit) {
    val label = if (count == 1) "Use URL Context" else "Use URL Context ($count)"

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onEnableUrlContext)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
    }
}

@Composable
private fun SharedContentPresetStrip(
    onApplyPreset: (SharedPromptPreset) -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        ) {
            Row(
                Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Shared",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        SharedPromptPreset.entries.forEach { preset ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                ),
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onApplyPreset(preset) }
            ) {
                Text(
                    preset.label,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            ),
            modifier = Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onDismiss)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss shared quick actions",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


@Composable
private fun CompactContextPill(enabled: Boolean, onClick: () -> Unit) {
    val accent = Color(0xFFFBBF24)
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = if (enabled) 0.14f else 0.07f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (enabled) 0.5f else 0.2f)),
        modifier = Modifier.clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(14.dp),
                tint = accent.copy(alpha = if (enabled) 1f else 0.45f))
            Text("Compact", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
