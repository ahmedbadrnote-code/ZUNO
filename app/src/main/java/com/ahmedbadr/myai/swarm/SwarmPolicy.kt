package com.ahmedbadr.myai.swarm

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

internal const val DEFAULT_MOBILE_MAX_CONCURRENCY = 6
internal const val DEFAULT_STAGGER_DELAY_MILLIS = 150L
internal const val DEFAULT_BLACK_BOX_MAX_CHARS = 220_000
internal const val TURBO_HEDGE_MIN_THRESHOLD_MILLIS = 3_500L
internal const val TURBO_HEDGE_MAX_THRESHOLD_MILLIS = 20_000L

internal fun isRoleEligibleForTurboHedge(role: SwarmAgentRole): Boolean =
    role != SwarmAgentRole.JUDGE

internal fun computeAdaptiveHedgeDelayMillis(
    preset: SwarmPreset,
    completedDurationsMillis: List<Long>,
    minThresholdMillis: Long = TURBO_HEDGE_MIN_THRESHOLD_MILLIS,
    maxThresholdMillis: Long = TURBO_HEDGE_MAX_THRESHOLD_MILLIS
): Long {
    val safeMin = minThresholdMillis.coerceAtLeast(1L)
    val safeMax = maxThresholdMillis.coerceAtLeast(safeMin)
    val valid = completedDurationsMillis.filter { it > 0L }.sorted()
    if (valid.size < 2) {
        val base = when (preset) {
            SwarmPreset.TURBO -> 6_500L
            SwarmPreset.BALANCED -> 9_000L
            SwarmPreset.GOD_MODE -> 12_000L
        }
        return base.coerceIn(safeMin, safeMax)
    }
    val median = if (valid.size % 2 == 1) {
        valid[valid.size / 2]
    } else {
        (valid[valid.size / 2 - 1] + valid[valid.size / 2]) / 2L
    }
    return ((median * 7L) / 4L).coerceIn(safeMin, safeMax)
}

private const val TRACE_TRUNCATION_SUFFIX = "\n[... truncated for local trace size cap]"

internal fun computeAdaptiveConcurrency(
    readyKeyCount: Int,
    taskCount: Int,
    manualCap: Int? = null,
    maxMobileCap: Int = DEFAULT_MOBILE_MAX_CONCURRENCY
): Int {
    if (taskCount <= 0) return 0
    val mobileCap = maxMobileCap.coerceAtLeast(1)
    val effectiveKeys = readyKeyCount.coerceAtLeast(1)
    val effectiveCap = (manualCap ?: mobileCap).coerceIn(1, mobileCap)
    return minOf(effectiveKeys, taskCount, effectiveCap).coerceAtLeast(1)
}

internal fun computeAutoAngleCount(readyKeyCount: Int, preset: SwarmPreset, maxCallsPerRun: Int): Int {
    val base = when {
        readyKeyCount <= 1 -> if (preset == SwarmPreset.TURBO) 2 else 3
        readyKeyCount in 2..3 -> if (preset == SwarmPreset.GOD_MODE) 4 else 3
        readyKeyCount in 4..7 -> when (preset) {
            SwarmPreset.TURBO -> 3
            SwarmPreset.BALANCED -> 4
            SwarmPreset.GOD_MODE -> 5
        }
        else -> when (preset) {
            SwarmPreset.TURBO -> 4
            SwarmPreset.BALANCED -> 5
            SwarmPreset.GOD_MODE -> 6
        }
    }
    val upper = (maxCallsPerRun - 2).coerceAtLeast(2).coerceAtMost(6)
    return base.coerceIn(2, upper)
}

internal fun computeTournamentContestantCount(
    readyKeyCount: Int,
    preset: SwarmPreset,
    maxCallsPerRun: Int
): Int {
    val base = when (preset) {
        SwarmPreset.TURBO -> if (readyKeyCount <= 1) 2 else 3
        SwarmPreset.BALANCED -> 3
        SwarmPreset.GOD_MODE -> if (readyKeyCount <= 1) 3 else 4
    }
    return base.coerceAtMost((maxCallsPerRun - 1).coerceIn(2, 4))
}

