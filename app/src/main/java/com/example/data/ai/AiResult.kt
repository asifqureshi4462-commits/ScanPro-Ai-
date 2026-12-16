package com.example.data.ai

/**
 * Type-safe result wrapper for all AI operations (Gemini, OpenRouter, OpenAI, Claude).
 * Prevents error messages from being accidentally saved into documents, OCR summaries,
 * or embedded into generated PDFs.
 */
sealed interface AiResult {
    data class Success(val text: String) : AiResult
    data class Failure(val message: String, val code: Int? = null) : AiResult

    fun getOrNull(): String? = when (this) {
        is Success -> text
        is Failure -> null
    }

    fun getOrDefault(default: String): String = when (this) {
        is Success -> text
        is Failure -> default
    }

    val isSuccess: Boolean
        get() = this is Success

    val isFailure: Boolean
        get() = this is Failure
}
