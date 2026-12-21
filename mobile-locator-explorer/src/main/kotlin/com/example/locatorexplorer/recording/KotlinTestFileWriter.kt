package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText

data class KotlinTestSaveResult(
    val file: Path,
    val className: String,
    val packageName: String,
    val methodName: String,
)

object KotlinTestFileWriter {

    fun defaultTestsDirectory(index: ProjectKotlinIndex?): Path? {
        index?.classes
            ?.filter { it.kind == ClassKind.TEST }
            ?.maxByOrNull { it.file.toString() }
            ?.file
            ?.parent
            ?.let { return it }
        return index?.defaultTestPackage
            ?.let { pkg ->
                index.layout.kotlinSourceRoots.firstOrNull()?.resolve(pkg.replace('.', '/'))
            }
            ?: index?.layout?.kotlinSourceRoots?.firstOrNull()?.resolve("tests/recorded")
    }

    fun wrapStepsAsTestFile(
        bodyKotlin: String,
        className: String,
        packageName: String,
        methodName: String,
        framework: FrameworkExportProfile,
        label: String = "",
        index: ProjectKotlinIndex? = null,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage> = emptyList(),
    ): String = buildTestFromEditor(
        bodyKotlin,
        className,
        packageName,
        methodName,
        framework,
        label,
        index,
        proposedPages,
    )

    fun wrapStepsPreservingStructure(
        bodyKotlin: String,
        className: String,
        packageName: String,
        methodName: String,
        framework: FrameworkExportProfile,
        label: String = "",
        index: ProjectKotlinIndex? = null,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage> = emptyList(),
    ): String = buildTestFromEditor(
        bodyKotlin,
        className,
        packageName,
        methodName,
        framework,
        label,
        index,
        proposedPages,
        preserveBlockStructure = true,
    )

    fun defaultMethodNameFor(className: String, recordingLabel: String): String =
        defaultMethodName(className, recordingLabel)

    fun sanitizeClassName(raw: String): String = sanitizeTestClassName(raw)

    fun addMissingPageImports(
        source: String,
        index: ProjectKotlinIndex?,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): String {
        val needed = collectPageImports(source, index, proposedPages)
        if (needed.isEmpty()) return source
        var text = source
        val existing = Regex("""^\s*import\s+[\w.]+\s*$""", RegexOption.MULTILINE)
            .findAll(text).map { it.value.trim() }.toSet()
        val missing = needed.filter { imp -> !text.contains("import $imp") }
        if (missing.isEmpty()) return source
        val pkg = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
        val insertAt = if (pkg != null) {
            text.indexOf('\n', text.indexOf("package $pkg")) + 1
        } else {
            0
        }
        val block = missing.joinToString("\n") { "import $it" } + "\n"
        return text.substring(0, insertAt) + block + text.substring(insertAt)
    }

    fun resolvedTestFile(directory: Path, testClassName: String): Path =
        directory.toAbsolutePath().normalize().resolve("${sanitizeTestClassName(testClassName)}.kt")

    fun saveTest(
        directory: Path,
        testClassName: String,
        editorKotlin: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
        recordingLabel: String = "",
    ): KotlinTestSaveResult {
        val dir = directory.toAbsolutePath().normalize()
        if (!dir.toFile().exists()) {
            Files.createDirectories(dir)
        }
        val className = sanitizeTestClassName(testClassName)
        val packageName = KotlinPageFileWriter.packageFromKotlinSourceDir(dir)
            ?: index?.defaultTestPackage
            ?: index?.classes?.firstOrNull { it.kind == ClassKind.TEST }?.packageName
            ?: framework.testPackage

        val methodName = defaultMethodName(className, recordingLabel)
        val fileContent = when {
            looksLikeCompleteTestFile(editorKotlin, className) ->
                ensureTestClassName(ensurePackage(editorKotlin.trimEnd() + "\n", packageName), className, methodName)
            looksLikeAnyTestFile(editorKotlin) -> {
                var text = ensurePackage(editorKotlin.trimEnd() + "\n", packageName)
                text = ensureTestClassName(text, className, methodName)
                text
            }
            else -> buildTestFromEditor(editorKotlin, className, packageName, methodName, framework, recordingLabel)
        }

        val file = dir.resolve("$className.kt")
        file.writeText(fileContent)
        return KotlinTestSaveResult(
            file = file,
            className = className,
            packageName = packageName,
            methodName = methodName,
        )
    }