internal fun tournamentContestantProfiles(count: Int): List<TournamentContestantProfile> {
    val profiles = listOf(
        TournamentContestantProfile("Analytical Rigor", "Use strict step-by-step reasoning; verify calculations, logic, and constraints rigorously.", 0.20),
        TournamentContestantProfile("Pragmatic Direct", "Deliver the clearest, most actionable, well-structured real-world solution without unnecessary complexity.", 0.45),
        TournamentContestantProfile("Edge-Case Hunter", "Stress-test assumptions and surface subtle edge cases, counterexamples, and failure modes.", 0.65),
        TournamentContestantProfile("Alternative Perspective", "Explore a genuinely different valid framing or strategy to eliminate blind spots.", 0.80)
    )
    return profiles.take(count.coerceIn(1, 4))
}

internal fun estimatePreFlightSwarm(
    recipe: SwarmRecipe,
    readyKeyCount: Int,
    preset: SwarmPreset,
    manualConcurrencyCap: Int?,
    maxCallsPerRun: Int,
    customSquad: CustomSquad? = null,
    attachedDocuments: List<SwarmExtractedDocument> = emptyList<SwarmExtractedDocument>()
): SwarmPreFlightEstimate {
    val angles: Int
    val parallel: Int
    val calls: Int
    when (recipe) {
        SwarmRecipe.DEEP_RESEARCH -> {
            angles = computeAutoAngleCount(readyKeyCount, preset, maxCallsPerRun)
            parallel = computeAdaptiveConcurrency(readyKeyCount, angles, manualConcurrencyCap)
            calls = (1 + angles + 1 + minOf(2, angles) + 1)
                .coerceAtMost(maxCallsPerRun.coerceAtLeast(3))
        }
        SwarmRecipe.WAR_ROOM -> {
            angles = 3
            parallel = computeAdaptiveConcurrency(readyKeyCount, 3, manualConcurrencyCap)
            calls = (1 + 3 + 1).coerceAtMost(maxCallsPerRun.coerceAtLeast(3))
        }
        SwarmRecipe.BEST_OF_N -> {
            angles = computeTournamentContestantCount(readyKeyCount, preset, maxCallsPerRun)
            parallel = computeAdaptiveConcurrency(readyKeyCount, angles, manualConcurrencyCap)
            calls = (angles + 1).coerceAtMost(maxCallsPerRun.coerceAtLeast(3))
        }
        SwarmRecipe.CUSTOM_SQUAD -> {
            val squad = customSquad ?: builtInCustomSquads().first()
            val memberCount = squad.members.size.coerceIn(MIN_CUSTOM_SQUAD_MEMBERS, MAX_CUSTOM_SQUAD_MEMBERS)
            angles = memberCount
            val waveParallelTarget = if (squad.pattern == CustomSquadPattern.LEAD_AND_CRITICS) {
                (memberCount - 1).coerceAtLeast(1)
            } else {
                memberCount
            }
            parallel = computeAdaptiveConcurrency(readyKeyCount, waveParallelTarget, manualConcurrencyCap)
            calls = (memberCount + 1).coerceAtMost(maxCallsPerRun.coerceAtLeast(3))
        }
        SwarmRecipe.MAP_REDUCE -> {
            if (attachedDocuments.isNotEmpty()) {
                val plan = planMapReduceExecution(
                    documents = attachedDocuments,
                    preset = preset,
                    readyKeyCount = readyKeyCount,
                    maxCallsPerRun = maxCallsPerRun,
                    manualConcurrencyCap = manualConcurrencyCap
                )
                return SwarmPreFlightEstimate(
                    estimatedCalls = plan.estimatedTotalCalls.coerceAtLeast(2),
                    maxParallelLanes = plan.plannedConcurrency.coerceAtLeast(1),
                    plannedAngles = plan.chunks.size.coerceAtLeast(1),
                    readyKeysCount = readyKeyCount.coerceAtLeast(0)
                )
            }
            return SwarmPreFlightEstimate(
                estimatedCalls = 2,
                maxParallelLanes = 1,
                plannedAngles = 1,
                readyKeysCount = readyKeyCount.coerceAtLeast(0)
            )
        }
    }
    return SwarmPreFlightEstimate(calls, parallel, angles, readyKeyCount.coerceAtLeast(0))
}

