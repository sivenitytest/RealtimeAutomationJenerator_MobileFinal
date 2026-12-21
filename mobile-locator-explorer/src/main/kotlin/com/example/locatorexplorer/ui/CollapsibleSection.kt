package com.example.locatorexplorer.ui

import javafx.beans.property.SimpleBooleanProperty
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox

/**
 * Header with +/− toggle; body hidden when collapsed. Default: expanded.
 */
class CollapsibleSection(
    sectionTitle: String,
    body: Node,
    initiallyExpanded: Boolean = true,
) : VBox(0.0) {

    private val expanded = SimpleBooleanProperty(initiallyExpanded)
    private val toggleLabel = Label()
    private val bodyContainer = VBox(body).apply {
        padding = Insets(0.0, 0.0, 4.0, 14.0)
    }

    init {
        val titleLabel = Label(sectionTitle).apply {
            style = "-fx-font-weight: bold; -fx-font-size: 11px;"
        }
        val header = HBox(6.0, toggleLabel, titleLabel).apply {
            padding = Insets(2.0, 0.0, 2.0, 0.0)
            style = "-fx-cursor: hand;"
            HBox.setHgrow(titleLabel, Priority.ALWAYS)
            setOnMouseClicked { expanded.set(!expanded.get()) }
        }
        children.addAll(header, bodyContainer)
        expanded.addListener { _, _, open ->
            bodyContainer.isVisible = open
            bodyContainer.isManaged = open
            refreshToggle()
        }
        bodyContainer.isVisible = initiallyExpanded
        bodyContainer.isManaged = initiallyExpanded
        refreshToggle()
    }

    private fun refreshToggle() {
        toggleLabel.text = if (expanded.get()) "−" else "+"
        toggleLabel.style = "-fx-font-size: 13px; -fx-font-weight: bold; -fx-min-width: 14px;"
    }
}