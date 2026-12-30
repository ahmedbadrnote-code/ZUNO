package com.ahmedbadr.myai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.ahmedbadr.myai.gemini.ModelCapability
import com.ahmedbadr.myai.gemini.ModelUsageSnapshot
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun ModelUsagePanel(
    capability: ModelCapability,
    snapshot: ModelUsageSnapshot?,
    hasAccount: Boolean,
    selectedAccountLabel: String? = null,
    smartApiPoolEnabled: Boolean = false,
    poolSummary: PoolAggregateUsageSummary? = null
) {
    val number = NumberFormat.getIntegerInstance(Locale.US)
    ZunoSettingsCard {
        ZunoSectionHeader(
            icon = Icons.Rounded.BarChart,
            title = "Usage for this model",
            subtitle = if (hasAccount && !selectedAccountLabel.isNullOrBlank()) "Account: $selectedAccountLabel" else null
        )
        if (hasAccount && snapshot != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val limit = capability.requestsPerDay
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Requests today",
                    primaryValue = if (limit != null) "${number.format(snapshot.requestsToday)} / ${number.format(limit)}" else number.format(snapshot.requestsToday),
                    secondaryValue = if (limit != null) "${number.format((limit - snapshot.requestsToday).coerceAtLeast(0))} left" else "No daily cap",
                    progressFraction = limit?.let { if (it > 0) snapshot.requestsToday.toFloat() / it.toFloat() else 0f }
                )
                val minuteLimit = capability.requestsPerMinute
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Requests / 60s",
                    primaryValue = if (minuteLimit != null) "${number.format(snapshot.requestsLastMinute)} / ${number.format(minuteLimit)}" else number.format(snapshot.requestsLastMinute),
                    secondaryValue = if (minuteLimit != null) "${number.format((minuteLimit - snapshot.requestsLastMinute).coerceAtLeast(0))} left" else "Last minute",
                    progressFraction = minuteLimit?.let { if (it > 0) snapshot.requestsLastMinute.toFloat() / it.toFloat() else 0f }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tokenLimit = capability.tokensPerMinute
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Tokens / 60s",
                    primaryValue = if (tokenLimit != null && snapshot.hasTokenUsageData) number.format(snapshot.tokensLastMinute) else if (snapshot.hasTokenUsageData) number.format(snapshot.tokensLastMinute) else "Waiting",
                    secondaryValue = if (tokenLimit != null && snapshot.hasTokenUsageData) "of ${number.format(tokenLimit)}" else if (snapshot.hasTokenUsageData) "Last minute" else "First report",
                    progressFraction = if (tokenLimit != null && snapshot.hasTokenUsageData) {
                        if (tokenLimit > 0) snapshot.tokensLastMinute.toFloat() / tokenLimit.toFloat() else 0f
                    } else null
                )
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Tokens today",
                    primaryValue = if (snapshot.hasTokenUsageData) number.format(snapshot.tokensToday) else "—",
                    secondaryValue = if (snapshot.hasTokenUsageData) "Reported today" else "Not reported yet"
                )
            }
        } else {
            Text("Choose an API account to start tracking this app's usage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (smartApiPoolEnabled && poolSummary != null && poolSummary.accountCount > 1) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Smart API Pool total", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                val readyColor = if (poolSummary.readyAccountCount == poolSummary.accountCount) Color(0xFF34D399) else Color(0xFFFBBF24)
                Surface(shape = RoundedCornerShape(50), color = readyColor.copy(alpha = 0.14f)) {
                    Text("${poolSummary.readyAccountCount}/${poolSummary.accountCount} ready", modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = readyColor)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val dailyLimit = capability.requestsPerDay
                val combinedLimit = dailyLimit?.toLong()?.times(poolSummary.accountCount)
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Combined today",
                    primaryValue = if (combinedLimit != null) "${number.format(poolSummary.requestsTodayTotal)} / ${number.format(combinedLimit)}" else number.format(poolSummary.requestsTodayTotal),
                    secondaryValue = if (combinedLimit != null) "Across ${poolSummary.accountCount} accounts" else "No daily cap",
                    progressFraction = combinedLimit?.let { if (it > 0L) poolSummary.requestsTodayTotal.toFloat() / it.toFloat() else 0f }
                )
                UsageStatTile(
                    modifier = Modifier.weight(1f),
                    label = "Combined / 60s",
                    primaryValue = number.format(poolSummary.requestsLastMinuteTotal),
                    secondaryValue = "Across all accounts"
                )
            }
            if (poolSummary.hasTokenUsageData) {
                UsageStatTile(
                    modifier = Modifier.fillMaxWidth(),
                    label = "Combined tokens today",
                    primaryValue = number.format(poolSummary.tokensTodayTotal),
                    secondaryValue = "Reported across the pool"
                )
            }
        }

        Text(
            "App-only estimate: activity from AI Studio or other apps using the same API project is not included. Quotas are based on your 15 Dec 2026 snapshot and may change. Daily requests reset at midnight Pacific time.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun UsageStatTile(
    modifier: Modifier = Modifier,
    label: String,
    primaryValue: String,
    secondaryValue: String? = null,
    progressFraction: Float? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(primaryValue, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            secondaryValue?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            progressFraction?.let { raw ->
                val clamped = raw.coerceIn(0f, 1f)
                val barColor = when {
                    clamped >= 0.95f -> MaterialTheme.colorScheme.error
                    clamped >= 0.80f -> Color(0xFFFBBF24)
                    else -> MaterialTheme.colorScheme.primary
                }
                LinearProgressIndicator(
                    progress = { clamped },
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp).height(5.dp).clip(RoundedCornerShape(50)),
                    color = barColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}
