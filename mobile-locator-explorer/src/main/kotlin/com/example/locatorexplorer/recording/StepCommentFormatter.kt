package com.example.locatorexplorer.recording

/** Single `// Step N: …` line for generated Kotlin (no locator warning / fallback comments). */
object StepCommentFormatter {

    fun describe(step: RecordedStep): String {
        val element = humanElementName(step)
        val actionText = when (step.action) {
            RecordedActionType.CLICK, RecordedActionType.WAIT_CLICKABLE, RecordedActionType.LONG_PRESS ->
                "Tap $element"
            RecordedActionType.SEND_KEYS -> {
                val preview = step.textValue.trim().take(24)
                if (preview.isNotEmpty()) "Enter \"$preview\" in $element" else "Enter text in $element"
            }
            RecordedActionType.CLEAR -> "Clear $element"
            RecordedActionType.ASSERT_DISPLAYED -> "Assert $element is displayed"
            RecordedActionType.ASSERT_ENABLED -> "Assert $element is enabled"
            RecordedActionType.ASSERT_TEXT_CONTAINS ->
                "Assert $element text contains \"${step.expectedValue.take(32)}\""
            RecordedActionType.ASSERT_TEXT_EQUALS ->
                "Assert $element text equals \"${step.expectedValue.take(32)}\""
            RecordedActionType.ASSERT_NOT_VISIBLE -> "Assert $element is not visible"
            RecordedActionType.ASSERT_COUNT ->
                "Assert $element count ${step.expectedValue.ifBlank { "matches" }}"
            RecordedActionType.WAIT_ACTIVITY -> "Wait for screen ${step.activity.substringAfterLast('.')}"
            RecordedActionType.SCROLL_DOWN ->
                if (step.elementLabel.isNotBlank()) "Scroll down until $element visible"
                else "Scroll down on ${step.screenLabel.ifBlank { "screen" }}"
            RecordedActionType.SCROLL_UP ->
                if (step.elementLabel.isNotBlank()) "Scroll up until $element visible"
                else "Scroll up on ${step.screenLabel.ifBlank { "screen" }}"
            RecordedActionType.SCROLL_TO_RESOURCE_ID -> "Scroll to $element"
            RecordedActionType.SWIPE_UP_UNTIL_VISIBLE -> "Swipe up until $element visible"
            RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE -> "Swipe down until $element visible"
            RecordedActionType.FIND_ELEMENT -> "Find element $element (no wait)"
            RecordedActionType.TAP_IF_PRESENT -> "Tap $element if present"
            RecordedActionType.PRESS_BACK -> "Press device Back"
            RecordedActionType.HIDE_KEYBOARD -> "Hide keyboard"
        }
        val screen = step.screenLabel.trim()
        return if (screen.isNotBlank() && !actionText.contains(screen, ignoreCase = true)) {
            "$screen — $actionText"
        } else {
            actionText
        }
    }

    fun commentLine(step: RecordedStep, indent: String = "        "): String =
        "$indent// Step ${step.index}: ${describe(step)}"

    private fun humanElementName(step: RecordedStep): String {
        step.elementLabel.trim().takeIf { it.isNotBlank() }?.let { return shorten(it) }
        resourceIdFromLocator(step.locatorSnippet)?.let { return shorten(it) }
        step.locatorFallbackSnippets.asSequence()
            .mapNotNull { resourceIdFromLocator(it) }
            .firstOrNull()
            ?.let { return shorten(it) }
        textFromLocator(step.locatorSnippet)?.let { return "\"$it\"" }
        return "element"
    }

    private fun shorten(label: String): String {
        val t = label.trim()
        return if (t.length <= 56) t else t.take(53) + "…"
    }

    private fun resourceIdFromLocator(snippet: String): String? {
        if (snippet.isBlank()) return null
        Regex("""resourceId\(["']([^"']+)["']\)""").find(snippet)?.groupValues?.get(1)?.let {
            return it.substringAfterLast('/').substringAfterLast(':')
        }
        Regex("""resourceId\(([^)]+)\)""").find(snippet)?.let { m ->
            val raw = m.groupValues[1]
            Regex("""[a-z][a-z0-9_]{3,}""", RegexOption.IGNORE_CASE).findAll(raw).lastOrNull()?.value?.let {
                return it
            }
        }
        return null
    }

    private fun textFromLocator(snippet: String): String? =
        Regex("""\.text\(["']([^"']+)["']\)""").find(snippet)?.groupValues?.get(1)
}