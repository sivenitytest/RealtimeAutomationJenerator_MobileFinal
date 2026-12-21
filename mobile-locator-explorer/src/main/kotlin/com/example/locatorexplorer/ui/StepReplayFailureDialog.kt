package com.example.locatorexplorer.ui

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.recording.KotlinSnippetRewriteResult
import com.example.locatorexplorer.recording.RefactorBackendSelector
import com.example.locatorexplorer.replay.StepReplayDebugFix
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.TextArea
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Test-on-device failure: show error, optional AI debug fix, apply to editor selection.
 */
class StepReplayFailureDialog(
    private val owner: Stage,
    private val headerTitle: String,
    private val errorDetail: String,
    private val selectedSnippet: String,
    private val fullKotlinFile: String,
    private val framework: FrameworkExportProfile,
    private val projectIndex: ProjectKotlinIndex?,
    private val geminiApiKey: String,
    private val customCodegenRules: String,
    private val onApplyFix: (String) -> Unit,
) {

    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = "Test on device — failed"
    }

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    private val errorArea = TextArea(errorDetail).apply {
        isEditable = false
        isWrapText = true
        prefRowCount = 8
    }

    private val instructionsArea = TextArea().apply {
        promptText =
            "Optional — e.g. Fix without project page methods; do not use Config.resourceId…"
        isWrapText = true
        prefRowCount = 3
        style = "-fx-font-size: 12px;"
    }

    private val fixArea = TextArea().apply {
        promptText = "Click Debug to generate a suggested fix…"
        isWrapText = true
        prefRowCount = 10
        style = "-fx-font-family: monospace; -fx-font-size: 11px;"
    }

    private val statusLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #444; -fx-font-size: 11px;"
    }

    private val debugBtn = Button("Debug").apply {
        setOnAction { runDebug() }
    }

    private val applyBtn = Button("Apply change").apply {
        isDisable = true
        style = "-fx-font-weight: bold;"
        setOnAction { applyFix() }
    }

    private val closeBtn = Button("OK").apply { setOnAction { dismissDialog() } }

    private var lastResult: KotlinSnippetRewriteResult? = null

    fun show() {
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        if (geminiKey.isBlank()) {
            statusLabel.text = "Set a Gemini API key under Project settings to use Debug."
            debugBtn.isDisable = true
        } else {
            statusLabel.text = "Debug uses Gemini + project index (same rules as Apply prompt)."
        }

        val root = VBox(
            10.0,
            Label(headerTitle).apply { style = "-fx-font-weight: bold;" },
            Label("Error:").apply { style = "-fx-font-size: 11px;" },
            errorArea,
            Label("Instructions:").apply { style = "-fx-font-size: 11px;" },
            instructionsArea,
            HBox(8.0, debugBtn, applyBtn, closeBtn).apply {
                HBox.setHgrow(closeBtn, Priority.ALWAYS)
            },
            Label("Suggested fix:").apply { style = "-fx-font-size: 11px;" },
            fixArea,
            statusLabel,
        ).apply {
            padding = Insets(12.0)
            VBox.setVgrow(errorArea, Priority.SOMETIMES)
            VBox.setVgrow(fixArea, Priority.ALWAYS)
        }

        stage.scene = Scene(root, 720.0, 580.0)
        stage.setOnCloseRequest { shutdown() }
        stage.showAndWait()
        shutdown()
    }

    private fun runDebug() {
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        if (geminiKey.isBlank()) {
            statusLabel.text = "Gemini API key required for Debug."
            return
        }
        setBusy(true, "Debugging replay failure…")
        executor.submit {
            try {
                val progress = GeminiTieredChat.Progress { msg ->
                    Platform.runLater { statusLabel.text = msg }
                }
                val result = StepReplayDebugFix.suggestFix(
                    selectedSnippet = selectedSnippet,
                    errorDetail = errorDetail,
                    framework = framework,
                    fullKotlinFile = fullKotlinFile,
                    projectIndex = projectIndex,
                    geminiApiKey = geminiKey,
                    customCodegenRules = customCodegenRules,
                    userInstructions = instructionsArea.text,
                    progress = progress,
                )
                Platform.runLater {
                    lastResult = result
                    fixArea.text = result.code
                    applyBtn.isDisable = result.code.isBlank()
                    statusLabel.text = "Suggestion ready (${result.source}) — review, then Apply change."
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
        val code = fixArea.text.trim().ifBlank { lastResult?.code.orEmpty() }
        if (code.isBlank()) {
            statusLabel.text = "No fix to apply."
            return
        }
        onApplyFix(code)
        stage.close()
    }

    private fun setBusy(busy: Boolean, message: String?) {
        debugBtn.isDisable = busy || RefactorBackendSelector.resolveGeminiKey(geminiApiKey).isBlank()
        applyBtn.isDisable = busy || fixArea.text.isBlank()
        closeBtn.isDisable = busy
        instructionsArea.isEditable = !busy
        if (message != null) statusLabel.text = message
    }

    private fun dismissDialog() {
        stage.close()
    }

    private fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        fun showReplayFailure(
            owner: Stage,
            errorDetail: String,
            selectedSnippet: String,
            fullKotlinFile: String,
            framework: FrameworkExportProfile,
            projectIndex: ProjectKotlinIndex?,
            geminiApiKey: String,
            customCodegenRules: String,
            onApplyFix: (String) -> Unit,
        ) {
            StepReplayFailureDialog(
                owner = owner,
                headerTitle = "Test on device",
                errorDetail = errorDetail,
                selectedSnippet = selectedSnippet,
                fullKotlinFile = fullKotlinFile,
                framework = framework,
                projectIndex = projectIndex,
                geminiApiKey = geminiApiKey,
                customCodegenRules = customCodegenRules,
                onApplyFix = onApplyFix,
            ).show()
        }
    }
}