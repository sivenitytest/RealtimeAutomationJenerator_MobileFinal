package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.UiElement

data class PromptInterpretation(
    val action: RecordedActionType,
    val textValue: String = "",
    val expectedValue: String = "",
    val summary: String,
    /** When set, resolve target from current capture hierarchy (text / content-desc), not only selection. */
    val findElementByText: String = "",
)

/**
 * Maps natural-language instructions to recorded step types (keyword / pattern based).
 */
object ActionPromptInterpreter {

    fun interpret(prompt: String, element: UiElement?, draftContext: String = ""): PromptInterpretation? {
        val p = prompt.trim()
        if (p.isBlank()) return null
        val lower = p.lowercase()
        val findTarget = extractFindByTextTarget(p)

        screenActions(lower)?.let { return it }

        val quoted = Regex("""["']([^"']+)["']""").find(p)?.groupValues?.get(1)
        val afterVerb = Regex(
            """(?:enter|type|fill|input|set)\s+(?:text\s+)?(.+)$""",
            RegexOption.IGNORE_CASE,
        ).find(p)?.groupValues?.get(1)?.trim()?.trim('"', '\'')

        when {
            lower.contains("hide keyboard") ->
                return PromptInterpretation(RecordedActionType.HIDE_KEYBOARD, summary = "Hide keyboard")
            lower.contains("press back") || lower == "back" ->
                return PromptInterpretation(RecordedActionType.PRESS_BACK, summary = "Press Back")
            lower.contains("scroll to resource") || lower.contains("scroll until resource") -> {
                val id = element?.resourceId?.substringAfter(":id/").orEmpty().ifBlank {
                    Regex("""resource[- ]?id\s+(\S+)""", RegexOption.IGNORE_CASE).find(p)?.groupValues?.get(1).orEmpty()
                }
                return PromptInterpretation(
                    RecordedActionType.SCROLL_TO_RESOURCE_ID,
                    textValue = id,
                    summary = "Scroll to resource-id",
                )
            }
            lower.contains("scroll down") || lower.contains("scroll up") -> {
                val up = lower.contains("scroll up")
                return PromptInterpretation(
                    if (up) RecordedActionType.SCROLL_UP else RecordedActionType.SCROLL_DOWN,
                    summary = if (up) "Scroll up" else "Scroll down",
                )
            }
            lower.contains("long press") || lower.contains("long-press") ->
                return PromptInterpretation(RecordedActionType.LONG_PRESS, summary = "Long press")
            lower.contains("tap if present") || lower.contains("tap when present") ->
                return PromptInterpretation(RecordedActionType.TAP_IF_PRESENT, summary = "Tap if present")
            lower.contains("wait clickable") || lower.contains("wait until clickable") ->
                return PromptInterpretation(RecordedActionType.WAIT_CLICKABLE, summary = "Wait clickable")
            lower.contains("clear") && (lower.contains("field") || lower.contains("text") || element?.isEditable == true) ->
                return PromptInterpretation(RecordedActionType.CLEAR, summary = "Clear field")
            lower.contains("not visible") || lower.contains("should not appear") ->
                return PromptInterpretation(RecordedActionType.ASSERT_NOT_VISIBLE, summary = "Assert not visible")
            lower.contains("assert enabled") || lower.contains("should be enabled") ->
                return PromptInterpretation(RecordedActionType.ASSERT_ENABLED, summary = "Assert enabled")
            lower.contains("assert count") -> {
                val n = Regex("""(\d+)""").find(p)?.groupValues?.get(1).orEmpty().ifBlank { "1" }
                return PromptInterpretation(RecordedActionType.ASSERT_COUNT, expectedValue = n, summary = "Assert count $n")
            }
            lower.contains("assert text equals") || lower.contains("text should equal") ||
                (lower.contains("equals") && (quoted != null || lower.contains("assert"))) -> {
                val exp = quoted ?: afterVerb.orEmpty()
                if (exp.isNotBlank()) {
                    return PromptInterpretation(
                        RecordedActionType.ASSERT_TEXT_EQUALS,
                        expectedValue = exp,
                        summary = "Assert text equals",
                    )
                }
            }
            lower.contains("assert text") || lower.contains("text contains") || lower.contains("should contain") -> {
                val exp = quoted ?: Regex("""contains\s+(.+)$""", RegexOption.IGNORE_CASE).find(p)?.groupValues?.get(1)?.trim().orEmpty()
                if (exp.isNotBlank()) {
                    return PromptInterpretation(
                        RecordedActionType.ASSERT_TEXT_CONTAINS,
                        expectedValue = exp.trim('"', '\''),
                        summary = "Assert text contains",
                    )
                }
            }
            lower.contains("assert visible") || lower.contains("assert displayed") || lower.contains("should be visible") ||
                lower.contains("verify visible") ->
                return PromptInterpretation(RecordedActionType.ASSERT_DISPLAYED, summary = "Assert visible")
            lower.contains("enter") || lower.contains("type") || lower.contains("fill") || lower.contains("input") -> {
                val value = quoted ?: afterVerb ?: inferSampleText(element, draftContext)
                return PromptInterpretation(
                    RecordedActionType.SEND_KEYS,
                    textValue = value,
                    summary = "Enter text",
                )
            }
            lower.contains("click") || lower.contains("tap") || lower.contains("press") || lower.contains("select") ->
                return clickInterpretation(findTarget, "Click / tap")
        }

        return when {
            element?.isEditable == true && draftContext.contains("sendKeys", ignoreCase = true) ->
                PromptInterpretation(
                    RecordedActionType.SEND_KEYS,
                    textValue = inferSampleText(element, draftContext),
                    summary = "Enter text (inferred)",
                )
            findTarget.isNotBlank() ->
                clickInterpretation(findTarget, "Click / tap (find by text)")
            element?.clickable == true ->
                clickInterpretation(findTarget, "Click / tap (default)")
            element?.isEditable == true ->
                PromptInterpretation(
                    RecordedActionType.SEND_KEYS,
                    textValue = inferSampleText(element, draftContext),
                    summary = "Enter text (default for field)",
                )
            else -> clickInterpretation(findTarget, "Click / tap (default)")
        }
    }

