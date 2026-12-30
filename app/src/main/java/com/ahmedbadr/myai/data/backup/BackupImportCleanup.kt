package com.ahmedbadr.myai.data.backup

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Best-effort cleanup for files created by an import that did not commit. */
internal suspend fun cleanupAfterBackupImportFailure(cleanup: suspend () -> Unit) {
    withContext(NonCancellable) { cleanup() }
}
