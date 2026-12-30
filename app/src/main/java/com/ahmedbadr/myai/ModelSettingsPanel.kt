package com.ahmedbadr.myai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.gemini.ModelCapability
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import com.ahmedbadr.myai.ui.components.ZunoSafetyCatalog
import com.ahmedbadr.myai.ui.components.ZunoSafetyDropdown
import com.ahmedbadr.myai.ui.components.ZunoSettingDropdown
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton

internal fun maxOutputTokenOptions(
    capability: ModelCapability,
    currentValue: Int? = null
): List<Pair<String, String>> {
    val values = (listOf(2048, 4096, 8192, 16384, 32768, 65536)
        .filter { it <= capability.maxOutputTokens } +
        listOfNotNull(currentValue?.takeIf { it in 1..capability.maxOutputTokens }))
        .distinct()
        .sorted()
    return values.map { value ->
        val formatted = String.format(java.util.Locale.US, "%,d", value)
        val label = when (value) {
            ModelCapabilityRegistry.DEFAULT_MAX_OUTPUT_TOKENS -> "$formatted (Default)"
            capability.maxOutputTokens -> "$formatted (Max)"
            else -> formatted
        }
        value.toString() to label
    }
}

internal fun thinkingBudgetOptions(
    capability: ModelCapability,
    currentValue: Int? = null
): List<Pair<String, String>> {
    if (!capability.supportsThinkingBudget) return emptyList<Pair<String, String>>()
    val min = capability.thinkingBudgetMin ?: 0
    val max = capability.thinkingBudgetMax ?: return emptyList<Pair<String, String>>()
    val presets = listOf(
        0 to "Off (0 tokens)",
        2048 to "Low (2,048 tokens)",
        8192 to "Medium (8,192 tokens)",
        24576 to "High (24,576 tokens)"
    )
    return buildList {
        add("" to "Auto (Google default)")
        addAll(presets.filter { (value, _) -> value in min..max }.map { (value, label) -> value.toString() to label })
        if (currentValue != null && currentValue in min..max && presets.none { it.first == currentValue }) {
            add(currentValue.toString() to "${String.format(java.util.Locale.US, "%,d", currentValue)} tokens")
        }
    }
}

internal fun isModelSettingsDraftValid(capability: ModelCapability, thinkingLevel: String, maxOutputTokensText: String, thinkingBudgetText: String): Boolean {
    val output = maxOutputTokensText.trim().toIntOrNull() ?: return false
    return output in 1..capability.maxOutputTokens &&
        (!capability.supportsThinking || thinkingLevel in capability.thinkingLevels) &&
        (!capability.supportsThinkingBudget || thinkingBudgetText.isBlank() ||
            (thinkingBudgetText.trim().toIntOrNull()?.let { it in (capability.thinkingBudgetMin ?: 0)..(capability.thinkingBudgetMax ?: 0) } == true))
}

internal fun buildModelGenerationSettingsFromDraft(capability: ModelCapability, thinkingLevel: String, maxOutputTokensText: String, thinkingBudgetText: String, systemInstruction: String, creativity: String, safetySettings: List<ModelSafetySetting>): ModelGenerationSettings? {
    if (!isModelSettingsDraftValid(capability, thinkingLevel, maxOutputTokensText, thinkingBudgetText)) return null
    val output = maxOutputTokensText.trim().toIntOrNull() ?: return null
    val mappedTemperature = when (creativity) { "precise" -> 0.4; "creative" -> 1.5; else -> 1.0 }
    val parsedThinkingBudget = if (capability.supportsThinkingBudget) thinkingBudgetText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull() else null
    return ModelGenerationSettings(
        thinkingLevel = if (capability.supportsThinking) thinkingLevel else "",
        maxOutputTokens = output,
        thinkingBudget = parsedThinkingBudget,
        temperature = if (capability.supportsSampling) mappedTemperature else null,
        topP = capability.defaultTopP,
        topK = capability.defaultTopK,
        systemInstruction = systemInstruction,
        creativity = if (capability.supportsSampling) creativity else "balanced",
        safetySettings = if (capability.supportsSafetySettings) safetySettings else emptyList<ModelSafetySetting>()
    )
}

