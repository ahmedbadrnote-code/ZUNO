package com.ahmedbadr.myai

import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSettingsOptionsTest {

    @Test
    fun maxOutputTokenOptionsRespectsGemini65kCeilingAndLabelsDefaultAndMax() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val options = maxOutputTokenOptions(capability)

        assertTrue(options.any { it.first == "2048" && it.second.contains("(Default)") })
        assertTrue(options.any { it.first == "65536" && it.second.contains("(Max)") })
        assertEquals(65536, options.map { it.first.toInt() }.maxOrNull())
    }

    @Test
    fun maxOutputTokenOptionsRespectsGemma32kCeiling() {
        val capability = ModelCapabilityRegistry.require("gemma-4-31b-it")
        val options = maxOutputTokenOptions(capability)

        assertTrue(options.any { it.first == "32768" && it.second.contains("(Max)") })
        assertFalse(options.any { it.first == "65536" })
        assertEquals(32768, options.map { it.first.toInt() }.maxOrNull())
    }

    @Test
    fun maxOutputTokenOptionsPreservesValidCustomSavedValue() {
        val capability = ModelCapabilityRegistry.require("gemini-3.5-flash-lite")
        val options = maxOutputTokenOptions(capability, currentValue = 1024)
        val values = options.map { it.first }

        assertTrue(values.contains("1024"))
        assertEquals(values.sortedBy { it.toInt() }, values)
        assertFalse(maxOutputTokenOptions(capability, currentValue = 70000).any { it.first == "70000" })
    }

    @Test
    fun thinkingBudgetOptionsOnlyEnabledForBudgetModelsAndPassRegistryValidation() {
        val modelId = "gemini-2.5-flash-lite"
        val capability = ModelCapabilityRegistry.require(modelId)
        val options = thinkingBudgetOptions(capability)

        assertEquals(listOf("", "0", "2048", "8192", "24576"), options.map { it.first })
        options.forEach { (value, _) ->
            val budget = value.takeIf { it.isNotEmpty() }?.toIntOrNull()
            ModelCapabilityRegistry.validate(
                modelId,
                ModelCapabilityRegistry.defaultSettings(modelId).copy(thinkingBudget = budget)
            )
        }
        assertTrue(thinkingBudgetOptions(ModelCapabilityRegistry.require("gemini-3.5-flash-lite")).isEmpty())
        assertTrue(thinkingBudgetOptions(ModelCapabilityRegistry.require("gemma-4-31b-it")).isEmpty())
    }

    @Test
    fun allMaxOutputTokenOptionsPassRegistryValidationAcrossRegisteredChatModels() {
        ModelCapabilityRegistry.chatModels.forEach { capability ->
            maxOutputTokenOptions(capability).forEach { (value, _) ->
                ModelCapabilityRegistry.validate(
                    capability.id,
                    ModelCapabilityRegistry.defaultSettings(capability.id).copy(
                        maxOutputTokens = value.toInt()
                    )
                )
            }
        }
    }
}
