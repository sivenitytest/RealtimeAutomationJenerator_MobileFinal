package com.example.locatorexplorer.recording

/**
 * Detects and splits hybrid tests: normal steps + data-driven `forEach { validationCase -> ... }`.
 */
object OptimizerDataDrivenRegion {

    data class Parsed(
        val preLoopSelection: String,
        /** data class, cases list, through `forEach { validationCase ->` (hoists stripped later). */
        val preambleRaw: String,
        val innerStepBlocks: List<String>,
        /** Assertions / success branch inside forEach (after step runs). */
        val loopFooter: String,
        /** All `val byOptionsN = listOf(...)` inside the forEach body (string-aware extract). */
        val loopHoists: Map<String, String> = emptyMap(),
        /** Executable steps after the `forEach` closing `}` in the same selection/region. */
        val postLoopSelection: String = "",
    )

    private val validationCaseClass = Regex("""(?m)^\s*data class \w*ValidationCase\s*\(""")
    private val validationCasesVal = Regex("""(?m)^\s*val\s+\w*ValidationCases\s*=\s*listOf\s*\(""")
    private val forEachValidation = Regex(
        """(?m)^\s*\w+ValidationCases\.forEach\s*\{\s*validationCase\s*->\s*$""",
    )

    fun tryParse(selection: String): Parsed? {
        val normalized = OptimizerExecutableSelection.normalize(selection)
        if (!RefactorDataDrivenValidator.looksLikeWholeDataDrivenSnippet(normalized)) return null

        val dataStart = validationCaseClass.find(normalized)?.range?.first
            ?: validationCasesVal.find(normalized)?.range?.first
            ?: return null

        val forEachMatch = forEachValidation.find(normalized, dataStart) ?: return null
        val forEachHeaderEnd = forEachMatch.range.last + 1
        val forEachBraceIdx = normalized.indexOf('{', forEachMatch.range.first)
        if (forEachBraceIdx < 0) return null
        val forEachClose = findMatchingBrace(normalized, forEachBraceIdx) ?: return null

        val preLoop = normalized.substring(0, dataStart).trimEnd()
        val preambleRaw = normalized.substring(dataStart, forEachHeaderEnd).trimEnd()
        val forEachBody = normalized.substring(forEachHeaderEnd, forEachClose).trim()
        val postLoop = normalized.substring(forEachClose + 1).trim()
        val loopHoists = RecordedBlockLift.extractHoistDeclarations(forEachBody)
        val (steps, footer) = splitForEachBody(forEachBody, loopHoists)
        if (steps.isEmpty()) return null

        return Parsed(
            preLoopSelection = preLoop,
            preambleRaw = preambleRaw,
            innerStepBlocks = steps,
            loopFooter = footer.trim(),
            loopHoists = loopHoists,
            postLoopSelection = postLoop,
        )
    }

    fun stripHoistedLocatorsFromPreamble(preamble: String): String {
        var text = preamble
        text = removeMultilineValListOf(text, Regex("""\bval\s+byOptions\d+\s*=\s*listOf\s*\("""))
        text = removeValAndroidUiAutomator(text, "mismatchMessageLocator")
        return text.lines().filter { it.isNotBlank() || text.lines().count { l -> l.isBlank() } < 3 }
            .joinToString("\n")
            .trimEnd()
    }

    /** Data class + cases list only (no `forEach` header — loop body is assembled separately). */
    fun preambleDeclarationsOnly(preamble: String): String {
        val withoutForEach = preamble.lines()
            .filterNot { line ->
                forEachValidation.containsMatchIn(line.trim())
            }
            .joinToString("\n")
        return stripHoistedLocatorsFromPreamble(withoutForEach)
    }

