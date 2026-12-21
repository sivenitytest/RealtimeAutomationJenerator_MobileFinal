package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.automationLogImportFqn

/**
 * Opt-in: inserts [AutomationLog.step] lines for tests (milestones) and page methods (actions).
 * Uses the existing `AutomationLog.step("message")` API (line before actions, not lambdas).
 */
object KotlinAutomationLogGenerator {

    data class Result(
        val code: String,
        val stepsAdded: Int,
        val warnings: List<String>,
    )

    private val stepCommentLine =
        Regex("""^\s*//\s*Step\s+(\d+)\s*(?:[/:–\-]\s*|\s+)?(.*)$""", RegexOption.IGNORE_CASE)
    private val automationLogLine = Regex("""^\s*AutomationLog\.step\s*\(""")
    private val actionLine = Regex(
        """(WaitUtils\.|TapUtils\.|ScrollUtils\.|Assert\.|driver\.|\.sendKeys|\.click\(|TapUtils\.|Page\s*\(\s*driver\s*\))""",
    )
    private val classNameRegex = Regex("""\bclass\s+(\w+)""")

    data class BatchResult(
        val optimizedTest: String,
        val pages: List<FlowOptimizerResponseParser.ProposedPage>,
        val stepsAdded: Int,
        val warnings: List<String>,
    )

    fun generateForOptimizer(
        optimizedTest: String,
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
        projectIndex: ProjectKotlinIndex,
        framework: FrameworkExportProfile? = null,
    ): BatchResult {
        var total = 0
        val warnings = mutableListOf<String>()
        val testResult = generate(optimizedTest, projectIndex, framework)
        total += testResult.stepsAdded
        warnings += testResult.warnings
        val newPages = pages.map { page ->
            val pageResult = generate(page.source, projectIndex, framework)
            total += pageResult.stepsAdded
            warnings += pageResult.warnings
            page.copy(source = pageResult.code)
        }
        return BatchResult(
            optimizedTest = testResult.code,
            pages = newPages,
            stepsAdded = total,
            warnings = warnings.distinct(),
        )
    }

    fun generate(
        source: String,
        projectIndex: ProjectKotlinIndex,
        framework: FrameworkExportProfile? = null,
    ): Result {
        val importFqn = projectIndex.automationLogImportFqn(framework)
            ?: return Result(
                source,
                0,
                listOf(
                    "Could not resolve AutomationLog import — add automation/utils/AutomationLog.kt and Analyze project.",
                ),
            )

        val trimmed = source.trimEnd()
        if (trimmed.isBlank()) {
            return Result(source, 0, listOf("Editor is empty."))
        }

        val kind = detectKind(trimmed)
        val (body, added) = when (kind) {
            SourceKind.TEST_CLASS, SourceKind.TEST_SNIPPET -> processTest(trimmed)
            SourceKind.PAGE_CLASS -> processPage(trimmed)
            SourceKind.MIXED -> processTest(trimmed).let { test ->
                if (test.second > 0) test else processPage(trimmed)
            }
            SourceKind.OTHER -> processTest(trimmed).let { test ->
                if (test.second > 0) test else processPage(trimmed)
            }
        }

        if (added == 0) {
            return Result(
                ensureImport(body, importFqn),
                0,
                listOf("No new log steps added (already present or no actions detected)."),
            )
        }

        return Result(
            code = ensureImport(body, importFqn),
            stepsAdded = added,
            warnings = emptyList(),
        )
    }

    private enum class SourceKind {
        TEST_CLASS,
        TEST_SNIPPET,
        PAGE_CLASS,
        MIXED,
        OTHER,
    }

    private fun detectKind(source: String): SourceKind {
        val hasTest = source.contains("@Test")
        val hasPageClass = Regex("""class\s+\w+Page\b""").containsMatchIn(source)
        return when {
            hasTest && hasPageClass -> SourceKind.MIXED
            hasTest && source.contains("class ") -> SourceKind.TEST_CLASS
            hasTest -> SourceKind.TEST_SNIPPET
            hasPageClass -> SourceKind.PAGE_CLASS
            else -> SourceKind.OTHER
        }
    }

    private fun processTest(source: String): Pair<String, Int> {
        if (source.contains("@Test")) {
            val fromMethods = rewriteTestMethods(source)
            if (fromMethods.second > 0) return fromMethods
        }
        return rewriteTestBlocks(source)
    }

