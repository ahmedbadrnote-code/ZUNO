package com.ahmedbadr.myai.data.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupImportCleanupTest {
    @Test
    fun cleanupCompletesAfterCancellationAndCancellationRemainsObservable() = runBlocking {
        var cleanupCompleted = false
        val entered = CompletableDeferred<Unit>()
        val job = launch {
            try {
                entered.complete(Unit)
                CompletableDeferred<Unit>().await()
            } catch (cancelled: CancellationException) {
                cleanupAfterBackupImportFailure { cleanupCompleted = true }
                throw cancelled
            }
        }
        entered.await()
        job.cancel()
        job.join()
        assertTrue(cleanupCompleted)
        assertTrue(job.isCancelled)
    }
}