    private fun splitForEachBody(body: String, loopHoists: Map<String, String>): Pair<List<String>, String> {
        val markers = Regex("""(?m)^\s*//\s*Step\s+\d+.*$""")
            .findAll(body)
            .map { it.range.first }
            .toList()
        if (markers.isEmpty()) return emptyList<String>() to body

        val steps = mutableListOf<String>()
        val footerPieces = mutableListOf<String>()
        for (i in markers.indices) {
            val start = markers[i]
            val end = if (i + 1 < markers.size) markers[i + 1] else body.length
            val chunk = buildString {
                val hoists = leadingHoistLinesBefore(body, start)
                if (hoists.isNotBlank()) {
                    append(hoists)
                    append('\n')
                }
                append(body.substring(start, end).trim())
            }.trim()
            var (stepPart, chunkFooter) = detachValidationFooter(chunk)
            stepPart = RecordedBlockLift.embedReferencedHoists(stepPart, loopHoists)
            if (chunkFooter.isNotBlank()) footerPieces += chunkFooter
            if (stepPart.contains("run {") &&
                (stepPart.contains("byOptions") || stepPart.contains("firstNotNullOfOrNull"))
            ) {
                steps += stepPart
            }
        }
        val footer = when {
            footerPieces.isNotEmpty() -> footerPieces.joinToString("\n")
            steps.isEmpty() -> body
            else -> {
                val lastStep = steps.last()
                val idx = body.lastIndexOf(lastStep)
                if (idx < 0) "" else body.substring(idx + lastStep.length).trim()
            }
        }
        return steps to footer
    }

    private val hoistValLine = Regex("""val\s+(byOptions\d+|mismatchMessageLocator)\s*=""")

  /** Hoist `val byOptionsN` / `mismatchMessageLocator` lines directly above a step marker. */
    private fun leadingHoistLinesBefore(body: String, markerStart: Int): String {
        if (markerStart <= 0) return ""
        val prefixEnd = body.lastIndexOf('\n', markerStart - 1).let { if (it < 0) 0 else it + 1 }
        val prefix = body.substring(0, prefixEnd)
        if (prefix.isBlank()) return ""
        val lines = prefix.lines()
        val collected = ArrayDeque<String>()
        for (i in lines.lastIndex downTo 0) {
            val trimmed = lines[i].trim()
            when {
                trimmed.isEmpty() -> continue
                hoistValLine.containsMatchIn(trimmed) -> collected.addFirst(lines[i])
                else -> break
            }
        }
        return collected.joinToString("\n")
    }

    /** Scenario assertions (`if (validationCase…`) after a step `run` block belong in the loop footer. */
    private fun detachValidationFooter(chunk: String): Pair<String, String> {
        val match = Regex("""(?m)^\s*if\s*\(\s*validationCase\.""")
            .find(chunk)
            ?: return chunk to ""
        val stepPart = chunk.substring(0, match.range.first).trimEnd()
        val footer = chunk.substring(match.range.first).trim()
        return stepPart to footer
    }

    private fun removeValAndroidUiAutomator(text: String, varName: String): String {
        val pattern = Regex("""(?m)^\s*val\s+$varName\s*=\s*AppiumBy\.androidUIAutomator\s*\(""")
        val match = pattern.find(text) ?: return text
        val parenStart = text.indexOf('(', match.range.last - 1)
        val close = findMatchingParen(text, parenStart) ?: return text
        var end = close + 1
        while (end < text.length && text[end].isWhitespace()) end++
        return text.removeRange(match.range.first, end)
    }

    private fun removeMultilineValListOf(text: String, openPattern: Regex): String {
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val match = openPattern.find(text, i)
            if (match == null) {
                sb.append(text.substring(i))
                break
            }
            sb.append(text.substring(i, match.range.first))
            val listOfOpen = text.indexOf("listOf(", match.range.first)
            val parenStart = if (listOfOpen >= 0) listOfOpen + "listOf".length else text.indexOf('(', match.range.first)
            if (parenStart < 0) {
                sb.append(text.substring(match.range.first))
                break
            }
            val close = findMatchingParen(text, parenStart) ?: break
            var end = close + 1
            if (end < text.length && text[end] == ')') end++
            while (end < text.length && text[end].isWhitespace()) end++
            i = end
        }
        return sb.toString()
    }

    private fun findMatchingParen(text: String, openParenIndex: Int): Int? {
        if (openParenIndex < 0 || openParenIndex >= text.length || text[openParenIndex] != '(') return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in openParenIndex until text.length) {
            val c = text[i]
            when {
                escape -> escape = false
                inString && c == '\\' -> escape = true
                c == '"' -> inString = !inString
                !inString && c == '(' -> depth++
                !inString && c == ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }

    private fun findMatchingBrace(text: String, openBraceIndex: Int): Int? {
        var depth = 0
        var inString = false
        var escape = false
        for (i in openBraceIndex until text.length) {
            val c = text[i]
            when {
                escape -> escape = false
                inString && c == '\\' -> escape = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> depth++
                !inString && c == '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }
}