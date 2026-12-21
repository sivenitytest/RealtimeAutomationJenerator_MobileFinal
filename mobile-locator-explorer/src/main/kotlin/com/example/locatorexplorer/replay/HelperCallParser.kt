package com.example.locatorexplorer.replay

/** Parsed static helper call from a Kotlin selection (e.g. `CalendarHelper.tapCalendarDay("…")`). */
data class ParsedHelperCall(
    val receiver: String,
    val method: String,
    val stringArgs: List<String>,
)

object HelperCallParser {

    private val stringLiteralCall =
        Regex("""(\w+)\.(\w+)\s*\(\s*"((?:\\.|[^"\\])*)"\s*\)""")

    /**
     * First actionable helper/utils call on a non-comment line.
     * Skips `SomethingPage(driver)` — those are page objects, not helpers.
     */
    fun parsePrimary(selection: String): ParsedHelperCall? {
        for (line in selection.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isBlank() || trimmed.startsWith("//")) continue
            if (trimmed.contains("Page(driver)") || Regex("""\w+Page\s*\(\s*driver""").containsMatchIn(trimmed)) {
                continue
            }
            val match = stringLiteralCall.find(trimmed) ?: continue
            val receiver = match.groupValues[1]
            val method = match.groupValues[2]
            if (receiver.endsWith("Page", ignoreCase = false) && receiver != "Page") continue
            val arg = match.groupValues[3].replace("\\\"", "\"")
            return ParsedHelperCall(receiver, method, listOf(arg))
        }
        return null
    }
}