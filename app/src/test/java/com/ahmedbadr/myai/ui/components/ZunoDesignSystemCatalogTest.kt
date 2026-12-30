package com.ahmedbadr.myai.ui.components

import com.ahmedbadr.myai.gemini.ModelCapabilityRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZunoDesignSystemCatalogTest {

    private val catalogModels = ModelCapabilityRegistry.chatModels.map { it.id to it.displayName }

    @Test
    fun groupZunoModels_preservesAllCatalogModelsWithoutDuplicatesOrDrops() {
        val sections = groupZunoModels(catalogModels)
        val groupedIds = sections.flatMap { section -> section.items.map { it.id } }

        assertEquals(10, catalogModels.size)
        assertEquals(10, groupedIds.size)
        assertEquals(catalogModels.map { it.first }.toSet(), groupedIds.toSet())
        assertEquals(10, groupedIds.toSet().size)
    }

    @Test
    fun groupZunoModels_usesExactSectionOrderAndExpectedClassificationsAndBadges() {
        val sections = groupZunoModels(catalogModels)

        assertEquals(
            listOf(
                ZunoModelGroup.FAST_RECOMMENDED,
                ZunoModelGroup.ADVANCED,
                ZunoModelGroup.OPEN_GEMMA,
                ZunoModelGroup.LEGACY
            ),
            sections.map { it.group }
        )

        val options = sections.flatMap { it.items }.associateBy { it.id }
        assertEquals(ZunoModelGroup.FAST_RECOMMENDED, sections.first { section -> section.items.any { it.id == "gemini-3.5-flash-lite" } }.group)
        assertEquals("Fastest", options.getValue("gemini-3.5-flash-lite").badge)
        assertEquals(ZunoModelGroup.FAST_RECOMMENDED, sections.first { section -> section.items.any { it.id == "gemini-3.1-flash-lite" } }.group)
        assertEquals("Fastest", options.getValue("gemini-3.1-flash-lite").badge)
        assertEquals("Preview", options.getValue("gemini-3-flash-preview").badge)

        assertEquals(ZunoModelGroup.ADVANCED, sections.first { section -> section.items.any { it.id == "gemini-4-hydrogen" } }.group)
        assertEquals("Heavy reasoning", options.getValue("gemini-4-hydrogen").badge)
        assertEquals(ZunoModelGroup.ADVANCED, sections.first { section -> section.items.any { it.id == "gemini-helium" } }.group)
        assertEquals("Heavy reasoning", options.getValue("gemini-helium").badge)

        assertEquals(ZunoModelGroup.OPEN_GEMMA, sections.first { section -> section.items.any { it.id == "gemma-4-26b-a4b-it" } }.group)
        assertEquals("Open", options.getValue("gemma-4-26b-a4b-it").badge)
        assertEquals(ZunoModelGroup.OPEN_GEMMA, sections.first { section -> section.items.any { it.id == "gemma-4-31b-it" } }.group)
        assertEquals("Open", options.getValue("gemma-4-31b-it").badge)

        assertEquals(ZunoModelGroup.LEGACY, sections.first { section -> section.items.any { it.id == "gemini-2.5-flash-lite" } }.group)
        assertEquals("Legacy", options.getValue("gemini-2.5-flash-lite").badge)
    }

    @Test
    fun groupZunoModels_omitsEmptySectionsForGemmaOnlySubset() {
        val gemmaModels = catalogModels.filter { it.first.startsWith("gemma-") }

        val sections = groupZunoModels(gemmaModels)

        assertEquals(1, sections.size)
        assertEquals(ZunoModelGroup.OPEN_GEMMA, sections.single().group)
        assertEquals(2, sections.single().items.size)
    }

    @Test
    fun groupZunoModels_fallsBackForUnknownFutureModelIds() {
        assertEquals(ZunoModelGroup.FAST_RECOMMENDED, classifyZunoModelGroup("gemini-5-flash-test"))
        assertEquals(ZunoModelGroup.ADVANCED, classifyZunoModelGroup("gemini-5-pro-test"))
    }

    @Test
    fun safetyCatalog_containsExactCategoriesThresholdsAndCleanLabels() {
        assertEquals(
            setOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT"
            ),
            ZunoSafetyCatalog.categories.map { it.key }.toSet()
        )
        assertEquals(4, ZunoSafetyCatalog.categories.size)

        val expectedThresholds = setOf(
            "HARM_BLOCK_THRESHOLD_UNSPECIFIED",
            "OFF",
            "BLOCK_NONE",
            "BLOCK_ONLY_HIGH",
            "BLOCK_MEDIUM_AND_ABOVE",
            "BLOCK_LOW_AND_ABOVE"
        )
        assertEquals(expectedThresholds, ZunoSafetyCatalog.thresholds.map { it.key }.toSet())
        assertEquals(6, ZunoSafetyCatalog.thresholds.size)

        val blockOptions = ZunoSafetyCatalog.thresholds.filter { it.key.startsWith("BLOCK_") && it.key != "BLOCK_NONE" }
        assertEquals(
            listOf(
                "Block few" to "High only",
                "Block some" to "Medium and high",
                "Block most" to "Low, medium and high"
            ),
            blockOptions.map { it.title to it.subtitle }
        )
        assertTrue(blockOptions.all { !it.subtitle.isNullOrBlank() })
        assertFalse(blockOptions.any { it.title.isBlank() })

        val expectedLabels = mapOf(
            "HARM_BLOCK_THRESHOLD_UNSPECIFIED" to "Google default",
            "OFF" to "Off",
            "BLOCK_NONE" to "Block none",
            "BLOCK_ONLY_HIGH" to "Block few",
            "BLOCK_MEDIUM_AND_ABOVE" to "Block some",
            "BLOCK_LOW_AND_ABOVE" to "Block most"
        )
        expectedLabels.forEach { (key, title) ->
            assertEquals(title, ZunoSafetyCatalog.selectedLabelFor(key))
        }
        assertEquals("UNKNOWN_THRESHOLD", ZunoSafetyCatalog.selectedLabelFor("UNKNOWN_THRESHOLD"))
    }
}
