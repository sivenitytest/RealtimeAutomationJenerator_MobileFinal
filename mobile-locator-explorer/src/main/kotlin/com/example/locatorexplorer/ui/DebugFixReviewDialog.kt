package com.example.locatorexplorer.ui

import com.example.locatorexplorer.debug.DebugFixResponseParser
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.Label
import javafx.scene.control.ListCell
import javafx.scene.control.ListView
import javafx.scene.control.SelectionMode
import javafx.scene.control.SplitPane
import javafx.scene.control.TextArea
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window
import java.nio.file.Path

class DebugFixReviewDialog(
    private val owner: Window?,
    private val projectRoot: Path,
) {
    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = "Review proposed debug fixes"
        minWidth = 780.0
        minHeight = 520.0
    }

    private val summaryArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        prefRowCount = 3
        style = "-fx-font-size: 12px;"
    }

    private val fileList = ListView<DebugFixResponseParser.ProposedFileChange>().apply {
        selectionModel.selectionMode = SelectionMode.SINGLE
        setCellFactory {
            object : ListCell<DebugFixResponseParser.ProposedFileChange>() {
                override fun updateItem(item: DebugFixResponseParser.ProposedFileChange?, empty: Boolean) {
                    super.updateItem(item, empty)
                    text = if (empty || item == null) null else "${item.kind.name} · ${item.relativePath}"
                }
            }
        }
    }

    private val detailArea = TextArea().apply {
        isWrapText = false
        style = "-fx-font-family: monospace; -fx-font-size: 12px;"
    }

    private val statusLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
    }

    private var applied = mutableSetOf<String>()

    fun show(
        parsed: DebugFixResponseParser.Parsed,
        onPreviewInEditor: (relativePath: String, content: String) -> Unit,
        onWriteToDisk: (relativePath: String, content: String) -> String?,
    ) {
        if (parsed.files.isEmpty()) {
            Alert(Alert.AlertType.INFORMATION, "No structured file proposals in the last reply.", ButtonType.OK).showAndWait()
            return
        }

        summaryArea.text = parsed.summary.ifBlank { "(No ---DEBUG_SUMMARY--- section)" }
        fileList.items.setAll(parsed.files)
        fileList.selectionModel.selectedIndexProperty().addListener { _, _, idx ->
            val i = idx.toInt()
            if (i in parsed.files.indices) {
                val item = parsed.files[i]
                detailArea.text = buildString {
                    if (item.summary.isNotBlank()) {
                        appendLine("// ${item.summary}")
                        appendLine()
                    }
                    append(item.source)
                }
                val state = when {
                    applied.contains(item.relativePath) -> "Applied"
                    else -> "Pending"
                }
                statusLabel.text = "$state · ${item.relativePath}"
            }
        }
        fileList.selectionModel.select(0)

        val previewBtn = Button("Preview in editor").apply {
            setOnAction {
                val item = fileList.selectionModel.selectedItem ?: return@setOnAction
                val content = detailArea.text.lines()
                    .dropWhile { it.trimStart().startsWith("//") }
                    .joinToString("\n")
                    .trim()
                onPreviewInEditor(item.relativePath, content)
                statusLabel.text = "Previewing in editor (unsaved): ${item.relativePath}"
            }
        }

        val writeBtn = Button("Write to disk").apply {
            setOnAction {
                val item = fileList.selectionModel.selectedItem ?: return@setOnAction
                val content = editedSource()
                val err = onWriteToDisk(item.relativePath, content)
                if (err != null) {
                    Alert(Alert.AlertType.ERROR, err, ButtonType.OK).showAndWait()
                } else {
                    applied += item.relativePath
                    statusLabel.text = "Written: ${item.relativePath}"
                }
            }
        }

        val writeAllBtn = Button("Write all…").apply {
            setOnAction {
                val pending = parsed.files.filter { it.relativePath !in applied }
                if (pending.isEmpty()) {
                    statusLabel.text = "All files already written."
                    return@setOnAction
                }
                val alert = Alert(
                    Alert.AlertType.CONFIRMATION,
                    "Write ${pending.size} file(s) to ${projectRoot.toAbsolutePath()}?",
                    ButtonType.OK,
                    ButtonType.CANCEL,
                )
                if (alert.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return@setOnAction
                var errors = 0
                pending.forEach { item ->
                    val content = if (fileList.selectionModel.selectedItem?.relativePath == item.relativePath) {
                        editedSource()
                    } else {
                        item.source
                    }
                    val err = onWriteToDisk(item.relativePath, content)
                    if (err != null) {
                        errors++
                        Alert(Alert.AlertType.ERROR, "${item.relativePath}: $err", ButtonType.OK).showAndWait()
                    } else {
                        applied += item.relativePath
                    }
                }
                statusLabel.text = if (errors == 0) "Wrote ${pending.size} file(s)." else "Finished with $errors error(s)."
            }
        }

        val closeBtn = Button("Close").apply { setOnAction { stage.close() } }

        val listPane = VBox(4.0, Label("Proposed files"), fileList).apply {
            VBox.setVgrow(fileList, Priority.ALWAYS)
            minWidth = 240.0
        }

        val editorPane = VBox(4.0, Label("Contents (editable before write)"), detailArea).apply {
            VBox.setVgrow(detailArea, Priority.ALWAYS)
        }

        val split = SplitPane(listPane, editorPane).apply {
            setDividerPositions(0.32)
            VBox.setVgrow(this, Priority.ALWAYS)
        }

        val actions = HBox(8.0, previewBtn, writeBtn, writeAllBtn, closeBtn)

        stage.scene = Scene(
            VBox(
                8.0,
                Label("Project: ${projectRoot.toAbsolutePath()}").apply { isWrapText = true },
                Label("Summary"),
                summaryArea,
                split,
                statusLabel,
                actions,
            ).apply { padding = Insets(12.0) },
        )
        stage.showAndWait()
    }

    private fun editedSource(): String =
        detailArea.text.lines()
            .dropWhile { it.trimStart().startsWith("//") && !it.contains("package ") }
            .joinToString("\n")
            .trim()
}