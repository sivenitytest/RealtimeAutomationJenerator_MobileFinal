package com.example.locatorexplorer.debug

import java.time.Duration

data class GeminiChatOptions(
    val requestTimeout: Duration = Duration.ofSeconds(90),
    val maxModels: Int = 4,
    val modelOrder: List<String>? = null,
    val tryInteractionsAfterGenerateContent: Boolean = false,
) {
    companion object {
        /** Debug assistant — lite models first, no slow Interactions sweep. */
        fun debugAssistant(): GeminiChatOptions = GeminiChatOptions(
            requestTimeout = Duration.ofSeconds(50),
            maxModels = 3,
            modelOrder = GeminiDefaults.DEBUG_CHAT_MODELS,
            tryInteractionsAfterGenerateContent = false,
        )

        /** Kotlin prompt rewrites — a bit more time, default model order. */
        fun codeRewrite(): GeminiChatOptions = GeminiChatOptions(
            requestTimeout = Duration.ofSeconds(120),
            maxModels = 5,
            tryInteractionsAfterGenerateContent = false,
        )

        /** Interactive Apply/Refactor — lite models, short timeout, few fallbacks. */
        fun fastCodeRewrite(): GeminiChatOptions = GeminiChatOptions(
            requestTimeout = Duration.ofSeconds(45),
            maxModels = 3,
            modelOrder = GeminiDefaults.FAST_CODE_MODELS,
            tryInteractionsAfterGenerateContent = false,
        )
    }
}