internal fun normalizeSafetySettingsMap(settings: List<ModelSafetySetting>): Map<String, String> = settings.filter {
    it.threshold.isNotBlank() && it.threshold != "HARM_BLOCK_THRESHOLD_UNSPECIFIED"
}.associate { it.category to it.threshold }

internal fun hasUnsavedModelSettingsChanges(capability: ModelCapability, persisted: ModelGenerationSettings, thinkingLevel: String, maxOutputTokensText: String, thinkingBudgetText: String, systemInstruction: String, creativity: String, safetySettings: List<ModelSafetySetting>): Boolean {
    val tokensChanged = maxOutputTokensText.trim() != persisted.maxOutputTokens.toString()
    val thinkingLevelChanged = capability.supportsThinking && thinkingLevel != persisted.thinkingLevel
    val thinkingBudgetChanged = capability.supportsThinkingBudget && thinkingBudgetText.trim() != (persisted.thinkingBudget?.toString().orEmpty())
    val creativityChanged = capability.supportsSampling && creativity != persisted.creativity
    val instructionChanged = capability.supportsSystemInstruction && systemInstruction != persisted.systemInstruction
    val safetyChanged = capability.supportsSafetySettings && normalizeSafetySettingsMap(safetySettings) != normalizeSafetySettingsMap(persisted.safetySettings)
    return tokensChanged || thinkingLevelChanged || thinkingBudgetChanged || creativityChanged || instructionChanged || safetyChanged
}
@Composable
internal fun SettingDropdown(label: String, value: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    ZunoSettingDropdown(label = label, value = value, options = options, onSelect = onSelect)
}

