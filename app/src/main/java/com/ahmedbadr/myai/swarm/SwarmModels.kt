package com.ahmedbadr.myai.swarm

internal enum class WorkspaceWorld { CHAT, AGENT }
internal enum class SwarmRecipe { DEEP_RESEARCH, WAR_ROOM, BEST_OF_N, CUSTOM_SQUAD, MAP_REDUCE }
internal enum class SwarmPreset { TURBO, BALANCED, GOD_MODE }
internal enum class SwarmAgentRole { PLANNER, WEB_SEARCHER, GAP_DETECTOR, VERIFIER, ARCHITECT, CRITIC, JUDGE, CONTESTANT, SPECIALIST, MAPPER, REDUCER }
internal enum class SwarmReserveMode { SOFT, STRICT }
internal enum class SwarmSafetyMode { MATCH_CHAT, CUSTOM }
internal enum class SwarmJudgeStyleMode { CLEAN_NEUTRAL, CUSTOM_AGENT, BORROW_CHAT_STYLE }
internal enum class SwarmThinkingTier { AUTO, LOW, MEDIUM, HIGH, XHIGH }
internal enum class SwarmLaneStatus { QUEUED, RUNNING, COMPLETED, FILTERED_SAFETY, SKIPPED, FAILED }

internal enum class CustomSquadPattern { PARALLEL_SPECIALISTS, LEAD_AND_CRITICS }

internal data class CustomSquadMember(
    val id: String,
    val name: String,
    val instruction: String,
    val temperature: Double = 0.45
)

internal data class CustomSquad(
    val id: String,
    val name: String,
    val badge: String = "SQUAD",
    val description: String = "",
    val pattern: CustomSquadPattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
    val members: List<CustomSquadMember>,
    val judgeInstruction: String = "",
    val isBuiltIn: Boolean = false
)

internal data class SwarmModelDescriptor(
    val id: String,
    val displayName: String,
    val tokensPerMinute: Int,
    val requestsPerDay: Int,
    val requestsPerMinute: Int,
    val maxOutputTokens: Int,
    val thinkingLevels: List<String>,
    val thinkingBudgetMin: Int? = null,
    val thinkingBudgetMax: Int? = null,
    val supportsGoogleSearch: Boolean = false,
    val supportsUrlContext: Boolean = false,
    val supportsSafetySettings: Boolean = true,
    val supportsSystemInstruction: Boolean = true
)

internal data class SwarmConfig(
    val recipe: SwarmRecipe = SwarmRecipe.DEEP_RESEARCH,
    val preset: SwarmPreset = SwarmPreset.BALANCED,
    val workerModelOverrideId: String? = null,
    val judgeModelOverrideId: String? = null,
    val workerThinkingTier: SwarmThinkingTier = SwarmThinkingTier.AUTO,
    val judgeThinkingTier: SwarmThinkingTier = SwarmThinkingTier.AUTO,
    val manualConcurrencyCap: Int? = null,
    val maxCallsPerRun: Int = 12,
    val reserveMode: SwarmReserveMode = SwarmReserveMode.SOFT,
    val reserveFraction: Double = 0.15,
    val safetyMode: SwarmSafetyMode = SwarmSafetyMode.MATCH_CHAT,
    val judgeStyleMode: SwarmJudgeStyleMode = SwarmJudgeStyleMode.CLEAN_NEUTRAL,
    val customJudgeInstruction: String = "",
    val oneShotReturnToChat: Boolean = false,
    val requirePlanApproval: Boolean = false,
    val selectedCustomSquadId: String? = null,
    val turboHedgeEnabled: Boolean = false,
    val backgroundRunServiceEnabled: Boolean = false
)

internal data class TournamentContestantProfile(
    val label: String,
    val focusDirective: String,
    val temperature: Double
)

internal data class ResolvedSwarmModels(
    val searchWorkerModelId: String,
    val nonSearchWorkerModelId: String,
    val judgeModelId: String,
    val searchCapabilityWarning: String? = null
)
internal data class ResolvedSwarmThinking(val thinkingLevel: String? = null, val thinkingBudget: Int? = null)
internal data class SwarmPreFlightEstimate(
    val estimatedCalls: Int,
    val maxParallelLanes: Int,
    val plannedAngles: Int,
    val readyKeysCount: Int
)
internal data class SwarmSubTask(val id: String, val title: String, val prompt: String)
internal data class SwarmGapAnalysis(
    val needsFollowUp: Boolean,
    val summaryOfGaps: String,
    val followUpQuestions: List<SwarmSubTask>
) {
    val shouldSkipFollowUpWave: Boolean get() = !needsFollowUp || followUpQuestions.isEmpty()
}
internal data class SwarmGroundingSource(val title: String, val url: String, val domain: String? = null)
internal data class SwarmNumberedSource(val index: Int, val title: String, val url: String, val domain: String)
internal data class SwarmLaneTrace(
    val laneId: String,
    val waveIndex: Int,
    val role: SwarmAgentRole,
    val title: String,
    val modelId: String,
    val accountLabel: String,
    val status: SwarmLaneStatus,
    val outputText: String = "",
    val errorNote: String? = null,
    val durationMillis: Long = 0L,
    val totalTokens: Int = 0,
    val sourcesCount: Int = 0,
    val hedgedWin: Boolean = false
)
internal data class SwarmRunTrace(
    val runId: String,
    val conversationId: String,
    val messageId: String? = null,
    val recipe: SwarmRecipe,
    val preset: SwarmPreset,
    val query: String,
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val skippedFollowUpWave: Boolean = false,
    val partialSynthesis: Boolean = false,
    val totalCalls: Int = 0,
    val totalTokens: Int = 0,
    val lanes: List<SwarmLaneTrace> = emptyList(),
    val verifiedSources: List<SwarmNumberedSource> = emptyList(),
    val customSquadName: String? = null,
    val documentSummaryLabel: String? = null,
    val hedgedWinCount: Int = 0
)
