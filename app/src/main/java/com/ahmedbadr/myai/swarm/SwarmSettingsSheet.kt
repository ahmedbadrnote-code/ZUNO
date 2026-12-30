package com.ahmedbadr.myai.swarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.ui.components.ZunoCard
import com.ahmedbadr.myai.ui.components.ZunoSectionHeader
import com.ahmedbadr.myai.ui.components.ZunoGroupedModelSettingDropdown
import com.ahmedbadr.myai.ui.components.ZunoSafetyCatalog
import com.ahmedbadr.myai.ui.components.ZunoSafetyDropdown
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoSelectablePill
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens
internal data class SwarmPresetVisuals(
    val preset: SwarmPreset,
    val label: String,
    val icon: ImageVector,
    val accentColor: Color,
    val autoPolicyCaption: String
)

internal val SWARM_PRESET_DISPLAY_ORDER = listOf(
    SwarmPreset.BALANCED,
    SwarmPreset.TURBO,
    SwarmPreset.GOD_MODE
)

internal fun swarmPresetVisuals(preset: SwarmPreset): SwarmPresetVisuals = when (preset) {
    SwarmPreset.BALANCED -> SwarmPresetVisuals(
        preset, "Balanced", Icons.Rounded.Balance, Color(0xFF60A5FA),
        "Auto: Low worker / Medium judge thinking · Balanced Judge model · standard depth."
    )
    SwarmPreset.TURBO -> SwarmPresetVisuals(
        preset, "Turbo", Icons.Rounded.Bolt, Color(0xFF34D399),
        "Auto: Low worker & judge thinking · Workhorse Judge model · fastest runs."
    )
    SwarmPreset.GOD_MODE -> SwarmPresetVisuals(
        preset, "God Mode", Icons.Rounded.LocalFireDepartment, Color(0xFFF59E0B),
        "Auto: Medium worker / xHigh judge thinking · Heavyweight Judge · max depth."
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwarmSettingsSheet(
    config: SwarmConfig,
    customSafetySettings: List<ModelSafetySetting>,
    availableModels: List<SwarmModelDescriptor>,
    activeChatModelId: String,
    readyKeysCount: Int,
    onUpdateConfig: (SwarmConfig) -> Unit,
    onUpdateCustomSafetySettings: (List<ModelSafetySetting>) -> Unit,
    onResetDefaults: () -> Unit,
    onOpenApiPoolSettings: () -> Unit,
    onDismiss: () -> Unit,
    onToggleBackgroundRunService: ((Boolean) -> Unit)? = null
) {
    val resolved = resolveSwarmModels(config, availableModels, activeChatModelId)
    val effectiveWorkerDescriptor = availableModels.firstOrNull { it.id == resolved.nonSearchWorkerModelId }
    val effectiveWorkerDescriptors = listOfNotNull(effectiveWorkerDescriptor)
    val judgeDescriptor = availableModels.firstOrNull { it.id == resolved.judgeModelId }
    val workerDisplayName = effectiveWorkerDescriptor?.displayName
        ?: ModelCapabilityRegistry.find(resolved.nonSearchWorkerModelId)?.displayName
        ?: resolved.nonSearchWorkerModelId
    val judgeDisplayName = judgeDescriptor?.displayName
        ?: ModelCapabilityRegistry.find(resolved.judgeModelId)?.displayName
        ?: resolved.judgeModelId
    val workerThinkingSupported = effectiveWorkerDescriptors.any {
        it.thinkingLevels.isNotEmpty() || it.thinkingBudgetMin != null
    }
    val workerSupportsXHigh = effectiveWorkerDescriptors.any {
        it.thinkingLevels.any { level -> level.equals("xhigh", true) } || it.thinkingBudgetMin != null
    }
    val judgeThinkingSupported = judgeDescriptor?.let {
        it.thinkingLevels.isNotEmpty() || it.thinkingBudgetMin != null
    } == true
    val judgeSupportsXHigh = judgeDescriptor?.let {
        it.thinkingLevels.any { level -> level.equals("xhigh", true) } || it.thinkingBudgetMin != null
    } == true
    val safetyMap = remember(customSafetySettings) { customSafetySettings.associate { it.category to it.threshold } }
    var showResetConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(modifier = Modifier.fillMaxWidth().imePadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Agent Swarm Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val badgeColor = if (readyKeysCount > 0) Color(0xFF34D399) else MaterialTheme.colorScheme.error
                    Surface(shape = ZunoDesignTokens.PillShape, color = badgeColor.copy(alpha = 0.14f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.layout.Box(Modifier.size(6.dp).clip(CircleShape).background(badgeColor))
                            Text("$readyKeysCount keys ready", style = MaterialTheme.typography.labelSmall, color = badgeColor)
                        }
                    }
                }
                TextButton(onClick = onOpenApiPoolSettings, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 5.dp)) {
                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("API Keys & Pool", maxLines = 1)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
            }

            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SettingsSection("Quick Presets", Icons.Rounded.AutoAwesome) {
                    SwarmPillStrip {
                        SWARM_PRESET_DISPLAY_ORDER.forEach { preset ->
                            val visuals = swarmPresetVisuals(preset)
                            Surface(
                                modifier = Modifier.clip(ZunoDesignTokens.PillShape).clickable {
                                    onUpdateConfig(config.copy(preset = preset))
                                },
                                shape = ZunoDesignTokens.PillShape,
                                color = if (config.preset == preset) visuals.accentColor.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, if (config.preset == preset) visuals.accentColor
                                    else MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(visuals.icon, contentDescription = null, modifier = Modifier.size(16.dp),
                                        tint = if (config.preset == preset) visuals.accentColor else visuals.accentColor.copy(alpha = 0.8f))
                                    Text(visuals.label, style = MaterialTheme.typography.labelLarge,
                                        color = if (config.preset == preset) visuals.accentColor else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Text(swarmPresetVisuals(config.preset).autoPolicyCaption,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                SettingsSection("Models & Thinking", Icons.Rounded.Psychology) {
                    ZunoGroupedModelSettingDropdown(
                        label = "Worker Model",
                        selectedModelId = config.workerModelOverrideId.orEmpty(),
                        models = availableModels.map { it.id to it.displayName },
                        topOption = "" to "Auto (Workhorse)",
                        onSelectModel = { onUpdateConfig(config.copy(workerModelOverrideId = it.takeIf(String::isNotBlank))) }
                    )
                    if (config.workerModelOverrideId == null) {
                        Text("Auto: $workerDisplayName (Workhorse)", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (workerThinkingSupported) {
                        Text("Worker Thinking", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        ThinkingTierStrip(config.workerThinkingTier, workerSupportsXHigh) {
                            onUpdateConfig(config.copy(workerThinkingTier = it))
                        }
                    } else {
                        Text("Thinking controls are not supported by this model.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.06f))
                    ZunoGroupedModelSettingDropdown(
                        label = "Judge Model",
                        selectedModelId = config.judgeModelOverrideId.orEmpty(),
                        models = availableModels.map { it.id to it.displayName },
                        topOption = "" to "Auto (Preset)",
                        onSelectModel = { onUpdateConfig(config.copy(judgeModelOverrideId = it.takeIf(String::isNotBlank))) }
                    )
                    if (config.judgeModelOverrideId == null) {
                        Text("Auto: $judgeDisplayName", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (judgeThinkingSupported) {
                        Text("Judge Thinking", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        ThinkingTierStrip(config.judgeThinkingTier, judgeSupportsXHigh) {
                            onUpdateConfig(config.copy(judgeThinkingTier = it))
                        }
                    } else {
                        Text("Thinking controls are not supported by this model.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                SettingsSection("Parallelism & Quota Guardrails", Icons.Rounded.Hub) {
                    Text("Max Parallel Lanes", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    SwarmPillStrip {
                        SwarmPill("Auto", config.manualConcurrencyCap == null) {
                            onUpdateConfig(config.copy(manualConcurrencyCap = null))
                        }
                        (1..6).forEach { count ->
                            SwarmPill(count.toString(), config.manualConcurrencyCap == count) {
                                onUpdateConfig(config.copy(manualConcurrencyCap = count))
                            }
                        }
                    }
                    Text("Call Budget per Run", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    SwarmPillStrip {
                        listOf(6 to "Light (6)", 12 to "Standard (12)", 20 to "Beast (20)").forEach { (calls, label) ->
                            SwarmPill(label, config.maxCallsPerRun == calls) {
                                onUpdateConfig(config.copy(maxCallsPerRun = calls))
                            }
                        }
                    }
                    Text("Chat Quota Reserve (15%)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    SwarmPillStrip {
                        SwarmPill("Soft (Recommended)", config.reserveMode == SwarmReserveMode.SOFT) {
                            onUpdateConfig(config.copy(reserveMode = SwarmReserveMode.SOFT, reserveFraction = 0.15))
                        }
                        SwarmPill("Strict (Lock 15%)", config.reserveMode == SwarmReserveMode.STRICT) {
                            onUpdateConfig(config.copy(reserveMode = SwarmReserveMode.STRICT, reserveFraction = 0.15))
                        }
                    }
                    Text(
                        if (config.reserveMode == SwarmReserveMode.SOFT) "Prefer preserving 15% for Chat; Swarm may borrow it when needed."
                        else "Keep 15% of available quota locked for Chat during Swarm runs.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.06f))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Adaptive Turbo Hedge", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Race slow lanes on spare keys outside Chat Reserve; cancels the slower request immediately.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.turboHedgeEnabled,
                            onCheckedChange = { onUpdateConfig(config.copy(turboHedgeEnabled = it)) })
                    }
                }

                SettingsSection("Judge Output Style · Kitchen vs Dining Room", Icons.Rounded.EditNote) {
                    SwarmPillStrip {
                        SwarmPill("Clean Neutral", config.judgeStyleMode == SwarmJudgeStyleMode.CLEAN_NEUTRAL) {
                            onUpdateConfig(config.copy(judgeStyleMode = SwarmJudgeStyleMode.CLEAN_NEUTRAL))
                        }
                        SwarmPill("Custom Agent", config.judgeStyleMode == SwarmJudgeStyleMode.CUSTOM_AGENT) {
                            onUpdateConfig(config.copy(judgeStyleMode = SwarmJudgeStyleMode.CUSTOM_AGENT))
                        }
                        SwarmPill("Borrow Chat Style", config.judgeStyleMode == SwarmJudgeStyleMode.BORROW_CHAT_STYLE) {
                            onUpdateConfig(config.copy(judgeStyleMode = SwarmJudgeStyleMode.BORROW_CHAT_STYLE))
                        }
                    }
                    Text("Workers always run in an isolated clean room without chat system prompts.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (config.judgeStyleMode == SwarmJudgeStyleMode.CUSTOM_AGENT) {
                        OutlinedTextField(
                            value = config.customJudgeInstruction,
                            onValueChange = { onUpdateConfig(config.copy(customJudgeInstruction = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Custom Judge Instruction") },
                            minLines = 3, maxLines = 7, shape = RoundedCornerShape(14.dp)
                        )
                    }
                }

                SettingsSection("Safety Settings", Icons.Rounded.Shield) {
                    Text("Safety Mode", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    SwarmPillStrip {
                        SwarmPill("Match Chat Safety", config.safetyMode == SwarmSafetyMode.MATCH_CHAT) {
                            onUpdateConfig(config.copy(safetyMode = SwarmSafetyMode.MATCH_CHAT))
                        }
                        SwarmPill("Custom Agent Safety", config.safetyMode == SwarmSafetyMode.CUSTOM) {
                            onUpdateConfig(config.copy(safetyMode = SwarmSafetyMode.CUSTOM))
                        }
                    }
                    if (config.safetyMode == SwarmSafetyMode.CUSTOM) {
                        ZunoSafetyCatalog.categories.forEach { category ->
                            ZunoSafetyDropdown(
                                label = category.label,
                                selectedThresholdKey = safetyMap[category.key] ?: "HARM_BLOCK_THRESHOLD_UNSPECIFIED",
                                onSelectThreshold = { selected ->
                                    val updated = safetyMap.toMutableMap()
                                    if (selected == "HARM_BLOCK_THRESHOLD_UNSPECIFIED") updated.remove(category.key)
                                    else updated[category.key] = selected
                                    onUpdateCustomSafetySettings(updated.map { (key, threshold) -> ModelSafetySetting(key, threshold) })
                                }
                            )
                        }
                        Text("Less restrictive settings may be subject to Google review or project restrictions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                SettingsSection("Workflow", Icons.Rounded.AltRoute) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Review Plan Before Launch", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Pause Deep Analysis after Wave 1 to edit, trim, or add angles before workers run.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.requirePlanApproval,
                            onCheckedChange = { onUpdateConfig(config.copy(requirePlanApproval = it)) })
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.06f))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("One-Shot Mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Return to Chat automatically after each Swarm run",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.oneShotReturnToChat,
                            onCheckedChange = { onUpdateConfig(config.copy(oneShotReturnToChat = it)) })
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.06f))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Background Swarm Run", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Keep long runs alive with a live progress notification and Stop action when switching apps or locking the screen.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = config.backgroundRunServiceEnabled,
                            onCheckedChange = { enabled ->
                                if (onToggleBackgroundRunService != null) onToggleBackgroundRunService(enabled)
                                else onUpdateConfig(config.copy(backgroundRunServiceEnabled = enabled))
                            })
                    }
                }
            }

            HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Changes save automatically", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { showResetConfirm = true }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset Defaults")
                        }
                        ZunoPrimaryButton(text = "Done", onClick = onDismiss)
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        com.ahmedbadr.myai.ZunoAlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = "Reset Agent Swarm defaults?",
            icon = Icons.Rounded.RestartAlt,
            isDestructive = true,
            text = { Text("Presets, overrides, and custom Agent safety settings will revert to defaults.") },
            confirmButton = {
                com.ahmedbadr.myai.ZunoDialogDestructiveButton("Reset") {
                    showResetConfirm = false
                    onResetDefaults()
                }
            },
            dismissButton = { com.ahmedbadr.myai.ZunoDialogCancelButton { showResetConfirm = false } }
        )
    }
}

@Composable
internal fun SettingsSection(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    ZunoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalSpacing = 12.dp,
        content = {
            ZunoSectionHeader(icon = icon, title = title)
            content(this)
        }
    )
}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    SettingsSection(title, Icons.Rounded.AutoAwesome, content)
}

@Composable
internal fun SwarmPillStrip(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content(this) }
}

@Composable
internal fun SwarmPill(label: String, selected: Boolean, onClick: () -> Unit) {
    ZunoSelectablePill(label = label, selected = selected, onClick = onClick)
}

@Composable
internal fun ThinkingTierStrip(
    selected: SwarmThinkingTier,
    supportsXHigh: Boolean,
    onSelect: (SwarmThinkingTier) -> Unit
) {
    SwarmPillStrip {
        listOfNotNull(
            SwarmThinkingTier.AUTO,
            SwarmThinkingTier.LOW,
            SwarmThinkingTier.MEDIUM,
            SwarmThinkingTier.HIGH,
            SwarmThinkingTier.XHIGH.takeIf { supportsXHigh }
        ).forEach { tier ->
            SwarmPill(
                when (tier) {
                    SwarmThinkingTier.AUTO -> "Auto"
                    SwarmThinkingTier.LOW -> "Low"
                    SwarmThinkingTier.MEDIUM -> "Medium"
                    SwarmThinkingTier.HIGH -> "High"
                    SwarmThinkingTier.XHIGH -> "XHigh"
                },
                selected == tier
            ) { onSelect(tier) }
        }
    }
}

@Composable
internal fun WarningPill(message: String) {
    Surface(
        color = Color(0xFF332400),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color(0xFFFFB74D).copy(alpha = 0.55f))
    ) {
        Text(message, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFCC80),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
