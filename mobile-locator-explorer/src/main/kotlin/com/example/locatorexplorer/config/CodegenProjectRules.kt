package com.example.locatorexplorer.config

/**
 * Merges optional user-defined project rules into Gemini system prompts.
 * When [customRules] is blank, [baseSystemContext] is unchanged (default tool behavior).
 */
object CodegenProjectRules {

    fun composeSystemContext(baseSystemContext: String, customRules: String?): String {
        val custom = customRules?.trim().orEmpty()
        if (custom.isBlank()) return baseSystemContext
        return buildString {
            appendLine("--- PROJECT CODE GENERATION RULES (configured in Mobile Locator Explorer) ---")
            appendLine(custom)
            appendLine("--- END PROJECT RULES ---")
            appendLine()
            append(baseSystemContext.trimEnd())
        }
    }
}