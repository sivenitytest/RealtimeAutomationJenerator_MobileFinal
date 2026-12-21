package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.recording.RecordingRuntimeState
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.Separator
import javafx.scene.control.TextArea
import javafx.scene.control.TitledPane
import javafx.scene.layout.GridPane
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.text.Font
import javafx.scene.text.FontWeight

/**
 * Contextual step builder for the selected element or current screen (Capture companion tab).
 */
class ActionsPanel : VBox(12.0) {

    private val headingLabel = Label("Select an element on the Capture tab").apply {
        font = Font.font(null, FontWeight.BOLD, 14.0)
    }
    private val recordingHintLabel = Label().apply { style = "-fx-text-fill: #666;" }
    private val weakLocatorLabel = Label().apply { style = "-fx-text-fill: #c62828;" }
    val locatorPicker = LocatorPickerPanel()

    private val elementSummaryArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        prefRowCount = 6
    }

    private val screenSummaryLabel = Label("Screen: —")

    val actionHandlers = RecordingActionMenus.Handlers()

    private val tapDeviceBtn = Button("Tap on device").apply { maxWidth = Double.MAX_VALUE }
    private val recordClickBtn = Button("Click / Tap").apply { maxWidth = Double.MAX_VALUE }
    private val sendKeysBtn = Button("Enter text").apply { maxWidth = Double.MAX_VALUE }
    private val scrollDownBtn = Button("Scroll down").apply { maxWidth = Double.MAX_VALUE }
    private val scrollUpBtn = Button("Scroll up").apply { maxWidth = Double.MAX_VALUE }
    private val assertMenuBtn = RecordingActionMenus.assertMenu(actionHandlers).apply {
        maxWidth = Double.MAX_VALUE
    }
    private val moreMenuBtn = RecordingActionMenus.moreMenu(actionHandlers, includeScreenActions = true).apply {
        maxWidth = Double.MAX_VALUE
    }

    private val waitActivityBtn = Button("Wait for activity").apply { maxWidth = Double.MAX_VALUE }
    private val refreshCaptureBtn = Button("Re-capture screen").apply { maxWidth = Double.MAX_VALUE }
    private val openRecordingBtn = Button("Open Recording tab").apply { maxWidth = Double.MAX_VALUE }

    private val elementControls = listOf(
        tapDeviceBtn,
        recordClickBtn,
        sendKeysBtn,
        scrollDownBtn,
        scrollUpBtn,
        assertMenuBtn,
        moreMenuBtn,
    )

    private var selectedElement: UiElement? = null

    var onWaitActivity: (() -> Unit)? = null
    var onRefreshCapture: (() -> Unit)? = null
    var onOpenRecording: (() -> Unit)? = null

    init {
        padding = Insets(12.0)
        alignment = Pos.TOP_LEFT
        prefWidth = 420.0

        val elementGrid = GridPane().apply {
            hgap = 8.0
            vgap = 8.0
            add(tapDeviceBtn, 0, 0)
            add(recordClickBtn, 1, 0)
            add(sendKeysBtn, 0, 1, 2, 1)
            add(scrollDownBtn, 0, 2)
            add(scrollUpBtn, 1, 2)
            add(assertMenuBtn, 0, 3)
            add(moreMenuBtn, 1, 3)
            GridPane.setColumnSpan(sendKeysBtn, 2)
            listOf(
                tapDeviceBtn,
                recordClickBtn,
                sendKeysBtn,
                scrollDownBtn,
                scrollUpBtn,
                assertMenuBtn,
                moreMenuBtn,
            ).forEach {
                GridPane.setHgrow(it, Priority.ALWAYS)
            }
        }
        val elementPane = TitledPane(
            "Element actions",
            VBox(8.0, locatorPicker, elementGrid, weakLocatorLabel),
        ).apply {
            isExpanded = true
        }

        val screenPane = TitledPane(
            "Screen actions",
            VBox(8.0, waitActivityBtn, refreshCaptureBtn, screenSummaryLabel),
        ).apply { isExpanded = true }

        children.addAll(
            headingLabel,
            recordingHintLabel,
            Label("Selected element"),
            elementSummaryArea,
            elementPane,
            Separator(),
            screenPane,
            openRecordingBtn,
            Label(
                "Tap on device triggers the control in the app, then re-captures. " +
                    "Click / Tap records a step only. Use Re-capture screen after manual navigation.",
            ).apply { style = "-fx-text-fill: #555; -fx-font-size: 11px;" },
        )

        waitActivityBtn.setOnAction { onWaitActivity?.invoke() }
        refreshCaptureBtn.setOnAction { onRefreshCapture?.invoke() }
        openRecordingBtn.setOnAction { onOpenRecording?.invoke() }
    }

    fun bindPrimaryHandlers(
        onTapOnDevice: () -> Unit,
        onRecordClick: () -> Unit,
        onSendKeys: () -> Unit,
        onScrollDown: () -> Unit,
        onScrollUp: () -> Unit,
    ) {
        tapDeviceBtn.setOnAction { onTapOnDevice() }
        recordClickBtn.setOnAction { onRecordClick() }
        sendKeysBtn.setOnAction { onSendKeys() }
        scrollDownBtn.setOnAction { onScrollDown() }
        scrollUpBtn.setOnAction { onScrollUp() }
    }

    fun updateContext(
        element: UiElement?,
        activity: String?,
        packageName: String?,
        recordingState: RecordingRuntimeState,
        stepCount: Int,
        deviceConnected: Boolean,
        multiSelectCount: Int = 1,
    ) {
        selectedElement = element
        val canAdd = recordingState == RecordingRuntimeState.RECORDING

        recordingHintLabel.text = when (recordingState) {
            RecordingRuntimeState.RECORDING -> "● Recording — $stepCount step(s). Actions add to timeline."
            RecordingRuntimeState.PAUSED -> "⏸ Paused — resume on Recording tab to add steps."
            RecordingRuntimeState.IDLE ->
                "Start recording on Recording tab (New → Start), then add steps here."
        }

        val needsElement = !canAdd || element == null
        val canTapDevice = deviceConnected && element != null
        tapDeviceBtn.isDisable = !canTapDevice
        recordClickBtn.isDisable = needsElement
        sendKeysBtn.isDisable = needsElement
        scrollDownBtn.isDisable = needsElement
        scrollUpBtn.isDisable = needsElement
        assertMenuBtn.isDisable = needsElement
        moreMenuBtn.isDisable = !canAdd
        waitActivityBtn.isDisable = !canAdd
        refreshCaptureBtn.isDisable = !deviceConnected

        screenSummaryLabel.text = buildString {
            append("Last capture: ")
            append(packageName?.ifBlank { "?" } ?: "?")
            append(" / ")
            append(activity?.ifBlank { "?" } ?: "?")
        }

        locatorPicker.bindElement(element)

        if (element == null) {
            headingLabel.text = "No element selected"
            elementSummaryArea.text =
                "On Capture, select a row or tap the screenshot.\n\n" +
                "Screen actions below work without a selection."
            weakLocatorLabel.text = ""
            return
        }

        headingLabel.text = if (multiSelectCount > 1) {
            "$multiSelectCount elements selected — actions apply to all"
        } else {
            element.displayLabel()
        }
        val best = element.bestLocator()
        val weak = best != null && !best.unique
        weakLocatorLabel.text = if (weak) "⚠ Locator may not be unique — review before export." else ""

        elementSummaryArea.text = buildString {
            appendLine("resource-id: ${element.resourceId.ifBlank { "—" }}")
            appendLine("text: ${element.text.ifBlank { "—" }}")
            appendLine("hint: ${element.hint.ifBlank { "—" }}")
            appendLine("content-desc: ${element.contentDesc.ifBlank { "—" }}")
            if (element.resourceId.isBlank() && element.nearestResourceId.isNotBlank()) {
                appendLine("ancestor resource-id: ${element.nearestResourceId}")
            }
            appendLine("class: ${element.className}")
            appendLine("clickable: ${element.clickable}  editable: ${element.isEditable}")
            append("Best locator: ${best?.snippet?.substringBefore(" //") ?: "—"}")
        }
    }

    fun selectedElement(): UiElement? = selectedElement

    fun selectedLocatorCandidates(): List<LocatorCandidate> =
        locatorPicker.selectedCandidates()
}
