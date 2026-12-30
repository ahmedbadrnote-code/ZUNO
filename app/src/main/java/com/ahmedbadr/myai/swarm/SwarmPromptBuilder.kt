package com.ahmedbadr.myai.swarm

import com.ahmedbadr.myai.gemini.ModelCapability

internal fun ModelCapability.toSwarmModelDescriptor(): SwarmModelDescriptor = SwarmModelDescriptor(
    id = id, displayName = displayName, tokensPerMinute = tokensPerMinute ?: 0,
    requestsPerDay = requestsPerDay ?: 0, requestsPerMinute = requestsPerMinute ?: 0,
    maxOutputTokens = maxOutputTokens, thinkingLevels = thinkingLevels,
    thinkingBudgetMin = thinkingBudgetMin, thinkingBudgetMax = thinkingBudgetMax,
    supportsGoogleSearch = supportsGoogleSearchGrounding, supportsUrlContext = supportsUrlContext,
    supportsSafetySettings = supportsSafetySettings, supportsSystemInstruction = supportsSystemInstruction
)

private fun cleanNeutralJudgeInstruction(): String = """
You are a crisp, neutral editorial synthesizer. Answer in the exact primary language used in the user's question.
Produce clear, structured Markdown with precise headings and concise, evidence-led reasoning.
When verified numbered sources are provided, cite them strictly using their supplied [n] markers.
Never invent facts, citations, source titles, or URLs. Distinguish established facts from uncertainty.
""".trimIndent()

internal fun resolveJudgeSystemInstruction(config: SwarmConfig, chatSystemInstruction: String): String =
    when (config.judgeStyleMode) {
        SwarmJudgeStyleMode.CLEAN_NEUTRAL -> cleanNeutralJudgeInstruction()
        SwarmJudgeStyleMode.CUSTOM_AGENT -> config.customJudgeInstruction.trim().ifBlank { cleanNeutralJudgeInstruction() }
        SwarmJudgeStyleMode.BORROW_CHAT_STYLE -> chatSystemInstruction.trim().ifBlank { cleanNeutralJudgeInstruction() }
    }

internal fun buildDeepResearchPlannerPrompt(query: String, contextBrief: String, angleCount: Int): String = buildString {
    appendLine("Create exactly $angleCount distinct, non-overlapping deep analytical angles, in the same language as the question.")
    appendLine("Each worker prompt must be fully self-contained. Incorporate context only when it is non-blank and relevant.")
    appendLine("Return ONLY valid JSON, no fences or commentary, matching:")
    appendLine("""{"angles":[{"title":"...","prompt":"..."}]}""")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) { appendLine(); appendLine("CONTEXT:"); appendLine(contextBrief.trim()) }
}

internal fun buildDeepResearchWorkerPrompt(query: String, subTask: SwarmSubTask): String = """
You are an isolated deep analytical specialist. Focus strictly on the assigned angle in the context of the question.
Examine mechanisms, trade-offs, edge cases, assumptions, and implications with concrete reasoning.
Question: $query
Angle: ${subTask.title}
Task: ${subTask.prompt}
Return concise, high-density analytical findings in the same language as the question, using compact bullets.
Distinguish established knowledge from inference and uncertainty. Do not expect live web research; never fabricate current facts, citations, sources, or URLs.
""".trimIndent()

internal fun buildDeepResearchGapPrompt(query: String, workerOutputs: List<Pair<String, String>>, maxFollowUps: Int = 3): String = buildString {
    appendLine("Assess whether the findings consistently cover the core research question.")
    appendLine("Return ONLY valid JSON with no fences or commentary, matching:")
    appendLine("""{"needsFollowUp":true|false,"summaryOfGaps":"...","followUpQuestions":[{"title":"...","prompt":"..."}]}""")
    appendLine("SMART FAST-EXIT: use \"needsFollowUp\": false and \"followUpQuestions\": [] whenever findings cover the core question consistently without material contradictions or critical missing facts.")
    appendLine("Otherwise emit at most ${maxFollowUps.coerceAtLeast(0)} surgical verification questions. Use the question's language and self-contained prompts.")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    workerOutputs.forEach { (title, output) -> appendLine(); appendLine("FINDING — $title"); appendLine(output) }
}

internal fun buildDeepResearchVerifierPrompt(query: String, followUpTask: SwarmSubTask, gapSummary: String): String = """
Independently verify through careful reasoning only the exact material gap or contradiction described here; do not rely on live web search or fabricate current facts or URLs.
Research question: $query
Gap summary: $gapSummary
Target: ${followUpTask.title}
Verification task: ${followUpTask.prompt}
Return concise findings in the same language as the question. State what is verified and what remains uncertain. Do not broaden scope or invent sources.
""".trimIndent()

