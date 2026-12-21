package com.example.locatorexplorer.recording

/**
 * Ensures [By] / Appium locator Kotlin expressions use escaped inner double quotes
 * (e.g. resourceId(\"id\") inside androidUIAutomator("...")).
 */
object KotlinLocatorExprEscaper {

    private val locatorCallStart = Regex(
        """(AppiumBy\.(?:androidUIAutomator|id|accessibilityId)|By\.xpath)\(\s*(?:(?:uiautomatorText|xpathExpression)\s*=\s*)?"""",
    )

    fun ensureValidKotlinLocatorExpr(expr: String): String {
        val trimmed = expr.trim()
        if (trimmed.isEmpty()) return expr
        val withoutComment = trimmed.substringBefore(" //").trimEnd()
        val comment = trimmed.removePrefix(withoutComment)
        val repaired = repairLocatorExpression(withoutComment)
        return repaired + comment
    }

    fun repairLocatorLiteralsInSource(source: String): String =
        source.lineSequence()
            .map { line -> repairLocatorsInLine(line) }
            .joinToString("\n")

    private fun repairLocatorsInLine(line: String): String {
        if (!line.contains("AppiumBy.") && !line.contains("By.xpath")) return line
        var result = line
        var searchFrom = 0
        while (searchFrom < result.length) {
            val match = locatorCallStart.find(result, searchFrom) ?: break
            val repaired = repairLocatorExpressionFromMatch(result, match.range.first)
            if (repaired == null) {
                searchFrom = match.range.last + 1
                continue
            }
            if (repaired != result) {
                result = repaired
                searchFrom = match.range.first + 1
            } else {
                searchFrom = match.range.last + 1
            }
        }
        return result
    }

    private fun repairLocatorExpression(expr: String): String {
        val match = locatorCallStart.find(expr) ?: return expr
        return repairLocatorExpressionFromMatch(expr, match.range.first) ?: expr
    }

    private fun repairLocatorExpressionFromMatch(text: String, startIndex: Int): String? {
        val match = locatorCallStart.find(text, startIndex) ?: return null
        val contentStart = match.range.last + 1
        val nextCall = locatorCallStart.find(text, match.range.last + 1)
        val segmentEnd = nextCall?.range?.first ?: text.length
        val closeToken = "\")"
        val closeIdx = text.lastIndexOf(closeToken, segmentEnd - 1)
        if (closeIdx < contentStart) return null
        val inner = text.substring(contentStart, closeIdx)
        val escaped = escapeInnerDoubleQuotes(inner)
        if (inner == escaped) return text
        return text.substring(0, contentStart) + escaped + text.substring(closeIdx)
    }

    internal fun escapeInnerDoubleQuotes(content: String): String {
        val out = StringBuilder(content.length + 8)
        var i = 0
        while (i < content.length) {
            val c = content[i]
            if (c == '\\' && i + 1 < content.length) {
                out.append(c)
                out.append(content[i + 1])
                i += 2
                continue
            }
            if (c == '"') {
                out.append('\\')
                out.append('"')
                i++
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }
}