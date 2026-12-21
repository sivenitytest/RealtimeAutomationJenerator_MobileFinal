package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.recording.RecordingRuntimeState
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.TextArea
import javafx.scene.control.ToolBar
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.text.Font
import javafx.scene.text.FontWeight

/** Compact element step buttons for the Capture tab (mirrors Actions tab element actions). */
class ElementActionsStrip : VBox(6.0) {

    private val headingLabel = Label("Element actions").apply {
        font = Font.font(null, FontWeight.SEMI_BOLD, 12.0)
    }
    private val selectionLabel = Label("Select a row or tap the screenshot").apply {
        style = "-fx-text-fill: #555;"
    }
    private val recordingHintLabel = Label().apply { style = "-fx-text-fill: #666; -fx-font-size: 11px;" }
    private val weakLocatorLabel = Label().apply { style = "-fx-text-fill: #c62828; -fx-font-size: 11px;" }
    val locatorPicker = LocatorPickerPanel()

    val actionHandlers = RecordingActionMenus.Handlers()

    private val tapDeviceBtn = Button("Tap on device")
    private val recordClickBtn = Button("Click / Tap")
    private val sendKeysBtn = Button("Enter text")
    private val scrollDownBtn = Button("Scroll down")
    private val scrollUpBtn = Button("Scroll up")
    private val assertMenuBtn = RecordingActionMenus.assertMenu(actionHandlers)
    private val moreMenuBtn = RecordingActionMenus.moreMenu(actionHandlers, includeScreenActions = true)

    private val actionPromptField = TextArea().apply {
        promptText = "e.g. Tap this · Enter John · Assert text contains Welcome"
        prefRowCount = 2
        isWrapText = true
    }
    private val applyPromptBtn = Button("Apply prompt")
    private val addStepBtn = Button("Add Step").apply {
        tooltip = javafx.scene.control.Tooltip(
            "AI step at cursor in Generated Kotlin (project index, Cursor or Gemini)",
        )
    }

    var onApplyPrompt: ((String) -> Unit)? = null
    var onAddStep: ((String) -> Unit)? = null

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

    init {
        padding = Insets(0.0)
        alignment = Pos.TOP_LEFT

        val primaryBar = ToolBar(tapDeviceBtn, recordClickBtn, sendKeysBtn, assertMenuBtn, moreMenuBtn)
        val scrollBar = ToolBar(scrollDownBtn, scrollUpBtn)

        applyPromptBtn.setOnAction {
            onApplyPrompt?.invoke(actionPromptField.text.trim())
        }
        addStepBtn.setOnAction {
            onAddStep?.invoke(actionPromptField.text.trim())
        }

        val promptButtons = javafx.scene.layout.HBox(8.0, applyPromptBtn, addStepBtn)

        children.addAll(
            headingLabel,
            selectionLabel,
            locatorPicker,
            recordingHintLabel,
            primaryBar,
            scrollBar,
            Label("Action prompt").apply { style = "-fx-font-size: 11px;" },
            actionPromptField,
            promptButtons,
            weakLocatorLabel,
            Label(
                "Tap on device drives the live app (Appium Inspector), then re-captures. " +
                    "Click / Tap adds a recording step only (perform on device first if needed).",
            ).apply { style = "-fx-text-fill: #555; -fx-font-size: 11px;" },
        )

        VBox.setVgrow(actionPromptField, Priority.NEVER)
        elementControls.forEach { it.isDisable = true }
        applyPromptBtn.isDisable = true
        addStepBtn.isDisable = true
        actionPromptField.isDisable = true
    }

    fun actionPromptText(): String = actionPromptField.text.trim()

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
        elements: List<UiElement>,
        primary: UiElement?,
        recordingState: RecordingRuntimeState,
        stepCount: Int,
        deviceConnected: Boolean = false,
    ) {
        selectedElement = primary
        val canAdd = recordingState == RecordingRuntimeState.RECORDING
        val screenCanAdd = canAdd
        val hasSelection = elements.isNotEmpty()
        val canTapDevice = deviceConnected && hasSelection

        recordingHintLabel.text = when (recordingState) {
            RecordingRuntimeState.RECORDING -> "● Recording — $stepCount step(s)"
            RecordingRuntimeState.PAUSED -> "⏸ Paused — resume on Recording tab"
            RecordingRuntimeState.IDLE -> "Start recording on Recording tab (New → Start)"
        }

        val needsElement = !canAdd || !hasSelection
        tapDeviceBtn.isDisable = !canTapDevice
        recordClickBtn.isDisable = needsElement
        sendKeysBtn.isDisable = needsElement
        scrollDownBtn.isDisable = needsElement
        scrollUpBtn.isDisable = needsElement
        assertMenuBtn.isDisable = needsElement
        moreMenuBtn.isDisable = !screenCanAdd

        applyPromptBtn.isDisable = !canAdd
        addStepBtn.isDisable = !canAdd
        actionPromptField.isDisable = !canAdd

        locatorPicker.bindElement(primary)

        if (!hasSelection) {
            selectionLabel.text = "Select a row (hold Shift and click another for multi-select)"
            weakLocatorLabel.text = ""
            return
        }

        selectionLabel.text = when {
            elements.size > 1 ->
                "${elements.size} selected — Enter text prompts for each field"
            else -> primary?.displayLabel().orEmpty()
        }
        val best = primary?.bestLocator()
        weakLocatorLabel.text = if (best != null && !best.unique) {
            "⚠ Locator may not be unique"
        } else {
            ""
        }
    }

    fun selectedElement(): UiElement? = selectedElement

    fun selectedLocatorCandidates(): List<LocatorCandidate> =
        locatorPicker.selectedCandidates()
}