internal fun buildDeepResearchJudgePrompt(
    query: String, workerOutputs: List<Pair<String, String>>, verifierOutputs: List<Pair<String, String>>,
    verifiedSources: List<SwarmNumberedSource>, failedLaneNotes: List<String> = emptyList()
): String = buildString {
    appendLine("Write a thorough, well-structured final report in the user's language. Synthesize findings and verification; reconcile contradictions.")
    appendLine("Cite ONLY numbered [1], [2] markers present in the Verified Sources list. Never invent citations or URLs.")
    appendLine("Include a brief confidence and limitations note.")
    if (failedLaneNotes.isNotEmpty()) { appendLine("Explicitly mention uncovered angles from failed lanes:"); failedLaneNotes.forEach { appendLine("- $it") } }
    appendLine(); appendLine("QUESTION:"); appendLine(query)
    appendLine(); appendLine("WORKER FINDINGS:")
    workerOutputs.forEach { (title, output) -> appendLine("### $title"); appendLine(output) }
    appendLine(); appendLine("VERIFICATION FINDINGS:")
    verifierOutputs.forEach { (title, output) -> appendLine("### $title"); appendLine(output) }
    appendLine(); appendLine("VERIFIED SOURCES:")
    appendLine(formatVerifiedSourcesForJudge(verifiedSources).ifBlank { "No verified numbered sources supplied." })
}

internal fun buildBestOfNContestantPrompt(
    query: String,
    contextBrief: String,
    profile: TournamentContestantProfile,
    contestantNumber: Int,
    totalContestants: Int
): String = buildString {
    appendLine("You are an independent tournament contestant: Contestant $contestantNumber of $totalContestants — ${profile.label}.")
    appendLine("Solve the user's question independently and completely in the user's language.")
    appendLine(profile.focusDirective)
    appendLine("Use careful reasoning and provide a complete, actionable answer. Do not fabricate live web facts, citations, sources, or URLs; rely only on the question, supplied context, and stable knowledge.")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) { appendLine(); appendLine("CONTEXT:"); appendLine(contextBrief.trim()) }
}

internal fun buildBestOfNJudgePrompt(
    query: String,
    contextBrief: String,
    contestantOutputs: List<Pair<String, String>>,
    failedLaneNotes: List<String> = emptyList()
): String = buildString {
    appendLine("Act as the final, impartial tournament Judge. Compare all candidate solutions rigorously.")
    appendLine("Expose and correct contradictions or errors in arithmetic, code, reasoning, and logic. Synthesize or select the single strongest verified solution; do not average incompatible claims.")
    appendLine("Answer completely in the user's language. End with a concise closing note explaining which candidate elements won and any remaining caveats.")
    appendLine("Do not invent live facts, citations, sources, or URLs.")
    if (failedLaneNotes.isNotEmpty()) {
        appendLine()
        appendLine("FAILED OR SKIPPED CONTESTANTS:")
        failedLaneNotes.forEach { appendLine("- $it") }
    }
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) { appendLine(); appendLine("CONTEXT:"); appendLine(contextBrief.trim()) }
    appendLine()
    appendLine("CANDIDATE SOLUTIONS:")
    contestantOutputs.forEach { (title, output) -> appendLine("### $title"); appendLine(output) }
}

internal fun buildWarRoomArchitectPrompt(query: String, contextBrief: String): String = buildString {
    appendLine("Act as an objective systems architect. Produce a complete, actionable baseline solution, architecture, or plan.")
    appendLine("Cover goals, assumptions, components, interfaces, implementation sequence, validation, and trade-offs. Prefer a simple robust design.")
    appendLine("Use the same language as the request; be concrete and avoid unsupported claims.")
    appendLine(); appendLine("REQUEST:"); appendLine(query)
    if (contextBrief.isNotBlank()) { appendLine(); appendLine("CONTEXT:"); appendLine(contextBrief.trim()) }
}

internal fun buildWarRoomCritics(query: String, architectOutput: String): List<SwarmSubTask> = listOf(
    SwarmSubTask("critic_edge_cases", "Edge Cases & Failure Modes",
        "Identify subtle edge cases, failure scenarios, and missing preconditions. Request: $query\nPROPOSED SOLUTION:\n$architectOutput"),
    SwarmSubTask("critic_logic", "Logic, Math & Assumptions Audit",
        "Verify factual accuracy, calculations, hidden assumptions, and logical consistency. Request: $query\nPROPOSED SOLUTION:\n$architectOutput"),
    SwarmSubTask("critic_pragmatism", "Pragmatism & Simplicity Review",
        "Flag unnecessary complexity, bottlenecks, and simpler high-impact alternatives. Request: $query\nPROPOSED SOLUTION:\n$architectOutput")
)

