package com.example.locatorexplorer.debug

import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectFileAccess
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder
import com.example.locatorexplorer.project.GradleCompileVerifier
import java.nio.file.Path
import kotlin.io.path.isRegularFile

object CompileVerifyDebugFix {

    fun suggest(
        result: GradleCompileVerifier.Result,
        projectRoot: Path,
        projectIndex: ProjectKotlinIndex?,
        framework: FrameworkExportProfile?,
        geminiApiKey: String,
        customCodegenRules: String,
        userPrompt: String,
        editorOverlays: Map<Path, String>,
        openFileRelative: String?,
        progress: GeminiTieredChat.Progress? = null,
    ): String {
        val key = geminiApiKey.trim()
        require(key.isNotBlank()) { "Gemini API key required — set under Project settings." }
        val system = buildSystemContext(projectRoot, projectIndex, framework, customCodegenRules)
        val user = buildUserMessage(
            result = result,
            projectRoot = projectRoot,
            userPrompt = userPrompt,
            editorOverlays = editorOverlays,
            openFileRelative = openFileRelative,
        )
        val tiered = GeminiTieredChat.chatForCodeEdit(
            apiKey = key,
            systemContext = system,
            userMessage = user,
            progress = progress,
            forceFullTier = true,
        )
        return tiered.result.text.trim()
    }

    fun buildSystemContext(
        projectRoot: Path,
        projectIndex: ProjectKotlinIndex?,
        framework: FrameworkExportProfile?,
        customCodegenRules: String,
    ): String {
        val fw = framework ?: FrameworkExportProfile.SAMPLE_MYAPPLICATION
        val base = buildString {
            appendLine("You are debugging Kotlin compilation failures for Android Appium/TestNG automation.")
            appendLine("Project root: ${projectRoot.toAbsolutePath().normalize()}")
            appendLine("Framework test package: ${fw.testPackage}")
            appendLine("Base test: ${fw.baseTestFqn}")
            appendLine("WaitUtils: ${fw.waitUtilsFqn}")
            appendLine()
            appendLine("Explain root cause clearly, then provide fixes that compile.")
            appendLine("Use markdown for analysis. End with structured file proposals (required for Apply Fix).")
            projectIndex?.summaryLines()?.forEach { appendLine(it) }
            if (projectIndex != null) {
                appendLine()
                appendLine(ProjectRefactorContextBuilder.build(projectIndex, "", fw))
            }
        }
        val withRules = CodegenProjectRules.composeSystemContext(base, customCodegenRules)
        return withRules + "\n" + DebugFixInstructions.systemAppendix
    }

    fun buildUserMessage(
        result: GradleCompileVerifier.Result,
        projectRoot: Path,
        userPrompt: String,
        editorOverlays: Map<Path, String>,
        openFileRelative: String?,
    ): String = buildString {
        val prompt = userPrompt.trim().ifBlank { "Debug and provide the fix." }
        appendLine(prompt)
        appendLine()
        appendLine(DebugFixInstructions.userNudge())
        appendLine()
        appendLine("--- Gradle compile verify ---")
        appendLine("Task: ${result.task}")
        appendLine("Exit code: ${result.exitCode}")
        if (!result.overlayNote.isNullOrBlank()) {
            appendLine("Note: ${result.overlayNote}")
        }
        appendLine()
        if (result.diagnostics.isNotEmpty()) {
            appendLine("--- parsed compiler errors ---")
            result.diagnostics.forEach { d ->
                appendLine(formatDiagnosticLine(d))
            }
            appendLine("--- end errors ---")
            appendLine()
        }
        appendLine("--- Gradle log (tail) ---")
        appendLine(result.logTail.take(14_000))
        appendLine("--- end log ---")
        appendLine()
        if (!openFileRelative.isNullOrBlank()) {
            appendLine("--- open in editor (relative path) ---")
            appendLine(openFileRelative)
            appendLine()
        }
        appendLine("--- sources referenced by errors / editor ---")
        appendLine(
            loadSourceBundle(
                projectRoot = projectRoot,
                result = result,
                editorOverlays = editorOverlays,
                openFileRelative = openFileRelative,
            ),
        )
    }

    fun relativePathForDiagnostic(projectRoot: Path, diagnosticFile: String): String? {
        val root = projectRoot.toAbsolutePath().normalize()
        val trimmed = diagnosticFile.trim()
        val absolute = runCatching {
            val path = when {
                trimmed.startsWith("file:", ignoreCase = true) -> Path.of(java.net.URI(trimmed))
                else -> Path.of(trimmed)
            }
            if (path.isAbsolute) path.normalize() else root.resolve(path).normalize()
        }.getOrNull() ?: return null
        if (!absolute.startsWith(root)) return null
        return root.relativize(absolute).toString().replace('\\', '/')
    }

    private fun formatDiagnosticLine(d: GradleCompileVerifier.Diagnostic): String {
        val loc = buildString {
            append(d.file)
            if (d.line != null) {
                append(':').append(d.line)
                if (d.column != null) append(':').append(d.column)
            }
        }
        return "$loc — ${d.message}"
    }

    private fun loadSourceBundle(
        projectRoot: Path,
        result: GradleCompileVerifier.Result,
        editorOverlays: Map<Path, String>,
        openFileRelative: String?,
    ): String {
        val root = projectRoot.toAbsolutePath().normalize()
        val normalizedOverlays = editorOverlays.mapKeys { it.key.toAbsolutePath().normalize() }
        val paths = linkedMapOf<Path, String>()
        result.diagnostics.forEach { d ->
            val rel = relativePathForDiagnostic(root, d.file) ?: return@forEach
            val file = root.resolve(rel).normalize()
            if (file.isRegularFile()) paths.putIfAbsent(file, rel)
        }
        openFileRelative?.trim()?.takeIf { it.isNotBlank() }?.let { rel ->
            val file = root.resolve(rel).normalize()
            paths[file] = rel.replace('\\', '/')
        }
        normalizedOverlays.keys.forEach { file ->
            if (file.startsWith(root)) {
                paths.putIfAbsent(file, root.relativize(file).toString().replace('\\', '/'))
            }
        }
        if (paths.isEmpty()) return "(No source files resolved — use log and index only.)"
        return buildString {
            paths.forEach { (file, rel) ->
                appendLine("--- FILE: $rel ---")
                val text = when {
                    normalizedOverlays.containsKey(file) ->
                        normalizedOverlays.getValue(file)
                    file.isRegularFile() -> runCatching {
                        ProjectFileAccess.readTextFile(file, root)
                    }.getOrElse { "(read failed: ${it.message})" }
                    else -> "(missing on disk)"
                }
                appendLine(text.take(24_000))
                appendLine("--- END FILE ---")
                appendLine()
            }
        }
    }
}