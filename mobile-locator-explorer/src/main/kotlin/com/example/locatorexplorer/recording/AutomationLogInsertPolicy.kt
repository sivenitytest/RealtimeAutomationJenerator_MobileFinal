package com.example.locatorexplorer.recording

/**
 * Decides where [KotlinAutomationLogGenerator] may insert `AutomationLog.step` lines
 * (statement-level actions only — never inside locator literals or call argument lists).
 */
internal object AutomationLogInsertPolicy {

    private val automationLogLine = Regex("""^\s*AutomationLog\.step\s*\(""")
    private val nestedFunAtMethodLevel = Regex("""^\s*fun\s+\w+\s*\(""")

    private val pageVarMethodCall = Regex("""^\w*Page\.\w+\s*\(""")
    private val inlinePageMethodCall = Regex("""\w+Page\s*\(\s*driver\s*\)\s*\.\w+\s*\(""")

    private val pageConstructorVal = Regex(
        """^\s*(?:val|var)\s+(\w+)\s*=\s*\w+Page\s*\(\s*driver\s*\)""",
    )

    data class LineDepth(val parenDepth: Int, val braceDepth: Int)

    fun lineDepths(lines: List<String>): List<LineDepth> {
        var paren = 0
        var brace = 0
        return lines.map { line ->
            val start = LineDepth(paren, brace)
            var inTriple = false
            var i = 0
            while (i < line.length) {
                if (!inTriple && line.startsWith("\"\"\"", i)) {
                    inTriple = true
                    i += 3
                    continue
                }
                if (inTriple && line.startsWith("\"\"\"", i)) {
                    inTriple = false
                    i += 3
                    continue
                }
                if (!inTriple) {
                    when (line[i]) {
                        '(' -> paren++
                        ')' -> paren = (paren - 1).coerceAtLeast(0)
                        '{' -> brace++
                        '}' -> brace = (brace - 1).coerceAtLeast(0)
                    }
                }
                i++
            }
            start
        }
    }

    fun isLoggableActionLine(line: String, depth: LineDepth): Boolean {
        if (depth.parenDepth > 0) return false
        val t = line.trimStart()
        if (t.isBlank() || t.startsWith("//")) return false
        if (automationLogLine.containsMatchIn(line)) return false
        if (t.startsWith("\"\"\"") || t.startsWith("\"")) return false
        if (t.startsWith("import ") || t.startsWith("package ")) return false
        if (t.startsWith("data class ") || t.startsWith("class ")) return false
        if (nestedFunAtMethodLevel.containsMatchIn(line)) return false
        if (t.startsWith("val ") || t.startsWith("var ")) {
            val hasAction = t.contains("WaitUtils.") || t.contains("TapUtils.") ||
                t.contains("ScrollUtils.") || Regex("""\w+Page\s*\(\s*driver\s*\)""").containsMatchIn(t)
            if (!hasAction) return false
        }
        if (t.contains("runCatching") || t.contains("firstNotNullOfOrNull")) return false
        if (t.startsWith("AppiumBy.") || t.startsWith("By.")) return false

        return when {
            t.startsWith("WaitUtils.") -> true
            t.startsWith("TapUtils.") -> true
            t.startsWith("ScrollUtils.") -> true
            t.startsWith("Assert.") -> true
            t.contains(".sendKeys(") -> true
            t.contains(".click()") -> true
            t.contains(".clear()") && !t.contains("WaitUtils") -> true
            t.startsWith("check(") -> true
            inlinePageMethodCall.containsMatchIn(t) -> true
            pageVarMethodCall.containsMatchIn(t) -> true
            t.contains("driver.") &&
                (t.contains("hideKeyboard") || t.contains("pressKey") || t.contains("navigate()")) -> true
            else -> false
        }
    }

    fun pageConstructorBinding(line: String): String? =
        pageConstructorVal.find(line.trimStart())?.groupValues?.get(1)

    fun isPageConstructorValLine(line: String): Boolean = pageConstructorBinding(line) != null

    fun nextSignificantLine(lines: List<String>, fromIndex: Int): String? {
        for (j in fromIndex + 1 until lines.size) {
            val t = lines[j].trim()
            if (t.isBlank() || t.startsWith("//")) continue
            return t
        }
        return null
    }

    fun callsReceiver(nextLine: String, receiver: String): Boolean {
        val t = nextLine.trimStart()
        return t.startsWith("$receiver.") || t.startsWith("$receiver?.")
    }

    /** Extract page method name from a loggable page call line. */
    fun pageMethodName(line: String): String? {
        val t = line.trim()
        pageVarMethodCall.find(t)?.let {
            return Regex("""^\w*Page\.(\w+)\s*\(""").find(t)?.groupValues?.get(1)
        }
        inlinePageMethodCall.find(t)?.let {
            return Regex("""\w+Page\s*\(\s*driver\s*\)\s*\.(\w+)\s*\(""").find(t)?.groupValues?.get(1)
        }
        return null
    }

    fun escapeLogMessage(message: String): String =
        message.replace("\\", "\\\\").replace("\"", "\\\"")
}