    private fun sanitizeTestClassName(raw: String): String {
        val base = raw.trim()
            .removeSuffix(".kt")
            .replace(Regex("""[^\w]"""), "_")
            .trim('_')
            .ifBlank { error("Test name is required") }
        return base.split('_').joinToString("") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    private fun defaultMethodName(className: String, recordingLabel: String): String {
        val fromLabel = recordingLabel.trim()
            .replace(Regex("""[^\w]+"""), "_")
            .lowercase()
            .trim('_')
        if (fromLabel.isNotBlank()) return "test_$fromLabel"
        val snake = className.replace(Regex("""(?<=[a-z0-9])(?=[A-Z])"""), "_").lowercase()
        return "test_$snake"
    }

    private fun looksLikeCompleteTestFile(text: String, expectedClass: String): Boolean =
        text.contains("class $expectedClass") && text.contains("BaseTest")

    private fun looksLikeAnyTestFile(text: String): Boolean =
        text.contains(": BaseTest") || text.contains("@Test")

    private fun ensurePackage(text: String, packageName: String): String {
        val existing = Regex("""^\s*package\s+[\w.]+""", RegexOption.MULTILINE).find(text)?.value
        return if (existing != null) {
            text.replaceFirst(existing, "package $packageName")
        } else {
            "package $packageName\n\n$text"
        }
    }

    private fun ensureTestClassName(text: String, className: String, methodName: String): String {
        var result = text
        Regex("""class\s+(\w+)\s*:\s*""").find(text)?.groupValues?.getOrNull(1)?.let { old ->
            if (old != className) {
                result = result.replaceFirst("class $old", "class $className")
            }
        }
        return result
    }

    private fun buildTestFromEditor(
        editorKotlin: String,
        className: String,
        packageName: String,
        methodName: String,
        framework: FrameworkExportProfile,
        recordingLabel: String,
        index: ProjectKotlinIndex? = null,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage> = emptyList(),
        preserveBlockStructure: Boolean = false,
    ): String {
        val steps = if (preserveBlockStructure) {
            KotlinSourceBodyExtractor.bodyToIndentedLines(editorKotlin, skipStructuralWrappers = false)
                .ifEmpty { editorKotlin.lineSequence().map { it.trimEnd() }.toList() }
        } else {
            extractTestBodyLines(editorKotlin)
        }
        val usesScroll = steps.any { it.contains("ScrollUtils", ignoreCase = true) }
        val usesTap = steps.any { it.contains("TapUtils", ignoreCase = true) }
        val usesConfig = steps.any { it.contains("Config.", ignoreCase = true) }
        val usesAssert = steps.any { it.contains("Assert.", ignoreCase = true) }
        val usesAutomationLog = steps.any { it.contains("AutomationLog.", ignoreCase = true) }
        val usesAndroidDriver = usesScroll || steps.any { it.contains("AndroidDriver") }
        val pageImports = collectPageImports(steps.joinToString("\n"), index, proposedPages)

        return buildString {
            appendLine("package $packageName")
            appendLine()
            appendLine("import ${framework.baseTestFqn}")
            if (usesConfig) framework.configFqn?.let { appendLine("import $it") }
            if (usesScroll) framework.scrollUtilsFqn?.let { appendLine("import $it") }
            if (usesTap) framework.tapUtilsFqn?.let { appendLine("import $it") }
            appendLine("import ${framework.waitUtilsFqn}")
            if (steps.any { it.contains("AppiumBy") }) appendLine("import io.appium.java_client.AppiumBy")
            if (usesAndroidDriver) appendLine("import io.appium.java_client.android.AndroidDriver")
            if (steps.any { it.contains("org.openqa.selenium.By") }) appendLine("import org.openqa.selenium.By")
            if (steps.any { it.contains("Keys.") }) appendLine("import org.openqa.selenium.Keys")
            if (usesAssert) appendLine("import org.testng.Assert")
            appendLine("import org.testng.annotations.Test")
            if (usesAutomationLog) {
                index?.utilities?.firstOrNull { it.objectName == "AutomationLog" }?.let {
                    appendLine("import ${it.packageName}.AutomationLog")
                }
            }
            pageImports.forEach { appendLine("import $it") }
            appendLine()
            appendLine("/**")
            appendLine(" * Generated by Mobile Locator Explorer — review before merge.")
            if (recordingLabel.isNotBlank()) appendLine(" * Recording: $recordingLabel")
            appendLine(" */")
            appendLine("class $className : ${framework.baseTestSimpleName}() {")
            appendLine()
            appendLine("    @Test(description = \"Recorded: ${recordingLabel.ifBlank { className }}\")")
            appendLine("    fun $methodName() {")
            if (steps.isEmpty()) {
                appendLine("        // No steps in editor")
            } else {
                steps.forEach { line ->
                    if (line.isBlank()) {
                        appendLine()
                    } else if (line.startsWith("        ")) {
                        appendLine(line)
                    } else {
                        appendLine("        ${line.trimStart()}")
                    }
                }
            }
            appendLine("    }")
            appendLine("}")
        }
    }

    internal fun collectPageImports(
        kotlin: String,
        index: ProjectKotlinIndex?,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): List<String> {
        val pageNames = OptimizerTestPageHarness.collectPageClassNames(kotlin, index, proposedPages)
        if (pageNames.isEmpty()) return emptyList()
        val imports = linkedSetOf<String>()
        for (name in pageNames) {
            index?.classes
                ?.firstOrNull { it.simpleName == name && it.kind == ClassKind.PAGE }
                ?.let { imports.add(it.fqn) }
            val proposed = proposedPages.firstOrNull {
                normalizeProposedPageClassName(it.className) == name
            }
            proposed?.let { page ->
                val pkg = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE)
                    .find(page.source)?.groupValues?.get(1)
                if (pkg != null) imports.add("$pkg.$name")
            }
        }
        return imports.sorted()
    }

    private fun normalizeProposedPageClassName(raw: String): String {
        val base = raw.removeSuffix(".kt").trim()
        return if (base.endsWith("Page")) base else "${base}Page"
    }

    private fun extractTestBodyLines(editorKotlin: String): List<String> {
        val balancedBody =
            KotlinSourceBodyExtractor.extractTestMethodBody(editorKotlin)
                ?: KotlinSourceBodyExtractor.extractApplyRecordedStepsBody(editorKotlin)

        if (balancedBody != null) {
            val lines = KotlinSourceBodyExtractor.bodyToIndentedLines(balancedBody)
            if (lines.isNotEmpty()) return lines
        }
        return KotlinSourceBodyExtractor.bodyToIndentedLines(editorKotlin)
    }
}