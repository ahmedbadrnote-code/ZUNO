package com.ahmedbadr.myai.swarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val MIN_CUSTOM_SQUAD_MEMBERS = 2
internal const val MAX_CUSTOM_SQUAD_MEMBERS = 5
internal const val SQUAD_TEMP_FOCUSED = 0.20
internal const val SQUAD_TEMP_BALANCED = 0.45
internal const val SQUAD_TEMP_CREATIVE = 0.75
internal const val BUILTIN_SQUAD_ANDROID_CODE_REVIEW = "builtin_android_code_review"
internal const val BUILTIN_SQUAD_STUDY_SIMPLIFIER = "builtin_study_simplifier"
internal const val BUILTIN_SQUAD_DECISION_RISK = "builtin_decision_risk"

internal fun builtInCustomSquads(): List<CustomSquad> = listOf(
    CustomSquad(
        id = BUILTIN_SQUAD_ANDROID_CODE_REVIEW,
        name = "Android Code Review",
        badge = "CODE",
        description = "Parallel Compose, performance, and security audit with prioritized Kotlin fixes.",
        pattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
        members = listOf(
            CustomSquadMember("android_compose", "Compose & UI Architect", "Audit Jetpack Compose architecture, state handling, recomposition, accessibility, and Material 3 usage. Identify concrete UI and Kotlin defects.", SQUAD_TEMP_FOCUSED),
            CustomSquadMember("android_performance", "Performance & Memory Auditor", "Audit allocations, coroutine lifecycles, threading, I/O, rendering performance, and memory/resource cleanup. Provide measurable, actionable fixes.", SQUAD_TEMP_FOCUSED),
            CustomSquadMember("android_security", "Security & Edge-Case Reviewer", "Audit input validation, persistence, concurrency edge cases, privacy, secret handling, and failure paths. Prioritize exploitable or user-impacting risks.", SQUAD_TEMP_BALANCED)
        ),
        judgeInstruction = "Consolidate the reviews into a prioritized Kotlin action list. Rank every issue by severity (Critical, High, Medium, Low), explain its concrete impact, cite the affected symbol or code, and provide an exact Kotlin fix or focused patch for each actionable issue. Deduplicate overlapping findings and distinguish confirmed defects from suggestions."
        ,isBuiltIn = true
    ),
    CustomSquad(
        id = BUILTIN_SQUAD_STUDY_SIMPLIFIER,
        name = "Study & Simplifier",
        badge = "STUDY",
        description = "Clear lead explanation refined with analogies, misconceptions, and self-check questions.",
        pattern = CustomSquadPattern.LEAD_AND_CRITICS,
        members = listOf(
            CustomSquadMember("study_explainer", "Concept Explainer", "Explain the topic accurately from first principles. Define key terms, build the reasoning step by step, and identify what a learner must understand.", SQUAD_TEMP_BALANCED),
            CustomSquadMember("study_analogy", "Analogy & Example Builder", "Create intuitive analogies and concrete examples that illuminate the concept without distorting its technical meaning. Include a counterexample where useful.", SQUAD_TEMP_CREATIVE),
            CustomSquadMember("study_quiz", "Misconception & Quiz Checker", "Find likely misconceptions, confusing terminology, and gaps in the explanation. Create short self-check questions with correct answers and explanations.", SQUAD_TEMP_FOCUSED)
        ),
        judgeInstruction = "Produce a structured study guide: a plain-language overview, step-by-step explanation, key terms, a useful analogy, worked examples, common misconceptions, concise takeaways, and a quick quiz with answers. Resolve conflicting explanations in favor of accuracy and clearly flag any uncertainty.",
        isBuiltIn = true
    ),
    CustomSquad(
        id = BUILTIN_SQUAD_DECISION_RISK,
        name = "Decision & Risk Strategy",
        badge = "RISK",
        description = "Weigh trade-offs, stress-test risks, and build a practical action plan.",
        pattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
        members = listOf(
            CustomSquadMember("decision_advisor", "Strategic Advisor", "Frame the decision, identify objectives and constraints, compare viable options, and assess strategic fit and opportunity cost.", SQUAD_TEMP_BALANCED),
            CustomSquadMember("decision_risk", "Devil's Advocate & Risk Analyst", "Challenge assumptions, identify failure modes and downside risks, estimate likelihood and impact where evidence permits, and propose mitigations.", SQUAD_TEMP_FOCUSED),
            CustomSquadMember("decision_planner", "Practical Execution Planner", "Turn the strongest option into a realistic sequence of actions, milestones, dependencies, owners, and fallback triggers.", SQUAD_TEMP_BALANCED)
        ),
        judgeInstruction = "Compare the options against the stated goals and constraints, summarize the strongest arguments and trade-offs, and give one clear recommendation with its rationale. List the major risks with practical mitigations, identify assumptions that could change the recommendation, and finish with a prioritized, actionable plan.",
        isBuiltIn = true
    )
)