    private fun clickInterpretation(findTarget: String, summary: String): PromptInterpretation =
        PromptInterpretation(
            RecordedActionType.CLICK,
            summary = summary,
            findElementByText = findTarget,
        )

    /** e.g. Find the button with text "Search" and tap on it */
    fun extractFindByTextTarget(prompt: String): String {
        val patterns = listOf(
            Regex(
                """(?:find|look\s+for|search\s+for)(?:\s+for)?\s+.*?\b(?:with\s+)?(?:text|label)\s+["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            ),
            Regex("""(?:find|look\s+for|search\s+for)\s+(?:the\s+)?(?:\w+\s+)*(?:with\s+)?(?:text|label)\s+["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""(?:button|field|element|link|icon)\s+with\s+(?:text\s+)?["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""(?:tap|click|press|select)\s+(?:on\s+)?(?:the\s+)?(?:button\s+)?(?:with\s+text\s+)?["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""(?:tap|click)\s+on\s+["']([^"']+)["']""", RegexOption.IGNORE_CASE),
        )
        for (pattern in patterns) {
            pattern.find(prompt)?.groupValues?.getOrNull(1)?.trim()?.let { if (it.isNotBlank()) return it }
        }
        return ""
    }

    private fun screenActions(lower: String): PromptInterpretation? = when {
        lower.contains("hide keyboard") -> PromptInterpretation(RecordedActionType.HIDE_KEYBOARD, summary = "Hide keyboard")
        lower.contains("press back") -> PromptInterpretation(RecordedActionType.PRESS_BACK, summary = "Press Back")
        else -> null
    }

    private fun inferSampleText(element: UiElement?, draftContext: String): String {
        if (element == null) return ""
        val label = element.text.ifBlank { element.hint }.ifBlank { element.displayLabel() }
        when {
            label.contains("first", ignoreCase = true) && label.contains("name", ignoreCase = true) ->
                return sampleFromDraft(draftContext, "firstName", "John")
            label.contains("last", ignoreCase = true) && label.contains("name", ignoreCase = true) ->
                return sampleFromDraft(draftContext, "lastName", "Smith")
            label.contains("email", ignoreCase = true) ->
                return sampleFromDraft(draftContext, "email", "test@example.com")
            label.contains("phone", ignoreCase = true) ->
                return sampleFromDraft(draftContext, "phone", "5551234567")
            element.hint.isNotBlank() -> return element.hint.take(32)
        }
        return ""
    }

    private fun sampleFromDraft(draft: String, key: String, default: String): String {
        if (draft.isBlank()) return default
        val patterns = listOf(
            Regex("""$key\s*=\s*"([^"]+)""", RegexOption.IGNORE_CASE),
            Regex("""JoinTestData\.${key}\(\)""", RegexOption.IGNORE_CASE),
        )
        if (patterns.any { it.containsMatchIn(draft) }) return default
        return default
    }
}