package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.model.formFieldName
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.ScrollPane
import javafx.scene.control.TextField
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window

/**
 * One text field per selected element for recording Send Keys / Enter text.
 */
object MultiSendKeysDialog {

    data class FieldEntry(val element: UiElement, val value: String)

    fun show(owner: Window?, elements: List<UiElement>): List<FieldEntry>? {
        if (elements.isEmpty()) return emptyList()
        if (elements.size == 1) return null

        val stage = Stage().apply {
            initOwner(owner)
            initModality(Modality.APPLICATION_MODAL)
            title = "Enter text for ${elements.size} fields"
        }

        val inputs = mutableListOf<Pair<UiElement, TextField>>()
        val form = VBox(12.0).apply {
            padding = Insets(4.0)
            elements.forEach { element ->
                val name = element.formFieldName()
                val sub = listOfNotNull(
                    element.hint.takeIf { it.isNotBlank() && !it.equals(name, ignoreCase = true) },
                    element.simpleResourceName?.let { "@id/$it" },
                ).joinToString(" · ")
                val label = Label(name).apply { style = "-fx-font-weight: bold;" }
                val hintLabel = sub.takeIf { it.isNotBlank() }?.let {
                    Label(it).apply { style = "-fx-text-fill: #666; -fx-font-size: 10px;" }
                }
                val field = TextField().apply {
                    promptText = "Value for $name"
                }
                val block = VBox(4.0, label).apply {
                    if (hintLabel != null) children.add(hintLabel)
                    children.add(field)
                }
                children.add(block)
                inputs += element to field
            }
        }

        var result: List<FieldEntry>? = null
        val cancelBtn = Button("Cancel").apply { setOnAction { stage.close() } }
        val okBtn = Button("Record steps").apply {
            setOnAction {
                val filled = inputs.map { (el, tf) -> FieldEntry(el, tf.text.trim()) }
                    .filter { it.value.isNotBlank() }
                result = filled.takeIf { it.isNotEmpty() }
                stage.close()
            }
        }

        val header = Label("Enter a value for each field (blank rows are skipped).").apply {
            isWrapText = true
            style = "-fx-text-fill: #444;"
        }
        val scroll = ScrollPane(form).apply {
            isFitToWidth = true
            prefViewportHeight = (elements.size * 72.0).coerceIn(140.0, 400.0)
        }
        VBox.setVgrow(scroll, Priority.ALWAYS)
        val root = VBox(
            10.0,
            header,
            scroll,
            HBox(8.0, cancelBtn, okBtn),
        ).apply {
            padding = Insets(14.0)
        }

        stage.scene = Scene(root, 480.0, scroll.prefViewportHeight + 110)
        stage.setOnCloseRequest { result = null }
        stage.showAndWait()
        return result
    }
}