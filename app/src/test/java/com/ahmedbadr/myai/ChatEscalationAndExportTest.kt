package com.ahmedbadr.myai

import com.ahmedbadr.myai.data.local.entity.ConversationEntity
import com.ahmedbadr.myai.data.local.entity.MessageEntity
import com.ahmedbadr.myai.swarm.CustomSquad
import com.ahmedbadr.myai.swarm.CustomSquadMember
import com.ahmedbadr.myai.swarm.CustomSquadPattern
import com.ahmedbadr.myai.swarm.SwarmAgentRole
import com.ahmedbadr.myai.swarm.SwarmLaneStatus
import com.ahmedbadr.myai.swarm.SwarmLaneTrace
import com.ahmedbadr.myai.swarm.SwarmPreset
import com.ahmedbadr.myai.swarm.SwarmRecipe
import com.ahmedbadr.myai.swarm.SwarmRunTrace
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEscalationAndExportTest {
    private val utc: TimeZone
        get() = TimeZone.getTimeZone("UTC")

    private fun message(
        id: String,
        role: String,
        content: String,
        createdAt: Long = 1_700_000_000_000L,
        modelId: String? = null,
        status: String = "complete",
        generationSettingsJson: String? = null
    ) = MessageEntity(
        id = id,
        conversationId = "conversation-1",
        role = role,
        content = content,
        createdAt = createdAt,
        modelId = modelId,
        status = status,
        generationSettingsJson = generationSettingsJson
    )

    private fun conversation(title: String = "ZUNO session") = ConversationEntity(
        id = "conversation-1",
        title = title,
        createdAt = 1_700_000_000_000L,
        updatedAt = 1_700_000_060_000L,
        selectedModelId = "gemini-test"
    )

    private fun lane(
        laneId: String,
        waveIndex: Int,
        role: SwarmAgentRole,
        title: String,
        outputText: String
    ) = SwarmLaneTrace(
        laneId = laneId,
        waveIndex = waveIndex,
        role = role,
        title = title,
        modelId = "gemini-test",
        accountLabel = "Account A",
        status = SwarmLaneStatus.COMPLETED,
        outputText = outputText,
        durationMillis = 1_250L,
        totalTokens = 42
    )

    private fun trace(
        lanes: List<SwarmLaneTrace>,
        recipe: SwarmRecipe = SwarmRecipe.WAR_ROOM
    ) = SwarmRunTrace(
        runId = "run-1",
        conversationId = "conversation-1",
        messageId = "assistant-target",
        recipe = recipe,
        preset = SwarmPreset.BALANCED,
        query = "Verify this",
        startedAtMillis = 1_700_000_000_000L,
        completedAtMillis = 1_700_000_010_000L,
        totalCalls = lanes.size,
        totalTokens = lanes.sumOf { it.totalTokens },
        lanes = lanes
    )

    @Test
    fun escalationUsesOnlyStrictlyPriorTurnsInChronologicalOrder() {
        val messages = listOf(
            message("u0", "user", "Old question"),
            message("a0", "assistant", "Old answer"),
            message("u1", "user", "Recent question"),
            message("a1", "assistant", "Recent answer"),
            message("target-user", "user", "Question being escalated"),
            message("assistant-target", "assistant", "Initial reply"),
            message("later-user", "user", "A later question"),
            message("later-assistant", "assistant", "A later answer")
        )

        val payload = buildEscalationPayload(
            messages = messages,
            targetMessageId = "assistant-target",
            recipe = SwarmRecipe.WAR_ROOM
        )

        assertNotNull(payload)
        assertEquals(
            listOf(
                "user" to "Old question",
                "assistant" to "Old answer",
                "user" to "Recent question",
                "assistant" to "Recent answer"
            ),
            payload!!.priorContextTurns
        )
        assertFalse(payload.priorContextTurns.any { it.second.contains("Question being escalated") })
        assertFalse(payload.priorContextTurns.any { it.second.contains("Initial reply") })
        assertFalse(payload.priorContextTurns.any { it.second.contains("later") })
    }

    @Test
    fun escalationKeepsTheFourMostRecentPriorMessagesWithinCharacterBudget() {
        val messages = (0 until 5).map { index ->
            message("prior-$index", if (index % 2 == 0) "user" else "assistant", "$index:" + "x".repeat(598))
        } + listOf(
            message("target-user", "user", "Target question"),
            message("assistant-target", "assistant", "Target reply")
        )

        val payload = buildEscalationPayload(
            messages = messages,
            targetMessageId = "assistant-target",
            recipe = SwarmRecipe.DEEP_RESEARCH
        )

        assertNotNull(payload)
        assertEquals(4, payload!!.priorContextTurns.size)
        assertEquals(listOf("1:", "2:", "3:", "4:"), payload.priorContextTurns.map { it.second.take(2) })
        assertTrue(payload.priorContextTurns.sumOf { it.second.length } <= 2400)
        assertTrue(payload.priorContextTurns.all { it.second.length <= 600 })
    }

    @Test
    fun escalationSeparatesRecipeInstructionsAndPersistsCompactContentWithOrWithoutFocus() {
        val messages = listOf(
            message("question", "user", "How should ZUNO evolve?"),
            message("assistant-target", "assistant", "Start with a verified plan.")
        )

        val warRoom = buildEscalationPayload(
            messages,
            "assistant-target",
            SwarmRecipe.WAR_ROOM
        )!!
        val deepResearch = buildEscalationPayload(
            messages,
            "assistant-target",
            SwarmRecipe.DEEP_RESEARCH
        )!!
        val focused = buildEscalationPayload(
            messages,
            "assistant-target",
            SwarmRecipe.WAR_ROOM,
            focusNote = "  Focus on offline reliability.  "
        )!!

        assertTrue(warRoom.engineQuery.startsWith("Use War Room to verify and stress-test the initial chat reply."))
        assertTrue(deepResearch.engineQuery.startsWith("Use Deep Analysis to go much deeper than the initial chat reply,"))
        assertFalse(warRoom.engineQuery == deepResearch.engineQuery)
        assertTrue(warRoom.engineQuery.contains("ORIGINAL QUESTION:\nHow should ZUNO evolve?"))
        assertTrue(warRoom.engineQuery.contains("INITIAL CHAT REPLY:\nStart with a verified plan."))
        assertEquals("Verify in War Room — How should ZUNO evolve?", warRoom.persistedUserContent)
        assertEquals("Deep Analysis escalation — How should ZUNO evolve?", deepResearch.persistedUserContent)
        assertTrue(focused.engineQuery.contains("USER FOCUS INSTRUCTION:\nFocus on offline reliability."))
        assertEquals("Verify in War Room: Focus on offline reliability.", focused.persistedUserContent)
        assertEquals("How should ZUNO evolve?", warRoom.targetQuestionPreview)
        assertEquals("Start with a verified plan.", warRoom.targetReplyPreview)
    }


    @Test
    fun bestOfNEscalationPersistsRecipePrefixAndContestantJudgeInstructions() {
        val messages = listOf(
            message("question", "user", "Solve this carefully"),
            message("assistant-target", "assistant", "Initial answer")
        )
        val payload = buildEscalationPayload(messages, "assistant-target", SwarmRecipe.BEST_OF_N)

        assertNotNull(payload)
        assertEquals("Best-of-N escalation — Solve this carefully", payload!!.persistedUserContent)
        assertTrue(payload.engineQuery.contains("independent contestants"))
        assertTrue(payload.engineQuery.contains("Final Judge"))
        assertTrue(payload.engineQuery.contains("INITIAL CHAT REPLY:"))
    }

    @Test
    fun bestOfNMarkdownRendersRecipeAndContestantRoleInsideTraceDetails() {
        val contestant = lane(
            "contestant-1", 1, SwarmAgentRole.CONTESTANT, "Analytical Rigor", "Candidate answer"
        )
        val runTrace = trace(listOf(contestant), SwarmRecipe.BEST_OF_N)
        val markdown = formatMessageToMarkdown(
            "Tournament",
            message("assistant-target", "assistant", "Judged answer"),
            runTrace,
            includeTrace = true,
            timeZone = utc
        )
        assertTrue(markdown.contains("- Mode: Agent · Best-of-N"))
        assertTrue(markdown.contains("<details>"))
        assertTrue(markdown.contains("<summary>Agent Swarm Trace — Best-of-N"))
        assertTrue(markdown.contains("#### CONTESTANT — Analytical Rigor"))
        assertTrue(markdown.contains("Candidate answer"))
        assertTrue(markdown.endsWith("</details>"))
    }

    @Test
    fun escalationReturnsNullForMissingUserOrBlankAssistantTargets() {
        val messages = listOf(
            message("user-target", "user", "A user message"),
            message("blank-assistant", "assistant", "   ")
        )

        assertNull(buildEscalationPayload(messages, "missing", SwarmRecipe.WAR_ROOM))
        assertNull(buildEscalationPayload(messages, "user-target", SwarmRecipe.WAR_ROOM))
        assertNull(buildEscalationPayload(messages, "blank-assistant", SwarmRecipe.DEEP_RESEARCH))
        assertNull(buildEscalationPayload(emptyList<MessageEntity>(), "missing", SwarmRecipe.WAR_ROOM))
    }

    @Test
    fun safeMarkdownFileNamePreservesArabicAndSanitizesForbiddenCharacters() {
        assertEquals(
            "خطة-تطوير-ZUNO.md",
            buildSafeMarkdownFileName("خطة تطوير ZUNO")
        )
        assertEquals(
            "a-b-c-d-e-f-g-h-i-j.md",
            buildSafeMarkdownFileName("a/b\\c:d*e?f\"g<h>i|j")
        )
    }

    @Test
    fun safeMarkdownFileNameAvoidsDuplicateExtensionAndCapsBaseLength() {
        assertEquals("Release-notes.md", buildSafeMarkdownFileName("  Release notes.MD   "))
        assertEquals("topic.md", buildSafeMarkdownFileName("topic.md"))
        assertEquals(53, buildSafeMarkdownFileName("x".repeat(90)).length)
        assertEquals("x".repeat(50) + ".md", buildSafeMarkdownFileName("x".repeat(90)))
    }

    @Test
    fun safeMarkdownFileNameUsesUtcTimestampFallbackForBlankOrSymbolsOnlyTitles() {
        assertEquals(
            "zuno-export-20231114-2213.md",
            buildSafeMarkdownFileName("   ", timestampMillis = 1_700_000_000_000L, timeZone = utc)
        )
        assertEquals(
            "custom-20231114-2213.md",
            buildSafeMarkdownFileName(
                "🔥✨",
                fallbackPrefix = "custom",
                timestampMillis = 1_700_000_000_000L,
                timeZone = utc
            )
        )
    }

    @Test
    fun messageMarkdownPreservesRawLatexAndMarkdownWithoutBiDiOrNbspCharacters() {
        val raw = "Equation: \$x^2 + \\frac{1}{2}\$\n\n**bold** and [link](https://example.com)"
        val markdown = formatMessageToMarkdown(
            conversationTitle = "Math notes",
            message = message("assistant-target", "assistant", raw, modelId = "gemini-test"),
            timeZone = utc
        )

        assertTrue(markdown.contains(raw))
        assertTrue(markdown.contains("# Math notes"))
        assertTrue(markdown.contains("- Date: 2023-11-14 22:13"))
        assertTrue(markdown.contains("- Model: gemini-test"))
        assertTrue(markdown.contains("- Mode: Chat"))
        assertFalse(markdown.contains("\u2066"))
        assertFalse(markdown.contains("\u2069"))
        assertFalse(markdown.contains("\u00A0"))
    }

    @Test
    fun traceMarkdownGroupsWavesMapsWebSearcherToAnalystAndEscapesClosingDetailsTags() {
        val result = formatSwarmTraceDetailsMarkdown(
            trace(
                listOf(
                    lane("wave-2", 2, SwarmAgentRole.WEB_SEARCHER, "Web findings", "Second wave result"),
                    lane("wave-1", 1, SwarmAgentRole.PLANNER, "Plan", "First wave result </details> and </DETAILS>"),
                    lane("wave-2b", 2, SwarmAgentRole.VERIFIER, "Check", "Verified")
                )
            )
        )

        assertTrue(result.startsWith("<details>\n<summary>Agent Swarm Trace — War Room"))
        assertTrue(result.contains("### Wave 1"))
        assertTrue(result.contains("### Wave 2"))
        assertTrue(result.indexOf("### Wave 1") < result.indexOf("### Wave 2"))
        assertTrue(result.contains("#### ANALYST — Web findings"))
        assertTrue(result.contains("First wave result &lt;/details> and &lt;/DETAILS>"))
        assertFalse(result.contains("First wave result </details>"))
        assertTrue(result.endsWith("</details>"))
    }

    @Test
    fun messageMarkdownIncludesTraceOnlyWhenRequested() {
        val message = message("assistant-target", "assistant", "Answer")
        val runTrace = trace(listOf(lane("lane-1", 1, SwarmAgentRole.WEB_SEARCHER, "Search", "Found sources")))

        val included = formatMessageToMarkdown("Report", message, runTrace, includeTrace = true, timeZone = utc)
        val omitted = formatMessageToMarkdown("Report", message, runTrace, includeTrace = false, timeZone = utc)

        assertTrue(included.contains("<details>"))
        assertTrue(included.contains("#### ANALYST — Search"))
        assertFalse(omitted.contains("<details>"))
        assertTrue(omitted.contains("Answer"))
    }

    @Test
    fun conversationMarkdownIncludesAttachmentsChronologicalMessagesAndPerMessageTraces() {
        val userMessage = message("user-1", "user", "First user turn", createdAt = 1_700_000_000_000L)
        val assistantMessage = message("assistant-1", "assistant", "Second assistant turn", createdAt = 1_700_000_060_000L)
        val userTrace = trace(listOf(lane("lane-1", 1, SwarmAgentRole.PLANNER, "Planning", "Trace for user")))
        val assistantTrace = trace(listOf(lane("lane-2", 1, SwarmAgentRole.WEB_SEARCHER, "Research", "Trace for assistant")))

        val markdown = formatConversationToMarkdown(
            conversation(),
            listOf(userMessage, assistantMessage),
            tracesByMessageId = mapOf("user-1" to userTrace, "assistant-1" to assistantTrace),
            attachmentLabelsByMessageId = mapOf("user-1" to listOf("diagram.png", "brief.pdf")),
            exportedAtMillis = 1_700_000_120_000L,
            timeZone = utc
        )

        assertTrue(markdown.contains("> Attachments: diagram.png, brief.pdf"))
        assertTrue(markdown.indexOf("First user turn") < markdown.indexOf("Second assistant turn"))
        assertTrue(markdown.contains("Trace for user"))
        assertTrue(markdown.contains("Trace for assistant"))
        assertTrue(markdown.contains("#### ANALYST — Research"))
        assertTrue(markdown.contains("- Messages: 2"))
    }

    @Test
    fun conversationMarkdownHasStableEmptyFallbackAndCanOmitAllTraces() {
        val emptyExport = formatConversationToMarkdown(
            conversation(title = "  "),
            emptyList<MessageEntity>(),
            exportedAtMillis = 1_700_000_000_000L,
            timeZone = utc
        )
        val noTraceExport = formatConversationToMarkdown(
            conversation(),
            listOf(message("assistant-1", "assistant", "Plain response")),
            tracesByMessageId = mapOf(
                "assistant-1" to trace(
                    listOf(lane("lane-1", 1, SwarmAgentRole.PLANNER, "Plan", "Hidden trace"))
                )
            ),
            includeTraces = false,
            exportedAtMillis = 1_700_000_000_000L,
            timeZone = utc
        )

        assertTrue(emptyExport.contains("# ZUNO Conversation"))
        assertTrue(emptyExport.contains("- Messages: 0"))
        assertTrue(emptyExport.contains("_No messages in this conversation._"))
        assertTrue(noTraceExport.contains("Plain response"))
        assertFalse(noTraceExport.contains("<details>"))
        assertFalse(noTraceExport.contains("Hidden trace"))
    }

    @Test
    fun customSquadEscalationAndDisplayLabelsPreserveSquadIdentity() {
        val squad = CustomSquad(
            id = "android-review", name = "Android Code Review",
            pattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
            members = listOf(
                CustomSquadMember("ui", "UI Reviewer", "Review UI"),
                CustomSquadMember("security", "Security Reviewer", "Review security")
            )
        )
        val payload = buildEscalationPayload(
            messages = listOf(
                message("question", "user", "Review this implementation"),
                message("assistant-target", "assistant", "Initial review")
            ),
            targetMessageId = "assistant-target",
            recipe = SwarmRecipe.CUSTOM_SQUAD,
            customSquad = squad
        )
        assertNotNull(payload)
        assertEquals("Squad (Android Code Review) — Review this implementation", payload!!.persistedUserContent)
        assertTrue(payload.engineQuery.contains("Android Code Review"))
        assertEquals("Squad · Android Code Review", formatSwarmRecipeDisplayLabel(SwarmRecipe.CUSTOM_SQUAD, squad.name))
        assertEquals("SPECIALIST", formatSwarmRoleDisplayLabel(SwarmAgentRole.SPECIALIST))
    }

    @Test
    fun customSquadMarkdownExportIncludesSquadNameAndSpecialistRoleInsideDetails() {
        val squadLane = lane(
            "specialist-1", 1, SwarmAgentRole.SPECIALIST, "Compose Reviewer", "Reviewed the Compose state flow."
        )
        val runTrace = trace(listOf(squadLane), SwarmRecipe.CUSTOM_SQUAD).copy(
            customSquadName = "Android Code Review"
        )
        val markdown = formatMessageToMarkdown(
            "Custom squad report",
            message("assistant-target", "assistant", "Final squad answer"),
            runTrace,
            includeTrace = true,
            timeZone = utc
        )
        assertTrue(markdown.contains("- Mode: Agent · Squad · Android Code Review"))
        assertTrue(markdown.contains("<details>"))
        assertTrue(markdown.contains("<summary>Agent Swarm Trace — Squad · Android Code Review"))
        assertTrue(markdown.contains("#### SPECIALIST — Compose Reviewer"))
        assertTrue(markdown.contains("Reviewed the Compose state flow."))
        assertTrue(markdown.endsWith("</details>"))
    }

    @Test
    fun userEscalationMetadataRoundTripsAndPreservesOtherJsonKeys() {
        val warRoom = UserEscalationMetadata(
            recipe = SwarmRecipe.WAR_ROOM,
            targetMessageId = "assistant-war-room",
            includesTargetReply = true,
            priorMessagesCount = 0,
            originalQuestion = "Explain Kotlin coroutines"
        )
        val encodedWarRoom = encodeUserEscalationMetadata(warRoom, """{"customFlag":true}""")
        assertTrue(encodedWarRoom.contains("\"customFlag\":true"))
        assertEquals(warRoom, decodeUserEscalationMetadata(encodedWarRoom))

        val customSquad = UserEscalationMetadata(
            recipe = SwarmRecipe.CUSTOM_SQUAD,
            customSquadName = "Android Code Review",
            targetMessageId = "assistant-squad",
            includesTargetReply = true,
            priorMessagesCount = 2,
            originalQuestion = "Review this"
        )
        val encodedCustomSquad = encodeUserEscalationMetadata(customSquad, encodedWarRoom)
        assertTrue(encodedCustomSquad.contains("\"customFlag\":true"))
        assertEquals(customSquad, decodeUserEscalationMetadata(encodedCustomSquad))

        assertNull(decodeUserEscalationMetadata(null))
        assertNull(decodeUserEscalationMetadata(""))
        assertNull(decodeUserEscalationMetadata("   "))
        assertNull(decodeUserEscalationMetadata("{malformed"))
        assertNull(decodeUserEscalationMetadata("""{"unrelated":true}"""))
    }

    @Test
    fun nestedEscalationExtractsCleanOriginalQuestionFromMetadata() {
        val metadata = UserEscalationMetadata(
            recipe = SwarmRecipe.WAR_ROOM,
            targetMessageId = "older-assistant",
            originalQuestion = "Explain Kotlin coroutines"
        )
        val priorEscalationUser = message(
            id = "prior-escalation",
            role = "user",
            content = "Verify in War Room — Explain Kotlin coroutines",
            generationSettingsJson = encodeUserEscalationMetadata(metadata)
        )
        val payload = buildEscalationPayload(
            messages = listOf(
                message("older-assistant", "assistant", "Initial explanation"),
                priorEscalationUser,
                message("assistant-target", "assistant", "A follow-up reply")
            ),
            targetMessageId = "assistant-target",
            recipe = SwarmRecipe.DEEP_RESEARCH
        )

        assertNotNull(payload)
        assertEquals("Explain Kotlin coroutines", payload!!.targetQuestionPreview)
        assertEquals("Deep Analysis escalation — Explain Kotlin coroutines", payload.persistedUserContent)
        assertTrue(payload.engineQuery.contains("ORIGINAL QUESTION:\nExplain Kotlin coroutines"))
        assertFalse(payload.targetQuestionPreview.contains("Verify in War Room"))
        assertFalse(payload.persistedUserContent.contains("Verify in War Room"))
        assertFalse(payload.engineQuery.contains("Verify in War Room —"))
    }

    @Test
    fun legacyNestedEscalationStripsPrefixesWithoutPatternMatching() {
        val legacyWarRoom = "Verify in War Room — Deep Analysis escalation: How does Room migrate?"
        assertEquals("How does Room migrate?", stripLegacyEscalationPrefixes(legacyWarRoom))
        val warRoomPayload = buildEscalationPayload(
            messages = listOf(
                message("legacy-user", "user", legacyWarRoom, generationSettingsJson = null),
                message("assistant-target", "assistant", "Legacy reply")
            ),
            targetMessageId = "assistant-target",
            recipe = SwarmRecipe.WAR_ROOM
        )
        assertNotNull(warRoomPayload)
        assertEquals("How does Room migrate?", warRoomPayload!!.targetQuestionPreview)
        assertFalse(warRoomPayload.persistedUserContent.contains("Deep Analysis escalation"))
        assertFalse(warRoomPayload.engineQuery.contains("Deep Analysis escalation"))

        val legacySquad = "Squad (Android Code Review) — Review this"
        assertEquals("Review this", stripLegacyEscalationPrefixes(legacySquad))
        val squadPayload = buildEscalationPayload(
            messages = listOf(
                message("legacy-squad-user", "user", legacySquad, generationSettingsJson = null),
                message("squad-assistant-target", "assistant", "Legacy squad reply")
            ),
            targetMessageId = "squad-assistant-target",
            recipe = SwarmRecipe.CUSTOM_SQUAD,
            customSquad = CustomSquad(
                id = "android-review",
                name = "Android Code Review",
                pattern = CustomSquadPattern.PARALLEL_SPECIALISTS,
                members = listOf(CustomSquadMember("ui", "UI Reviewer", "Review UI"))
            )
        )
        assertNotNull(squadPayload)
        assertEquals("Review this", squadPayload!!.targetQuestionPreview)
        assertEquals("Squad (Android Code Review) — Review this", squadPayload.persistedUserContent)
        assertFalse(squadPayload.persistedUserContent.contains("Squad (Android Code Review) — Squad (Android Code Review)"))

        val normalQuestion = "اشرح Kotlin coroutines باختصار — please include an example"
        assertEquals(normalQuestion, stripLegacyEscalationPrefixes(normalQuestion))
        assertEquals(
            normalQuestion,
            extractCleanOriginalQuestion(
                message("normal-user", "user", normalQuestion, generationSettingsJson = null)
            )
        )
    }

    @Test
    fun escalationWithoutPrecedingUserMessageLeavesQuestionEmpty() {
        val payload = buildEscalationPayload(
            messages = listOf(message("assistant-first", "assistant", "A first reply")),
            targetMessageId = "assistant-first",
            recipe = SwarmRecipe.WAR_ROOM
        )

        assertNotNull(payload)
        assertEquals("", payload!!.targetQuestionPreview)
        assertEquals("", payload.escalationMetadata.originalQuestion)
    }

    @Test
    fun escalationBadgeFormatsSingularPluralZeroPriorAndCustomSquad() {
        assertEquals(
            "↪ Escalated to War Room · Includes target reply",
            formatEscalationBadgeText(
                UserEscalationMetadata(SwarmRecipe.WAR_ROOM, priorMessagesCount = 0)
            )
        )
        assertEquals(
            "↪ Escalated to Deep Analysis · Includes target reply + 1 prior message",
            formatEscalationBadgeText(
                UserEscalationMetadata(SwarmRecipe.DEEP_RESEARCH, priorMessagesCount = 1)
            )
        )
        assertEquals(
            "↪ Escalated to Best-of-N · Includes target reply + 3 prior messages",
            formatEscalationBadgeText(
                UserEscalationMetadata(SwarmRecipe.BEST_OF_N, priorMessagesCount = 3)
            )
        )
        assertEquals(
            "↪ Escalated to Squad · Android Code Review · Includes target reply + 2 prior messages",
            formatEscalationBadgeText(
                UserEscalationMetadata(
                    SwarmRecipe.CUSTOM_SQUAD,
                    customSquadName = "Android Code Review",
                    priorMessagesCount = 2
                )
            )
        )
    }

}
