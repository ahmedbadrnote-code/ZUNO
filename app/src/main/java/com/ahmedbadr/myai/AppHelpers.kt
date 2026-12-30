package com.ahmedbadr.myai

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import com.ahmedbadr.myai.data.local.entity.ApiAccountEntity
import com.ahmedbadr.myai.data.repository.SecureApiAccountRepository
import com.ahmedbadr.myai.gemini.GeminiApiException
import com.ahmedbadr.myai.gemini.ExplainedGeminiError
import com.ahmedbadr.myai.gemini.GeminiErrorExplainer
import com.ahmedbadr.myai.gemini.GeminiOperation
import com.ahmedbadr.myai.gemini.GeminiTranscriptionException
import com.ahmedbadr.myai.gemini.isInvalidApiKeyError
import com.ahmedbadr.myai.gemini.isSafeGeminiFailover
import com.ahmedbadr.myai.gemini.GeminiTtsException
import com.ahmedbadr.myai.gemini.ModelGenerationSettings
import com.ahmedbadr.myai.gemini.ChatFeatureFlags
import com.ahmedbadr.myai.gemini.ModelUsageTracker
import com.ahmedbadr.myai.gemini.SmartApiPool
import com.ahmedbadr.myai.gemini.isRecoverableApiKeyReadFailure
import kotlinx.coroutines.CancellationException

internal data class AudioFileSelection(val uri: Uri, val name: String, val mimeType: String, val size: Long)

internal fun readAudioMetadata(context: android.content.Context, uri: Uri): AudioFileSelection? {
    var name = "audio-file"
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
        }
    }
    val mime = context.contentResolver.getType(uri) ?: return null
    if (size <= 0L) return null
    return AudioFileSelection(uri, name, mime, size)
}

internal fun formatBytes(size: Long): String = when {
    size >= 1024L * 1024L -> "%.1f MB".format(size / (1024.0 * 1024.0))
    size >= 1024L -> "%.1f KB".format(size / 1024.0)
    else -> "$size bytes"
}

internal data class RetryContext(
    val conversationId: String,
    val accountId: String,
    val modelId: String,
    val message: String,
    val settings: ModelGenerationSettings,
    val attachmentsJson: String? = null,
    val featureFlags: ChatFeatureFlags = ChatFeatureFlags()
)


internal suspend fun <T> runPooledApiRequest(
    pool: SmartApiPool,
    accounts: List<ApiAccountEntity>,
    preferredAccountId: String?,
    modelId: String,
    accountRepository: SecureApiAccountRepository,
    usageTracker: ModelUsageTracker,
    request: suspend (ByteArray, () -> Unit) -> T
): Pair<T, String> = runPooledApiRequestWithUsage(
    pool = pool,
    accounts = accounts,
    preferredAccountId = preferredAccountId,
    modelId = modelId,
    accountRepository = accountRepository,
    usageTracker = usageTracker
) { apiKey, onRequest, _ -> request(apiKey, onRequest) }

internal suspend fun <T> runPooledApiRequestWithUsage(
    pool: SmartApiPool,
    accounts: List<ApiAccountEntity>,
    preferredAccountId: String?,
    modelId: String,
    accountRepository: SecureApiAccountRepository,
    usageTracker: ModelUsageTracker,
    request: suspend (ByteArray, () -> Unit, (Int) -> Unit) -> T
): Pair<T, String> {
    val candidates = pool.candidates(accounts, modelId, preferredAccountId)
    if (candidates.isEmpty()) {
        throw IllegalStateException("All API accounts are cooling down or unavailable for $modelId. Please wait and try again.")
    }
    var lastError: Exception? = null
    for (account in candidates) {
        val apiKey = try {
            accountRepository.readApiKey(account.id)
        } catch (error: Exception) {
            if (!isRecoverableApiKeyReadFailure(error)) {
                throw error
            }
            pool.recordCredentialError(account.id)
            lastError = error
            continue
        }
        var requestRecorded = false
        val onRequest = {
            if (!requestRecorded) {
                usageTracker.recordRequest(account.id, modelId)
                requestRecorded = true
            }
        }
        val onTokenUsage: (Int) -> Unit = { tokens ->
            if (tokens > 0) usageTracker.recordTokenUsage(account.id, modelId, tokens)
        }
        try {
            pool.recordAttempt(account.id, modelId)
            val result = request(apiKey, onRequest, onTokenUsage)
            pool.recordSuccess(account.id, modelId)
            return result to account.id
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val status = when (error) {
                is GeminiTranscriptionException -> error.httpStatus
                is GeminiTtsException -> error.httpStatus
                is GeminiApiException -> error.httpStatus
                else -> null
            }
            val retryAfter = when (error) {
                is GeminiTranscriptionException -> error.retryAfterSeconds
                is GeminiTtsException -> error.retryAfterSeconds
                is GeminiApiException -> error.retryAfterSeconds
                else -> null
            }
            val errorReason = when (error) {
                is GeminiTranscriptionException -> error.errorReason
                is GeminiTtsException -> error.errorReason
                is GeminiApiException -> error.errorReason
                else -> null
            }
            val errorService = when (error) {
                is GeminiTranscriptionException -> error.errorService
                is GeminiTtsException -> error.errorService
                is GeminiApiException -> error.errorService
                else -> null
            }
            val isDailyQuotaExceeded = when (error) {
                is GeminiTranscriptionException -> error.isDailyQuotaExceeded
                is GeminiTtsException -> error.isDailyQuotaExceeded
                is GeminiApiException -> error.isDailyQuotaExceeded
                else -> false
            }
            if (status == null) throw error
            val invalidApiKey = isInvalidApiKeyError(status, errorReason, errorService)
            pool.recordFailure(
                account.id,
                modelId,
                status,
                retryAfter,
                isInvalidApiKey = invalidApiKey,
                isDailyQuotaExceeded = isDailyQuotaExceeded
            )
            if (!isSafeGeminiFailover(status, errorReason, errorService)) throw error
            lastError = error
        } finally {
            apiKey.fill(0)
        }
    }
    throw (lastError ?: IllegalStateException("No eligible API account is available."))
}

internal fun explainGeminiError(
    error: Exception,
    hasPartialResponse: Boolean = false
): String = GeminiErrorExplainer.explain(
    error,
    GeminiOperation.CHAT,
    hasPartialResponse
).message

internal fun explainGeminiErrorDetails(
    error: Throwable,
    operation: GeminiOperation = GeminiOperation.CHAT,
    hasPartialResponse: Boolean = false
): ExplainedGeminiError = GeminiErrorExplainer.explain(error, operation, hasPartialResponse)


internal fun Context.findActivity(): Activity? {
    var current: Context = this
    while (true) {
        if (current is Activity) return current
        val wrapper = current as? ContextWrapper ?: return null
        val next = wrapper.baseContext
        if (next === current) return null
        current = next
    }
}
