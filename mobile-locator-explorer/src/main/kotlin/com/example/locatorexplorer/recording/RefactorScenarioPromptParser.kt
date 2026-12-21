package com.example.locatorexplorer.recording

/**
 * Pulls numbered business-rule scenarios from refactor action prompts (any `field = "value"` pairs).
 */
object RefactorScenarioPromptParser {

    data class Scenario(
        /** Kotlin property name → quoted value from the prompt. */
        val fields: Map<String, String>,
        val expectedMismatchMessage: String?,
        val expectSuccessAfterContinue: Boolean,
        /** Visible UI text to wait for after success path (optional). */
        val expectedSuccessUiText: String? = null,
    )

    private val fieldAssign = Regex("""([A-Za-z][A-Za-z0-9_]*)\s*=\s*"([^"]*)"""")
    private val successInBlock = Regex(
        """Expected:\s*it\s+is\s+successful|Expected:\s*successful""",
        RegexOption.IGNORE_CASE,
    )
    private val expectedQuotedMessage = Regex(
        """Expected(?:\s+to\s+display\s+message)?\s*:?\s*"([^"]+)"""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(hint: String): List<Scenario> {
        if (hint.isBlank()) return emptyList()
        val blocks = splitNumberedBlocks(hint)
        if (blocks.isEmpty()) return emptyList()

        val scenarios = mutableListOf<Scenario>()
        for (block in blocks) {
            val parsed = parseBlock(block)
            when {
                parsed != null -> {
                    val mergedFields = scenarios.lastOrNull()?.fields?.toMutableMap() ?: linkedMapOf()
                    mergedFields.putAll(parsed.fields)
                    scenarios += parsed.copy(fields = mergedFields)
                }
                isSuccessTail(block) && scenarios.isNotEmpty() -> {
                    val last = scenarios.removeAt(scenarios.lastIndex)
                    scenarios += last.copy(
                        expectedMismatchMessage = null,
                        expectSuccessAfterContinue = true,
                        expectedSuccessUiText = parseSuccessUiText(block),
                    )
                }
            }
        }
        return scenarios
    }

    private fun isSuccessTail(block: String): Boolean {
        if (fieldAssign.containsMatchIn(block)) return false
        return successInBlock.containsMatchIn(block) ||
            parseSuccessUiText(block) != null
    }

    private fun splitNumberedBlocks(hint: String): List<String> {
        val starts = Regex("""(?m)^\s*(\d+)\)\s*""").findAll(hint).map { it.range.first }.toList()
        if (starts.isEmpty()) return emptyList()
        val blocks = mutableListOf<String>()
        for (i in starts.indices) {
            val start = starts[i]
            val end = if (i + 1 < starts.size) starts[i + 1] else hint.length
            blocks += hint.substring(start, end)
        }
        return blocks
    }

    private fun parseBlock(block: String): Scenario? {
        val fields = linkedMapOf<String, String>()
        for (match in fieldAssign.findAll(block)) {
            val prop = RefactorDataDrivenFieldNames.toKotlinProperty(match.groupValues[1])
            fields[prop] = match.groupValues[2]
        }
        if (fields.isEmpty()) return null

        val expectedMsg = parseExpectedErrorMessage(block)
        val success = expectedMsg == null && successInBlock.containsMatchIn(block)

        return Scenario(
            fields = fields,
            expectedMismatchMessage = expectedMsg,
            expectSuccessAfterContinue = success,
            expectedSuccessUiText = if (success) parseSuccessUiText(block) else null,
        )
    }

    private fun parseExpectedErrorMessage(block: String): String? =
        expectedQuotedMessage.find(block)?.groupValues?.get(1)

    /**
     * Pulls a visible UI string from success-oriented prompt text (quoted), never from hard-coded templates.
     */
    fun parseSuccessUiText(block: String): String? {
        val genericSuccess = successInBlock.containsMatchIn(block)
        val quoted = Regex(
            """(?:Expected|verify|display(?:s)?|see|shown|text)\s*(?:\w+\s+)*:?\s*"([^"]+)"""",
            RegexOption.IGNORE_CASE,
        ).findAll(block).map { it.groupValues[1] }.toList()
        val candidate = quoted.lastOrNull { q ->
            q.length > 2 && !q.contains("membernumber", ignoreCase = true) &&
                !q.startsWith("Please ensure", ignoreCase = true)
        }
        if (candidate != null) return candidate.trim()
        if (genericSuccess) return null
        return null
    }

    fun detectGlobalMismatchMessage(hint: String): String? {
        val m = Regex(
            """Please ensure the information you provided matches[\s\S]*?Rewards Guest Services\.""",
            RegexOption.IGNORE_CASE,
        ).find(hint)
        if (m != null) return m.value.trim()
        return expectedQuotedMessage.find(hint)?.groupValues?.get(1)?.trim()?.takeIf { it.length > 20 }
    }

    fun allFieldProperties(scenarios: List<Scenario>): List<String> {
        val order = linkedSetOf<String>()
        scenarios.forEach { sc -> sc.fields.keys.forEach { order += it } }
        return order.toList()
    }
}