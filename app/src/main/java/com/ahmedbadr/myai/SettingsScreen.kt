package com.ahmedbadr.myai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.local.entity.MemoryEntity
import com.ahmedbadr.myai.ui.MemoryManagerPanel
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import com.ahmedbadr.myai.gemini.ApiPoolAccountStatus
import com.ahmedbadr.myai.gemini.GeminiTtsClient
import com.ahmedbadr.myai.ui.components.ZunoCard
import com.ahmedbadr.myai.ui.components.ZunoPrimaryButton
import com.ahmedbadr.myai.ui.components.ZunoSelectablePill
import com.ahmedbadr.myai.ui.theme.ZunoDesignTokens
import com.ahmedbadr.myai.ui.components.ZunoElevatedDropdownMenu

@Composable
internal fun ZunoSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    ZunoCard(modifier = modifier.fillMaxWidth(), content = content)
}

@Composable
internal fun ZunoSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    com.ahmedbadr.myai.ui.components.ZunoSectionHeader(
        icon = icon,
        title = title,
        subtitle = subtitle,
        trailing = trailing
    )
}

@Composable
internal fun zunoSwitchColors(): SwitchColors =
    SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        disabledUncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )

internal enum class SettingsTab(val label: String) {
    API_QUOTA("API & Quota"),
    MODEL_SAFETY("Model & Safety"),
    APP_MEMORY("App & Memory")
}

