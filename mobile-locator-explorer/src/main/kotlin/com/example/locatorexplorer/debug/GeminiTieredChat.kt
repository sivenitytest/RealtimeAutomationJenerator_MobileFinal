package com.example.locatorexplorer.debug

/**
 * Fast-first Gemini calls (lite + short timeout), escalate only when needed.
 */
object GeminiTieredChat {

    fun interface Progress {
        fun update(message: String)
    }

    data class TieredResult(
        val result: GeminiChatResult,
        val tier: String,
    )

    fun chatForCodeEdit(
        apiKey: String,
        systemContext: String,
        userMessage: String,
        progress: Progress? = null,
        forceFullTier: Boolean = false,
        isCancelled: () -> Boolean = { false },
    ): TieredResult {
        if (isCancelled()) throw java.util.concurrent.CancellationException("Cancelled")
        if (!forceFullTier) {
            progress?.update("Gemini (fast): ${GeminiDefaults.FAST_CODE_MODELS.first()}…")
            runCatching {
                GeminiDebugClient.chat(
                    apiKey = apiKey,
                    systemContext = systemContext,
                    history = emptyList(),
                    userMessage = userMessage,
                    options = GeminiChatOptions.fastCodeRewrite(),
                    isCancelled = isCancelled,
                )
            }.getOrNull()?.takeIf { it.text.isNotBlank() }?.let { return TieredResult(it, "fast") }
        }

        if (isCancelled()) throw java.util.concurrent.CancellationException("Cancelled")
        progress?.update("Gemini (standard): ${GeminiDefaults.MODEL}…")
        val full = GeminiDebugClient.chat(
            apiKey = apiKey,
            systemContext = systemContext,
            history = emptyList(),
            userMessage = userMessage,
            options = GeminiChatOptions.codeRewrite(),
            onProgress = { msg -> progress?.update(msg) },
            isCancelled = isCancelled,
        )
        return TieredResult(full, "standard")
    }
}