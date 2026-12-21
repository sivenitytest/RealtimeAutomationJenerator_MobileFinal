package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.AutomationFailurePlaybook
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.LocatorKeyExtractor
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Deterministic fix for Marriott-style search placeholder / stale TextView patterns.
 * Runs before or after AI when patterns match.
 */
object SearchPlaceholderAutoFix {

    private val placeholderTextPattern = Regex(
        """Where can we take you\?""",
        RegexOption.IGNORE_CASE,
    )
    private val textViewUiAutomator = Regex(
        """className\s*\(\s*\\?["']android\.widget\.TextView\\?["']\s*\)""",
        RegexOption.IGNORE_CASE,
    )
    private val sendKeysArg = Regex(
        """sendKeys\s*\(\s*([^)]+)\s*\)""",
    )

    fun looksLikeBrokenSearchStep(snippet: String): Boolean =
        placeholderTextPattern.containsMatchIn(snippet) ||
            (textViewUiAutomator.containsMatchIn(snippet) && sendKeysArg.containsMatchIn(snippet))

    fun shouldAutoFix(snippet: String, hint: String): Boolean =
        looksLikeBrokenSearchStep(snippet) ||
            AutomationFailurePlaybook.indicatesStaleOrSearchFailure(hint) ||
            AutomationFailurePlaybook.indicatesStaleOrSearchFailure(snippet)

    fun tryFix(
        snippet: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
        userHint: String = "",
    ): String? {
        if (!looksLikeBrokenSearchStep(snippet) &&
            !AutomationFailurePlaybook.indicatesStaleOrSearchFailure(snippet + userHint)
        ) {
            return null
        }
        val barResource = resolveSearchBarResourceId(index) ?: "booking_search_bar_include"
        val valueExpr = sendKeysArg.find(snippet)?.groupValues?.get(1)?.trim()
            ?: Regex("""testData\.(\w+)""").find(snippet + userHint)?.value
            ?: "testData.propertyName"
        val configPrefix = if (framework.usesConfigShorthand) {
            "AppiumBy.id(Config.resourceId(\"$barResource\"))"
        } else {
            """AppiumBy.id("$barResource")"""
        }
        val indent = leadingIndent(snippet)
        return buildString {
            appendLine("${indent}// Tap search bar container (stable resource-id), then type in EditText")
            appendLine("${indent}WaitUtils.clickable(driver, $configPrefix).click()")
            appendLine(
                "${indent}val searchInputLocator = AppiumBy.androidUIAutomator(" +
                    "\"\"\"new UiSelector().className(\"android.widget.EditText\")\"\"\")",
            )
            appendLine("${indent}val searchInput = WaitUtils.clickable(driver, searchInputLocator, timeoutSeconds = 15)")
            appendLine("${indent}searchInput.clear()")
            appendLine("${indent}searchInput.sendKeys($valueExpr)")
        }.trimEnd()
    }

    fun resolveSearchBarResourceId(index: ProjectKotlinIndex?): String? {
        if (index == null) return null
        val fromField = index.locatorFields.firstOrNull {
            it.locatorExpression.contains("booking_search_bar_include", ignoreCase = true)
        }
        if (fromField != null) return "booking_search_bar_include"
        val fromMethod = index.methods.firstOrNull { m ->
            m.resourceIds.any { it.contains("booking_search_bar", ignoreCase = true) }
        }
        if (fromMethod != null) return "booking_search_bar_include"
        return index.methods
            .flatMap { it.resourceIds }
            .firstOrNull { it.contains("booking_search", ignoreCase = true) }
            ?.let { LocatorKeyExtractor.simpleName(it) }
    }

    private fun leadingIndent(text: String): String {
        val line = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return "        "
        val spaces = line.takeWhile { it == ' ' || it == '\t' }.length
        return if (spaces > 0) " ".repeat(spaces) else "        "
    }
}