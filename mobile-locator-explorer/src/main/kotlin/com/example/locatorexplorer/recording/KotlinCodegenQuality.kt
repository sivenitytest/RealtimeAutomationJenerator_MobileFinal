package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile

/**
 * Lightweight checks/fixes on generated Kotlin before showing or merging into the editor.
 * Not a full compiler — targets common AI/recording mistakes (duplicate vals, etc.).
 */
object KotlinCodegenQuality {

    data class PolishResult(
        val code: String,
        val warnings: List<String>,
    )

    private val valDeclLine = Regex("""^(\s*)val\s+(\w+)\s*=\s*(.+)$""")

    fun polishGeneratedKotlin(
        code: String,
        framework: FrameworkExportProfile? = null,
        preserveDataDrivenWholeBlock: Boolean = false,
    ): PolishResult {
        if (code.isBlank()) return PolishResult(code, emptyList())
        val warnings = mutableListOf<String>()
        var text = code
        val wholeDataDriven = preserveDataDrivenWholeBlock ||
            RefactorDataDrivenValidator.looksLikeWholeDataDrivenSnippet(code)
        if (framework != null) {
            val (aligned, replaced) = alignStaleSamplePackages(text, framework)
            text = aligned
            if (replaced) {
                warnings.add(
                    "Replaced sample package com.example.myapplication.automation with project framework root",
                )
            }
        }
        if (!wholeDataDriven) {
            text = deduplicateValDeclarations(text, warnings)
            text = deduplicateConsecutiveTestAnnotations(text, warnings)
        }
        text = warnOnObviousIssues(text, warnings)
        if (!wholeDataDriven) {
            val escaped = KotlinLocatorExprEscaper.repairLocatorLiteralsInSource(text)
            if (escaped != text) {
                warnings.add("Escaped inner quotes in AppiumBy/By.xpath locator strings")
                text = escaped
            }
        }
        return PolishResult(text, warnings)
    }

    /**
     * Rewrites built-in sample prefixes when a real project profile is active.
     */
    fun alignStaleSamplePackages(code: String, framework: FrameworkExportProfile): Pair<String, Boolean> {
        val sample = "com.example.myapplication.automation"
        if (framework === FrameworkExportProfile.SAMPLE_MYAPPLICATION) return code to false
        val targetRoot = framework.baseTestFqn.substringBefore(".base.")
        if (targetRoot == sample || !code.contains(sample)) return code to false
        return code.replace(sample, targetRoot) to true
    }

    /**
     * Same [name] and same RHS in one file: drop later `val` lines (Kotlin forbids redeclaration).
     * Same [name], different RHS: rename later declarations to avoid compile errors.
     */
    internal fun deduplicateValDeclarations(source: String, warnings: MutableList<String>): String {
        val lines = source.lines().toMutableList()
        val scopeStack = ArrayDeque<MutableMap<String, String>>()
        scopeStack.addLast(mutableMapOf())

        fun openScope() {
            scopeStack.addLast(mutableMapOf())
        }

        fun closeScope() {
            if (scopeStack.size > 1) scopeStack.removeLast()
        }

        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trimEnd()
            val m = valDeclLine.matchEntire(trimmed)
            if (m != null) {
                val indent = m.groupValues[1]
                val name = m.groupValues[2]
                val rhs = normalizeRhs(m.groupValues[3])
                val scope = scopeStack.last()
                if (!scope.containsKey(name)) {
                    scope[name] = rhs
                } else {
                    val previousRhs = scope.getValue(name)
                    if (previousRhs == rhs) {
                        lines[i] = "$indent// reuses $name (duplicate declaration removed)"
                        warnings.add("Duplicate val $name removed at line ${i + 1} (same scope)")
                    } else {
                        val newName = "${name}Alt${i + 1}"
                        lines[i] = line.replaceFirst("val $name", "val $newName")
                        scope[newName] = rhs
                        warnings.add("Renamed conflicting val $name → $newName at line ${i + 1}")
                    }
                }
            }
            processBracesOnLine(trimmed, ::openScope, ::closeScope)
        }
        return lines.joinToString("\n")
    }

    /** Opens/closes scopes from `{` `}` outside string literals. */
    private fun processBracesOnLine(line: String, openScope: () -> Unit, closeScope: () -> Unit) {
        var inString = false
        var escape = false
        for (ch in line) {
            when {
                escape -> escape = false
                inString && ch == '\\' -> escape = true
                ch == '"' -> inString = !inString
                !inString && ch == '{' -> openScope()
                !inString && ch == '}' -> closeScope()
            }
        }
    }

    private fun normalizeRhs(rhs: String): String =
        rhs.trim().replace(Regex("""\s+"""), " ")

    /** Keeps the last `@Test` when the model emits stacked annotations before one `fun`. */
    internal fun deduplicateConsecutiveTestAnnotations(
        source: String,
        warnings: MutableList<String>,
    ): String {
        val lines = source.lines().toMutableList()
        var removed = 0
        var i = 0
        while (i < lines.size - 1) {
            val a = lines[i].trim()
            val b = lines[i + 1].trim()
            if (a.startsWith("@Test") && b.startsWith("@Test")) {
                lines.removeAt(i)
                removed++
            } else {
                i++
            }
        }
        if (removed > 0) {
            warnings.add("Removed $removed duplicate @Test annotation(s) before the same method")
        }
        return lines.joinToString("\n")
    }

    private fun warnOnObviousIssues(source: String, warnings: MutableList<String>): String {
        val open = source.count { it == '{' }
        val close = source.count { it == '}' }
        if (open != close) {
            warnings.add("Brace count may be unbalanced ({=$open, }=$close) — review before compile")
        }
        val duplicateImports = source.lineSequence()
            .filter { it.trimStart().startsWith("import ") }
            .groupingBy { it.trim() }
            .eachCount()
            .filter { (_, count) -> count > 1 }
            .keys
        if (duplicateImports.isNotEmpty()) {
            warnings.add("Duplicate import lines: ${duplicateImports.take(3).joinToString()}")
        }
        if (OptimizerPageStructureRepair.hasStructuralIssues(source)) {
            warnings.add("Page source has nested/duplicate methods — run repair before save")
        }
        return source
    }
}