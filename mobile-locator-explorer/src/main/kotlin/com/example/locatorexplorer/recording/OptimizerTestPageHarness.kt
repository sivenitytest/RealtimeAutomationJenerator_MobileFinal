package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Ensures optimizer tests declare page instances and import page / utils / test data types.
 */
object OptimizerTestPageHarness {

    private val pascalPageCtor = Regex("""(\w+Page)\s*\(\s*driver\s*\)""")
    private val pascalPageWord = Regex("""\b([A-Z]\w*Page)\b""")
    private val camelPageReceiver = Regex("""\b([a-z][\w]*Page)\.""")
    private val existingPageVal = Regex("""val\s+(\w+)\s*=\s*(\w+Page)\s*\(\s*driver\s*\)""")
    private val testFunPattern = Regex("""fun\s+\w+\s*\(\s*\)""")

    fun ensure(
        testCode: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): Pair<String, List<String>> {
        if (testCode.isBlank()) return testCode to emptyList()
        val warnings = mutableListOf<String>()
        var out = ensurePageValDeclarations(testCode, index, proposedPages, warnings)
        out = ensureImports(out, framework, index, proposedPages)
        return out to warnings.distinct()
    }

    fun pageClassFromVariableName(varName: String): String? {
        if (!varName.endsWith("Page") || varName.isEmpty() || !varName[0].isLowerCase()) return null
        return varName.replaceFirstChar { it.uppercaseChar() }
    }

    internal fun collectPageClassNames(
        kotlin: String,
        index: ProjectKotlinIndex?,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): LinkedHashSet<String> {
        val names = LinkedHashSet<String>()
        pascalPageCtor.findAll(kotlin).forEach { names += it.groupValues[1] }
        pascalPageWord.findAll(kotlin).forEach { names += it.groupValues[1] }
        camelPageReceiver.findAll(kotlin).forEach { match ->
            pageClassFromVariableName(match.groupValues[1])?.let { names += it }
        }
        return names.filterTo(LinkedHashSet()) { className ->
            isKnownPage(className, index, proposedPages)
        }
    }

    private fun isKnownPage(
        className: String,
        index: ProjectKotlinIndex?,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): Boolean {
        if (index?.classes?.any { it.simpleName == className && it.kind == ClassKind.PAGE } == true) {
            return true
        }
        return proposedPages.any {
            OptimizerTestPageSync.normalizePageClassName(it.className) == className
        }
    }

    private fun ensurePageValDeclarations(
        source: String,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        warnings: MutableList<String>,
    ): String {
        val searchFrom = source.indexOf("@Test").let { if (it >= 0) it else 0 }
        val funMatch = testFunPattern.find(source, searchFrom) ?: return source
        val openBrace = source.indexOf('{', funMatch.range.last + 1)
        if (openBrace < 0) return source
        val closeBrace = KotlinSourceBodyExtractor.indexOfMatchingBrace(source, openBrace) ?: return source
        val body = source.substring(openBrace + 1, closeBrace)

        val declaredVars = mutableSetOf<String>()
        existingPageVal.findAll(body).forEach { declaredVars += it.groupValues[1] }

        val neededVars = linkedMapOf<String, String>()
        camelPageReceiver.findAll(body).forEach { match ->
            val varName = match.groupValues[1]
            if (varName in declaredVars) return@forEach
            val className = pageClassFromVariableName(varName) ?: return@forEach
            if (!isKnownPage(className, index, proposedPages)) return@forEach
            neededVars.putIfAbsent(varName, className)
        }

        if (neededVars.isEmpty()) return source

        val indent = inferLineIndent(body)
        val block = buildString {
            neededVars.forEach { (varName, className) ->
                appendLine("${indent}val $varName = $className(driver)")
            }
        }.trimEnd() + "\n"

        warnings += neededVars.keys.map { "Added page instance: val $it" }

        val insertAt = openBrace + 1
        return source.substring(0, insertAt) + "\n" + block + source.substring(insertAt)
    }

    private fun ensureImports(
        source: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): String {
        var text = KotlinTestFileWriter.addMissingPageImports(source, index, proposedPages)
        val imports = linkedSetOf<String>()

        if (text.contains(framework.baseTestSimpleName) && !text.contains("import ${framework.baseTestFqn}")) {
            imports += framework.baseTestFqn
        }
        if (text.contains("WaitUtils") && !text.contains("import ${framework.waitUtilsFqn}")) {
            imports += framework.waitUtilsFqn
        }
        if (text.contains("ScrollUtils")) {
            framework.scrollUtilsFqn?.let { fqn -> if (!text.contains("import $fqn")) imports += fqn }
        }
        if (text.contains("TapUtils")) {
            framework.tapUtilsFqn?.let { fqn -> if (!text.contains("import $fqn")) imports += fqn }
        }
        if (text.contains("Config.")) {
            framework.configFqn?.let { fqn -> if (!text.contains("import $fqn")) imports += fqn }
        }
        if (text.contains("AndroidDriver") && !text.contains("import io.appium.java_client.android.AndroidDriver")) {
            imports += "io.appium.java_client.android.AndroidDriver"
        }
        if (text.contains("AppiumBy") && !text.contains("import io.appium.java_client.AppiumBy")) {
            imports += "io.appium.java_client.AppiumBy"
        }
        if (text.contains("@Test") && !text.contains("import org.testng.annotations.Test")) {
            imports += "org.testng.annotations.Test"
        }
        index.testData.forEach { td ->
            if (text.contains("${td.objectName}.") && !text.contains("import ${td.packageName}.${td.objectName}")) {
                imports += "${td.packageName}.${td.objectName}"
            }
        }

        if (imports.isEmpty()) return text
        return insertImports(text, imports.sorted())
    }

    private fun insertImports(source: String, newImports: List<String>): String {
        val missing = newImports.filter { imp -> !source.contains("import $imp") }
        if (missing.isEmpty()) return source
        val pkg = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE).find(source)?.groupValues?.get(1)
        val insertAt = if (pkg != null) {
            source.indexOf('\n', source.indexOf("package $pkg")) + 1
        } else {
            0
        }
        val block = missing.joinToString("\n") { "import $it" } + "\n"
        return source.substring(0, insertAt) + block + source.substring(insertAt)
    }

    private fun inferLineIndent(body: String): String {
        val line = body.lineSequence().firstOrNull { it.isNotBlank() } ?: return "        "
        return Regex("""^(\s+)""").find(line)?.groupValues?.get(1) ?: "        "
    }
}