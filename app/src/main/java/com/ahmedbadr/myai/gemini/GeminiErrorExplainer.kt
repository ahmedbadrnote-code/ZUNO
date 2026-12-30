package com.ahmedbadr.myai.gemini

import com.ahmedbadr.myai.security.ApiKeyVault
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class ErrorRecoveryAction { NONE, RETRY, OPEN_SETTINGS, NEW_CHAT, RECONNECT }

enum class GeminiOperation(val label: String) {
    CHAT("Gemini"),
    TRANSCRIPTION("Audio transcription"),
    AUDIO_ANALYSIS("Audio analysis"),
    TTS("Speech generation"),
    TOKEN_COUNT("Token check")
}

data class ExplainedGeminiError(
    val message: String,
    val action: ErrorRecoveryAction = ErrorRecoveryAction.RETRY,
    val isWarningOnly: Boolean = false
)

/** Pure JVM classification and user-facing recovery guidance for Gemini failures. */
object GeminiErrorExplainer {
    fun formatRetryWait(seconds: Long?): String? {
        if (seconds == null || seconds <= 0L) return null
        return if (seconds < 60L) "~${seconds}s" else {
            val mins = (seconds + 59L) / 60L
            "~${mins}m"
        }
    }

    fun explainBlockedEmptyFinishReason(finishReason: String?): String? {
        val normalized = finishReason?.trim()?.uppercase() ?: return null
        return when (normalized) {
            "SAFETY", "IMAGE_SAFETY" ->
                "Gemini blocked this response due to safety filters ($normalized). Try rephrasing your prompt."
            "RECITATION" ->
                "Gemini stopped this response because it matched protected content (RECITATION). Try asking in a different way."
            "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" ->
                "Gemini blocked this response due to content policy ($normalized)."
            "MAX_TOKENS" ->
                "Gemini reached the output token limit before producing visible text (MAX_TOKENS). Try increasing Max output tokens in Settings or starting a new chat."
            else -> null
        }
    }

    fun explainAbnormalFinishReason(finishReason: String?): ExplainedGeminiError? {
        val normalized = finishReason?.trim()?.uppercase() ?: return null
        return when (normalized) {
            "MAX_TOKENS" -> ExplainedGeminiError(
                message = "Response reached the max output token limit and may be cut off. Ask ZUNO to continue or increase Max output tokens in Settings.",
                action = ErrorRecoveryAction.OPEN_SETTINGS,
                isWarningOnly = true
            )
            "SAFETY", "IMAGE_SAFETY" -> ExplainedGeminiError(
                message = "Response was stopped early by Gemini safety filters ($normalized).",
                action = ErrorRecoveryAction.NONE,
                isWarningOnly = true
            )
            "RECITATION" -> ExplainedGeminiError(
                message = "Response was stopped early because it matched protected content (RECITATION).",
                action = ErrorRecoveryAction.NONE,
                isWarningOnly = true
            )
            "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" -> ExplainedGeminiError(
                message = "Response was stopped early due to content policy ($normalized).",
                action = ErrorRecoveryAction.NONE,
                isWarningOnly = true
            )
            else -> null
        }
    }

