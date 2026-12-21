package com.example.locatorexplorer.ui.editor

data class SyntaxDiagnostic(
    val start: Int,
    val end: Int,
    val message: String,
    val line: Int,
)

object KotlinSyntaxDiagnostics {

    fun analyze(source: String): List<SyntaxDiagnostic> {
        if (source.isBlank()) return emptyList()
        val issues = mutableListOf<SyntaxDiagnostic>()
        issues += delimiterIssues(source)
        issues += orphanCloserIssues(source)
        return issues.distinctBy { it.start to it.end }
    }

    private fun delimiterIssues(source: String): List<SyntaxDiagnostic> {
        val pairs = mapOf('(' to ')', '[' to ']', '{' to '}')
        val openers = pairs.keys
        val closers = pairs.values
        val stack = ArrayDeque<Pair<Char, Int>>()
        var i = 0
        var line = 1
        var lineStart = 0
        val issues = mutableListOf<SyntaxDiagnostic>()
        while (i < source.length) {
            val c = source[i]
            when {
                c == '\n' -> {
                    line++
                    lineStart = i + 1
                }
                isInStringOrComment(source, i) -> { /* skip */ }
                c in openers -> stack.addLast(c to i)
                c in closers -> {
                    val expected = pairs.entries.first { it.value == c }.key
                    if (stack.isEmpty() || stack.last().first != expected) {
                        issues += diag(source, i, i + 1, line, "Unexpected '$c'")
                    } else {
                        stack.removeLast()
                    }
                }
            }
            i++
        }
        for ((_, pos) in stack) {
            issues += diag(source, pos, pos + 1, lineAt(source, pos), "Unclosed '${source[pos]}'")
        }
        return issues
    }

    private fun orphanCloserIssues(source: String): List<SyntaxDiagnostic> {
        val issues = mutableListOf<SyntaxDiagnostic>()
        source.lineSequence().forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (trimmed.endsWith("))") && trimmed.count { it == '(' } < trimmed.count { it == ')' }) {
                val lineStart = source.lineStartOffset(index)
                val pos = lineStart + line.indexOf("))")
                issues += SyntaxDiagnostic(
                    start = pos,
                    end = pos + 2,
                    message = "Extra ')' on this line",
                    line = index + 1,
                )
            }
        }
        return issues
    }

    private fun diag(source: String, start: Int, end: Int, line: Int, message: String) =
        SyntaxDiagnostic(start, end.coerceAtMost(source.length), message, line)

    private fun lineAt(source: String, offset: Int): Int =
        source.substring(0, offset.coerceIn(0, source.length)).count { it == '\n' } + 1

    private fun String.lineStartOffset(lineIndex: Int): Int {
        var line = 0
        var i = 0
        while (i < length && line < lineIndex) {
            if (this[i] == '\n') line++
            i++
        }
        return i
    }

    private fun isInStringOrComment(text: String, offset: Int): Boolean {
        var i = 0
        var inLineComment = false
        var inBlockComment = false
        var inString = false
        while (i < offset && i < text.length) {
            when {
                !inString && !inBlockComment && text.startsWith("//", i) -> inLineComment = true
                inLineComment && text[i] == '\n' -> inLineComment = false
                !inString && !inLineComment && text.startsWith("/*", i) -> inBlockComment = true
                inBlockComment && text.startsWith("*/", i) -> {
                    inBlockComment = false
                    i++
                }
                !inLineComment && !inBlockComment && text[i] == '"' -> {
                    if (inString && i > 0 && text[i - 1] != '\\') inString = false
                    else if (!inString) inString = true
                }
            }
            i++
        }
        return inLineComment || inBlockComment || inString
    }
}