package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.gemini.GeminiGroundingMetadata
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelSafetySetting

internal enum class SwarmExecutionPhase {
    IDLE, PLANNING, AWAITING_PLAN_APPROVAL, RESEARCHING, SOLVING, DETECTING_GAPS, VERIFYING,
    ARCHITECTING, CRITIQUING, MAPPING, REDUCING, SYNTHESIZING, COMPLETED, CANCELLED, FAILED
}

internal data class SwarmExecutionState(
    val runId: String = "",
    val conversationId: String = "",
    val recipe: SwarmRecipe = SwarmRecipe.DEEP_RESEARCH,
    val preset: SwarmPreset = SwarmPreset.BALANCED,
    val query: String = "",
    val phase: SwarmExecutionPhase = SwarmExecutionPhase.IDLE,
    val statusLabel: String = "",
    val searchCapabilityWarning: String? = null,
    val plannedConcurrency: Int = 1,
    val readyKeysCount: Int = 0,
    val lanes: List<SwarmLaneTrace> = emptyList(),
    val verifiedSources: List<SwarmNumberedSource> = emptyList(),
    val streamingJudgeText: String = "",
    val skippedFollowUpWave: Boolean = false,
    val partialSynthesis: Boolean = false,
    val totalCalls: Int = 0,
    val totalTokens: Int = 0,
    val startedAtMillis: Long = 0L,
    val completedAtMillis: Long = 0L,
    val errorMessage: String? = null,
    val completedTrace: SwarmRunTrace? = null,
    val pendingPlanAngles: List<SwarmSubTask> = emptyList(),
    val customSquadName: String? = null,
    val documentSummaryLabel: String? = null,
    val hedgedWinCount: Int = 0
) {
    val isRunning: Boolean
        get() = phase in setOf(
            SwarmExecutionPhase.PLANNING,
            SwarmExecutionPhase.AWAITING_PLAN_APPROVAL,
            SwarmExecutionPhase.RESEARCHING,
            SwarmExecutionPhase.SOLVING,
            SwarmExecutionPhase.DETECTING_GAPS,
            SwarmExecutionPhase.VERIFYING,
            SwarmExecutionPhase.ARCHITECTING,
            SwarmExecutionPhase.CRITIQUING,
            SwarmExecutionPhase.MAPPING,
            SwarmExecutionPhase.REDUCING,
            SwarmExecutionPhase.SYNTHESIZING
        )
}

internal data class SwarmRunRequest(
    val runId: String,
    val conversationId: String,
    val query: String,
    val config: SwarmConfig,
    val accounts: List<ApiAccountEntity>,
    val preferredAccountId: String?,
    val activeChatModelId: String,
    val recentChatTurns: List<Pair<String, String>> = emptyList(),
    val chatSystemInstruction: String = "",
    val chatSafetySettings: List<ModelSafetySetting> = emptyList(),
    val customAgentSafetySettings: List<ModelSafetySetting> = emptyList(),
    val availableModels: List<SwarmModelDescriptor> =
        ModelCapabilityRegistry.chatModels.map { it.toSwarmModelDescriptor() },
    val customSquad: CustomSquad? = null,
    val attachedDocuments: List<SwarmExtractedDocument> = emptyList<SwarmExtractedDocument>()
)

internal data class SwarmRunOutcome(
    val finalText: String,
    val trace: SwarmRunTrace,
    val groundingMetadata: GeminiGroundingMetadata?,
    val judgeModelId: String,
    val partialSynthesis: Boolean,
    val skippedFollowUpWave: Boolean,
    val wasCancelledWithPartial: Boolean = false
)

internal fun buildPartialFindingsMarkdown(
    query: String,
    lanes: List<SwarmLaneTrace>,
    verifiedSources: List<SwarmNumberedSource>,
    streamingJudgeText: String = ""
): String {
    val sourceMarkdown = formatVerifiedSourcesForJudge(verifiedSources)
    if (streamingJudgeText.isNotBlank()) {
        val body = streamingJudgeText.trim()
        val withSources = if (sourceMarkdown.isNotBlank() &&
            !verifiedSources.all { "[${it.index}]" in body }
        ) "$body\n\n### Verified Sources\n$sourceMarkdown" else body
        return "$withSources\n\n---\n_Stopped early — partial synthesis saved._"
    }

    val completed = lanes.filter {
        it.status == SwarmLaneStatus.COMPLETED && it.outputText.isNotBlank()
    }
    val usable = completed.filterNot {
        it.role == SwarmAgentRole.PLANNER || it.role == SwarmAgentRole.GAP_DETECTOR
    }
    if (usable.isEmpty() && sourceMarkdown.isBlank()) return ""

    return buildString {
        appendLine("## Partial findings")
        if (query.isNotBlank()) {
            appendLine()
            appendLine("**Question:** ${query.trim()}")
        }
        usable.forEach { lane ->
            appendLine()
            appendLine("### ${lane.title}")
            appendLine(lane.outputText.trim())
        }
        if (sourceMarkdown.isNotBlank()) {
            appendLine()
            appendLine("### Verified Sources")
            appendLine(sourceMarkdown)
        }
        appendLine()
        append("_Stopped early — partial synthesis saved._")
    }.trim()
}
