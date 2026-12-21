package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Builds optimizer test body from classified step outcomes (1:1 with recording). */
object OptimizerContractTestAssembler {

    fun buildTestBody(
        outcomes: List<OptimizerBlockClassifier.Outcome>,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): Pair<String, Set<String>> = buildTestBodyFromOutcomes(outcomes, index, proposedPages)

    fun buildTestBodyFromOutcomes(
        outcomes: List<OptimizerBlockClassifier.Outcome>,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): Pair<String, Set<String>> {
        val extraImports = mutableSetOf<String>()
        val declaredVars = linkedMapOf<String, String>()
        val lines = mutableListOf<String>()

        fun varNameFor(pageClass: String): String =
            pageClass.replaceFirstChar { it.lowercase() }

        fun ensureVar(pageClass: String) {
            val varName = varNameFor(pageClass)
            if (varName in declaredVars) return
            declaredVars[varName] = pageClass
            lines += "val $varName = $pageClass(driver)"
        }

        for (outcome in outcomes) {
            val stepComment = outcome.stepNum?.let { "// Step $it" }
            when (outcome) {
                is OptimizerBlockClassifier.Outcome.DriverUtility -> {
                    stepComment?.let { lines += it }
                    lines += outcome.kotlinLine
                    extraImports += outcome.extraImports
                }
                is OptimizerBlockClassifier.Outcome.IndexedReuse -> {
                    stepComment?.let { lines += it }
                    ensureVar(outcome.pageClass)
                    val varName = varNameFor(outcome.pageClass)
                    val args = outcome.argsInside.trim()
                    val call = if (args.isEmpty()) {
                        "$varName.${outcome.methodName}()"
                    } else {
                        "$varName.${outcome.methodName}($args)"
                    }
                    lines += call
                }
                is OptimizerBlockClassifier.Outcome.PageMethod -> {
                    stepComment?.let { lines += it }
                    ensureVar(outcome.pageClass)
                    val varName = varNameFor(outcome.pageClass)
                    val args = outcome.testCallArgs?.trim()
                    val call = if (args.isNullOrBlank()) {
                        "$varName.${outcome.methodName}()"
                    } else {
                        "$varName.${outcome.methodName}($args)"
                    }
                    lines += call
                }
            }
        }

        val body = lines.joinToString("\n")
        return body to extraImports
    }

    private val pageVarDecl = Regex("""^\s*val\s+(\w+)\s*=\s*(\w+)\(driver\)\s*$""")

    /** Drop `val fooPage = FooPage(driver)` lines when [existingTestBody] already declares the same var. */
    fun stripRedundantPageVarDeclarations(newChunk: String, existingTestBody: String): String {
        if (newChunk.isBlank()) return newChunk
        return newChunk.lines()
            .filterNot { line ->
                val m = pageVarDecl.matchEntire(line) ?: return@filterNot false
                val varName = m.groupValues[1]
                val pageClass = m.groupValues[2]
                existingTestBody.contains("val $varName = $pageClass(driver)")
            }
            .joinToString("\n")
            .trim()
    }

    /** Wrap hybrid test bodies that contain `data class` / `forEach` blocks (do not strip `{`/`}` lines). */
    fun wrapDataDrivenTestFile(
        testBody: String,
        testClassName: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        recordingLabel: String,
        extraImports: Set<String>,
    ): String {
        val packageName = index.defaultTestPackage ?: framework.testPackage
        val safeClassName = KotlinTestFileWriter.sanitizeClassName(testClassName)
        val methodName = KotlinTestFileWriter.defaultMethodNameFor(safeClassName, recordingLabel)
        var text = KotlinTestFileWriter.wrapStepsPreservingStructure(
            bodyKotlin = testBody,
            className = safeClassName,
            packageName = packageName,
            methodName = methodName,
            framework = framework,
            label = recordingLabel,
            index = index,
            proposedPages = proposedPages,
        )
        if (testBody.contains("testData.")) {
            text = ensureTestDataProperty(text, index)
        }
        if (extraImports.isNotEmpty()) {
            val existing = text.lines().toMutableList()
            val pkgEnd = existing.indexOfFirst { it.startsWith("import ") }.coerceAtLeast(0)
            val insert = extraImports
                .filter { imp -> !text.contains("import $imp") }
                .map { "import $it" }
            if (insert.isNotEmpty()) {
                existing.addAll(pkgEnd, insert)
                text = existing.joinToString("\n")
            }
        }
        return text
    }

    fun wrapAsTestFile(
        testBody: String,
        testClassName: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        recordingLabel: String,
        extraImports: Set<String>,
    ): String {
        val packageName = index.defaultTestPackage ?: framework.testPackage
        val safeClassName = KotlinTestFileWriter.sanitizeClassName(testClassName)
        val methodName = KotlinTestFileWriter.defaultMethodNameFor(safeClassName, recordingLabel)
        var text = KotlinTestFileWriter.wrapStepsAsTestFile(
            bodyKotlin = testBody,
            className = safeClassName,
            packageName = packageName,
            methodName = methodName,
            framework = framework,
            label = recordingLabel,
            index = index,
            proposedPages = proposedPages,
        )
        if (testBody.contains("testData.")) {
            text = ensureTestDataProperty(text, index)
        }
        if (extraImports.isNotEmpty()) {
            val existing = text.lines().toMutableList()
            val pkgEnd = existing.indexOfFirst { it.startsWith("import ") }.coerceAtLeast(0)
            val insert = extraImports
                .filter { imp -> !text.contains("import $imp") }
                .map { "import $it" }
            if (insert.isNotEmpty()) {
                existing.addAll(pkgEnd, insert)
                text = existing.joinToString("\n")
            }
        }
        return text
    }

    private fun ensureTestDataProperty(source: String, index: ProjectKotlinIndex): String {
        if (source.contains("FnaTestData") && source.contains("private val testData")) return source
        val td = index.testData.firstOrNull()
        val dataFqn = td?.let { "${it.packageName}.${it.objectName}" }
            ?: "com.example.myapplication.automation.data.FnaTestData"
        var text = source
        if (!text.contains("import $dataFqn")) {
            val insertAt = text.indexOf('\n', text.indexOf("package ")) + 1
            text = text.substring(0, insertAt) + "import $dataFqn\n" + text.substring(insertAt)
        }
        if (!text.contains("private val testData")) {
            val classBrace = text.indexOf("class ")
            val openBrace = text.indexOf('{', classBrace)
            if (openBrace >= 0) {
                val block = "\n    private val testData: FnaTestData.FnaData\n        get() = FnaTestData.load\n"
                text = text.substring(0, openBrace + 1) + block + text.substring(openBrace + 1)
            }
        }
        return text
    }
}