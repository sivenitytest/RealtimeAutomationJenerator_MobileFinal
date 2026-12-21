package com.example.locatorexplorer.recording

/**
 * Extracts Kotlin function bodies using brace matching (strings/comments aware).
 * Regex-based extraction fails when the body contains nested blocks (try/catch, if, etc.).
 */
object KotlinSourceBodyExtractor {

    fun extractTestMethodBody(source: String): String? {
        val from = source.indexOf("@Test").let { if (it >= 0) it else 0 }
        return extractFunctionBody(source, from, """fun\s+\w+\s*\(\s*\)""")
    }

    fun extractApplyRecordedStepsBody(source: String): String? =
        extractFunctionBody(source, 0, """fun\s+applyRecordedSteps\s*\(\s*\)""")

    private fun extractFunctionBody(source: String, searchFrom: Int, funPattern: String): String? {
        val match = Regex(funPattern).find(source, searchFrom) ?: return null
        val openBrace = source.indexOf('{', match.range.last + 1)
        if (openBrace < 0) return null
        val closeBrace = indexOfMatchingBrace(source, openBrace) ?: return null
        return source.substring(openBrace + 1, closeBrace)
    }

    fun indexOfMatchingBrace(text: String, openBraceIdx: Int): Int? {
        if (openBraceIdx !in text.indices || text[openBraceIdx] != '{') return null
        var depth = 0
        var i = openBraceIdx
        while (i < text.length) {
            when {
                isLineCommentStart(text, i) -> {
                    i = text.indexOf('\n', i).let { if (it < 0) text.length else it + 1 }
                }
                isBlockCommentStart(text, i) -> {
                    val end = text.indexOf("*/", i + 2)
                    i = if (end < 0) text.length else end + 2
                }
                text.startsWith("\"\"\"", i) -> {
                    val end = text.indexOf("\"\"\"", i + 3)
                    i = if (end < 0) text.length else end + 3
                }
                text[i] == '"' -> {
                    i = skipDoubleQuotedString(text, i + 1)
                }
                text[i] == '\'' -> {
                    i = skipCharLiteral(text, i + 1)
                }
                text[i] == '{' -> {
                    depth++
                    i++
                }
                text[i] == '}' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                else -> i++
            }
        }
        return null
    }

    fun indexOfMatchingParen(text: String, openParenIdx: Int): Int? {
        if (openParenIdx !in text.indices || text[openParenIdx] != '(') return null
        var depth = 0
        var i = openParenIdx
        while (i < text.length) {
            when {
                isLineCommentStart(text, i) -> {
                    i = text.indexOf('\n', i).let { if (it < 0) text.length else it + 1 }
                }
                isBlockCommentStart(text, i) -> {
                    val end = text.indexOf("*/", i + 2)
                    i = if (end < 0) text.length else end + 2
                }
                text.startsWith("\"\"\"", i) -> {
                    val end = text.indexOf("\"\"\"", i + 3)
                    i = if (end < 0) text.length else end + 3
                }
                text[i] == '"' -> {
                    i = skipDoubleQuotedString(text, i + 1)
                }
                text[i] == '\'' -> {
                    i = skipCharLiteral(text, i + 1)
                }
                text[i] == '(' -> {
                    depth++
                    i++
                }
                text[i] == ')' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                else -> i++
            }
        }
        return null
    }

    private fun isLineCommentStart(text: String, i: Int): Boolean =
        i < text.length - 1 && text[i] == '/' && text[i + 1] == '/'

    private fun isBlockCommentStart(text: String, i: Int): Boolean =
        i < text.length - 1 && text[i] == '/' && text[i + 1] == '*'

    private fun skipDoubleQuotedString(text: String, start: Int): Int {
        var i = start
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> return i + 1
                else -> i++
            }
        }
        return text.length
    }

    private fun skipCharLiteral(text: String, start: Int): Int {
        var i = start
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '\'' -> return i + 1
                else -> i++
            }
        }
        return text.length
    }

    fun bodyToIndentedLines(body: String, skipStructuralWrappers: Boolean = true): List<String> =
        body.lineSequence()
            .map { it.trimEnd() }
            .filter { line ->
                if (!skipStructuralWrappers) return@filter true
                val t = line.trim()
                t.isNotBlank() &&
                    !t.startsWith("package ") &&
                    !t.startsWith("import ") &&
                    !t.startsWith("class ") &&
                    !t.startsWith("@Test") &&
                    !t.contains(": BaseTest") &&
                    !t.contains("private val driver") &&
                    t != "{" &&
                    t != "}"
            }
            .toList()
}