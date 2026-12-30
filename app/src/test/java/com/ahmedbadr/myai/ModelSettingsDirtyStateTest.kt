package com.ahmedbadr.myai

import com.ahmedbadr.myai.gemini.ModelCapability
import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ModelSafetySetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSettingsDirtyStateTest {

    @Test
    fun unchangedDefaultsAreNotDirtyAcrossRepresentativeCapabilities() {
        listOf(
            "gemini-3.5-flash-lite",
            "gemini-2.5-flash-lite",
            "gemma-4-26b-a4b-it"
        ).forEach { modelId ->
            val capability = ModelCapabilityRegistry.require(modelId)
            val defaults = ModelCapabilityRegistry.defaultSettings(modelId)

            assertFalse(
                hasUnsavedModelSettingsChanges(
                    capability = capability,
                    persisted = defaults,
                    thinkingLevel = defaults.thinkingLevel,
                    maxOutputTokensText = defaults.maxOutputTokens.toString(),
                    thinkingBudgetText = defaults.thinkingBudget?.toString().orEmpty(),
                    systemInstruction = defaults.systemInstruction,
                    creativity = defaults.creativity,
                    safetySettings = defaults.safetySettings
                )
            )
        }
    }

    @Test
    fun unspecifiedSafetyEntriesAreEquivalentToOmittedEntries() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val persisted = ModelCapabilityRegistry.defaultSettings(capability.id)
        val explicitUnspecified = listOf(
            ModelSafetySetting(
                category = "HARM_CATEGORY_HARASSMENT",
                threshold = "HARM_BLOCK_THRESHOLD_UNSPECIFIED"
            )
        )

        assertEquals(emptyMap<String, String>(), normalizeSafetySettingsMap(explicitUnspecified))
        assertFalse(
            hasUnsavedModelSettingsChanges(
                capability = capability,
                persisted = persisted,
                thinkingLevel = persisted.thinkingLevel,
                maxOutputTokensText = persisted.maxOutputTokens.toString(),
                thinkingBudgetText = "",
                systemInstruction = persisted.systemInstruction,
                creativity = persisted.creativity,
                safetySettings = explicitUnspecified
            )
        )
    }

    @Test
    fun supportedThinkingLevelOutputTokensInstructionAndSafetyChangesAreDirty() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val defaults = ModelCapabilityRegistry.defaultSettings(capability.id)

        assertDirty(capability, defaults, thinkingLevel = capability.thinkingLevels.first { it != defaults.thinkingLevel })
        assertDirty(capability, defaults, maxOutputTokensText = (defaults.maxOutputTokens - 1).toString())
        assertDirty(capability, defaults, systemInstruction = "Answer concisely.")
        assertDirty(
            capability,
            defaults,
            safetySettings = listOf(
                ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_LOW_AND_ABOVE")
            )
        )
    }

    @Test
    fun thinkingBudgetChangesAreTrackedOnlyWhenCapabilitySupportsThem() {
        val budgetCapability = ModelCapabilityRegistry.require("gemini-2.5-flash-lite")
        val budgetDefaults = ModelCapabilityRegistry.defaultSettings(budgetCapability.id)

        assertTrue(
            hasUnsavedModelSettingsChanges(
                capability = budgetCapability,
                persisted = budgetDefaults,
                thinkingLevel = budgetDefaults.thinkingLevel,
                maxOutputTokensText = budgetDefaults.maxOutputTokens.toString(),
                thinkingBudgetText = "1024",
                systemInstruction = budgetDefaults.systemInstruction,
                creativity = budgetDefaults.creativity,
                safetySettings = budgetDefaults.safetySettings
            )
        )

        val noBudgetCapability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val noBudgetDefaults = ModelCapabilityRegistry.defaultSettings(noBudgetCapability.id)
        assertFalse(
            hasUnsavedModelSettingsChanges(
                capability = noBudgetCapability,
                persisted = noBudgetDefaults,
                thinkingLevel = noBudgetDefaults.thinkingLevel,
                maxOutputTokensText = noBudgetDefaults.maxOutputTokens.toString(),
                thinkingBudgetText = "1024",
                systemInstruction = noBudgetDefaults.systemInstruction,
                creativity = noBudgetDefaults.creativity,
                safetySettings = noBudgetDefaults.safetySettings
            )
        )
    }

    @Test
    fun samplingChangesAreTrackedAndUnsupportedFeaturesAreIgnored() {
        val samplingCapability = ModelCapabilityRegistry.require("gemma-4-26b-a4b-it")
        val samplingDefaults = ModelCapabilityRegistry.defaultSettings(samplingCapability.id)
        assertTrue(samplingCapability.supportsSampling)
        assertDirty(samplingCapability, samplingDefaults, creativity = "creative")

        val standardCapability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val standardDefaults = ModelCapabilityRegistry.defaultSettings(standardCapability.id)
        assertFalse(
            hasUnsavedModelSettingsChanges(
                capability = standardCapability,
                persisted = standardDefaults,
                thinkingLevel = standardDefaults.thinkingLevel,
                maxOutputTokensText = standardDefaults.maxOutputTokens.toString(),
                thinkingBudgetText = "",
                systemInstruction = standardDefaults.systemInstruction,
                creativity = "creative",
                safetySettings = standardDefaults.safetySettings
            )
        )

        assertFalse(samplingCapability.supportsSafetySettings)
        assertFalse(
            hasUnsavedModelSettingsChanges(
                capability = samplingCapability,
                persisted = samplingDefaults,
                thinkingLevel = samplingDefaults.thinkingLevel,
                maxOutputTokensText = samplingDefaults.maxOutputTokens.toString(),
                thinkingBudgetText = "",
                systemInstruction = samplingDefaults.systemInstruction,
                creativity = samplingDefaults.creativity,
                safetySettings = listOf(
                    ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_LOW_AND_ABOVE")
                )
            )
        )
    }

    @Test
    fun draftValidationRejectsInvalidOutputTokenBoundsAndNonNumericValues() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val defaults = ModelCapabilityRegistry.defaultSettings(capability.id)
        val invalidValues = listOf("0", "-1", (capability.maxOutputTokens + 1).toString(), "not-a-number")

        invalidValues.forEach { outputText ->
            assertFalse(
                isModelSettingsDraftValid(
                    capability,
                    defaults.thinkingLevel,
                    outputText,
                    ""
                )
            )
            assertNull(
                buildModelGenerationSettingsFromDraft(
                    capability,
                    defaults.thinkingLevel,
                    outputText,
                    "",
                    defaults.systemInstruction,
                    defaults.creativity,
                    defaults.safetySettings
                )
            )
        }
    }

    @Test
    fun draftValidationRejectsOutOfRangeThinkingBudgets() {
        val capability = ModelCapabilityRegistry.require("gemini-2.5-flash-lite")
        val defaults = ModelCapabilityRegistry.defaultSettings(capability.id)
        val invalidBudgets = listOf("-1", "24577", "not-a-number")

        invalidBudgets.forEach { budgetText ->
            assertFalse(
                isModelSettingsDraftValid(
                    capability,
                    defaults.thinkingLevel,
                    defaults.maxOutputTokens.toString(),
                    budgetText
                )
            )
            assertNull(
                buildModelGenerationSettingsFromDraft(
                    capability,
                    defaults.thinkingLevel,
                    defaults.maxOutputTokens.toString(),
                    budgetText,
                    defaults.systemInstruction,
                    defaults.creativity,
                    defaults.safetySettings
                )
            )
        }
    }

    @Test
    fun validDraftBuildsExpectedGenerationSettings() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val safety = listOf(
            ModelSafetySetting("HARM_CATEGORY_HARASSMENT", "BLOCK_MEDIUM_AND_ABOVE")
        )

        assertTrue(isModelSettingsDraftValid(capability, "high", "2048", ""))
        val built = buildModelGenerationSettingsFromDraft(
            capability = capability,
            thinkingLevel = "high",
            maxOutputTokensText = "2048",
            thinkingBudgetText = "",
            systemInstruction = "Be precise.",
            creativity = "creative",
            safetySettings = safety
        )

        assertNotNull(built)
        assertEquals(
            ModelGenerationSettings(
                thinkingLevel = "high",
                maxOutputTokens = 2048,
                temperature = null,
                topP = capability.defaultTopP,
                topK = capability.defaultTopK,
                systemInstruction = "Be precise.",
                creativity = "balanced",
                safetySettings = safety
            ),
            built
        )
    }

    @Test
    fun validThinkingBudgetIsIncludedInBuiltSettings() {
        val capability = ModelCapabilityRegistry.require("gemini-2.5-flash-lite")
        val defaults = ModelCapabilityRegistry.defaultSettings(capability.id)

        assertTrue(
            isModelSettingsDraftValid(
                capability,
                defaults.thinkingLevel,
                defaults.maxOutputTokens.toString(),
                "1024"
            )
        )
        val built = buildModelGenerationSettingsFromDraft(
            capability,
            defaults.thinkingLevel,
            defaults.maxOutputTokens.toString(),
            "1024",
            defaults.systemInstruction,
            defaults.creativity,
            defaults.safetySettings
        )

        assertEquals(1024, built?.thinkingBudget)
    }

    private fun assertDirty(
        capability: ModelCapability,
        persisted: ModelGenerationSettings,
        thinkingLevel: String = persisted.thinkingLevel,
        maxOutputTokensText: String = persisted.maxOutputTokens.toString(),
        thinkingBudgetText: String = persisted.thinkingBudget?.toString().orEmpty(),
        systemInstruction: String = persisted.systemInstruction,
        creativity: String = persisted.creativity,
        safetySettings: List<ModelSafetySetting> = persisted.safetySettings
    ) {
        assertTrue(
            hasUnsavedModelSettingsChanges(
                capability = capability,
                persisted = persisted,
                thinkingLevel = thinkingLevel,
                maxOutputTokensText = maxOutputTokensText,
                thinkingBudgetText = thinkingBudgetText,
                systemInstruction = systemInstruction,
                creativity = creativity,
                safetySettings = safetySettings
            )
        )
    }
}
