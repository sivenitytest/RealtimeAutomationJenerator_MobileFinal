package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.writeText

data class KotlinPageSaveResult(
    val file: Path,
    val className: String,
    val packageName: String,
)

object KotlinPageFileWriter {

    fun defaultPagesDirectory(index: ProjectKotlinIndex?): Path? {
        index?.classes?.firstOrNull { it.kind == ClassKind.PAGE }?.file?.parent?.let { return it }
        return index?.classes
            ?.map { it.packageName }
            ?.firstOrNull { it.endsWith(".pages") }
            ?.let { pkg ->
                index.layout.kotlinSourceRoots.firstOrNull()?.resolve(pkg.replace('.', '/'))
            }
    }

    fun packageFromKotlinSourceDir(directory: Path): String? {
        val normalized = directory.toAbsolutePath().normalize()
        val parts = normalized.toString().split(Regex("""[/\\]+"""))
        val kotlinIdx = parts.indexOfLast { it.equals("kotlin", ignoreCase = true) }
        if (kotlinIdx < 0 || kotlinIdx >= parts.lastIndex) return null
        return parts.subList(kotlinIdx + 1, parts.size).joinToString(".")
    }

    fun resolvedPageFile(directory: Path, pageClassName: String): Path =
        directory.toAbsolutePath().normalize().resolve("${sanitizePageClassName(pageClassName)}.kt")

    fun savePage(
        directory: Path,
        pageClassName: String,
        editorKotlin: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
    ): KotlinPageSaveResult {
        val dir = directory.toAbsolutePath().normalize()
        if (!dir.toFile().exists()) {
            Files.createDirectories(dir)
        }
        val className = sanitizePageClassName(pageClassName)
        val packageName = packageFromKotlinSourceDir(dir)
            ?: index?.classes?.firstOrNull { it.kind == ClassKind.PAGE }?.packageName
            ?: framework.testPackage.substringBeforeLast(".tests") + ".pages"

        val fileContent = if (looksLikePageFile(editorKotlin, className)) {
            ensurePackage(editorKotlin.trimEnd() + "\n", packageName)
        } else {
            buildPageFromGenerated(editorKotlin, className, packageName, framework)
        }

        val file = dir.resolve("$className.kt")
        file.writeText(fileContent)
        return KotlinPageSaveResult(file = file, className = className, packageName = packageName)
    }

    private fun sanitizePageClassName(raw: String): String {
        val base = raw.trim()
            .removeSuffix(".kt")
            .replace(Regex("""[^\w]"""), "")
            .ifBlank { error("Page name is required") }
        val titled = base.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        return if (titled.endsWith("Page", ignoreCase = true)) {
            titled.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        } else {
            "${titled}Page"
        }
    }

    private fun looksLikePageFile(text: String, expectedClass: String): Boolean =
        text.contains("class $expectedClass") ||
            (text.contains("AndroidDriver") && text.contains("Page") && !text.contains("BaseTest"))

    private fun ensurePackage(text: String, packageName: String): String {
        val existing = Regex("""^\s*package\s+[\w.]+""", RegexOption.MULTILINE).find(text)?.value
        return if (existing != null) {
            text.replaceFirst(existing, "package $packageName")
        } else {
            "package $packageName\n\n$text"
        }
    }

    private fun buildPageFromGenerated(
        editorKotlin: String,
        className: String,
        packageName: String,
        framework: FrameworkExportProfile,
    ): String {
        val body = extractStepLines(editorKotlin)
        val usesScroll = body.any { it.contains("ScrollUtils", ignoreCase = true) }
        val usesTap = body.any { it.contains("TapUtils", ignoreCase = true) }
        val usesConfig = body.any { it.contains("Config.", ignoreCase = true) }
        val usesAssert = body.any { it.contains("Assert.", ignoreCase = true) }
        val usesAutomationLog = body.any { it.contains("AutomationLog", ignoreCase = true) }

        return buildString {
            appendLine("package $packageName")
            appendLine()
            if (usesConfig) framework.configFqn?.let { appendLine("import $it") }
            if (usesAutomationLog) {
                val logImport = framework.waitUtilsFqn.substringBeforeLast(".utils") + ".utils.AutomationLog"
                appendLine("import $logImport")
            }
            if (usesScroll) framework.scrollUtilsFqn?.let { appendLine("import $it") }
            if (usesTap) framework.tapUtilsFqn?.let { appendLine("import $it") }
            appendLine("import ${framework.waitUtilsFqn}")
            appendLine("import io.appium.java_client.AppiumBy")
            appendLine("import io.appium.java_client.android.AndroidDriver")
            if (body.any { it.contains("org.openqa.selenium.By") }) {
                appendLine("import org.openqa.selenium.By")
            }
            if (body.any { it.contains("Keys.") }) {
                appendLine("import org.openqa.selenium.Keys")
            }
            if (usesAssert) appendLine("import org.testng.Assert")
            appendLine("import org.slf4j.LoggerFactory")
            appendLine()
            appendLine("/**")
            appendLine(" * Page object generated by Mobile Locator Explorer — review and split into methods.")
            appendLine(" */")
            appendLine("class $className(private val driver: AndroidDriver) {")
            appendLine()
            appendLine("    private val log = LoggerFactory.getLogger($className::class.java)")
            appendLine()
            appendLine("    fun applyRecordedSteps() {")
            body.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("//") && trimmed.length < 4) return@forEach
                appendLine("        $trimmed")
            }
            appendLine("    }")
            appendLine("}")
        }
    }

    private fun extractStepLines(editorKotlin: String): List<String> {
        if (editorKotlin.isBlank()) return emptyList()

        val balancedBody =
            KotlinSourceBodyExtractor.extractTestMethodBody(editorKotlin)
                ?: KotlinSourceBodyExtractor.extractApplyRecordedStepsBody(editorKotlin)

        if (balancedBody != null) {
            val lines = KotlinSourceBodyExtractor.bodyToIndentedLines(balancedBody)
            if (lines.isNotEmpty()) return lines
        }

        val raw = KotlinSourceBodyExtractor.bodyToIndentedLines(editorKotlin)
        return if (raw.isEmpty()) editorKotlin.lines().map { it.trimEnd() } else raw
    }
}