internal fun sanitizeCustomSquad(
    squad: CustomSquad,
    forceUserOwned: Boolean = true
): CustomSquad {
    val name = squad.name.trim().take(48).ifBlank { "Custom Squad" }
    val badge = squad.badge.trim().take(12).ifBlank { "SQUAD" }
    val description = squad.description.trim().take(160)
    val judgeInstruction = squad.judgeInstruction.trim().take(1200)
    val usedIds = mutableSetOf<String>()
    val members = squad.members.take(MAX_CUSTOM_SQUAD_MEMBERS).map { member ->
        var id = member.id.trim()
        if (id.isBlank() || !usedIds.add(id)) {
            id = UUID.randomUUID().toString()
            usedIds.add(id)
        }
        CustomSquadMember(
            id = id,
            name = member.name.trim().take(40).ifBlank { "Specialist" },
            instruction = member.instruction.trim().take(1000),
            temperature = member.temperature.coerceIn(0.0, 1.0)
        )
    }.toMutableList()
    while (members.size < MIN_CUSTOM_SQUAD_MEMBERS) {
        val id = UUID.randomUUID().toString()
        members += CustomSquadMember(
            id = id,
            name = if (members.isEmpty()) "Lead Specialist" else "Critical Reviewer",
            instruction = "Analyze the task carefully and provide concrete, evidence-based findings.",
            temperature = SQUAD_TEMP_BALANCED
        )
    }
    return squad.copy(
        id = squad.id.trim(),
        name = name,
        badge = badge,
        description = description,
        members = members,
        judgeInstruction = judgeInstruction,
        isBuiltIn = if (forceUserOwned) false else squad.isBuiltIn
    )
}

internal class CustomSquadStore internal constructor(
    private val store: SwarmKeyValueStore
) {
    constructor(context: Context) : this(SharedPreferencesSwarmKeyValueStore(context))

    private val lock = Any()
    private val storageKey = "swarm_custom_squads_v1"

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun encodeSquad(squad: CustomSquad): JSONObject = JSONObject().apply {
        put("id", squad.id)
        put("name", squad.name)
        put("badge", squad.badge)
        put("description", squad.description)
        put("pattern", squad.pattern.name)
        put("judgeInstruction", squad.judgeInstruction)
        put("isBuiltIn", squad.isBuiltIn)
        put("members", JSONArray().apply {
            squad.members.forEach { member ->
                put(JSONObject().apply {
                    put("id", member.id)
                    put("name", member.name)
                    put("instruction", member.instruction)
                    put("temperature", member.temperature)
                })
            }
        })
    }

    private fun decodeSquad(json: JSONObject): CustomSquad {
        val membersJson = json.optJSONArray("members") ?: JSONArray()
        val members = (0 until membersJson.length()).mapNotNull { index ->
            val item = membersJson.optJSONObject(index) ?: return@mapNotNull null
            CustomSquadMember(
                id = item.optString("id"),
                name = item.optString("name"),
                instruction = item.optString("instruction"),
                temperature = item.optDouble("temperature", SQUAD_TEMP_BALANCED)
            )
        }
        val rawPattern = json.optNullableString("pattern")
        val pattern = CustomSquadPattern.entries.firstOrNull { it.name == rawPattern }
            ?: CustomSquadPattern.PARALLEL_SPECIALISTS
        return sanitizeCustomSquad(
            CustomSquad(
                id = json.optString("id"),
                name = json.optString("name"),
                badge = json.optString("badge", "SQUAD"),
                description = json.optString("description"),
                pattern = pattern,
                members = members,
                judgeInstruction = json.optString("judgeInstruction"),
                isBuiltIn = false
            )
        )
    }

    private fun loadUserSquadsLocked(): List<CustomSquad> = runCatching {
        val raw = store.getString(storageKey) ?: return@runCatching emptyList<CustomSquad>()
        val array = JSONArray(raw)
        val seen = mutableSetOf<String>()
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            runCatching { decodeSquad(item) }.getOrNull()?.takeIf {
                it.id.isNotBlank() && it.id !in builtInIds && seen.add(it.id)
            }
        }
    }.getOrDefault(emptyList<CustomSquad>())

    private fun persistLocked(squads: List<CustomSquad>) {
        val array = JSONArray().apply { squads.forEach { put(encodeSquad(it)) } }
        store.putString(storageKey, array.toString())
    }

    fun loadUserSquads(): List<CustomSquad> = synchronized(lock) {
        loadUserSquadsLocked()
    }

    fun loadAllSquads(): List<CustomSquad> =
        builtInCustomSquads() + loadUserSquads()

    fun findSquadById(squadId: String?): CustomSquad? {
        if (squadId.isNullOrBlank()) return null
        return loadAllSquads().firstOrNull { it.id == squadId }
    }

    fun resolveSquad(squadId: String?): CustomSquad =
        findSquadById(squadId) ?: builtInCustomSquads().first()

    fun upsertUserSquad(squad: CustomSquad): CustomSquad = synchronized(lock) {
        val sanitized = sanitizeCustomSquad(squad, forceUserOwned = true)
        val id = sanitized.id.takeIf { it.isNotBlank() && it !in builtInIds }
            ?: UUID.randomUUID().toString()
        val saved = sanitized.copy(id = id, isBuiltIn = false)
        val squads = loadUserSquadsLocked().toMutableList()
        val index = squads.indexOfFirst { it.id == saved.id }
        if (index >= 0) squads[index] = saved else squads += saved
        persistLocked(squads)
        saved
    }

    fun cloneSquad(
        source: CustomSquad,
        newId: String = UUID.randomUUID().toString()
    ): CustomSquad {
        val copy = source.copy(
            id = newId,
            name = "${source.name.trim()} (Copy)".take(48),
            members = source.members.map { it.copy(id = UUID.randomUUID().toString()) },
            isBuiltIn = false
        )
        return upsertUserSquad(copy)
    }

    fun deleteUserSquad(squadId: String): Boolean = synchronized(lock) {
        if (squadId in builtInIds) return@synchronized false
        val squads = loadUserSquadsLocked()
        val remaining = squads.filterNot { it.id == squadId }
        if (remaining.size == squads.size) return@synchronized false
        persistLocked(remaining)
        true
    }

    private val builtInIds: Set<String> = setOf(
        BUILTIN_SQUAD_ANDROID_CODE_REVIEW,
        BUILTIN_SQUAD_STUDY_SIMPLIFIER,
        BUILTIN_SQUAD_DECISION_RISK
    )
}