@Composable
internal fun SettingsScreen(
    modifier: Modifier,
    accounts: List<ApiAccountEntity>,
    selectedAccountId: String?,
    smartApiPoolEnabled: Boolean,
    poolHealthAccounts: List<PoolAccountHealthUi>,
    poolHealthNowMillis: Long,
    poolUsageSummary: PoolAggregateUsageSummary?,
    onResetAccountCooldowns: (String) -> Unit,
    modelSettingsErrorText: String?,
    onSmartApiPoolEnabledChange: (Boolean) -> Unit,
    onAccountSelected: (String) -> Unit,
    onAddAccount: () -> Unit,
    onUpdateAccountKey: () -> Unit,
    onDeleteAccount: () -> Unit,
    capability: com.ahmedbadr.myai.gemini.ModelCapability,
    usageSnapshot: ModelUsageSnapshot?,
    thinkingLevel: String,
    onThinkingLevelChange: (String) -> Unit,
    maxOutputTokens: String,
    onMaxOutputTokensChange: (String) -> Unit,
    temperature: String,
    onTemperatureChange: (String) -> Unit,
    topP: String,
    onTopPChange: (String) -> Unit,
    topK: String,
    onTopKChange: (String) -> Unit,
    systemInstruction: String,
    onSystemInstructionChange: (String) -> Unit,
    stopSequences: String,
    onStopSequencesChange: (String) -> Unit,
    seed: String,
    onSeedChange: (String) -> Unit,
    presencePenalty: String,
    onPresencePenaltyChange: (String) -> Unit,
    frequencyPenalty: String,
    onFrequencyPenaltyChange: (String) -> Unit,
    thinkingBudget: String,
    onThinkingBudgetChange: (String) -> Unit,
    creativity: String,
    onCreativityChange: (String) -> Unit,
    safetySettings: List<com.ahmedbadr.myai.gemini.ModelSafetySetting>,
    onSafetySettingsChange: (List<com.ahmedbadr.myai.gemini.ModelSafetySetting>) -> Unit,
    onSaveModelSettings: (ModelGenerationSettings) -> Unit,
    onBack: () -> Unit,
    isBusy: Boolean,
    memories: List<MemoryEntity>,
    memoryEnabled: Boolean,
    onMemoryEnabledChange: (Boolean) -> Unit,
    suggestionsEnabled: Boolean,
    onSuggestionsEnabledChange: (Boolean) -> Unit,
    memoryStatus: String?,
    onAddMemory: (String, String) -> Unit,
    onUpdateMemory: (String, String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onAcceptMemory: (String) -> Unit,
    onRejectMemory: (String) -> Unit,
    onClearMemories: () -> Unit,
    compactUserMessages: Boolean = true,
    onCompactUserMessagesChange: (Boolean) -> Unit = {},
    onDismissModelSettingsError: (() -> Unit)? = null,
    onResetModelSettings: (() -> Unit)? = null,
    ttsVoice: String = GeminiTtsClient.DEFAULT_VOICE,
    onTtsVoiceChange: (String) -> Unit = {},
    privacyNoticesSuppressed: Boolean = false,
    onRestorePrivacyNotices: () -> Unit = {},
    onResetAllAccountCooldowns: (() -> Unit)? = null,
    initialTab: SettingsTab = SettingsTab.API_QUOTA,
    hasUnsavedModelChanges: Boolean = false,
    isTtsPreviewLoading: Boolean = false,
    isTtsPreviewPlaying: Boolean = false,
    canPreviewTtsVoice: Boolean = false,
    onToggleTtsVoicePreview: () -> Unit = {},
    ttsPreviewError: String? = null,
    autoCompactEnabled: Boolean = true,
    onAutoCompactEnabledChange: (Boolean) -> Unit = {},
    contextWorkingCeiling: Int = DEFAULT_CONTEXT_WORKING_CEILING,
    onContextWorkingCeilingChange: (Int) -> Unit = {}
) {
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var accountButtonWidthPx by remember { mutableIntStateOf(0) }
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    LaunchedEffect(initialTab) { selectedTab = initialTab }
    val apiTabScroll = rememberScrollState()
    val modelTabScroll = rememberScrollState()
    val appTabScroll = rememberScrollState()
    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }

    Column(modifier = modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to chat", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            Column(Modifier.weight(1f)) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text("Manage API accounts & model behavior", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(Modifier.fillMaxWidth().padding(horizontal = 2.dp), shape = com.ahmedbadr.myai.ui.theme.ZunoDesignTokens.PillShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))) {
            Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsTab.entries.forEach { tab ->
                    val active = selectedTab == tab
                    Surface(Modifier.weight(1f).clickable { selectedTab = tab },
                        shape = com.ahmedbadr.myai.ui.theme.ZunoDesignTokens.PillShape,
                        color = if (active) com.ahmedbadr.myai.ui.theme.ZunoDesignTokens.CtaPrimaryContainer else Color.Transparent) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (tab == SettingsTab.MODEL_SAFETY && hasUnsavedModelChanges) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFF59E0B)))
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(tab.label, style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Crossfade(targetState = selectedTab, label = "settingsTab") { tab ->
                when (tab) {
                    SettingsTab.API_QUOTA -> Column(Modifier.fillMaxSize().verticalScroll(apiTabScroll).padding(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ZunoSettingsCard {
            ZunoSectionHeader(
                icon = Icons.Rounded.Autorenew,
                title = "Smart API Pool",
                subtitle = if (smartApiPoolEnabled) "Automatically rotates eligible accounts per request." else "Uses the manually selected API account.",
                trailing = { Switch(checked = smartApiPoolEnabled, onCheckedChange = onSmartApiPoolEnabledChange, colors = zunoSwitchColors()) }
            )
        }

        ZunoSettingsCard {
            ZunoSectionHeader(icon = Icons.Rounded.Key, title = "API Accounts")
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (selectedAccount != null) Color(0xFF34D399) else MaterialTheme.colorScheme.error))
                    Text(
                        selectedAccount?.let { "Selected: ${it.accountLabel} · ${it.projectLabel}" } ?: "No API account selected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth().onSizeChanged { accountButtonWidthPx = it.width },
                        enabled = accounts.isNotEmpty() && !isBusy,
                        onClick = { accountMenuExpanded = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                    ) {
                        Text("Choose account", maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ZunoElevatedDropdownMenu(
                        expanded = accountMenuExpanded,
                        onDismissRequest = { accountMenuExpanded = false },
                        modifier = Modifier.then(if (accountButtonWidthPx > 0) Modifier.width(with(LocalDensity.current) {
                            accountButtonWidthPx.toDp()
                        }) else Modifier).heightIn(max = 320.dp)
                    ) {
                        accounts.forEach { account ->
                            val isSelected = account.id == selectedAccountId
                            val label = buildString {
                                append(account.accountLabel)
                                if (account.projectLabel.isNotBlank()) { append(" · "); append(account.projectLabel) }
                                if (account.isDefault) append(" (Default)")
                            }
                            DropdownMenuItem(
                                text = { Text(label, color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                                trailingIcon = if (isSelected) ({
                                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }) else null,
                                onClick = { onAccountSelected(account.id); accountMenuExpanded = false }
                            )
                        }
                    }
                }
                ZunoPrimaryButton(
                    text = "Add Account",
                    onClick = onAddAccount,
                    modifier = Modifier,
                    enabled = !isBusy,
                    icon = Icons.Rounded.Add
                )
            }
            if (selectedAccountId != null) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy,
                    onClick = onUpdateAccountKey,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Update selected API key")
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy,
                    onClick = onDeleteAccount,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = if (!isBusy) 0.55f else 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f), contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete selected API account")
                }
            }
        }

        ModelUsagePanel(
            capability = capability,
            snapshot = usageSnapshot,
            hasAccount = selectedAccountId != null,
            selectedAccountLabel = selectedAccount?.let { "${it.accountLabel} · ${it.projectLabel}" },
            smartApiPoolEnabled = smartApiPoolEnabled,
            poolSummary = poolUsageSummary
        )

        if (smartApiPoolEnabled && poolHealthAccounts.isNotEmpty()) {
            val overview = remember(poolHealthAccounts) { summarizePoolHealth(poolHealthAccounts) }
            val isLargePool = poolHealthAccounts.size > POOL_HEALTH_AUTO_COLLAPSE_THRESHOLD
            var accountsSectionExpanded by remember(isLargePool) { mutableStateOf(!isLargePool) }
            var selectedFilter by remember { mutableStateOf(PoolHealthFilter.ALL) }
            var expandedAccountIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            val visibleAccounts = remember(poolHealthAccounts, selectedFilter) {
                filterPoolHealthAccounts(poolHealthAccounts, selectedFilter)
            }

            ZunoSettingsCard {
                ZunoSectionHeader(
                    icon = Icons.Rounded.MonitorHeart,
                    title = "API Pool Health",
                    subtitle = "Tracked separately per account and model."
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PoolSummaryPill("Total", overview.totalAccounts, MaterialTheme.colorScheme.primary)
                    PoolSummaryPill("Ready", overview.readyAccounts, Color(0xFF34D399))
                    PoolSummaryPill("Cooldown", overview.cooldownAccounts, Color(0xFFFBBF24))
                    PoolSummaryPill("Error", overview.errorAccounts, MaterialTheme.colorScheme.error)
                }
                if (overview.resettableAccounts > 0 && onResetAllAccountCooldowns != null) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy,
                        onClick = onResetAllAccountCooldowns,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset all cooldowns (${overview.resettableAccounts})")
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        accountsSectionExpanded = !accountsSectionExpanded
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (accountsSectionExpanded) "Hide account details (${overview.totalAccounts})"
                            else "Show account details (${overview.totalAccounts})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            if (accountsSectionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (accountsSectionExpanded) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PoolFilterChip("All (${overview.totalAccounts})", selectedFilter == PoolHealthFilter.ALL) {
                            selectedFilter = PoolHealthFilter.ALL
                        }
                        PoolFilterChip(
                            "Issues (${overview.cooldownAccounts + overview.errorAccounts})",
                            selectedFilter == PoolHealthFilter.ISSUES_ONLY
                        ) { selectedFilter = PoolHealthFilter.ISSUES_ONLY }
                        PoolFilterChip("Ready (${overview.readyAccounts})", selectedFilter == PoolHealthFilter.READY_ONLY) {
                            selectedFilter = PoolHealthFilter.READY_ONLY
                        }
                    }
                    if (visibleAccounts.isEmpty()) {
                        Text(
                            "No accounts match this filter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    visibleAccounts.forEach { account ->
                        val accountAccentColor = when (account.severity) {
                            PoolAccountSeverity.READY -> Color(0xFF34D399)
                            PoolAccountSeverity.COOLDOWN -> Color(0xFFFBBF24)
                            PoolAccountSeverity.ERROR -> MaterialTheme.colorScheme.error
                        }
                        val accountSeverityLabel = when (account.severity) {
                            PoolAccountSeverity.READY -> "Ready"
                            PoolAccountSeverity.COOLDOWN -> "Cooldown"
                            PoolAccountSeverity.ERROR -> "Error"
                        }
                        val showModelRows = !isLargePool || account.accountId in expandedAccountIds
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    Modifier.fillMaxWidth().then(
                                        if (isLargePool) Modifier.clickable {
                                            expandedAccountIds = if (account.accountId in expandedAccountIds) {
                                                expandedAccountIds - account.accountId
                                            } else {
                                                expandedAccountIds + account.accountId
                                            }
                                        } else Modifier
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(8.dp).clip(CircleShape).background(accountAccentColor)
                                    )
                                    Text(
                                        "${account.accountLabel} · ${account.projectLabel}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!showModelRows) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = accountAccentColor.copy(alpha = 0.14f)
                                        ) {
                                            Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Box(Modifier.size(6.dp).clip(CircleShape).background(accountAccentColor))
                                                Text(accountSeverityLabel, style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold, color = accountAccentColor)
                                            }
                                        }
                                    }
                                    if (account.hasActiveCooldown) {
                                        TextButton(
                                            enabled = !isBusy,
                                            onClick = { onResetAccountCooldowns(account.accountId) }
                                        ) { Text("Reset cooldowns") }
                                    }
                                    if (isLargePool) {
                                        Icon(
                                            if (showModelRows) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = if (showModelRows) "Hide model details" else "Show model details",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (showModelRows) {
                                    account.rows.forEachIndexed { index, row ->
                                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                                        val statusText = formatPoolStatusLabel(row.health, poolHealthNowMillis)
                                        val statusColor = when (row.health.state) {
                                            ApiPoolAccountStatus.READY -> Color(0xFF34D399)
                                            ApiPoolAccountStatus.RATE_LIMITED, ApiPoolAccountStatus.COOLING_DOWN -> Color(0xFFFBBF24)
                                            ApiPoolAccountStatus.INVALID_KEY, ApiPoolAccountStatus.DAILY_QUOTA_EXCEEDED -> MaterialTheme.colorScheme.error
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(row.modelLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                                Surface(shape = RoundedCornerShape(50), color = statusColor.copy(alpha = 0.14f)) {
                                                    Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                                                        Text(statusText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = statusColor)
                                                    }
                                                }
                                            }
                                            val lastHttpSuffix = if (row.health.state == ApiPoolAccountStatus.READY && row.health.lastHttpStatus > 0 && row.health.lastHttpStatus != 200) " · Last HTTP ${row.health.lastHttpStatus}" else ""
                                            Text(
                                                buildAnnotatedString {
                                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                                        append("Today: ${row.usage.requestsToday} · 1m: ${row.usage.requestsLastMinute} · OK: ${row.health.successes} · ")
                                                    }
                                                    withStyle(SpanStyle(
                                                        color = if (row.health.failures > 0) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontWeight = if (row.health.failures > 0) FontWeight.SemiBold else FontWeight.Normal
                                                    )) { append("Fail: ${row.health.failures}") }
                                                    if (lastHttpSuffix.isNotEmpty()) {
                                                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" · ") }
                                                        withStyle(SpanStyle(color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)) {
                                                            append("Last HTTP ${row.health.lastHttpStatus}")
                                                        }
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelSmall
                                            )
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
                    SettingsTab.MODEL_SAFETY -> Column(Modifier.fillMaxSize().verticalScroll(modelTabScroll).padding(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ModelSettingsPanel(
            capability = capability,
            thinkingLevel = thinkingLevel,
            onThinkingLevelChange = onThinkingLevelChange,
            maxOutputTokens = maxOutputTokens,
            systemInstruction = systemInstruction,
            onSystemInstructionChange = onSystemInstructionChange,
            creativity = creativity,
            onCreativityChange = onCreativityChange,
            safetySettings = safetySettings,
            onSafetySettingsChange = onSafetySettingsChange,
            errorMessage = modelSettingsErrorText,
            onSave = onSaveModelSettings,
            onDismissError = onDismissModelSettingsError,
            onMaxOutputTokensChange = onMaxOutputTokensChange,
            thinkingBudget = thinkingBudget,
            onThinkingBudgetChange = onThinkingBudgetChange,
            onResetToDefaults = onResetModelSettings,
            hasUnsavedChanges = hasUnsavedModelChanges
        )
    }
                    SettingsTab.APP_MEMORY -> Column(Modifier.fillMaxSize().verticalScroll(appTabScroll).padding(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ZunoSettingsCard {
            ZunoSectionHeader(
                icon = Icons.Rounded.Forum,
                title = "Chat Display",
                subtitle = "Control how long messages appear in chat."
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "Compact long user messages",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Collapse user messages over 8 lines with a Show all button.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = compactUserMessages,
                    onCheckedChange = onCompactUserMessagesChange,
                    colors = zunoSwitchColors()
                )
            }
        }

        ZunoSettingsCard {
            ZunoSectionHeader(
                icon = Icons.Rounded.RecordVoiceOver,
                title = "Voice & Privacy",
                subtitle = "Read-aloud voice and privacy prompts"
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    SettingDropdown("Read-aloud voice (TTS)", GeminiTtsClient.resolveVoice(ttsVoice), GeminiTtsClient.VOICE_OPTIONS, onTtsVoiceChange)
                }
                androidx.compose.material3.IconButton(
                    modifier = Modifier.size(40.dp),
                    enabled = isTtsPreviewPlaying || (canPreviewTtsVoice && !isTtsPreviewLoading),
                    onClick = onToggleTtsVoicePreview
                ) {
                    if (isTtsPreviewLoading) androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(18.dp), strokeWidth = 2.dp
                    ) else Icon(if (isTtsPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = if (isTtsPreviewPlaying) "Stop voice preview" else "Preview voice",
                        modifier = Modifier.size(20.dp))
                }
            }
            ttsPreviewError?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Text(
                "Used when reading assistant replies aloud (${GeminiTtsClient.MODEL_ID}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = if (privacyNoticesSuppressed) "Privacy notices are currently hidden because you selected \"Don't show privacy notices again\"." else "Privacy notices are active before audio, TTS, and live voice features.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (privacyNoticesSuppressed) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRestorePrivacyNotices,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore privacy notices")
                }
            }
        }

        ZunoSettingsCard {
            ZunoSectionHeader(
                icon = Icons.Rounded.Compress,
                title = "Context & Auto-Compaction",
                subtitle = "Keep long chats fast and within free-tier limits."
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "Silent background auto-compaction",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Compacts older messages in the background past 60% of the working ceiling while keeping recent turns verbatim.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoCompactEnabled,
                    onCheckedChange = onAutoCompactEnabledChange,
                    colors = zunoSwitchColors()
                )
            }
            HorizontalDivider(color = ZunoDesignTokens.HairlineDivider)
            Text(
                "Practical working ceiling",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CONTEXT_WORKING_CEILING_OPTIONS.forEach { ceiling ->
                    ZunoSelectablePill(
                        label = "${ceiling / 1_000}K",
                        selected = contextWorkingCeiling == ceiling,
                        onClick = { onContextWorkingCeilingChange(ceiling) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                "Caps active chat context for cleaner replies. Models with lower per-minute token caps (such as Gemma 4) automatically stay within their safe TPM ceiling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        MemoryManagerPanel(
            memories = memories,
            memoryEnabled = memoryEnabled,
            onMemoryEnabledChange = onMemoryEnabledChange,
            suggestionsEnabled = suggestionsEnabled,
            onSuggestionsEnabledChange = onSuggestionsEnabledChange,
            onAdd = onAddMemory,
            onUpdate = onUpdateMemory,
            onDelete = onDeleteMemory,
            onAccept = onAcceptMemory,
            onReject = onRejectMemory,
            onClearAll = onClearMemories,
            memoryStatus = memoryStatus
        )


                    }
                }
            }
        }
        AnimatedVisibility(visible = hasUnsavedModelChanges) {
            Surface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)), shadowElevation = 6.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Unsaved model changes", style = MaterialTheme.typography.labelMedium)
                    }
                    ZunoPrimaryButton(text = "Save", enabled = isModelSettingsDraftValid(capability, thinkingLevel, maxOutputTokens, thinkingBudget),
                        onClick = {
                            buildModelGenerationSettingsFromDraft(capability, thinkingLevel, maxOutputTokens, thinkingBudget,
                                systemInstruction, creativity, safetySettings)?.let(onSaveModelSettings)
                        }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 7.dp))
                }
            }
        }
    }
}