internal fun isGemmaModelId(modelId: String): Boolean =
    modelId.trim().lowercase(Locale.ROOT).startsWith("gemma")

private fun pickWorkhorse(models: List<SwarmModelDescriptor>, fallback: String): String {
    val preferred = models.withIndex()
        .filter { it.value.tokensPerMinute >= 100_000 && it.value.requestsPerDay >= 100 && !isGemmaModelId(it.value.id) }
        .sortedWith(compareByDescending<IndexedValue<SwarmModelDescriptor>> { it.value.requestsPerDay }
            .thenByDescending { it.value.tokensPerMinute }.thenBy { it.index })
        .firstOrNull()?.value
    return preferred?.id ?: models.withIndex()
        .sortedWith(compareByDescending<IndexedValue<SwarmModelDescriptor>> { it.value.tokensPerMinute }
            .thenBy { it.index }).firstOrNull()?.value?.id ?: fallback
}

internal fun resolveSwarmModels(
    config: SwarmConfig,
    availableModels: List<SwarmModelDescriptor>,
    fallbackActiveModelId: String
): ResolvedSwarmModels {
    val workhorse = pickWorkhorse(availableModels, fallbackActiveModelId)
    val balancedJudge = availableModels.firstOrNull {
        !isGemmaModelId(it.id) && !it.id.contains("-lite", ignoreCase = true) &&
            it.thinkingLevels.any { level -> level.equals("medium", true) || level.equals("high", true) }
    }?.id ?: workhorse
    val godJudge = availableModels.firstOrNull {
        it.id.equals("gemini-helium", true) && !isGemmaModelId(it.id) &&
            it.thinkingLevels.any { level -> level.equals("xhigh", true) }
    }?.id ?: availableModels.firstOrNull {
        it.id.equals("gemini-4-hydrogen", true) && it.thinkingLevels.any { level -> level.equals("xhigh", true) }
    }?.id ?: availableModels.firstOrNull {
        !isGemmaModelId(it.id) && it.thinkingLevels.any { level -> level.equals("xhigh", true) }
    }?.id ?: balancedJudge
    val workerOverride = config.workerModelOverrideId?.takeIf { id -> availableModels.any { it.id == id } }
    val judgeOverride = config.judgeModelOverrideId?.takeIf { id -> availableModels.any { it.id == id } }
    val searchId = workerOverride ?: workhorse
    val nonSearchId = workerOverride ?: workhorse
    val judgeId = judgeOverride ?: when (config.preset) {
        SwarmPreset.TURBO -> workhorse
        SwarmPreset.BALANCED -> balancedJudge
        SwarmPreset.GOD_MODE -> godJudge
    }
    return ResolvedSwarmModels(searchId, nonSearchId, judgeId, null)
}

internal fun shouldUseJsonResponseMimeType(modelId: String, hasGoogleSearch: Boolean, hasUrlContext: Boolean): Boolean =
    !hasGoogleSearch && !hasUrlContext && !isGemmaModelId(modelId)

internal fun shouldApplySafetySettings(model: SwarmModelDescriptor): Boolean = model.supportsSafetySettings

