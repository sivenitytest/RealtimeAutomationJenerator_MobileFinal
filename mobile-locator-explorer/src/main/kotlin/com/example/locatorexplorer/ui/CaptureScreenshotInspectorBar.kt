package com.example.locatorexplorer.ui

import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Button
import javafx.scene.control.ToggleButton
import javafx.scene.control.ToggleGroup
import javafx.scene.control.Tooltip
import javafx.scene.layout.HBox
import javafx.scene.layout.StackPane

/**
 * Compact Appium-Inspector-style toolbar (icon-only + tooltips) for the capture screenshot pane.
 */
class CaptureScreenshotInspectorBar : HBox(4.0) {

    enum class Mode {
        /** Pick element on screenshot → sync Elements table (default). */
        SELECT_ELEMENTS,

        /** Pick element → tap on live device via locators / bounds. */
        TAP_BY_ELEMENT,

        /** Click = tap at point; drag = swipe. Coordinates in hierarchy space. */
        TAP_SWIPE_COORDINATES,
    }

    var onModeChanged: ((Mode) -> Unit)? = null
    var onShowHandlesChanged: ((Boolean) -> Unit)? = null
    var onDownloadScreenshot: (() -> Unit)? = null

    private val modeGroup = ToggleGroup()

    val selectBtn = iconToggle(
        CaptureInspectorIcons.selectElement(),
        "Select elements on screenshot (sync Elements table)",
        Mode.SELECT_ELEMENTS,
    )
    val tapElementBtn = iconToggle(
        CaptureInspectorIcons.tapByElement(),
        "Tap by element — pick on screenshot to tap on device",
        Mode.TAP_BY_ELEMENT,
    )
    val coordinateBtn = iconToggle(
        CaptureInspectorIcons.tapSwipeCoordinates(),
        "Tap / swipe by coordinates — click or drag on screenshot",
        Mode.TAP_SWIPE_COORDINATES,
    )
    val handlesBtn = iconToggle(
        CaptureInspectorIcons.showHandles(),
        "Show element bounds handles on screenshot",
        mode = null,
    ).apply {
        isSelected = false
        setOnAction {
            onShowHandlesChanged?.invoke(isSelected)
        }
    }
    val downloadBtn = iconAction(
        CaptureInspectorIcons.download(),
        "Download screenshot PNG",
    ).apply {
        setOnAction { onDownloadScreenshot?.invoke() }
    }

    init {
        alignment = Pos.CENTER_LEFT
        padding = Insets(2.0, 0.0, 2.0, 0.0)
        children.addAll(selectBtn, tapElementBtn, coordinateBtn, handlesBtn, downloadBtn)
        selectBtn.isSelected = true
        selectBtn.style = TOGGLE_SELECTED_STYLE
        modeGroup.selectedToggleProperty().addListener { _, _, toggle ->
            val mode = when (toggle) {
                tapElementBtn -> Mode.TAP_BY_ELEMENT
                coordinateBtn -> Mode.TAP_SWIPE_COORDINATES
                else -> Mode.SELECT_ELEMENTS
            }
            onModeChanged?.invoke(mode)
        }
        onModeChanged?.invoke(Mode.SELECT_ELEMENTS)
    }

    fun currentMode(): Mode = when (modeGroup.selectedToggle) {
        tapElementBtn -> Mode.TAP_BY_ELEMENT
        coordinateBtn -> Mode.TAP_SWIPE_COORDINATES
        else -> Mode.SELECT_ELEMENTS
    }

    private fun iconGraphic(icon: Node): StackPane = StackPane(icon).apply {
        minWidth = 18.0
        minHeight = 18.0
        maxWidth = 18.0
        maxHeight = 18.0
        alignment = Pos.CENTER
    }

    private fun iconToggle(icon: Node, tooltipText: String, mode: Mode? = null): ToggleButton =
        ToggleButton().apply {
            graphic = iconGraphic(icon)
            tooltip = Tooltip(tooltipText)
            minWidth = 30.0
            maxWidth = 30.0
            prefWidth = 30.0
            minHeight = 28.0
            maxHeight = 28.0
            prefHeight = 28.0
            style = TOGGLE_STYLE
            if (mode != null) toggleGroup = modeGroup
            selectedProperty().addListener { _, _, selected ->
                style = if (selected) TOGGLE_SELECTED_STYLE else TOGGLE_STYLE
            }
        }

    private fun iconAction(icon: Node, tooltipText: String): Button =
        Button().apply {
            graphic = iconGraphic(icon)
            tooltip = Tooltip(tooltipText)
            minWidth = 30.0
            maxWidth = 30.0
            prefWidth = 30.0
            minHeight = 28.0
            maxHeight = 28.0
            prefHeight = 28.0
            style = ACTION_STYLE
        }

    private companion object {
        const val TOGGLE_STYLE = """
            -fx-background-color: #f4f4f4;
            -fx-border-color: #c8c8c8;
            -fx-border-radius: 3;
            -fx-background-radius: 3;
            -fx-padding: 3;
        """
        const val TOGGLE_SELECTED_STYLE = """
            -fx-background-color: #e3f2fd;
            -fx-border-color: #1976d2;
            -fx-border-width: 1.5;
            -fx-border-radius: 3;
            -fx-background-radius: 3;
            -fx-padding: 3;
        """
        const val ACTION_STYLE = """
            -fx-background-color: #f4f4f4;
            -fx-border-color: #c8c8c8;
            -fx-border-radius: 3;
            -fx-background-radius: 3;
            -fx-padding: 3;
        """
    }
}