internal fun buildWarRoomJudgePrompt(
    query: String, architectOutput: String, criticOutputs: List<Pair<String, String>>,
    failedLaneNotes: List<String> = emptyList()
): String = buildString {
    appendLine("Deliver ONE refined, robust final solution in the user's language, incorporating valid critiques and fixing concrete weaknesses.")
    appendLine("Follow it with a concise section titled exactly \"Key Risks Resolved\" summarizing issues caught and fixed.")
    if (failedLaneNotes.isNotEmpty()) { appendLine("Note skipped critic lenses from failed lanes:"); failedLaneNotes.forEach { appendLine("- $it") } }
    appendLine(); appendLine("REQUEST:"); appendLine(query)
    appendLine(); appendLine("ARCHITECT BASELINE:"); appendLine(architectOutput)
    appendLine(); appendLine("CRITIC REVIEWS:")
    criticOutputs.forEach { (title, output) -> appendLine("### $title"); appendLine(output) }
}


internal fun buildCustomSquadSpecialistPrompt(
    query: String,
    contextBrief: String,
    squad: CustomSquad,
    member: CustomSquadMember,
    memberIndex: Int,
    totalMembers: Int
): String = buildString {
    appendLine("You are ${member.name} (${memberIndex} of ${totalMembers}) in the custom squad ${squad.name}.")
    appendLine("Answer in the same language as the user's question.")
    appendLine(
        member.instruction.trim().ifBlank {
            "Provide focused domain analysis, identify relevant details and trade-offs, and give concrete findings."
        }
    )
    appendLine("Use only the question, supplied context, and stable knowledge. Never fabricate live web facts, citations, sources, or URLs.")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) {
        appendLine()
        appendLine("CONTEXT:")
        appendLine(contextBrief.trim())
    }
}

internal fun buildCustomSquadLeadPrompt(
    query: String,
    contextBrief: String,
    squad: CustomSquad,
    lead: CustomSquadMember
): String = buildString {
    appendLine("You are the lead specialist, ${lead.name}, in the custom squad ${squad.name}.")
    appendLine("For Wave 1 of the LEAD_AND_CRITICS workflow, produce the complete primary solution or draft.")
    appendLine("Answer in the same language as the user's question and follow your role instructions strictly.")
    appendLine(
        lead.instruction.trim().ifBlank {
            "Develop a complete, focused primary solution with clear reasoning and actionable details."
        }
    )
    appendLine("Use only the question, supplied context, and stable knowledge. Never fabricate live web facts, citations, sources, or URLs.")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) {
        appendLine()
        appendLine("CONTEXT:")
        appendLine(contextBrief.trim())
    }
}

internal fun buildCustomSquadCriticPrompt(
    query: String,
    contextBrief: String,
    squad: CustomSquad,
    leadName: String,
    leadOutput: String,
    critic: CustomSquadMember
): String = buildString {
    appendLine("You are ${critic.name}, a critic in the custom squad ${squad.name}.")
    appendLine("For Wave 2 of the LEAD_AND_CRITICS workflow, critically review, stress-test, and improve the lead draft.")
    appendLine("Answer in the same language as the user's question and follow your critic role instructions strictly.")
    appendLine(
        critic.instruction.trim().ifBlank {
            "Identify weaknesses, missing assumptions, edge cases, and concrete improvements to the proposal."
        }
    )
    appendLine("Use only the question, supplied context, and stable knowledge. Never fabricate live web facts, citations, sources, or URLs.")
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) {
        appendLine()
        appendLine("CONTEXT:")
        appendLine(contextBrief.trim())
    }
    appendLine()
    appendLine("LEAD PROPOSAL ($leadName):")
    appendLine(leadOutput)
}

internal fun buildCustomSquadJudgePrompt(
    query: String,
    contextBrief: String,
    squad: CustomSquad,
    leadOutput: Pair<String, String>?,
    memberOutputs: List<Pair<String, String>>,
    failedLaneNotes: List<String> = emptyList()
): String = buildString {
    appendLine("Act as the Final Judge for the custom squad ${squad.name}.")
    appendLine("Synthesize all available member outputs into one authoritative, clear, well-structured answer in the user's language.")
    appendLine("Resolve contradictions, correct errors, and distinguish supported conclusions from uncertainty.")
    appendLine("Never fabricate facts, URLs, citations, or sources.")
    if (squad.judgeInstruction.isNotBlank()) {
        appendLine()
        appendLine("SQUAD JUDGE INSTRUCTIONS:")
        appendLine(squad.judgeInstruction.trim())
    }
    appendLine()
    appendLine("QUESTION:")
    appendLine(query)
    if (contextBrief.isNotBlank()) {
        appendLine()
        appendLine("CONTEXT:")
        appendLine(contextBrief.trim())
    }
    if (leadOutput != null) {
        appendLine()
        appendLine("LEAD PROPOSAL (${leadOutput.first}):")
        appendLine(leadOutput.second)
    }
    appendLine()
    appendLine("MEMBER OUTPUTS:")
    if (memberOutputs.isEmpty()) {
        appendLine("No member outputs were available.")
    } else {
        memberOutputs.forEach { (memberName, output) ->
            appendLine("### $memberName")
            appendLine(output)
        }
    }
    if (failedLaneNotes.isNotEmpty()) {
        appendLine()
        appendLine("FAILED OR SKIPPED LANES:")
        failedLaneNotes.forEach { appendLine("- $it") }
    }
}