internal fun resolveSwarmThinking(
    model: SwarmModelDescriptor,
    requestedTier: SwarmThinkingTier,
    preset: SwarmPreset,
    isJudge: Boolean
): ResolvedSwarmThinking {
    val tier = if (requestedTier != SwarmThinkingTier.AUTO) requestedTier else when (preset) {
        SwarmPreset.TURBO -> SwarmThinkingTier.LOW
        SwarmPreset.BALANCED -> if (isJudge) SwarmThinkingTier.MEDIUM else SwarmThinkingTier.LOW
        SwarmPreset.GOD_MODE -> if (isJudge) SwarmThinkingTier.XHIGH else SwarmThinkingTier.MEDIUM
    }
    if (model.thinkingLevels.isNotEmpty()) {
        val desired = when (tier) {
            SwarmThinkingTier.AUTO, SwarmThinkingTier.LOW -> "low"
            SwarmThinkingTier.MEDIUM -> "medium"
            SwarmThinkingTier.HIGH -> "high"
            SwarmThinkingTier.XHIGH -> "xhigh"
        }
        val fallbackOrder = when (desired) {
            "xhigh" -> listOf("xhigh", "high", "medium", "low", "minimal")
            "high" -> listOf("high", "medium", "low", "minimal")
            "medium" -> listOf("medium", "low", "minimal")
            else -> listOf("low", "minimal")
        }
        val chosen = fallbackOrder.firstNotNullOfOrNull { level ->
            model.thinkingLevels.firstOrNull { it.equals(level, ignoreCase = true) }
        } ?: model.thinkingLevels.first()
        return ResolvedSwarmThinking(thinkingLevel = chosen)
    }
    val min = model.thinkingBudgetMin
    val max = model.thinkingBudgetMax
    if (min != null && max != null) {
        val requested = when (tier) {
            SwarmThinkingTier.AUTO, SwarmThinkingTier.LOW -> 0
            SwarmThinkingTier.MEDIUM -> 2_048
            SwarmThinkingTier.HIGH -> 6_144
            SwarmThinkingTier.XHIGH -> 12_288
        }
        return ResolvedSwarmThinking(thinkingBudget = requested.coerceIn(min.coerceAtMost(max), max.coerceAtLeast(min)))
    }
    return ResolvedSwarmThinking()
}

internal fun workerTemperatureForRole(role: SwarmAgentRole): Double = when (role) {
    SwarmAgentRole.PLANNER, SwarmAgentRole.GAP_DETECTOR, SwarmAgentRole.VERIFIER -> 0.2
    SwarmAgentRole.WEB_SEARCHER, SwarmAgentRole.CRITIC -> 0.35
    SwarmAgentRole.ARCHITECT, SwarmAgentRole.MAPPER, SwarmAgentRole.REDUCER -> 0.4
    SwarmAgentRole.JUDGE, SwarmAgentRole.CONTESTANT, SwarmAgentRole.SPECIALIST -> SQUAD_TEMP_BALANCED
}

internal fun workerMaxOutputTokensForRole(role: SwarmAgentRole, modelMaxOutputTokens: Int): Int {
    val desired = when (role) {
        SwarmAgentRole.PLANNER, SwarmAgentRole.GAP_DETECTOR -> 900
        SwarmAgentRole.WEB_SEARCHER, SwarmAgentRole.VERIFIER, SwarmAgentRole.CRITIC -> 1_200
        SwarmAgentRole.ARCHITECT, SwarmAgentRole.CONTESTANT, SwarmAgentRole.SPECIALIST, SwarmAgentRole.MAPPER, SwarmAgentRole.REDUCER -> 1_800
        SwarmAgentRole.JUDGE -> 4_096
    }
    return desired.coerceAtMost(modelMaxOutputTokens)
}