    private fun rewriteTestMethods(source: String): Pair<String, Int> {
        var result = source
        var added = 0
        var searchFrom = 0
        while (true) {
            val testAnn = result.indexOf("@Test", searchFrom)
            if (testAnn < 0) break
            val funIdx = result.indexOf("fun ", testAnn)
            if (funIdx < 0) break
            val funLineIdx = result.substring(0, funIdx).count { it == '\n' }
            val lines = result.lines()
            val bodyRange = findBraceBodyRange(lines, funLineIdx) ?: break
            val bodyStart = bodyRange.first + 1
            val bodyEnd = bodyRange.last
            if (bodyStart < bodyEnd) {
                val body = lines.subList(bodyStart, bodyEnd).joinToString("\n")
                val (newBody, n) = rewriteTestBlocks(body)
                added += n
                if (n > 0) {
                    val merged = lines.take(bodyStart) + newBody.lines() + lines.drop(bodyEnd)
                    result = merged.joinToString("\n")
                }
            }
            searchFrom = funIdx + 4
        }
        return result to added
    }

    private fun rewriteTestBlocks(source: String): Pair<String, Int> {
        val blocks = splitLoggingBlocks(source)
        var added = 0
        val stepBlocks = countStepComments(source)
        val milestoneTotal = if (stepBlocks > 1) stepBlocks else blocks.size.coerceAtLeast(1)
        val processed = blocks.mapIndexed { index, block ->
            val (updated, n) = annotateTestBlock(block.trimEnd(), index + 1, milestoneTotal)
            added += n
            updated
        }
        val joined = processed.singleOrNull() ?: processed.joinToString("\n")
        return joined to added
    }

    /** Step comments split milestones; otherwise keep the whole snippet intact (no blank-line chunking). */
    private fun splitLoggingBlocks(source: String): List<String> {
        val trimmed = source.trimEnd()
        if (trimmed.isBlank()) return emptyList()
        val stepPattern = Regex("""(?m)^(\s*//\s*Step\s+\d+.*)$""")
        val markers = stepPattern.findAll(trimmed).map { it.range.first }.toList()
        if (markers.size > 1) {
            val chunks = mutableListOf<String>()
            for (i in markers.indices) {
                val start = markers[i]
                val end = if (i + 1 < markers.size) markers[i + 1] else trimmed.length
                chunks += trimmed.substring(start, end).trimEnd()
            }
            return chunks.filter { it.isNotBlank() }
        }
        return listOf(trimmed)
    }

    private fun countStepComments(source: String): Int =
        Regex("""//\s*Step\s+\d+""", RegexOption.IGNORE_CASE).findAll(source).count().coerceAtLeast(1)

    private fun annotateTestBlock(block: String, blockIndex: Int, milestoneTotal: Int): Pair<String, Int> {
        if (block.isBlank()) return block to 0
        val lines = block.lines().toMutableList()
        val depths = AutomationLogInsertPolicy.lineDepths(lines)
        val blockStepMessage = stepCommentLabel(lines)

        val insertionPoints = mutableListOf<Pair<Int, String>>()
        for (i in lines.indices) {
            if (!AutomationLogInsertPolicy.isLoggableActionLine(lines[i], depths[i])) {
                continue
            }
            if (AutomationLogInsertPolicy.isPageConstructorValLine(lines[i])) {
                val receiver = AutomationLogInsertPolicy.pageConstructorBinding(lines[i])
                if (receiver != null) {
                    val next = AutomationLogInsertPolicy.nextSignificantLine(lines, i)
                    if (next != null && AutomationLogInsertPolicy.callsReceiver(next, receiver)) {
                        continue
                    }
                }
            }
            if (i > 0 && automationLogLine.containsMatchIn(lines[i - 1])) continue
            val message = logMessageForActionLine(
                line = lines[i],
                blockIndex = blockIndex,
                milestoneTotal = milestoneTotal,
                blockStepMessage = blockStepMessage,
            )
            insertionPoints += i to message
        }
        if (insertionPoints.isEmpty()) return block to 0

        var added = 0
        for ((idx, message) in insertionPoints.sortedByDescending { it.first }) {
            val indent = lines[idx].takeWhile { it.isWhitespace() }.ifBlank { "        " }
            val escaped = AutomationLogInsertPolicy.escapeLogMessage(message)
            lines.add(idx, "${indent}AutomationLog.step(\"$escaped\")")
            added++
        }
        return lines.joinToString("\n") to added
    }

    private fun stepCommentLabel(lines: List<String>): String? {
        for (line in lines) {
            val match = stepCommentLine.find(line) ?: continue
            val rest = match.groupValues[2].trim()
            if (rest.isNotBlank()) return rest
        }
        return null
    }

