package com.example.locatorexplorer.recording

/**
 * Reduces editor payload for Gemini (Cursor-style: relevant slice, not whole file).
 */
object KotlinContextTrimmer {

    const val DEFAULT_MAX_FILE_CHARS = 4_500
    const val ESCALATED_MAX_FILE_CHARS = 12_000

    fun fileContextForRewrite(fullFile: String, selection: String, maxChars: Int = DEFAULT_MAX_FILE_CHARS): String {
        val file = fullFile.trim()
        if (file.isBlank()) return ""
        if (file.length <= maxChars) return file

        val selectionAnchor = selection.trim().lineSequence().firstOrNull { it.isNotBlank() }
            ?.take(80)
            ?.trim()
        val parts = buildList {
            add(extractHeaderAndImports(file, selection))
            add(extractTestDataDeclarations(file))
            extractContainingTestMethod(file, selectionAnchor)?.let { add(it) }
        }.filter { it.isNotBlank() }

        val combined = parts.joinToString("\n\n")
        if (combined.length in 1..maxChars) return combined
        return combined.take(maxChars) + "\n// … (trimmed for fast context)"
    }

    private fun extractHeaderAndImports(file: String, selection: String): String {
        val lines = file.lines()
        val header = lines.takeWhile { line ->
            line.startsWith("package ") ||
                line.startsWith("import ") ||
                line.isBlank() ||
                line.startsWith("/**") ||
                line.startsWith("*") ||
                line.startsWith("*/")
        }
        val neededImports = mutableSetOf<String>()
        val refs = selection + file.take(2000)
        Regex("""import\s+([\w.]+)""").findAll(file).forEach { m ->
            val imp = m.groupValues[1]
            val simple = imp.substringAfterLast('.')
            if (
                refs.contains(simple) ||
                imp.contains(".base.") ||
                imp.contains(".config.") ||
                imp.contains(".data.") ||
                imp.contains(".pages.") ||
                imp.contains(".utils.")
            ) {
                neededImports += "import $imp"
            }
        }
        val pkg = lines.firstOrNull { it.startsWith("package ") }.orEmpty()
        return buildString {
            if (pkg.isNotBlank()) appendLine(pkg)
            neededImports.sorted().forEach { appendLine(it) }
        }.trimEnd()
    }

    private fun extractTestDataDeclarations(file: String): String {
        val pattern = Regex(
            """(?ms)^\s*(private\s+)?val\s+\w+.*(?:TestData|testData).*$""",
        )
        return pattern.findAll(file).map { it.value.trim() }.joinToString("\n")
    }

    private fun extractContainingTestMethod(file: String, anchor: String?): String? {
        if (anchor.isNullOrBlank()) return null
        val anchorIdx = file.indexOf(anchor).takeIf { it >= 0 }
            ?: file.indexOf(anchor.take(40)).takeIf { it >= 0 }
            ?: return file.take(3000)

        val testStart = file.lastIndexOf("@Test", anchorIdx)
        val from = if (testStart >= 0) testStart else file.lastIndexOf("fun test_", anchorIdx).coerceAtLeast(0)
        val chunk = file.substring(from)
        val methodBody = extractBalancedFunBody(chunk) ?: chunk.take(3500)
        return methodBody
    }

    private fun extractBalancedFunBody(fromTest: String): String? {
        val funIdx = Regex("""fun\s+\w+\s*\(""")
            .find(fromTest)?.range?.first ?: return null
        val braceIdx = fromTest.indexOf('{', funIdx)
        if (braceIdx < 0) return null
        var depth = 0
        for (i in braceIdx until fromTest.length) {
            when (fromTest[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return fromTest.substring(0, i + 1)
                }
            }
        }
        return null
    }
}