internal fun extractJsonBlock(raw: String): String? {
    fun balancedBlock(text: String): String? {
        var start = -1
        var depth = 0
        var inString = false
        var escaped = false
        for (i in text.indices) {
            val c = text[i]
            if (start < 0) {
                if (c == '{' || c == '[') { start = i; depth = 1 }
                continue
            }
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }
    val fenceRegex = Regex("(?s)```(?:json)?\\s*(.*?)```", RegexOption.IGNORE_CASE)
    val fenced = fenceRegex.findAll(raw).toList()
    if (fenced.isNotEmpty()) {
        for (match in fenced) {
            val candidate = balancedBlock(match.groupValues[1])
            if (candidate != null) return candidate
        }
    }
    val candidate = balancedBlock(raw) ?: return null
    return try {
        validateJsonCandidate(candidate)
        candidate
    } catch (_: Exception) {
        candidate
    }
}

private fun validateJsonCandidate(candidate: String) {
    if (candidate.trimStart().startsWith("{")) JSONObject(candidate) else JSONArray(candidate)
}

private fun jsonString(value: JSONObject, vararg keys: String): String {
    for (key in keys) {
        val item = value.opt(key)
        if (item is String && item.isNotBlank()) return item.trim()
    }
    return ""
}

private fun parseTaskArray(array: JSONArray, originalQuery: String, limit: Int): List<SwarmSubTask> {
    val result = mutableListOf<SwarmSubTask>()
    val seen = mutableSetOf<String>()
    for (i in 0 until array.length()) {
        val item = array.opt(i)
        val title: String
        val prompt: String
        when (item) {
            is JSONObject -> {
                title = jsonString(item, "title", "name", "angle")
                prompt = jsonString(item, "prompt", "description", "task")
            }
            is String -> { title = item.trim(); prompt = item.trim() }
            else -> continue
        }
        if (title.isBlank() || prompt.isBlank()) continue
        if (!seen.add(title.lowercase(Locale.ROOT))) continue
        result += SwarmSubTask("angle_${result.size + 1}", title, prompt.ifBlank { "Research $title in the context of: $originalQuery" })
        if (result.size >= limit) break
    }
    return result
}

internal fun parsePlannerSubTasks(raw: String, originalQuery: String, targetCount: Int): List<SwarmSubTask> {
    val limit = targetCount.coerceIn(1, 6)
    val parsed = runCatching {
        val block = extractJsonBlock(raw) ?: return@runCatching emptyList<SwarmSubTask>()
        val root = if (block.trimStart().startsWith("[")) null else JSONObject(block)
        val array = if (root == null) JSONArray(block) else {
            listOf("angles", "tasks", "subtasks").firstNotNullOfOrNull { key -> root.optJSONArray(key) }
        } ?: return@runCatching emptyList<SwarmSubTask>()
        parseTaskArray(array, originalQuery, limit)
    }.getOrDefault(emptyList<SwarmSubTask>())
    if (parsed.isNotEmpty()) return parsed
    val query = originalQuery.trim().ifBlank { "the requested topic" }
    val defaults = listOf(
        "Core Overview & Facts" to "Establish the core facts, definitions, and current state of: $query",
        "Practical Details & Trade-offs" to "Examine practical implications, options, and trade-offs for: $query",
        "Risks, Limitations & Recent Updates" to "Identify risks, limitations, uncertainties, and recent developments concerning: $query",
        "Evidence & Independent Perspectives" to "Find corroborating evidence and independent perspectives on: $query",
        "Alternatives & Open Questions" to "Compare alternatives and identify unresolved questions about: $query",
        "Recommendations & Implications" to "Synthesize actionable implications and recommendations for: $query"
    )
    return defaults.take(limit).mapIndexed { index, pair -> SwarmSubTask("angle_${index + 1}", pair.first, pair.second) }
}

internal fun parseGapAnalysis(raw: String, maxFollowUps: Int = 3): SwarmGapAnalysis {
    return runCatching {
        val block = extractJsonBlock(raw) ?: return@runCatching SwarmGapAnalysis(false, "", emptyList<SwarmSubTask>())
        val root = JSONObject(block)
        val summary = root.optString("summaryOfGaps", "").trim()
        if (!root.optBoolean("needsFollowUp", false)) {
            return@runCatching SwarmGapAnalysis(false, summary, emptyList<SwarmSubTask>())
        }
        val array = root.optJSONArray("followUpQuestions")
            ?: return@runCatching SwarmGapAnalysis(false, summary, emptyList<SwarmSubTask>())
        val limit = maxFollowUps.coerceAtLeast(0)
        val tasks = parseTaskArray(array, summary, limit).mapIndexed { index, task ->
            task.copy(id = "followup_${index + 1}")
        }
        if (tasks.isEmpty()) SwarmGapAnalysis(false, summary, emptyList<SwarmSubTask>())
        else SwarmGapAnalysis(true, summary, tasks)
    }.getOrDefault(SwarmGapAnalysis(false, "", emptyList<SwarmSubTask>()))
}

internal fun normalizeSourceUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    val withoutFragment = trimmed.substringBefore('#')
    val uri = runCatching { URI(withoutFragment.replace(" ", "%20")) }.getOrNull()
    if (uri != null && uri.scheme != null && uri.host != null) {
        val scheme = uri.scheme.lowercase(Locale.ROOT)
        val host = uri.host.lowercase(Locale.ROOT)
        val port = if ((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443)) -1 else uri.port
        val query = uri.rawQuery?.split('&')?.filter { part ->
            val key = runCatching { URLDecoder.decode(part.substringBefore('='), StandardCharsets.UTF_8.name()) }
                .getOrDefault(part.substringBefore('=')).lowercase(Locale.ROOT)
            !key.startsWith("utm_") && key !in setOf("fbclid", "gclid", "ref")
        }?.joinToString("&")?.ifBlank { null }
        val path = (uri.rawPath ?: "").trimEnd('/')
        return runCatching { URI(scheme, null, host, port, path, query, null).toASCIIString() }
            .getOrDefault("$scheme://$host$path" + (query?.let { "?$it" } ?: ""))
    }
    val schemeMatch = Regex("(?i)^(https?)://([^/?#]+)([^?#]*)?(?:\\?([^#]*))?").find(withoutFragment)
        ?: return withoutFragment
    val scheme = schemeMatch.groupValues[1].lowercase(Locale.ROOT)
    val authority = schemeMatch.groupValues[2].lowercase(Locale.ROOT)
    val path = schemeMatch.groupValues[3].trimEnd('/')
    val query = schemeMatch.groupValues[4].split('&').filter { part ->
        val key = part.substringBefore('=').lowercase(Locale.ROOT)
        !key.startsWith("utm_") && key !in setOf("fbclid", "gclid", "ref")
    }.joinToString("&").ifBlank { null }
    return "$scheme://$authority$path" + (query?.let { "?$it" } ?: "")
}

