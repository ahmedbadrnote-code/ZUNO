package com.ahmedbadr.myai.swarm

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class CustomSquadStoreTest {
    private class MemoryStore : SwarmKeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) { values[key] = value }
    }

    private fun squad(
        id: String = "user-squad",
        name: String = "  My Squad  ",
        members: List<CustomSquadMember> = listOf(
            CustomSquadMember("one", " One ", " First ", 0.2),
            CustomSquadMember("two", " Two ", " Second ", 0.8)
        )
    ) = CustomSquad(
        id = id, name = name, badge = " TEST ", description = " Description ",
        pattern = CustomSquadPattern.PARALLEL_SPECIALISTS, members = members,
        judgeInstruction = " Judge "
    )

    @Test
    fun builtInTemplatesExposeExpectedNamesPatternsAndMemberCounts() {
        val templates = builtInCustomSquads()
        assertEquals(3, templates.size)
        assertEquals(
            listOf("Android Code Review", "Study & Simplifier", "Decision & Risk Strategy"),
            templates.map { it.name }
        )
        assertTrue(templates.all { it.isBuiltIn && it.members.size in 2..5 })
        assertEquals(
            listOf(
                CustomSquadPattern.PARALLEL_SPECIALISTS,
                CustomSquadPattern.LEAD_AND_CRITICS,
                CustomSquadPattern.PARALLEL_SPECIALISTS
            ),
            templates.map { it.pattern }
        )
    }

    @Test
    fun sanitizerTrimsCapsClampsPadsAndForcesUserOwnership() {
        val oversized = squad(
            id = "  custom-id  ",
            name = " n ".repeat(40),
            members = (1..7).map { index ->
                CustomSquadMember("id-$index", " member ".repeat(8), " instruction ".repeat(100), if (index == 1) -2.0 else 2.0)
            }
        ).copy(badge = " badge ".repeat(5), description = " description ".repeat(30), judgeInstruction = " judge ".repeat(300), isBuiltIn = true)
        val sanitized = sanitizeCustomSquad(oversized, forceUserOwned = true)
        assertEquals("custom-id", sanitized.id)
        assertEquals(48, sanitized.name.length)
        assertEquals(12, sanitized.badge.length)
        assertEquals(160, sanitized.description.length)
        assertEquals(1_200, sanitized.judgeInstruction.length)
        assertEquals(MAX_CUSTOM_SQUAD_MEMBERS, sanitized.members.size)
        assertEquals(0.0, sanitized.members.first().temperature, 0.0)
        assertEquals(1.0, sanitized.members.last().temperature, 0.0)
        assertFalse(sanitized.isBuiltIn)

        val padded = sanitizeCustomSquad(squad(members = listOf(CustomSquadMember("only", "Solo", "Task"))))
        assertEquals(MIN_CUSTOM_SQUAD_MEMBERS, padded.members.size)
        assertNotEquals(padded.members[0].id, padded.members[1].id)
        assertEquals("My Squad", padded.name)
        assertEquals("TEST", padded.badge)
        assertEquals("Judge", padded.judgeInstruction)
    }

    @Test
    fun storePersistsReloadsAndProtectsBuiltInIds() {
        val memory = MemoryStore()
        val first = CustomSquadStore(memory)
        val saved = first.upsertUserSquad(squad())
        val reloaded = CustomSquadStore(memory)
        assertEquals(saved, reloaded.loadUserSquads().single())
        assertFalse(saved.isBuiltIn)

        val collision = reloaded.upsertUserSquad(squad(id = BUILTIN_SQUAD_ANDROID_CODE_REVIEW))
        assertNotEquals(BUILTIN_SQUAD_ANDROID_CODE_REVIEW, collision.id)
        assertEquals("Android Code Review", reloaded.findSquadById(BUILTIN_SQUAD_ANDROID_CODE_REVIEW)?.name)
        assertEquals(5, reloaded.loadAllSquads().size)
        assertEquals(builtInCustomSquads().map { it.id }, reloaded.loadAllSquads().take(3).map { it.id })
        assertEquals(builtInCustomSquads().first(), reloaded.resolveSquad("missing"))
        assertEquals(builtInCustomSquads().first(), reloaded.resolveSquad(null))
    }

    @Test
    fun cloneCreatesEditableCopyWithDistinctMemberIdsWithoutChangingTemplate() {
        val store = CustomSquadStore(MemoryStore())
        val template = builtInCustomSquads().first()
        val clone = store.cloneSquad(template, "cloned-template")
        assertEquals("Android Code Review (Copy)", clone.name)
        assertFalse(clone.isBuiltIn)
        assertEquals(template.members.map { it.name }, clone.members.map { it.name })
        assertTrue(clone.members.map { it.id }.toSet().intersect(template.members.map { it.id }.toSet()).isEmpty())
        assertEquals(template, builtInCustomSquads().first())
        assertEquals(clone, store.findSquadById(clone.id))
    }

    @Test
    fun deleteRemovesUserSquadsAndRefusesBuiltInTemplates() {
        val store = CustomSquadStore(MemoryStore())
        val saved = store.upsertUserSquad(squad())
        assertTrue(store.deleteUserSquad(saved.id))
        assertNull(store.findSquadById(saved.id))
        assertFalse(store.deleteUserSquad(BUILTIN_SQUAD_ANDROID_CODE_REVIEW))
        assertFalse(store.deleteUserSquad("unknown"))
    }

    @Test
    fun malformedSquadJsonFallsBackToNoUserSquads() {
        val memory = MemoryStore().apply { values["swarm_custom_squads_v1"] = "{ malformed" }
        val store = CustomSquadStore(memory)
        assertTrue(store.loadUserSquads().isEmpty())
        assertEquals(3, store.loadAllSquads().size)
    }

    @Test
    fun preferencesRoundTripCustomSquadAndDecodeLegacyMissingSelection() {
        val memory = MemoryStore()
        val store = SwarmPreferencesStore(memory)
        val config = SwarmConfig(recipe = SwarmRecipe.CUSTOM_SQUAD, selectedCustomSquadId = "selected-squad")
        store.saveConfig(config)
        assertEquals(config, store.loadConfig())

        memory.values["swarm_config"] = """{"recipe":"CUSTOM_SQUAD"}"""
        val legacy = store.loadConfig()
        assertEquals(SwarmRecipe.CUSTOM_SQUAD, legacy.recipe)
        assertNull(legacy.selectedCustomSquadId)
    }

    @Test
    fun blackBoxPersistsSquadNameAndReadsLegacyTraceWithoutIt() {
        val directory = Files.createTempDirectory("custom-squad-trace").toFile()
        try {
            val store = SwarmBlackBoxStore(directory)
            val trace = SwarmRunTrace(
                runId = "run-custom", conversationId = "conversation-custom",
                recipe = SwarmRecipe.CUSTOM_SQUAD, preset = SwarmPreset.BALANCED,
                query = "Review", startedAtMillis = 10L, completedAtMillis = 20L,
                lanes = listOf(
                    SwarmLaneTrace("specialist", 1, SwarmAgentRole.SPECIALIST, "Reviewer", "model", "Account",
                        SwarmLaneStatus.COMPLETED, outputText = "Finding")
                ),
                customSquadName = "Android Code Review"
            )
            assertTrue(store.saveTrace(trace))
            val loaded = store.loadTraceForMessage("conversation-custom", "run-custom")
            assertEquals(SwarmRecipe.CUSTOM_SQUAD, loaded?.recipe)
            assertEquals("Android Code Review", loaded?.customSquadName)
            assertEquals(SwarmAgentRole.SPECIALIST, loaded?.lanes?.single()?.role)

            val legacyDirectory = Files.createTempDirectory("legacy-squad-trace").toFile()
            try {
                File(legacyDirectory, "trace_legacy__legacy-run.json").writeText(
                    """{"runId":"legacy-run","conversationId":"legacy","recipe":"CUSTOM_SQUAD","preset":"BALANCED","query":"old","startedAtMillis":1,"completedAtMillis":2,"lanes":[],"verifiedSources":[]}"""
                )
                val legacy = SwarmBlackBoxStore(legacyDirectory).loadTraceForMessage("legacy", "legacy-run")
                assertNotNull(legacy)
                assertNull(legacy?.customSquadName)
            } finally {
                legacyDirectory.deleteRecursively()
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