@Composable
internal fun AddApiAccountDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var label by rememberSaveable { mutableStateOf("My account") }
    var project by rememberSaveable { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = "Add Gemini Account",
        icon = Icons.Rounded.Key,
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    modifier = Modifier.fillMaxWidth(),
                    onValueChange = { label = it },
                    label = { Text("Account name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                OutlinedTextField(
                    value = project,
                    modifier = Modifier.fillMaxWidth(),
                    onValueChange = { project = it },
                    label = { Text("Project name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                OutlinedTextField(
                    value = key,
                    modifier = Modifier.fillMaxWidth(),
                    onValueChange = { key = it },
                    label = { Text("Gemini API Key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.IconButton(onClick = {
                                clipboardManager.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { key = it }
                            }) { Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste API key", modifier = Modifier.size(18.dp)) }
                            androidx.compose.material3.IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            ZunoDialogPrimaryButton(
                "Save",
                enabled = label.isNotBlank() && project.isNotBlank() && key.isNotBlank(),
                onClick = {
                    val submittedKey = key
                    key = ""
                    onSave(label.trim(), project.trim(), submittedKey.trim())
                }
            )
        },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}

@Composable
internal fun UpdateApiKeyDialog(
    accountLabel: String,
    projectLabel: String,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var key by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

    ZunoAlertDialog(
        onDismissRequest = onDismiss,
        title = "Update API Key",
        icon = Icons.Rounded.Key,
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Account: $accountLabel · $projectLabel")
                Text("The existing account and its settings will be kept.")
                OutlinedTextField(
                    value = key,
                    modifier = Modifier.fillMaxWidth(),
                    onValueChange = { key = it },
                    label = { Text("New Gemini API Key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.IconButton(onClick = {
                                clipboardManager.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { key = it }
                            }) { Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste API key", modifier = Modifier.size(18.dp)) }
                            androidx.compose.material3.IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = zunoOutlinedTextFieldColors()
                )
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            ZunoDialogPrimaryButton(
                "Save new key",
                enabled = key.isNotBlank(),
                onClick = {
                    val submittedKey = key
                    key = ""
                    onSave(submittedKey.trim())
                }
            )
        },
        dismissButton = { ZunoDialogCancelButton(onClick = onDismiss) }
    )
}


internal data class SettingsDialogState(
    val isVisible: Boolean = false,
    val errorMessage: String? = null
) {
    fun open(): SettingsDialogState = copy(isVisible = true, errorMessage = null)

    fun dismiss(): SettingsDialogState = copy(isVisible = false, errorMessage = null)

    fun failed(message: String?, fallback: String): SettingsDialogState =
        copy(errorMessage = message?.takeIf { it.isNotBlank() } ?: fallback)

    fun succeeded(): SettingsDialogState = copy(isVisible = false, errorMessage = null)
}

@Composable
private fun PoolSummaryPill(label: String, count: Int, accentColor: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = accentColor, fontWeight = FontWeight.Medium)
            Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = accentColor, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PoolFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