internal fun extractDomain(rawUrl: String): String {
    val uriHost = runCatching { URI(rawUrl.trim().replace(" ", "%20")).host }.getOrNull()
    val host = uriHost ?: Regex("(?i)^https?://([^/:?#]+)").find(rawUrl.trim())?.groupValues?.get(1)
        ?: return ""
    return host.lowercase(Locale.ROOT).removePrefix("www.")
}

internal fun deduplicateAndNumberSources(rawSources: List<SwarmGroundingSource>): List<SwarmNumberedSource> {
    val seen = linkedSetOf<String>()
    val result = mutableListOf<SwarmNumberedSource>()
    for (source in rawSources) {
        val url = source.url.trim()
        val scheme = Regex("(?i)^https?://").find(url)?.value ?: continue
        if (url.isBlank()) continue
        val host = extractDomain(url)
        val key = if (host.contains("vertexaisearch.cloud.google.com") && source.title.isNotBlank()) {
            "vertex:${source.domain?.lowercase(Locale.ROOT)?.trim().orEmpty().ifBlank { "web" }}:${source.title.trim().lowercase(Locale.ROOT)}"
        } else normalizeSourceUrl(url)
        if (key.isBlank() || !seen.add(key)) continue
        val normalized = normalizeSourceUrl(url).ifBlank { url }
        result += SwarmNumberedSource(result.size + 1, source.title.trim(), normalized, source.domain?.trim()?.lowercase(Locale.ROOT)
            ?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: extractDomain(url))
    }
    return result
}

