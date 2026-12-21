package com.example.locatorexplorer.config

import java.io.BufferedReader

/**
 * Built-in failure/locator guidance prepended to Refactor, Apply, Debug, and step Gemini system prompts.
 */
object AutomationFailurePlaybook {

    private val cached: String by lazy { load() }

    fun systemSection(): String = cached

    fun indicatesStaleOrSearchFailure(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("staleelementreference") ||
            lower.contains("stale element") ||
            lower.contains("does not exist in dom") ||
            (lower.contains("timeoutexception") && lower.contains("clickable")) ||
            lower.contains("where can we take you")
    }

    private fun load(): String {
        val stream = javaClass.getResourceAsStream("/prompts/automation-failure-playbook.md")
            ?: return DEFAULT_FALLBACK
        return stream.bufferedReader().use(BufferedReader::readText).trim()
    }

    private const val DEFAULT_FALLBACK =
        "Fix stale DOM: new locator after navigation; placeholder TextViews are not inputs; use booking_search_bar_include + EditText for search."
}