package com.example.locatorexplorer.recording

/**
 * Detects Gemini placeholder page methods (comment-only / "// ...") that must be replaced by lifted steps.
 */
object OptimizerPageStubDetector {

    private val stubCommentPatterns = listOf(
        Regex("""//\s*\.\.\."""),
        Regex("""same\s+pattern\s+as\s+step""", RegexOption.IGNORE_CASE),
        Regex("""//\s*literals\s+from\s+selection""", RegexOption.IGNORE_CASE),
    )

    data class PageMethod(
        val name: String,
        val body: String,
    ) {
        val isStub: Boolean get() = isStubMethodBody(body)
        val isActionMethod: Boolean get() = name.startsWith("enter") || name.startsWith("tap") || name.startsWith("click")
    }

    fun isStubMethodBody(body: String): Boolean {
        val trimmed = body.trim()
        if (trimmed.isBlank()) return true
        if (stubCommentPatterns.any { it.containsMatchIn(trimmed) }) return true
        return !hasExecutableKotlin(trimmed)
    }

    fun hasExecutableKotlin(body: String): Boolean {
        val codeLines = body.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .toList()
        if (codeLines.isEmpty()) return false
        return codeLines.any { line ->
            line.contains("run {", ignoreCase = true) ||
                line.contains("WaitUtils.") ||
                line.contains("AppiumBy.") ||
                line.contains(".sendKeys(") ||
                line.contains(".click()")
        }
    }

    fun parsePageMethods(pageSource: String): List<PageMethod> {
        val results = mutableListOf<PageMethod>()
        val regex = Regex("""fun\s+(\w+)\s*\([^)]*\)\s*\{""")
        regex.findAll(pageSource).forEach { match ->
            val name = match.groupValues[1]
            if (name == "class") return@forEach
            val openBrace = match.range.last
            val body = extractBracedBody(pageSource, openBrace) ?: return@forEach
            results += PageMethod(name, body)
        }
        return results
    }

    private fun extractBracedBody(source: String, startIndex: Int): String? {
        if (startIndex >= source.length || source[startIndex] != '{') return null
        var depth = 0
        val sb = StringBuilder()
        for (i in startIndex until source.length) {
            val c = source[i]
            if (c == '{') depth++
            if (depth > 0) sb.append(c)
            if (c == '}') {
                depth--
                if (depth == 0) {
                    return sb.toString().removePrefix("{").removeSuffix("}").trim()
                }
            }
        }
        return null
    }
}