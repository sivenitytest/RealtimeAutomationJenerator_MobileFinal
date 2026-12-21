package com.example.locatorexplorer.ui

import com.example.locatorexplorer.config.SessionSettings
import com.example.locatorexplorer.recording.RecordedStep
import com.example.locatorexplorer.recording.RecordingFileStore
import com.example.locatorexplorer.recording.RecordingManager
import com.example.locatorexplorer.recording.RecordingRuntimeState
import javafx.beans.property.SimpleStringProperty
import javafx.geometry.Insets
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.SelectionMode
import javafx.scene.control.TableColumn
import javafx.scene.control.TableView
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.TextInputDialog
import javafx.scene.control.ToolBar
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import javafx.stage.Stage

class RecordingPanel(
    private val stage: Stage,
    private val manager: RecordingManager,
    private val onRefreshExport: () -> String,
    private val sessionSettings: () -> SessionSettings,
    private val kotlinExportSection: KotlinExportSection,
) : BorderPane() {

    private val recordingNameField = TextField().apply { promptText = "Recording name (e.g. PROJ-123_join_flow)" }
    private val stateLabel = Label("Idle — create or load a recording")

    private val stepsTable = TableView<RecordedStep>().apply {
        selectionModel.selectionMode = SelectionMode.SINGLE
        columnResizePolicy = TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN
    }

    private val exportArea get() = kotlinExportSection.textArea

    private val newBtn = Button("New")
    private val startBtn = Button("Start")
    private val pauseBtn = Button("Pause").apply { isDisable = true }
    private val stopBtn = Button("Stop").apply { isDisable = true }
    private val saveBtn = Button("Save JSON")
    private val loadBtn = Button("Load JSON")
    private val exportBtn = Button("Export Kotlin draft")

    private val removeStepBtn = Button("Remove step")

    var onStateChanged: (() -> Unit)? = null
    var onSessionContentChanged: (() -> Unit)? = null

    init {
        padding = Insets(8.0)
        buildStepColumns()

        val controlBar = ToolBar(newBtn, startBtn, pauseBtn, stopBtn, saveBtn, loadBtn, exportBtn, removeStepBtn)

        val topVBox = VBox(
            6.0,
            controlBar,
            HBox(8.0, Label("Name:"), recordingNameField).apply {
                HBox.setHgrow(recordingNameField, Priority.ALWAYS)
            },
            stateLabel,
            Label("Workflow: Connect → Capture → Start recording → add steps from Capture (or Actions tab). Kotlin draft stays visible on Capture."),
        )

        val stepsBox = VBox(8.0, Label("Step timeline"), stepsTable).apply {
            VBox.setVgrow(stepsTable, Priority.ALWAYS)
        }

        top = topVBox
        center = stepsBox

        newBtn.setOnAction { createNew() }
        startBtn.setOnAction { startRecording() }
        pauseBtn.setOnAction { pauseRecording() }
        stopBtn.setOnAction { stopRecording() }
        saveBtn.setOnAction { saveRecording() }
        loadBtn.setOnAction { loadRecording() }
        exportBtn.setOnAction { exportKotlin() }
        removeStepBtn.setOnAction { removeSelectedStep() }
        removeStepBtn.isDisable = true
    }

    fun refreshSteps() {
        val steps = manager.session?.steps.orEmpty()
        stepsTable.items.setAll(steps)
        val recording = manager.session
        stateLabel.text = when (manager.state) {
            RecordingRuntimeState.IDLE ->
                if (recording == null) "Idle — New or Load a recording"
                else "Stopped — ${recording.name} (${steps.size} steps)"
            RecordingRuntimeState.RECORDING ->
                "● Recording — ${recording?.name} (${steps.size} steps)"
            RecordingRuntimeState.PAUSED ->
                "⏸ Paused — ${recording?.name} (${steps.size} steps)"
        }
        removeStepBtn.isDisable = steps.isEmpty()
        onStateChanged?.invoke()
        if (recording != null && recordingNameField.text.isBlank()) {
            recordingNameField.text = recording.name
        }
        onSessionContentChanged?.invoke()
    }

    fun setExportText(text: String) {
        kotlinExportSection.setText(text)
    }

    fun currentRecordingName(): String = recordingNameField.text.trim()

    private fun createNew() {
        val name = recordingNameField.text.trim().ifBlank {
            TextInputDialog("recording_flow").apply {
                title = "New recording"
                headerText = "Name for this test recording"
            }.showAndWait().orElse("recording_flow")
        }
        recordingNameField.text = name
        val settings = sessionSettings()
        manager.newSession(name, settings.appPackage, settings.appIdPrefix.ifBlank { settings.appPackage })
        manager.stop()
        refreshSteps()
        stateLabel.text = "Created '$name' — set app package in Session settings, then Start"
    }

    private fun startRecording() {
        if (manager.session == null) {
            createNew()
        }
        manager.startRecording()
        startBtn.isDisable = true
        pauseBtn.isDisable = false
        stopBtn.isDisable = false
        refreshSteps()
    }

    private fun pauseRecording() {
        if (manager.state == RecordingRuntimeState.RECORDING) {
            manager.pause()
            pauseBtn.text = "Resume"
        } else if (manager.state == RecordingRuntimeState.PAUSED) {
            manager.resume()
            pauseBtn.text = "Pause"
        }
        refreshSteps()
    }

    private fun stopRecording() {
        manager.stop()
        startBtn.isDisable = false
        pauseBtn.isDisable = true
        pauseBtn.text = "Pause"
        stopBtn.isDisable = true
        refreshSteps()
    }

    private fun saveRecording() {
        val session = manager.session ?: return
        session.name = recordingNameField.text.trim().ifBlank { session.name }
        val path = RecordingFileStore.save(session)
        stateLabel.text = "Saved → $path"
    }

    private fun loadRecording() {
        val chooser = FileChooser().apply {
            title = "Load recording"
            initialDirectory = RecordingFileStore.recordingsDirectory().toFile().takeIf { it.exists() }
            extensionFilters.add(FileChooser.ExtensionFilter("Recording JSON", "*.recording.json", "*.json"))
        }
        val file = chooser.showOpenDialog(stage) ?: return
        val loaded = RecordingFileStore.load(file.toPath())
        manager.loadSession(loaded)
        manager.stop()
        recordingNameField.text = loaded.name
        refreshSteps()
        exportArea.text = onRefreshExport()
    }

    private fun exportKotlin() {
        exportArea.text = onRefreshExport()
    }

    private fun removeSelectedStep() {
        val step = stepsTable.selectionModel.selectedItem ?: return
        manager.removeStep(step.index)
        refreshSteps()
        exportArea.text = onRefreshExport()
    }

    private fun buildStepColumns() {
        stepsTable.columns.setAll(
            TableColumn<RecordedStep, String>("#").apply {
                prefWidth = 40.0
                setCellValueFactory { f -> SimpleStringProperty(f.value.index.toString()) }
            },
            TableColumn<RecordedStep, String>("Action").apply {
                prefWidth = 120.0
                setCellValueFactory { f -> SimpleStringProperty(f.value.action.name) }
            },
            TableColumn<RecordedStep, String>("Element").apply {
                prefWidth = 140.0
                setCellValueFactory { f -> SimpleStringProperty(f.value.elementLabel) }
            },
            TableColumn<RecordedStep, String>("Locator").apply {
                prefWidth = 220.0
                setCellValueFactory { f -> SimpleStringProperty(f.value.locatorSnippet) }
            },
            TableColumn<RecordedStep, String>("Activity").apply {
                prefWidth = 180.0
                setCellValueFactory { f -> SimpleStringProperty(f.value.activity) }
            },
            TableColumn<RecordedStep, String>("Weak?").apply {
                prefWidth = 50.0
                setCellValueFactory { f ->
                    SimpleStringProperty(if (f.value.locatorUnique) "" else "⚠")
                }
            },
        )
    }

    fun applySessionMeta(appPackage: String, appIdPrefix: String) {
        manager.session?.let {
            if (it.appPackage.isBlank()) it.appPackage = appPackage
            if (it.appIdPrefix.isBlank()) it.appIdPrefix = appIdPrefix.ifBlank { appPackage }
        }
    }
}