@Composable
internal fun ModelSettingsPanel(
    capability: ModelCapability,
    thinkingLevel: String,
    onThinkingLevelChange: (String) -> Unit,
    maxOutputTokens: String,
    systemInstruction: String,
    onSystemInstructionChange: (String) -> Unit,
    creativity: String,
    onCreativityChange: (String) -> Unit,
    safetySettings: List<ModelSafetySetting>,
    onSafetySettingsChange: (List<ModelSafetySetting>) -> Unit,
    errorMessage: String?,
    onSave: (ModelGenerationSettings) -> Unit,
    onDismissError: (() -> Unit)? = null,
    onMaxOutputTokensChange: (String) -> Unit = {},
    thinkingBudget: String = "",
    onThinkingBudgetChange: (String) -> Unit = {},
    onResetToDefaults: (() -> Unit)? = null,
    hasUnsavedChanges: Boolean = true
) {
    val output = maxOutputTokens.trim().toIntOrNull() ?: ModelCapabilityRegistry.DEFAULT_MAX_OUTPUT_TOKENS
    val safetyMap = safetySettings.associate { it.category to it.threshold }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showInstructionEditor by remember { mutableStateOf(false) }
    ZunoSettingsCard {
        ZunoSectionHeader(icon = Icons.Rounded.Tune, title = "Generation settings", subtitle = capability.displayName)
        capability.availabilityNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (capability.supportsThinking) {
            SettingDropdown("Thinking level", thinkingLevel, capability.thinkingLevels.map { it to it.replaceFirstChar(Char::uppercase) }, onThinkingLevelChange)
        } else if (capability.supportsThinkingBudget) {
            val budgetValue = thinkingBudget.trim()
            val selectedBudget = budgetValue.takeIf {
                it.toIntOrNull()?.let { value ->
                    value in (capability.thinkingBudgetMin ?: 0)..(capability.thinkingBudgetMax ?: 0)
                } == true
            }.orEmpty()
            SettingDropdown(
                "Thinking budget",
                selectedBudget,
                thinkingBudgetOptions(capability, budgetValue.toIntOrNull()),
                onThinkingBudgetChange
            )
            Text(
                "Controls how many reasoning tokens ${capability.displayName} may use. Auto lets Google decide.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text("Thinking: Google default for this model", style = MaterialTheme.typography.bodySmall)
        }
        SettingDropdown("Max output tokens", output.toString(), maxOutputTokenOptions(capability, output), onMaxOutputTokensChange)
        Text(
            "Higher limits help prevent long or reasoning replies from cutting off (MAX_TOKENS).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (capability.supportsSampling) {
            SettingDropdown("Creativity", creativity, listOf("precise" to "Precise", "balanced" to "Balanced", "creative" to "Creative"), onCreativityChange)
            Text("Creativity maps to the sampling control supported by this model.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text("Creativity: managed automatically by Google for this model.", style = MaterialTheme.typography.bodySmall)
        if (capability.supportsSystemInstruction) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("System Instruction", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { showInstructionEditor = true }) {
                    Icon(Icons.Rounded.OpenInFull, contentDescription = "Expand system instruction editor", modifier = Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = systemInstruction, onValueChange = onSystemInstructionChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Set the assistant's role, tone, and behavior") },
                supportingText = { Text("${systemInstruction.length} chars") },
                minLines = 3, maxLines = 7,
                shape = RoundedCornerShape(14.dp),
                colors = zunoOutlinedTextFieldColors()
            )
        }
        if (capability.supportsSafetySettings) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Safety Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Text("Choose a filtering threshold independently for each category. Google's core safety protections remain active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ZunoSafetyCatalog.categories.forEach { category ->
                ZunoSafetyDropdown(
                    label = category.label,
                    selectedThresholdKey = safetyMap[category.key] ?: "HARM_BLOCK_THRESHOLD_UNSPECIFIED",
                    onSelectThreshold = { selected ->
                        val updated = safetyMap.toMutableMap()
                        if (selected == "HARM_BLOCK_THRESHOLD_UNSPECIFIED") updated.remove(category.key) else updated[category.key] = selected
                        onSafetySettingsChange(updated.map { (key, threshold) -> ModelSafetySetting(key, threshold) })
                    }
                )
            }
            Text("Less restrictive settings may be subject to Google review or project restrictions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text("Custom Gemini safety filters are not exposed for this model.", style = MaterialTheme.typography.bodySmall)
        errorMessage?.let { ZunoStatusBanner(message = it, tone = ZunoBannerTone.ERROR, onDismiss = onDismissError) }
        ZunoPrimaryButton(
            text = "Save model settings",
            modifier = Modifier.fillMaxWidth(),
            enabled = hasUnsavedChanges && isModelSettingsDraftValid(capability, thinkingLevel, maxOutputTokens, thinkingBudget),
            onClick = {
                buildModelGenerationSettingsFromDraft(capability, thinkingLevel, maxOutputTokens, thinkingBudget, systemInstruction, creativity, safetySettings)?.let(onSave)
            },
            icon = Icons.Rounded.Save
        )
        if (onResetToDefaults != null) {
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { showResetConfirmDialog = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset model to defaults")
            }
        }
    }

    if (showResetConfirmDialog && onResetToDefaults != null) {
        ZunoAlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = "Reset model to defaults?",
            icon = Icons.Rounded.RestartAlt,
            isDestructive = true,
            text = { Text("Thinking, token limits, safety settings, and any System Instruction for ${capability.displayName} will be restored to defaults.") },
            confirmButton = {
                ZunoDialogDestructiveButton("Reset") {
                    showResetConfirmDialog = false
                    onResetToDefaults.invoke()
                }
            },
            dismissButton = { ZunoDialogCancelButton { showResetConfirmDialog = false } }
        )
    }

    if (showInstructionEditor && capability.supportsSystemInstruction) {
        Dialog(onDismissRequest = { showInstructionEditor = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            ZunoSettingsCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("System Instruction", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(capability.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = systemInstruction,
                    onValueChange = onSystemInstructionChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                    minLines = 8,
                    maxLines = 16,
                    supportingText = { Text("${systemInstruction.length} chars") },
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                ZunoPrimaryButton(text = "Done", onClick = { showInstructionEditor = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
