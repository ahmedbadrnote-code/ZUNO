package com.ahmedbadr.myai.data.backup

import org.junit.Assert.assertThrows
import org.junit.Test

class ChatBackupArchiveMetadataTest {
    @Test
    fun acceptsSupportedMessageRolesAndStatuses() {
        listOf("user", "model", "assistant").forEach { role ->
            listOf("complete", "partial").forEach { status ->
                validateImportedMessageMetadata(role, status)
            }
        }
    }

    @Test
    fun rejectsUnknownMessageRole() {
        assertThrows(IllegalArgumentException::class.java) {
            validateImportedMessageMetadata("system", "complete")
        }
    }

    @Test
    fun rejectsUnknownMessageStatus() {
        assertThrows(IllegalArgumentException::class.java) {
            validateImportedMessageMetadata("user", "failed")
        }
    }

    @Test
    fun rejectsCaseVariantMetadataInsteadOfSilentlyChangingIt() {
        assertThrows(IllegalArgumentException::class.java) {
            validateImportedMessageMetadata("USER", "complete")
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateImportedMessageMetadata("user", "COMPLETE")
        }
    }
}