    private fun logMessageForActionLine(
        line: String,
        blockIndex: Int,
        milestoneTotal: Int,
        blockStepMessage: String?,
    ): String {
        if (blockStepMessage != null) {
            return if (milestoneTotal > 1) "$blockIndex/$milestoneTotal $blockStepMessage" else blockStepMessage
        }
        val trimmed = line.trim()
        val short = when {
            AutomationLogInsertPolicy.pageMethodName(trimmed) != null ->
                humanizeMethod(requireNotNull(AutomationLogInsertPolicy.pageMethodName(trimmed)))
            trimmed.contains(".sendKeys(") -> "Enter text: ${trimmed.substringAfter(".sendKeys(").take(40)}"
            trimmed.contains(".click()") -> "Tap element"
            trimmed.contains(".clear()") -> "Clear field"
            trimmed.startsWith("WaitUtils.visible") -> "Wait for visible"
            trimmed.startsWith("WaitUtils.clickable") -> "Wait for clickable"
            trimmed.startsWith("check(") -> "Verify condition"
            else -> trimmed.take(72).replace("\"", "'")
        }
        return if (milestoneTotal > 1) "$blockIndex/$milestoneTotal $short" else short.ifBlank { "Step $blockIndex" }
    }


    private fun processPage(source: String): Pair<String, Int> {
        val className = classNameRegex.find(source)?.groupValues?.get(1) ?: "Page"
        val screenLabel = humanizeScreen(className)
        val lines = source.lines().toMutableList()
        var i = 0
        var added = 0
        while (i < lines.size) {
            val funLine = Regex("""^(\s*)fun\s+(\w+)\s*\(""").find(lines[i])
            if (funLine == null) {
                i++
                continue
            }
            val funName = funLine.groupValues[2]
            if (funName in IGNORED_FUN_NAMES) {
                i++
                continue
            }
            val bodyRange = findBraceBodyRange(lines, i)
            if (bodyRange == null) {
                i++
                continue
            }
            val bodyStart = bodyRange.first + 1
            val bodyEnd = bodyRange.last
            if (bodyStart >= bodyEnd) {
                i = bodyRange.last
                i++
                continue
            }
            val bodySlice = lines.subList(bodyStart, bodyEnd)
            val bodyDepths = AutomationLogInsertPolicy.lineDepths(bodySlice)
            val hasAction = bodySlice.indices.any { i ->
                AutomationLogInsertPolicy.isLoggableActionLine(bodySlice[i], bodyDepths[i])
            }
            val hasLog = bodySlice.any { automationLogLine.containsMatchIn(it) }
            if (hasAction && !hasLog) {
                val bodyIndent = bodySlice.firstOrNull { it.isNotBlank() }
                    ?.takeWhile { it.isWhitespace() }
                    ?.ifBlank { funLine.groupValues[1] + "    " }
                    ?: (funLine.groupValues[1] + "    ")
                val message = "$screenLabel: ${humanizeMethod(funName)}"
                lines.add(bodyStart, "${bodyIndent}AutomationLog.step(\"$message\")")
                added++
                i = bodyEnd + 1
            } else {
                i = bodyRange.last
                i++
            }
        }
        return lines.joinToString("\n") to added
    }

    private fun findBraceBodyRange(lines: List<String>, startLine: Int): IntRange? {
        var depth = 0
        var started = false
        for (j in startLine until lines.size) {
            for (ch in lines[j]) {
                when (ch) {
                    '{' -> {
                        depth++
                        started = true
                    }
                    '}' -> depth--
                }
                if (started && depth == 0) {
                    return startLine..j
                }
            }
        }
        return null
    }

    internal fun ensureImport(source: String, importFqn: String): String {
        if (source.contains("import $importFqn")) return source
        if (!source.contains("AutomationLog.")) return source
        val lines = source.lines().toMutableList()
        val packageIdx = lines.indexOfLast { it.startsWith("package ") }
        val lastImport = lines.indexOfLast { it.startsWith("import ") }
        val insertAt = when {
            lastImport >= 0 -> lastImport + 1
            packageIdx >= 0 -> packageIdx + 1
            else -> 0
        }
        if (insertAt > 0 && lines.getOrNull(insertAt - 1)?.isNotBlank() == true) {
            lines.add(insertAt, "")
        }
        lines.add(insertAt, "import $importFqn")
        return lines.joinToString("\n")
    }

    internal fun humanizeScreen(className: String): String {
        val base = className.removeSuffix("Page")
        return base.replace(Regex("([a-z])([A-Z])"), "$1 $2").trim()
    }

    internal fun humanizeMethod(funName: String): String {
        return funName
            .removePrefix("tap")
            .removePrefix("click")
            .removePrefix("enter")
            .removePrefix("fill")
            .removePrefix("wait")
            .removePrefix("assert")
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace('_', ' ')
            .trim()
            .ifBlank { funName.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase() }
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .let { verb ->
                when {
                    funName.startsWith("tap") || funName.startsWith("click") -> "tap $verb".trim()
                    funName.startsWith("enter") || funName.startsWith("fill") -> "enter $verb".trim()
                    funName.startsWith("wait") -> "wait for $verb".trim()
                    funName.startsWith("assert") -> "assert $verb".trim()
                    else -> verb.lowercase()
                }
            }
    }

    private val IGNORED_FUN_NAMES = setOf("component1", "component2", "equals", "hashCode", "toString")
}