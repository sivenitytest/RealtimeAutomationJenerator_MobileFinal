package com.example.locatorexplorer.ui

import com.example.locatorexplorer.debug.CompileVerifyDebugFix
import com.example.locatorexplorer.debug.DebugFixResponseParser
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.GradleCompileVerifier
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.recording.FlowOptimizerResponseParser
import com.example.locatorexplorer.recording.RefactorBackendSelector
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.Label
import javafx.scene.control.TextArea
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window
import java.nio.file.Path
import java.util.concurrent.Executors

/**
 * Gradle compile failure: log, AI debug prompt/result, structured Apply Fix.
 */
class CompileVerifyDialog(
    private val owner: Window,
    private val result: GradleCompileVerifier.Result,
    private val projectRoot: Path,
    private val framework: FrameworkExportProfile?,
    private val projectIndex: ProjectKotlinIndex?,
    private val geminiApiKey: String,
    private val customCodegenRules: String,
    private val editorOverlays: Map<Path, String>,
    private val openFileRelative: String?,
    private val onPreviewInEditor: (relativePath: String, content: String) -> Unit,
    private val onWriteToDisk: (relativePath: String, content: String) -> String?,
    private val onApplyToEditor: (String) -> Unit,
) {

    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = "Compile verify failed"
        minWidth = 760.0
        minHeight = 640.0
    }

    private val executor = Executors.newSingleThreadExecutor()

    private val logArea = TextArea(buildLogSummary()).apply {
        isEditable = false
        isWrapText = false
        prefRowCount = 10
        style = "-fx-font-family: monospace; -fx-font-size: 11px;"
    }

    private val promptArea = TextArea("Debug and provide the fix.").apply {
        isWrapText = true
        prefRowCount = 3
        style = "-fx-font-size: 12px;"
    }

    private val resultArea = TextArea().apply {
        promptText = "Run Debug to analyze errors, root cause, and proposed fixes…"
        isWrapText = true
        prefRowCount = 14
        style = "-fx-font-size: 12px;"
    }

    private val statusLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #444; -fx-font-size: 11px;"
    }

    private val debugBtn = Button("Debug").apply { setOnAction { runDebug() } }

    private val applyFixBtn = Button("Apply Fix").apply {
        isDisable = true
        style = "-fx-font-weight: bold;"
        setOnAction { applyFix() }
    }

    private val closeBtn = Button("Close").apply { setOnAction { stage.close() } }

    fun showAndWait() {
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        if (geminiKey.isBlank()) {
            statusLabel.text = "Set Gemini API key under Project settings to use Debug."
            debugBtn.isDisable = true
        } else {
            statusLabel.text = "Enter instructions, then Debug. Apply Fix uses ---PROPOSED_FILE--- blocks."
        }

        val header = Label(
            "${result.task} · ${result.gradleRoot} · exit ${result.exitCode}",
        ).apply { style = "-fx-font-weight: bold;" }

        val root = VBox(
            8.0,
            header,
            Label("Compile log:").apply { style = "-fx-font-size: 11px;" },
            logArea,
            Label("Prompt / instructions:").apply { style = "-fx-font-size: 11px;" },
            promptArea,
            HBox(8.0, debugBtn, applyFixBtn, closeBtn),
            Label("Result (editable):").apply { style = "-fx-font-size: 11px;" },
            resultArea,
            statusLabel,
        ).apply {
            padding = Insets(12.0)
            VBox.setVgrow(logArea, Priority.SOMETIMES)
            VBox.setVgrow(resultArea, Priority.ALWAYS)
        }

        resultArea.textProperty().addListener { _, _, text ->
            applyFixBtn.isDisable = text.isNullOrBlank()
        }

        stage.scene = Scene(root)
        stage.setOnCloseRequest { shutdown() }
        stage.showAndWait()
        shutdown()
    }

    private fun buildLogSummary(): String = buildString {
        if (!result.overlayNote.isNullOrBlank()) {
            appendLine(result.overlayNote)
            appendLine()
        }
        if (result.diagnostics.isEmpty()) {
            appendLine("No parsed Kotlin line errors — full Gradle output below.")
            appendLine()
        } else {
            appendLine("Compiler errors (${result.diagnostics.size}):")
            result.diagnostics.forEach { d ->
                val loc = buildString {
                    append(d.file)
                    if (d.line != null) {
                        append(':').append(d.line)
                        if (d.column != null) append(':').append(d.column)
                    }
                }
                appendLine("• $loc — ${d.message}")
            }
            appendLine()
        }
        append(result.logTail)
    }

    private fun runDebug() {
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        if (geminiKey.isBlank()) {
            statusLabel.text = "Gemini API key required."
            return
        }
        setBusy(true, "Debugging compile failure…")
        executor.submit {
            try {
                val reply = CompileVerifyDebugFix.suggest(
                    result = result,
                    projectRoot = projectRoot,
                    projectIndex = projectIndex,
                    framework = framework,
                    geminiApiKey = geminiKey,
                    customCodegenRules = customCodegenRules,
                    userPrompt = promptArea.text,
                    editorOverlays = editorOverlays,
                    openFileRelative = openFileRelative,
                    progress = { msg -> Platform.runLater { statusLabel.text = msg } },
                )
                Platform.runLater {
                    resultArea.text = reply
                    applyFixBtn.isDisable = reply.isBlank()
                    val hasStructured = DebugFixResponseParser.hasProposals(reply)
                    statusLabel.text = if (hasStructured) {
                        "Analysis ready — review Result, then Apply Fix (multi-file review)."
                    } else {
                        "Analysis ready — edit Result or re-run Debug; Apply Fix needs ---PROPOSED_FILE--- sections."
                    }
                    setBusy(false, null)
                }
            } catch (e: Exception) {
                Platform.runLater {
                    statusLabel.text = "Debug failed: ${e.message ?: e}"
                    setBusy(false, null)
                }
            }
        }
    }

    private fun applyFix() {
        val raw = resultArea.text.trim()
        if (raw.isBlank()) {
            statusLabel.text = "No result to apply."
            return
        }
        val parsed = DebugFixResponseParser.parse(raw)
        if (parsed.files.isNotEmpty()) {
            DebugFixReviewDialog(owner, projectRoot).show(
                parsed = parsed,
                onPreviewInEditor = onPreviewInEditor,
                onWriteToDisk = onWriteToDisk,
            )
            statusLabel.text = "Review proposed file changes."
            return
        }
        val kotlin = FlowOptimizerResponseParser.extractKotlin(raw)
            ?: raw.takeIf { it.contains("package ") && it.contains("class ") }
        if (kotlin.isNullOrBlank()) {
            Alert(
                Alert.AlertType.INFORMATION,
                "No ---PROPOSED_FILE--- blocks found. Ask Debug to include structured fixes, or edit the Result.",
                ButtonType.OK,
            ).apply {
                initOwner(owner)
                showAndWait()
            }
            return
        }
        val rel = inferSingleTargetRelativePath() ?: run {
            Alert(
                Alert.AlertType.INFORMATION,
                "Could not infer target file. Add ---PROPOSED_FILE: path--- in the Result or open the file in Project tab.",
                ButtonType.OK,
            ).apply {
                initOwner(owner)
                showAndWait()
            }
            return
        }
        val err = onWriteToDisk(rel, kotlin)
        if (err != null) {
            statusLabel.text = "Apply failed: $err"
            return
        }
        if (!openFileRelative.isNullOrBlank() && rel == openFileRelative.replace('\\', '/')) {
            onApplyToEditor(kotlin)
        }
        onPreviewInEditor(rel, kotlin)
        statusLabel.text = "Applied fix to $rel"
    }

    private fun inferSingleTargetRelativePath(): String? {
        result.diagnostics.firstNotNullOfOrNull { d ->
            CompileVerifyDebugFix.relativePathForDiagnostic(projectRoot, d.file)
        }?.let { return it }
        openFileRelative?.trim()?.takeIf { it.isNotBlank() }?.let { return it.replace('\\', '/') }
        return null
    }

    private fun setBusy(busy: Boolean, message: String?) {
        debugBtn.isDisable = busy || RefactorBackendSelector.resolveGeminiKey(geminiApiKey).isBlank()
        applyFixBtn.isDisable = busy || resultArea.text.isBlank()
        closeBtn.isDisable = busy
        promptArea.isEditable = !busy
        if (message != null) statusLabel.text = message
    }

    private fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        fun show(
            owner: Window,
            result: GradleCompileVerifier.Result,
            projectRoot: Path,
            framework: FrameworkExportProfile?,
            projectIndex: ProjectKotlinIndex?,
            geminiApiKey: String,
            customCodegenRules: String,
            editorSection: KotlinExportSection,
            openFileRelative: String?,
            editorOverlays: Map<Path, String>,
            onPreviewInEditor: (relativePath: String, content: String) -> Unit,
            onWriteToDisk: (relativePath: String, content: String) -> String?,
        ) {
            CompileVerifyDialog(
                owner = owner,
                result = result,
                projectRoot = projectRoot,
                framework = framework,
                projectIndex = projectIndex,
                geminiApiKey = geminiApiKey,
                customCodegenRules = customCodegenRules,
                editorOverlays = editorOverlays,
                openFileRelative = openFileRelative,
                onPreviewInEditor = onPreviewInEditor,
                onWriteToDisk = onWriteToDisk,
                onApplyToEditor = { text ->
                    editorSection.applyFullEditorText(text, "Applied compile fix")
                },
            ).showAndWait()
        }
    }
}