    fun explain(
        error: Throwable,
        operation: GeminiOperation = GeminiOperation.CHAT,
        hasPartialResponse: Boolean = false
    ): ExplainedGeminiError {
        val partialSuffix = if (hasPartialResponse) " Your partial response is kept here." else ""
        val raw = error.message.orEmpty()
        val normalized = raw.lowercase()

        val httpStatus: Int?
        val retryAfterSeconds: Long?
        val errorReason: String?
        val errorService: String?
        val isDailyQuotaExceeded: Boolean
        when (error) {
            is GeminiApiException -> {
                httpStatus = error.httpStatus
                retryAfterSeconds = error.retryAfterSeconds
                errorReason = error.errorReason
                errorService = error.errorService
                isDailyQuotaExceeded = error.isDailyQuotaExceeded
            }
            is GeminiTranscriptionException -> {
                httpStatus = error.httpStatus
                retryAfterSeconds = error.retryAfterSeconds
                errorReason = error.errorReason
                errorService = error.errorService
                isDailyQuotaExceeded = error.isDailyQuotaExceeded
            }
            is GeminiTtsException -> {
                httpStatus = error.httpStatus
                retryAfterSeconds = error.retryAfterSeconds
                errorReason = error.errorReason
                errorService = error.errorService
                isDailyQuotaExceeded = error.isDailyQuotaExceeded
            }
            else -> {
                httpStatus = null
                retryAfterSeconds = null
                errorReason = null
                errorService = null
                isDailyQuotaExceeded = false
            }
        }

        if (error is ApiKeyVault.MissingApiKeyException || error is ApiKeyVault.CorruptApiKeyException) {
            return ExplainedGeminiError(
                "The saved API key is missing or unreadable. Re-enter your API key in Settings.",
                ErrorRecoveryAction.OPEN_SETTINGS
            )
        }
        if (httpStatus != null && isInvalidApiKeyError(httpStatus, errorReason, errorService)) {
            return ExplainedGeminiError(
                "Gemini rejected the API key (HTTP $httpStatus). Check or update your API key in Settings.",
                ErrorRecoveryAction.OPEN_SETTINGS
            )
        }
        if (httpStatus == 429) {
            if (isDailyQuotaExceeded) {
                return ExplainedGeminiError(
                    "Daily free-tier quota reached for this model (HTTP 429). Switch models, add another account to Smart API Pool, or try again after Pacific midnight.",
                    ErrorRecoveryAction.OPEN_SETTINGS
                )
            }
            val wait = formatRetryWait(retryAfterSeconds)?.let { " Try again in $it." }
                ?: " Wait briefly and retry."
            return ExplainedGeminiError(
                "${operation.label} rate or token limit reached (HTTP 429).$wait",
                ErrorRecoveryAction.RETRY
            )
        }
        if (httpStatus == 403) {
            return ExplainedGeminiError(
                "Google denied ${operation.label.lowercase()} access (HTTP 403). Check API permissions, Free Tier eligibility, and model availability in Settings.",
                ErrorRecoveryAction.OPEN_SETTINGS
            )
        }
        if (httpStatus == 404) {
            return ExplainedGeminiError(
                "This model or endpoint is unavailable (HTTP 404). Try switching to another model.",
                ErrorRecoveryAction.OPEN_SETTINGS
            )
        }
        if (httpStatus == 400) {
            return when {
                listOf("token", "context", "too long", "exceeds the maximum").any { it in normalized } ->
                    ExplainedGeminiError(
                        "This request exceeds the model's input limit (HTTP 400). Start a new chat or remove large attachments.",
                        ErrorRecoveryAction.NEW_CHAT
                    )
                listOf("youtube", "video", "file", "mime").any { it in normalized } ->
                    ExplainedGeminiError(
                        "Gemini could not process the attached file or link (HTTP 400). Verify the file format or that the YouTube video is public.",
                        ErrorRecoveryAction.NONE
                    )
                else -> ExplainedGeminiError(
                    "${operation.label} request was rejected (HTTP 400). ${raw.take(180).trim()}".trim(),
                    ErrorRecoveryAction.NONE
                )
            }
        }
        if (httpStatus == 503) {
            return ExplainedGeminiError(
                "Gemini is temporarily overloaded (HTTP 503).$partialSuffix Please retry shortly.",
                ErrorRecoveryAction.RETRY
            )
        }
        if (httpStatus != null && httpStatus in 500..599) {
            return ExplainedGeminiError(
                "Gemini is temporarily unavailable (HTTP $httpStatus).$partialSuffix Please retry shortly.",
                ErrorRecoveryAction.RETRY
            )
        }
        if (listOf("cooling down", "no api account", "no eligible api account").any { it in normalized }) {
            return ExplainedGeminiError(
                raw.ifBlank { "No API account is currently available. Check API Pool Health in Settings or wait briefly." },
                ErrorRecoveryAction.OPEN_SETTINGS
            )
        }
        if (error is SocketTimeoutException || "timed out" in normalized || "timeout" in normalized) {
            return ExplainedGeminiError(
                "The connection timed out.$partialSuffix Check your internet connection and retry.",
                ErrorRecoveryAction.RETRY
            )
        }
        if (
            error is UnknownHostException || error is ConnectException || error is SSLException ||
            listOf("unable to resolve host", "failed to connect", "network", "software caused connection abort")
                .any { it in normalized }
        ) {
            return ExplainedGeminiError(
                "Network connection problem.$partialSuffix Check your internet connection and retry.",
                ErrorRecoveryAction.RETRY
            )
        }
        if ("high demand" in normalized || "overloaded" in normalized) {
            return ExplainedGeminiError(
                "Gemini is currently experiencing high demand.$partialSuffix Please retry shortly.",
                ErrorRecoveryAction.RETRY
            )
        }

        val fallback = raw.trim().take(240).ifBlank {
            "Unable to complete ${operation.label.lowercase()}.$partialSuffix Please retry."
        }
        return ExplainedGeminiError(fallback, ErrorRecoveryAction.RETRY)
    }
}