internal fun formatVerifiedSourcesForJudge(sources: List<SwarmNumberedSource>): String =
    sources.joinToString("\n") { "[${it.index}] ${it.title} — ${it.url}" }

internal fun buildPlannerContextBrief(recentMessages: List<Pair<String, String>>, maxChars: Int = 3_500): String {
    val budget = maxChars.coerceAtLeast(0)
    if (budget == 0 || recentMessages.isEmpty()) return ""
    val chunks = recentMessages.asReversed().map { (role, content) ->
        "${role.trim().ifBlank { "Message" }}: ${content.trim()}"
    }
    val selected = mutableListOf<String>()
    var used = 0
    for (chunk in chunks) {
        val separator = if (selected.isEmpty()) 0 else 1
        val remaining = budget - used - separator
        if (remaining <= 0) break
        if (chunk.length <= remaining) {
            selected.add(0, chunk)
            used += chunk.length + separator
        } else {
            selected.add(0, chunk.takeLast(remaining))
            break
        }
    }
    return selected.joinToString("\n").takeLast(budget)
}

internal fun canProceedWithPartialSynthesis(completedLanes: Int, totalLanes: Int): Boolean =
    totalLanes > 0 && completedLanes > 0

internal fun capSwarmRunTraceForStorage(trace: SwarmRunTrace, maxTotalChars: Int = DEFAULT_BLACK_BOX_MAX_CHARS): SwarmRunTrace {
    val budget = maxTotalChars.coerceAtLeast(0)
    val total = trace.lanes.sumOf { it.outputText.length }
    if (total <= budget) return trace
    val nonEmpty = trace.lanes.count { it.outputText.isNotEmpty() }
    if (nonEmpty == 0 || budget == 0) {
        return trace.copy(lanes = trace.lanes.map { it.copy(outputText = "") })
    }
    val floor = if (400L * nonEmpty <= budget.toLong()) 400 else 0
    val rawBudget = budget - (if (floor > 0) floor * nonEmpty else 0)
    val weightTotal = trace.lanes.sumOf { it.outputText.length }.coerceAtLeast(1)
    var remaining = rawBudget
    var remainingWeight = weightTotal
    val caps = trace.lanes.map { lane ->
        if (lane.outputText.isEmpty()) 0 else {
            val proportional = if (remainingWeight > 0) (remaining.toLong() * lane.outputText.length / remainingWeight).toInt() else 0
            val allocation = (proportional + floor).coerceAtMost(lane.outputText.length)
            remaining -= (allocation - floor).coerceAtLeast(0)
            remainingWeight -= lane.outputText.length
            allocation
        }
    }.toMutableList()
    var excess = caps.sum() - budget
    for (i in caps.indices.reversed()) {
        if (excess <= 0) break
        val reduction = minOf(excess, caps[i])
        caps[i] -= reduction
        excess -= reduction
    }
    val lanes = trace.lanes.mapIndexed { index, lane ->
        val cap = caps[index]
        if (lane.outputText.length <= cap) lane else {
            if (cap <= 0) lane.copy(outputText = "")
            else if (cap <= TRACE_TRUNCATION_SUFFIX.length) lane.copy(outputText = TRACE_TRUNCATION_SUFFIX.take(cap))
            else lane.copy(outputText = lane.outputText.take(cap - TRACE_TRUNCATION_SUFFIX.length) + TRACE_TRUNCATION_SUFFIX)
        }
    }
    return trace.copy(lanes = lanes)
}
