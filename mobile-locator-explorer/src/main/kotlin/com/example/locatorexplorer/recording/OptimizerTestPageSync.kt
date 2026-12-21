package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Aligns optimizer test code with proposed PAGE_FILE classes: imports, constructors, real method calls (Option A).
 */
object OptimizerTestPageSync {

    private val valPageCtor = Regex("""val\s+(\w+)\s*=\s*(\w+Page)\s*\(\s*driver\s*\)""")
    private val compositeCallStart = Regex(
        """(\w+)\.(fillAccountDetails|activateAccount|fillForm|completeActivation)\s*\(""",
    )
    private val namedFormArgs = Regex(
        """memberNumber\s*=\s*("(?:[^"\\]|\\.)*"|\S+)\s*,\s*firstName\s*=\s*("(?:[^"\\]|\\.)*"|\S+)\s*,\s*lastName\s*=\s*("(?:[^"\\]|\\.)*"|\S+)""",
        RegexOption.DOT_MATCHES_ALL,
    )

    fun sync(
        testCode: String,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        index: ProjectKotlinIndex,
    ): Pair<String, List<String>> {
        if (testCode.isBlank() || proposedPages.isEmpty()) {
            return testCode to emptyList()
        }
        val warnings = mutableListOf<String>()
        val methodsByPage = proposedPages.associate { page ->
            val className = normalizePageClassName(page.className)
            className to OptimizerPageStubDetector.parsePageMethods(page.source)
                .map { it.name }
                .filter { it != "class" }
                .toSet()
        }
        val proposedNames = methodsByPage.keys

        var out = fixConstructorMismatchForVariableNames(testCode, proposedNames, warnings)
        out = KotlinTestFileWriter.addMissingPageImports(out, index, proposedPages)
        out = rewriteCompositeFormCalls(out, methodsByPage, warnings)
        warnOnMissingMethods(out, methodsByPage, warnings)

        return out to warnings.distinct()
    }

    fun normalizePageClassName(raw: String): String {
        val base = raw.removeSuffix(".kt").trim()
        return if (base.endsWith("Page")) base else "${base}Page"
    }

    private fun fixConstructorMismatchForVariableNames(
        code: String,
        proposedPageNames: Set<String>,
        warnings: MutableList<String>,
    ): String {
        return valPageCtor.replace(code) { match ->
            val varName = match.groupValues[1]
            val usedPage = match.groupValues[2]
            val expected = pageClassFromVariableName(varName) ?: return@replace match.value
            if (expected !in proposedPageNames) return@replace match.value
            if (usedPage == expected) return@replace match.value
            warnings += "Fixed page constructor for $varName: $usedPage(driver) → $expected(driver)"
            "val $varName = $expected(driver)"
        }
    }

    private fun pageClassFromVariableName(varName: String): String? =
        OptimizerTestPageHarness.pageClassFromVariableName(varName)

    private fun rewriteCompositeFormCalls(
        code: String,
        methodsByPage: Map<String, Set<String>>,
        warnings: MutableList<String>,
    ): String {
        val varToClass = mutableMapOf<String, String>()
        valPageCtor.findAll(code).forEach { m ->
            varToClass[m.groupValues[1]] = m.groupValues[2]
        }
        var out = code
        val starts = compositeCallStart.findAll(out).toList().asReversed()
        for (match in starts) {
            val varName = match.groupValues[1]
            val method = match.groupValues[2]
            val className = varToClass[varName] ?: pageClassFromVariableName(varName)
            val methods = className?.let { methodsByPage[it] }.orEmpty()
            if (!hasEnterTrio(methods)) continue
            val parenOpen = match.range.last
            val callEnd = findClosingParen(out, parenOpen) ?: continue
            val argsRegion = out.substring(parenOpen + 1, callEnd)
            val argsMatch = namedFormArgs.find(argsRegion) ?: continue
            val member = argsMatch.groupValues[1].trim()
            val first = argsMatch.groupValues[2].trim()
            val last = argsMatch.groupValues[3].trim()
            val indent = inferLineIndent(out, match.range.first)
            val inner = indent + "    "
            val replacement = buildString {
                appendLine("${inner}$varName.enterMemberNumber($member)")
                appendLine("${inner}$varName.enterFirstName($first)")
                append("${inner}$varName.enterLastName($last)")
            }
            warnings += "Expanded $varName.$method() → enterMemberNumber/enterFirstName/enterLastName"
            out = out.substring(0, match.range.first) + replacement + out.substring(callEnd + 1)
        }
        return out
    }

    private fun findClosingParen(text: String, openIndex: Int): Int? {
        if (openIndex >= text.length || text[openIndex] != '(') return null
        var depth = 0
        for (i in openIndex until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }

    private fun hasEnterTrio(methods: Set<String>): Boolean =
        methods.contains("enterMemberNumber") &&
            methods.contains("enterFirstName") &&
            methods.contains("enterLastName")

    private fun inferLineIndent(code: String, index: Int): String {
        val lineStart = code.lastIndexOf('\n', index - 1) + 1
        val line = code.substring(lineStart, index.coerceAtMost(code.length))
        return line.takeWhile { it == ' ' || it == '\t' }
    }

    private fun warnOnMissingMethods(
        code: String,
        methodsByPage: Map<String, Set<String>>,
        warnings: MutableList<String>,
    ) {
        val varToClass = mutableMapOf<String, String>()
        valPageCtor.findAll(code).forEach { m ->
            varToClass[m.groupValues[1]] = m.groupValues[2]
        }
        val call = Regex("""(\w+)\.(\w+)\s*\(""")
        call.findAll(code).forEach { m ->
            val varName = m.groupValues[1]
            val method = m.groupValues[2]
            if (method == "driver" || method == "pressKey") return@forEach
            val className = varToClass[varName] ?: return@forEach
            val available = methodsByPage[className] ?: return@forEach
            if (method in available) return@forEach
            if (method in COMPOSITE_NAMES) return@forEach
            warnings += "Test calls $className.$method() but proposed page has: ${available.sorted().joinToString()}"
        }
    }

    private val COMPOSITE_NAMES = setOf(
        "fillAccountDetails",
        "activateAccount",
        "fillForm",
        "completeActivation",
    )
}