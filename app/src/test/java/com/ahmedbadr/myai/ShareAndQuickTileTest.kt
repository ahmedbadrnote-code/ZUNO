package com.ahmedbadr.myai

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareAndQuickTileTest {

    @Test
    fun combineSharedTextMergesDistinctSubjectAndBodyWithoutDuplication() {
        assertEquals(
            "Meeting notes\n\nPlease summarize the decisions.",
            combineSharedText("  Meeting notes  ", " Please summarize the decisions. ")
        )
        assertEquals(
            "Meeting notes include the action items.",
            combineSharedText("Meeting notes", "Meeting notes include the action items.")
        )
    }

    @Test
    fun combineSharedTextTrimsBlankInputsAndCapsLength() {
        assertEquals("", combineSharedText("  ", "\n  "))
        assertEquals("abcde", combineSharedText(null, "  abcdef  ", maxChars = 5))
    }

    @Test
    fun classifySharedMimeTypeRoutesImageAudioDocumentAndRejectsUnsupported() {
        assertEquals(ShareMediaKind.IMAGE, classifySharedMimeType("image/jpeg"))
        assertEquals(ShareMediaKind.AUDIO, classifySharedMimeType("audio/mpeg"))
        assertEquals(ShareMediaKind.DOCUMENT, classifySharedMimeType("application/pdf"))
        assertEquals(ShareMediaKind.DOCUMENT, classifySharedMimeType("text/plain; charset=utf-8"))
        assertEquals(
            ShareMediaKind.DOCUMENT,
            classifySharedMimeType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        )
        assertEquals(ShareMediaKind.UNSUPPORTED, classifySharedMimeType("video/mp4"))
        assertEquals(ShareMediaKind.UNSUPPORTED, classifySharedMimeType("*/*"))
        assertEquals(ShareMediaKind.UNSUPPORTED, classifySharedMimeType(null))
    }

    @Test
    fun applySharedPromptPresetPrependsInstructionOnceWithoutDuplicating() {
        val draft = "Explain the attached report."
        val applied = applySharedPromptPreset(SharedPromptPreset.SUMMARIZE, draft)
        assertEquals(
            "${SharedPromptPreset.SUMMARIZE.instruction}\n\n$draft",
            applied
        )
        assertEquals(applied, applySharedPromptPreset(SharedPromptPreset.SUMMARIZE, applied))
        assertEquals(
            "${SharedPromptPreset.SUMMARIZE.instruction}\n",
            applySharedPromptPreset(SharedPromptPreset.SUMMARIZE, "  ")
        )
    }

    @Test
    fun quickSettingsTileSdkGuardsMatchAndroidApiLevels() {
        assertFalse(QuickSettingsTileManager.isSupported(23))
        assertTrue(QuickSettingsTileManager.isSupported(24))
    }

    @Test
    fun quickSettingsTileAlwaysOnContractAndMigrationResetGuard() {
        assertEquals(3, SharedPromptPreset.entries.size)
        assertTrue(ZunoQuickSettingsTileService.ACTION_LAUNCH_FROM_QUICK_TILE.isNotBlank())
        assertTrue(
            QuickSettingsTileManager.shouldResetQuickTileComponentState(
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            )
        )
        assertTrue(
            !QuickSettingsTileManager.shouldResetQuickTileComponentState(
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            )
        )
        assertTrue(
            !QuickSettingsTileManager.shouldResetQuickTileComponentState(
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            )
        )
    }
}
