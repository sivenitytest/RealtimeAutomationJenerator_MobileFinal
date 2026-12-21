package com.example.locatorexplorer.ui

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

/**
 * Edit project-wide AI rules used for Generate, Apply prompt, Refactor, step Gemini, and Debug (Gemini).
 */
class ProjectCodegenPromptDialog(
    private val owner: Stage,
    initialText: String,
    private val onSave: (String) -> Unit,
) {
    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = "AI project rules (code generation)"
    }

    private val promptArea = TextArea(initialText).apply {
        isWrapText = true
        promptText = "Leave empty to use built-in prompts only (current default behavior)."
    }

    private val hint = Label(
        "These rules are prepended to Gemini system instructions for Generate Code, " +
            "Apply prompt, Refactor, recorded-step AI, and Debug (Gemini). Saved with project settings.",
    ).apply {
        isWrapText = true
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
    }

    fun showAndWait() {
        val loadTemplateBtn = Button("Load template…").apply {
            setOnAction { loadTemplateFromClasspath() }
        }
        val clearBtn = Button("Clear").apply { setOnAction { promptArea.clear() } }
        val cancelBtn = Button("Cancel").apply { setOnAction { stage.close() } }
        val saveBtn = Button("Save").apply {
            setOnAction {
                onSave(promptArea.text)
                stage.close()
            }
        }
        val buttonRow = HBox(8.0, loadTemplateBtn, clearBtn, cancelBtn, saveBtn).apply {
            val spacer = javafx.scene.layout.Region()
            HBox.setHgrow(spacer, Priority.ALWAYS)
            children.add(2, spacer)
        }
        val root = VBox(
            8.0,
            hint,
            promptArea,
            buttonRow,
        ).apply {
            padding = Insets(12.0)
            VBox.setVgrow(promptArea, Priority.ALWAYS)
            promptArea.prefRowCount = 22
            promptArea.prefWidth = 640.0
        }
        stage.scene = Scene(root, 680.0, 480.0)
        stage.showAndWait()
    }

    private fun loadTemplateFromClasspath() {
        val stream = javaClass.getResourceAsStream("/prompts/automation-codegen-default-rules.md") ?: return
        val text = stream.bufferedReader().use { it.readText() }
        promptArea.text = text
    }
}