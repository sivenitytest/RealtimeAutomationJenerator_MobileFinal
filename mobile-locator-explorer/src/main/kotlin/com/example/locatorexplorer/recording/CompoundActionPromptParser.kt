package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.UiElement

/** Parses compound natural-language prompts (e.g. click, clear, sendKeys) into ordered actions. */
object CompoundActionPromptParser {

    private val ACTION_TOKEN =
        Regex("""(?i)\b(click|tap|clear|send\s*keys?|sendkeys|enter|type|input)\b""")

    fun parse(
        prompt: String,
        element: UiElement?,
        draftContext: String = "",
    ): List<PromptInterpretation> {
        val matches = ACTION_TOKEN.findAll(prompt).toList()
        if (matches.size < 2) return emptyList()

        val sendKeysValue = extractSendKeysExpression(prompt)
            ?: ActionPromptInterpreter.interpret(prompt, element, draftContext)
                ?.takeIf { it.action == RecordedActionType.SEND_KEYS }
                ?.textValue
            ?: inferSendKeysFromDraft(draftContext)

        val ordered = mutableListOf<PromptInterpretation>()
        for (match in matches) {
            val token = match.value.lowercase().replace("\\s".toRegex(), "")
            val interpretation = when {
                token == "clear" ->
                    PromptInterpretation(RecordedActionType.CLEAR, summary = "Clear")
                token == "click" || token == "tap" ->
                    PromptInterpretation(RecordedActionType.CLICK, summary = "Click")
                token == "sendkeys" || token.startsWith("send") || token in setOf("enter", "type", "input") -> {
                    PromptInterpretation(
                        RecordedActionType.SEND_KEYS,
                        textValue = sendKeysValue,
                        summary = "Send keys",
                    )
                }
                else -> null
            } ?: continue
            if (ordered.isNotEmpty() &&
                ordered.last().action == interpretation.action &&
                interpretation.action != RecordedActionType.SEND_KEYS
            ) {
                continue
            }
            ordered += interpretation
        }
        return if (ordered.size < 2) emptyList() else ordered
    }

    internal fun extractSendKeysExpression(prompt: String): String? {
        Regex("""(?i)send\s*keys?\s*\(\s*([^)]+?)\s*\)""")
            .find(prompt)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        Regex("""\b(testData\.[A-Za-z0-9_]+)\b""")
            .find(prompt)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        Regex("""["']([^"']+)["']""")
            .find(prompt)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let { return it }
        return null
    }

    private fun inferSendKeysFromDraft(draftContext: String): String {
        Regex("""\b(testData\.[A-Za-z0-9_]+)\b""").find(draftContext)?.groupValues?.get(1)?.let { return it }
        return ""
    }
}