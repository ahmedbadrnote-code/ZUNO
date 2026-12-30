package com.ahmedbadr.myai

import com.ahmedbadr.myai.swarm.SwarmPreFlightEstimate
import com.ahmedbadr.myai.swarm.SwarmRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AgentUnificationUiPolicyTest {

    @Test
    fun resolveAgentComposerPlaceholder_coversAllRecipes() {
        assertEquals("Ask Deep Analysis...", resolveAgentComposerPlaceholder(SwarmRecipe.DEEP_RESEARCH, null))
        assertEquals("Stress-test in War Room...", resolveAgentComposerPlaceholder(SwarmRecipe.WAR_ROOM, null))
        assertEquals("Compare answers in Best-of-N...", resolveAgentComposerPlaceholder(SwarmRecipe.BEST_OF_N, null))
        assertEquals("Ask Android Code Review...", resolveAgentComposerPlaceholder(SwarmRecipe.CUSTOM_SQUAD, "Android Code Review"))
        assertEquals("Ask your squad...", resolveAgentComposerPlaceholder(SwarmRecipe.CUSTOM_SQUAD, null))
        assertEquals("Ask your squad...", resolveAgentComposerPlaceholder(SwarmRecipe.CUSTOM_SQUAD, "   "))
    }

    @Test
    fun abbreviateSquadChipLabel_handlesEmptyAndShortNames() {
        assertEquals("Squads", abbreviateSquadChipLabel(null))
        assertEquals("Squads", abbreviateSquadChipLabel("   "))
        assertEquals("Code Review", abbreviateSquadChipLabel("Code Review"))
    }

    @Test
    fun abbreviateSquadChipLabel_truncatesLongNamesWithoutTrailingSpace() {
        val label = abbreviateSquadChipLabel("Android Code Review", maxChars = 11)

        assertEquals("Android Co…", label)
        assertEquals(true, label.length <= 11)
        assertFalse(label.dropLast(1).endsWith(" "))
        assertEquals("…", label.takeLast(1))
    }

    @Test
    fun formatAgentTopBarTelemetry_hidesLaneCountWhenNoKeysAreReady() {
        val estimate = SwarmPreFlightEstimate(
            estimatedCalls = 5,
            maxParallelLanes = 1,
            plannedAngles = 3,
            readyKeysCount = 0
        )

        assertEquals("No keys ready", formatAgentTopBarTelemetry(estimate))
        assertFalse(formatAgentTopBarTelemetry(estimate).contains("1x"))
    }

    @Test
    fun formatAgentTopBarTelemetry_treatsNegativeReadyKeyCountAsUnavailable() {
        val estimate = SwarmPreFlightEstimate(
            estimatedCalls = 5,
            maxParallelLanes = 1,
            plannedAngles = 3,
            readyKeysCount = -1
        )

        assertEquals("No keys ready", formatAgentTopBarTelemetry(estimate))
    }

    @Test
    fun formatAgentTopBarTelemetry_formatsAvailableCapacity() {
        val estimate = SwarmPreFlightEstimate(
            estimatedCalls = 9,
            maxParallelLanes = 4,
            plannedAngles = 5,
            readyKeysCount = 12
        )

        assertEquals("~9 calls · 4x · 12 keys", formatAgentTopBarTelemetry(estimate))
    }
}
