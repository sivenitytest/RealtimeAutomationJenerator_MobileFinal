package com.example.locatorexplorer.ui

import com.example.locatorexplorer.capture.ScreenCapture
import com.example.locatorexplorer.capture.ScreenCaptureService
import com.example.locatorexplorer.capture.ScreenshotSource
import com.example.locatorexplorer.config.FeatureFlags
import com.example.locatorexplorer.config.ProjectSettings
import com.example.locatorexplorer.config.ProjectSettingsStore
import com.example.locatorexplorer.config.SessionProfileStore
import com.example.locatorexplorer.config.SessionSettings
import com.example.locatorexplorer.config.UserSettingsStore
import com.example.locatorexplorer.project.ProjectAwareKotlinExporter
import com.example.locatorexplorer.project.ProjectAwareStepBlockBuilder
import com.example.locatorexplorer.project.ProjectAnalyzeEnricher
import com.example.locatorexplorer.project.GradleCompileVerifier
import com.example.locatorexplorer.project.FrameworkUtilsScaffolder
import com.example.locatorexplorer.project.ProjectIndexAnalyzer
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.device.AdbDeviceProbe
import com.example.locatorexplorer.export.SnapshotExporter
import com.example.locatorexplorer.filter.ElementFilter
import com.example.locatorexplorer.filter.FilterCriteria
import com.example.locatorexplorer.locators.LocatorGenerator
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.model.formFieldName
import com.example.locatorexplorer.parse.HierarchyMetrics
import com.example.locatorexplorer.parse.PageSourceParser
import com.example.locatorexplorer.recording.ActionPromptInterpreter
import com.example.locatorexplorer.recording.ActionPromptStepGenerator
import com.example.locatorexplorer.recording.ScrollResourceIdExtractor
import com.example.locatorexplorer.recording.AppiumCodegenValidator
import com.example.locatorexplorer.recording.HierarchyElementResolver
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.FrameworkProfileResolver
import com.example.locatorexplorer.project.automationLogImportFqn
import com.example.locatorexplorer.project.toFrameworkExportProfile
import com.example.locatorexplorer.debug.AgentOperationHandle
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.recording.KotlinPageFileWriter
import com.example.locatorexplorer.recording.KotlinTestFileWriter
import com.example.locatorexplorer.recording.KotlinProjectRefactor
import com.example.locatorexplorer.recording.KotlinContextTrimmer
import com.example.locatorexplorer.recording.KotlinFlowOptimizer
import com.example.locatorexplorer.recording.OptimizerContractFirstSettings
import com.example.locatorexplorer.recording.KotlinOptimizerRefactor
import com.example.locatorexplorer.recording.OptimizerBackend
import com.example.locatorexplorer.recording.RefactorBackendSelector
import com.example.locatorexplorer.recording.KotlinTestCaseGenerator
import com.example.locatorexplorer.recording.KotlinSnippetRewriter
import com.example.locatorexplorer.recording.KotlinAutomationLogGenerator
import com.example.locatorexplorer.replay.ReplayCancellation
import com.example.locatorexplorer.replay.ReplayCancelledException
import com.example.locatorexplorer.recording.KotlinTestExporter
import com.example.locatorexplorer.recording.PromptInterpretation
import com.example.locatorexplorer.recording.RecordedStep
import com.example.locatorexplorer.recording.RecordingFileStore
import com.example.locatorexplorer.recording.RecordingSession
import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.ResolvedElementTarget
import com.example.locatorexplorer.recording.RecordingManager
import com.example.locatorexplorer.recording.RecordingRuntimeState
import com.example.locatorexplorer.session.AppiumSessionManager
import com.example.locatorexplorer.timeline.CaptureStamp
import com.example.locatorexplorer.timeline.CaptureTimeline
import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import javafx.geometry.Insets
import javafx.scene.control.Alert
import javafx.scene.control.ButtonType
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.TitledPane
import javafx.scene.control.SelectionMode
import javafx.scene.control.SplitPane
import javafx.scene.control.Tab
import javafx.scene.control.TabPane
import javafx.scene.control.TableColumn
import javafx.scene.control.TableView
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.TextInputDialog
import javafx.scene.control.ToolBar
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.image.Image
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import javafx.stage.Stage
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.readText
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.io.path.exists

class MainView(private val stage: Stage) : BorderPane() {

    private val log = LoggerFactory.getLogger(MainView::class.java)
    private val executor = Executors.newSingleThreadExecutor()
    private val optimizerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "flow-optimizer").apply { isDaemon = true }
    }
    @Volatile
    private var optimizerFuture: Future<*>? = null
    private val session = AppiumSessionManager()
    private val captureService = ScreenCaptureService()
    private val parser = PageSourceParser()
    private val locatorGenerator = LocatorGenerator()
    private val exporter = SnapshotExporter()
    private val recordingManager = RecordingManager()
    private lateinit var recordingPanel: RecordingPanel
    private lateinit var kotlinExportSection: KotlinExportSection
    private lateinit var projectKotlinSection: KotlinExportSection
    private lateinit var projectFilesWorkspace: ProjectFilesWorkspace
    private lateinit var projectAgentPanel: ProjectAgentPanel
    private lateinit var projectTab: Tab
    private lateinit var actionsPanel: ActionsPanel
    private lateinit var captureElementActions: ElementActionsStrip

    private var replayOnDeviceFuture: Future<*>? = null
    @Volatile
    private var activeReplayCancel: ReplayCancellation? = null
    private var refactorFuture: Future<*>? = null
    private var activeRefactorCancel: AgentOperationHandle? = null

    private var allElements: List<UiElement> = emptyList()
    private var lastCapture: ScreenCapture? = null
    private var exportDir: Path = Path.of(System.getProperty("user.home"), "locator-explorer-snapshots")
    private var currentScreenshotImage: Image? = null
    private var hierarchyMetrics: HierarchyMetrics = HierarchyMetrics(1080, 2400)
    private var suppressSelectionSync = false
    private lateinit var elementTableSelection: ElementTableSelectionBehavior
    private var projectIndex: ProjectKotlinIndex? = null
    private var lastFrameworkResolveNote: String? = null

    private val bootProject = ProjectSettingsStore.load()
    private var customCodegenPrompt: String = bootProject.customCodegenPrompt
    private val projectRootField = TextField(bootProject.frameworkRoot).apply {
        promptText = "/path/to/MyApplication2 (repo or :automation parent)"
    }
    private val geminiApiKeyField = RevealableSecretField(bootProject.geminiApiKey).apply {
        promptText = "Gemini API key (aistudio.google.com/apikey)"
    }
    private val cursorApiKeyField = RevealableSecretField(bootProject.cursorApiKey).apply {
        promptText = "Cursor API key (optional — local file edits via Debug)"
    }
    private val jiraEmailField = TextField(bootProject.jiraEmail).apply {
        promptText = "Atlassian email (JIRA Extract)"
    }
    private val jiraApiTokenField = TextField(bootProject.jiraApiToken).apply {
        promptText = "JIRA API token (id.atlassian.com → API tokens)"
    }
    private val jiraSiteBaseField = TextField(bootProject.jiraSiteBase).apply {
        promptText = "Optional JIRA site (https://yourorg.atlassian.net) for bare keys"
    }
    private val jiraScenarioFieldIdField = TextField(bootProject.jiraTestCaseScenarioFieldId).apply {
        promptText = "Optional: customfield_… for Test Case Scenario if auto-detect fails"
    }
    private val projectIndexStatus = Label("Set project root and click Analyze project to enable reuse-aware Generate Code.")
    private val analyzeProjectBtn = Button("Analyze project")
    private val browseProjectBtn = Button("Browse…")
    private val customizeAiRulesBtn = Button("AI project rules…")

    private val statusLabel = Label("Not connected")
    private val adbDevicesLabel = Label("ADB: checking…")
    private val searchField = TextField().apply { promptText = "Filter by id, text, class, content-desc…" }
    private val clickableOnly = CheckBox("Clickable only")
    private val editableOnly = CheckBox("Editable only")
    private val elementCountLabel = Label("0 elements")

    private val table = TableView<UiElement>().apply {
        selectionModel.selectionMode = SelectionMode.MULTIPLE
        columnResizePolicy = TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN
    }

    private val detailArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        promptText = "Select a row to see locators and attributes"
    }

    private val xmlArea = TextArea().apply {
        isEditable = false
        isWrapText = false
    }

    private val connectBtn = Button("Connect")
    private val disconnectBtn = Button("Disconnect").apply { isDisable = true }
    private val captureBtn = Button("Capture Current Screen").apply { isDisable = true }
    private val saveBtn = Button("Save Snapshot…").apply { isDisable = true }
    private val exportDirBtn = Button("Export folder…")
    private val copyBestBtn = Button("Copy best locator").apply { isDisable = true }

    private val bootSettings = UserSettingsStore.loadOrClasspathDefaults()

    private val appiumUrlField = TextField(bootSettings.appiumUrl)
    private val udidCombo = ComboBox<String>().apply {
        isEditable = true
        value = bootSettings.udid
        promptText = "adb serial — pick from list after Refresh devices"
    }
    private val deviceNameField = TextField(bootSettings.deviceName)
    private val appPackageField = TextField(bootSettings.appPackage)
    private val appActivityField = TextField(bootSettings.appActivity)
    private val appIdPrefixField = TextField(bootSettings.appIdPrefix)
    private val attachOnlyCheck = CheckBox("Attach only (do not launch activity)").apply {
        isSelected = bootSettings.attachOnly
    }
    private val saveSettingsBtn = Button("Save settings")
    private val settingsSourceLabel = Label()
    private var suppressSessionProfileSwitch = false
    private val sessionProfileCombo = ComboBox<String>().apply {
        isEditable = true
        items.setAll(UserSettingsStore.loadProfileNames())
        value = UserSettingsStore.loadActiveProfileName()
    }
    private val newSessionProfileBtn = Button("New profile…")
    private val deleteSessionProfileBtn = Button("Delete profile")

    private val settingsInputs: List<javafx.scene.control.Control> = listOf(
        appiumUrlField,
        udidCombo,
        deviceNameField,
        appPackageField,
        appActivityField,
        appIdPrefixField,
        attachOnlyCheck,
    )

    private val capturePlaceholder = Label(
        """
        No device screenshot yet.

        1. Connect
        2. On the phone/emulator, open the screen you want
        3. Click Capture Current Screen

        Then click elements in the list or on the screenshot to highlight bounds (still image, not live video).
        """.trimIndent(),
    ).apply { style = "-fx-text-fill: gray;" }

    private val captureInspectorBar = CaptureScreenshotInspectorBar()
    private val screenshotPane = ScreenshotElementPane(
        onElementPicked = { element -> selectElementFromScreenshot(element) },
        onTapByElement = { element -> tapElementFromScreenshot(element) },
        onCoordinateGesture = { gesture -> performCoordinateGestureOnDevice(gesture) },
    )

    private val captureStack = StackPane(capturePlaceholder, screenshotPane).apply {
        StackPane.setAlignment(capturePlaceholder, javafx.geometry.Pos.CENTER)
        StackPane.setAlignment(screenshotPane, javafx.geometry.Pos.CENTER)
        screenshotPane.prefWidthProperty().bind(widthProperty())
        screenshotPane.prefHeightProperty().bind(heightProperty())
        minWidth = 280.0
        minHeight = 320.0
    }

    private val captureTimeline = CaptureTimeline()
    private val captureTimelineBar = CaptureTimelineBar()

    private val captureSide = BorderPane().apply {
        top = captureInspectorBar
        center = captureStack
        bottom = VBox(
            4.0,
            Label("Session timeline — each Capture adds a stamp; scrub to review earlier screens (in-memory).")
                .apply { style = "-fx-text-fill: #555; -fx-font-size: 11px;" },
            captureTimelineBar,
        ).apply {
            BorderPane.setMargin(this, Insets(8.0, 0.0, 0.0, 0.0))
        }
        minHeight = 320.0
    }

    private lateinit var mainTabs: TabPane
    private lateinit var captureTab: Tab
    private lateinit var actionsTab: Tab
    private lateinit var recordingTab: Tab

    private fun activeKotlinSection(): KotlinExportSection =
        if (::mainTabs.isInitialized && mainTabs.selectionModel.selectedItem == projectTab) {
            projectKotlinSection
        } else {
            kotlinExportSection
        }

    init {
        padding = Insets(8.0)
        buildTableColumns()
        wireActions()
        wireCaptureTimeline()
        wireCaptureInspectorBar()
        refreshTable()
        refreshAdbDevices()
        updateSettingsSourceLabel()

        appPackageField.textProperty().addListener { _, old, new ->
            if (appIdPrefixField.text.isBlank() || appIdPrefixField.text == old) {
                appIdPrefixField.text = new
            }
        }

        saveSettingsBtn.setOnAction { saveSessionSettings() }
        sessionProfileCombo.setOnAction { if (!suppressSessionProfileSwitch) switchSessionProfile() }
        newSessionProfileBtn.setOnAction { createSessionProfile() }
        deleteSessionProfileBtn.setOnAction { deleteSessionProfile() }

        val profileRow = HBox(8.0, newSessionProfileBtn, deleteSessionProfileBtn)

        val settingsContent = VBox(
            6.0,
            labeledRow("Session profile", sessionProfileCombo),
            profileRow,
            labeledRow("Appium URL", appiumUrlField),
            labeledRow("Device udid", udidCombo),
            labeledRow("Device name", deviceNameField),
            labeledRow("App package", appPackageField),
            labeledRow("App activity", appActivityField),
            labeledRow("App id prefix", appIdPrefixField),
            attachOnlyCheck,
            HBox(8.0, saveSettingsBtn, settingsSourceLabel),
        )
        val settingsPane = TitledPane("Session settings (used on Connect)", settingsContent).apply {
            isExpanded = true
        }

        analyzeProjectBtn.setOnAction { analyzeProjectFramework() }
        browseProjectBtn.setOnAction { chooseProjectRoot() }
        customizeAiRulesBtn.setOnAction { openCodegenRulesEditor() }
        val saveProjectBtn = Button("Save project settings").apply {
            setOnAction { saveProjectSettings() }
        }
        val apiKeysExpandBtn = Button("+").apply {
            minWidth = 28.0
            tooltip = javafx.scene.control.Tooltip("Show API keys and JIRA credentials")
        }
        val apiKeysDetailBox = VBox(
            6.0,
            labeledRow("Gemini API key", geminiApiKeyField),
            labeledRow("Cursor API key", cursorApiKeyField),
            labeledRow("JIRA email", jiraEmailField),
            labeledRow("JIRA API token", jiraApiTokenField),
            labeledRow("JIRA site (optional)", jiraSiteBaseField),
            labeledRow("JIRA Test Case Scenario field", jiraScenarioFieldIdField),
        ).apply {
            isVisible = false
            isManaged = false
        }
        apiKeysExpandBtn.setOnAction {
            val show = !apiKeysDetailBox.isVisible
            apiKeysDetailBox.isVisible = show
            apiKeysDetailBox.isManaged = show
            apiKeysExpandBtn.text = if (show) "−" else "+"
        }
        val projectContent = VBox(
            6.0,
            labeledRow("Project root", projectRootField),
            HBox(4.0, apiKeysExpandBtn),
            apiKeysDetailBox,
            HBox(8.0, browseProjectBtn, analyzeProjectBtn, customizeAiRulesBtn, saveProjectBtn),
            projectIndexStatus.apply { isWrapText = true },
        )
        val projectPane = TitledPane("Project / framework code (reuse)", projectContent).apply {
            isExpanded = false
        }

        val toolbar = ToolBar(connectBtn, disconnectBtn, captureBtn, saveBtn, exportDirBtn, copyBestBtn)
        val filterRow = HBox(8.0, Label("Search:"), searchField, clickableOnly, editableOnly, elementCountLabel).apply {
            HBox.setHgrow(searchField, Priority.ALWAYS)
        }

        captureElementActions = ElementActionsStrip()

        kotlinExportSection = KotlinExportSection(
            onRefresh = { exportRecording(projectAware = false) },
            onGenerate = {
                exportRecording(projectAware = activeKotlinSection().useProjectCodeCheck.isSelected)
            },
            onSave = { saveKotlinDraft(it) },
            onDebug = { openDebugAgent(projectFileMode = false) },
        )
        kotlinExportSection.onIndexPreview = { openProjectIndexPreview() }
        projectKotlinSection = KotlinExportSection(
            onRefresh = { reloadOpenProjectFileContent() },
            onGenerate = {
                exportRecording(projectAware = activeKotlinSection().useProjectCodeCheck.isSelected)
            },
            onSave = { saveOpenProjectFileFromEditor() },
            onDebug = { openDebugAgent(projectFileMode = true) },
            panelTitle = "Project files — editor",
            fileEditorMode = true,
        )
        wireKotlinExportSection(kotlinExportSection)
        wireKotlinExportSection(projectKotlinSection)
        projectAgentPanel = ProjectAgentPanel()
        projectFilesWorkspace = ProjectFilesWorkspace(projectKotlinSection, projectAgentPanel)
        wireProjectAgentPanel()
        projectFilesWorkspace.projectRootProvider = { projectRootField.text.trim() }
        projectFilesWorkspace.onProjectRootChosen = { chosen ->
            projectRootField.text = chosen.toString()
            saveProjectSettings()
        }
        syncCodegenFieldDefaults(kotlinExportSection)
        syncCodegenFieldDefaults(projectKotlinSection)

        val detailVBox = VBox(8.0, captureElementActions, Label("Detail"), detailArea).apply {
            VBox.setVgrow(detailArea, Priority.ALWAYS)
            minWidth = 200.0
        }

        val tableVBox = VBox(
            8.0,
            Label("Elements — click rows; Shift+click for range; Cmd/Ctrl+click for multiple"),
            table,
        ).apply {
            VBox.setVgrow(table, Priority.ALWAYS)
            minWidth = 220.0
        }

        val actionsAndCodeColumn = SplitPane(detailVBox, kotlinExportSection).apply {
            setDividerPositions(0.48)
        }

        val elementsColumn = SplitPane(tableVBox, actionsAndCodeColumn).apply {
            setDividerPositions(0.38)
        }

        val captureSplit = SplitPane(captureSide, elementsColumn).apply {
            setDividerPositions(0.34)
            minHeight = 420.0
            heightProperty().addListener { _, _, _ ->
                javafx.application.Platform.runLater { refreshScreenshotFit() }
            }
        }

        captureTab = Tab("Capture", captureSplit).apply { isClosable = false }

        actionsPanel = ActionsPanel()
        wireActionHandlers()

        recordingPanel = RecordingPanel(
            stage,
            recordingManager,
            onRefreshExport = { exportRecording(projectAware = false) },
            sessionSettings = { readSettingsFromUi() },
            kotlinExportSection = kotlinExportSection,
        )
        recordingPanel.onStateChanged = { syncActionsContext() }
        recordingPanel.onSessionContentChanged = { restoreKotlinDraftFromSession() }

        recordingTab = Tab("Recording", recordingPanel).apply { isClosable = false }
        actionsTab = Tab("Actions", actionsPanel).apply { isClosable = false }

        projectTab = Tab("Project", projectFilesWorkspace).apply { isClosable = false }
        mainTabs = TabPane(
            captureTab,
            actionsTab,
            recordingTab,
            projectTab,
            Tab("Page source XML", xmlArea).apply { isClosable = false },
        )
        mainTabs.selectionModel.selectedItemProperty().addListener { _, _, tab ->
            if (tab == projectTab) {
                projectFilesWorkspace.refreshRootFromSettings()
                syncCodegenFieldsBetweenEditors()
            }
        }
        projectFilesWorkspace.refreshRootFromSettings()
        syncActionsContext()

        val refreshDevicesBtn = Button("Refresh devices").apply { setOnAction { refreshAdbDevices() } }
        val deviceRow = HBox(8.0, adbDevicesLabel, refreshDevicesBtn)

        val captureDeviceSearchDetailBox = VBox(6.0, deviceRow, filterRow).apply {
            isVisible = false
            isManaged = false
        }
        val captureDeviceSearchExpandBtn = Button("+").apply {
            minWidth = 28.0
            tooltip = javafx.scene.control.Tooltip("Show ADB devices and element search")
            setOnAction {
                val show = !captureDeviceSearchDetailBox.isVisible
                captureDeviceSearchDetailBox.isVisible = show
                captureDeviceSearchDetailBox.isManaged = show
                text = if (show) "−" else "+"
            }
        }
        val captureDeviceSearchRow = HBox(4.0, captureDeviceSearchExpandBtn, captureDeviceSearchDetailBox).apply {
            HBox.setHgrow(captureDeviceSearchDetailBox, Priority.ALWAYS)
        }

        val hintLabel = Label(
            "Connect alone does not load the UI tree or screenshot — use Capture Current Screen after navigating on device.",
        ).apply { style = "-fx-text-fill: #555;" }

        top = VBox(8.0, toolbar, settingsPane, projectPane, captureDeviceSearchRow, hintLabel, statusLabel)
        center = mainTabs
    }

    fun shutdown() {
        optimizerFuture?.cancel(true)
        optimizerExecutor.shutdownNow()
        executor.shutdownNow()
        session.disconnect()
    }

    private fun buildTableColumns() {
        table.columns.setAll(
            column("Label", 140.0) { it.displayLabel() },
            column("resource-id", 200.0) { it.resourceId },
            column("text", 120.0) { it.text },
            column("hint", 100.0) { it.hint },
            column("content-desc", 120.0) { it.contentDesc },
            column("class", 160.0) { it.className.substringAfterLast('.') },
            column("click", 50.0) { if (it.clickable) "✓" else "" },
            column("Best locator", 280.0) { it.bestLocator()?.snippet.orEmpty() },
        )
        table.selectionModel.selectedItemProperty().addListener { _, _, _ ->
            if (suppressSelectionSync) return@addListener
            onCaptureTableSelectionChanged()
        }
        table.selectionModel.selectedItems.addListener(
            javafx.collections.ListChangeListener {
                if (suppressSelectionSync) return@ListChangeListener
                onCaptureTableSelectionChanged()
            },
        )
        elementTableSelection = ElementTableSelectionBehavior(table).also { it.install() }
    }

    private fun column(title: String, prefWidth: Double, value: (UiElement) -> String): TableColumn<UiElement, String> =
        TableColumn<UiElement, String>(title).apply {
            this.prefWidth = prefWidth
            setCellValueFactory { features -> SimpleStringProperty(value(features.value)) }
        }

    private fun wireActions() {
        connectBtn.setOnAction { connect() }
        disconnectBtn.setOnAction { disconnect() }
        captureBtn.setOnAction { capture() }
        saveBtn.setOnAction { saveSnapshot() }
        exportDirBtn.setOnAction { chooseExportDir() }
        copyBestBtn.setOnAction { copyBestLocator() }

        val refreshFilter = { refreshTable() }
        searchField.textProperty().addListener { _, _, _ -> refreshFilter() }
        clickableOnly.selectedProperty().addListener { _, _, _ -> refreshFilter() }
        editableOnly.selectedProperty().addListener { _, _, _ -> refreshFilter() }
    }

    private fun connect() {
        val settings = readSettingsFromUi()
        if (settings.udid.isBlank()) {
            showError("Device required", "Choose a Device udid (Refresh devices, then pick your phone serial).")
            return
        }
        setBusy(true, "Connecting to Appium on ${settings.udid}…")
        executor.submit {
            try {
                session.connect(settings)
                Platform.runLater {
                    val s = session.connectedSettings()
                    statusLabel.text =
                        "Connected to udid ${s?.udid} package ${s?.appPackage} — session ${session.sessionId()}. " +
                        "Navigate on that device, then Capture."
                    setSessionSettingsEditable(false)
                    connectBtn.isDisable = true
                    disconnectBtn.isDisable = false
                    captureBtn.isDisable = false
                    refreshAdbDevices()
                }
            } catch (e: Exception) {
                log.error("Connect failed", e)
                Platform.runLater { showError("Connect failed", e.message ?: e.toString()) }
            } finally {
                Platform.runLater { setBusy(false, null) }
            }
        }
    }

    private fun disconnect() {
        executor.submit {
            session.disconnect()
            Platform.runLater {
                statusLabel.text = "Disconnected — change Session settings if needed, then Connect"
                setSessionSettingsEditable(true)
                connectBtn.isDisable = false
                disconnectBtn.isDisable = true
                captureBtn.isDisable = true
                saveBtn.isDisable = true
                resetCaptureViewAfterTimelineClear()
                captureTimeline.clear()
                refreshTimelineBar()
            }
        }
    }

    private fun capture() {
        setBusy(true, "Capturing page source…")
        executor.submit {
            try {
                val udid = session.connectedSettings()?.udid.orEmpty()
                val capture = session.withDriverResult {
                    captureService.capture(it, udid, includeScreenshot = true)
                }
                val parsed = locatorGenerator.enrich(parser.parse(capture.pageSourceXml))
                Platform.runLater {
                    captureTimeline.addStamp(capture, parsed)
                    val stamp = captureTimeline.selectedStamp()!!
                    applyStampToUi(stamp)
                    refreshTimelineBar()
                    val time = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
                        .format(capture.capturedAt)
                    val shotTag = when (capture.screenshotSource) {
                        ScreenshotSource.APPIUM -> " · screenshot:Appium"
                        ScreenshotSource.ADB -> " · screenshot:adb"
                        ScreenshotSource.NONE -> " · screenshot:MISSING"
                    }
                    val baseStatus =
                        "Captured at $time — ${capture.currentPackage ?: "?"} / ${capture.currentActivity ?: "?"} — " +
                        "${parsed.size} nodes$shotTag · timeline ${captureTimeline.size()}"
                    statusLabel.text = if (parsed.isEmpty() && capture.pageSourceXml.isNotBlank()) {
                        "$baseStatus (parser got 0 nodes — check Page source XML tab; try Capture again)"
                    } else {
                        baseStatus
                    }
                    mainTabs.selectionModel.select(captureTab)
                }
            } catch (e: Exception) {
                log.error("Capture failed", e)
                Platform.runLater { showError("Capture failed", e.message ?: e.toString()) }
            } finally {
                Platform.runLater { setBusy(false, null) }
            }
        }
    }

    private fun wireCaptureTimeline() {
        captureTimelineBar.onIndexSelected = { index -> showStampAtIndex(index) }
        captureTimelineBar.onClearRequested = { confirmClearTimeline() }
        captureTimelineBar.onRenameRequested = { index -> renameTimelineStamp(index) }
    }

    private fun wireCaptureInspectorBar() {
        captureInspectorBar.onModeChanged = { mode ->
            screenshotPane.interactionMode = mode
        }
        captureInspectorBar.onShowHandlesChanged = { show ->
            screenshotPane.setShowElementHandles(show)
        }
        captureInspectorBar.onDownloadScreenshot = { downloadCurrentScreenshotPng() }
    }

    private fun applyStampToUi(stamp: CaptureStamp) {
        allElements = stamp.elements
        lastCapture = stamp.capture
        xmlArea.text = stamp.capture.pageSourceXml
        hierarchyMetrics = HierarchyMetrics.fromPageSource(stamp.capture.pageSourceXml)
            ?: HierarchyMetrics.inferFromElements(stamp.elements)
        refreshTable()
        table.selectionModel.clearSelection()
        screenshotPane.highlightElement(null)
        detailArea.clear()
        copyBestBtn.isDisable = true
        applyScreenshotFromCapture(stamp.capture)
        screenshotPane.setHitTargets(allElements)
        syncActionsContext()
        saveBtn.isDisable = false
    }

    private fun showStampAtIndex(index: Int) {
        val stamp = captureTimeline.select(index) ?: return
        applyStampToUi(stamp)
        refreshTimelineBar()
        statusLabel.text = "Timeline: ${stamp.label} (${index + 1}/${captureTimeline.size()})"
    }

    private fun refreshTimelineBar() {
        val stamps = captureTimeline.stamps()
        val idx = captureTimeline.selectedIndex()
        if (stamps.isEmpty()) {
            captureTimelineBar.bindStamps(emptyList(), 0)
            return
        }
        val safeIdx = idx.coerceIn(0, stamps.lastIndex)
        captureTimelineBar.bindStamps(stamps, safeIdx)
    }

    private fun renameTimelineStamp(index: Int) {
        val stamp = captureTimeline.stamps().getOrNull(index) ?: return
        val newLabel = TextInputDialog(stamp.label).apply {
            title = "Rename capture stamp"
            headerText = "Label shown on the session timeline scrubber"
            contentText = "Name:"
        }.showAndWait().orElse(null)?.trim() ?: return
        captureTimeline.rename(index, newLabel)
        refreshTimelineBar()
    }

    private fun confirmClearTimeline() {
        if (captureTimeline.size() == 0) return
        val alert = Alert(Alert.AlertType.CONFIRMATION).apply {
            title = "Clear session timeline"
            headerText = "Remove all ${captureTimeline.size()} capture stamp(s)?"
            contentText = "In-memory only — does not delete exported snapshot files."
            buttonTypes.setAll(ButtonType.CANCEL, ButtonType.OK)
        }
        val result = alert.showAndWait()
        if (result.orElse(ButtonType.CANCEL) != ButtonType.OK) return
        captureTimeline.clear()
        resetCaptureViewAfterTimelineClear()
        refreshTimelineBar()
        statusLabel.text = "Session timeline cleared"
    }

    private fun resetCaptureViewAfterTimelineClear() {
        allElements = emptyList()
        lastCapture = null
        currentScreenshotImage = null
        xmlArea.clear()
        refreshTable()
        table.selectionModel.clearSelection()
        detailArea.clear()
        copyBestBtn.isDisable = true
        saveBtn.isDisable = true
        screenshotPane.highlightElement(null)
        screenshotPane.setHitTargets(emptyList())
        screenshotPane.setScreenshot(null, hierarchyMetrics)
        showCapturePlaceholder(
            """
            Session timeline cleared.

            Connect and Capture Current Screen to add stamps.
            """.trimIndent(),
        )
        syncActionsContext()
    }

    private fun saveSnapshot() {
        val capture = lastCapture ?: return
        val dialog = TextInputDialog("Screen")
        dialog.title = "Save snapshot"
        dialog.headerText = "Label for this screen (used in export file names)"
        dialog.contentText = "Screen name:"
        val label = dialog.showAndWait().orElse(null)?.trim() ?: return

        executor.submit {
            try {
                val result = exporter.export(exportDir, label, capture, allElements)
                Platform.runLater {
                    statusLabel.text = "Exported ${result.baseName} → ${exportDir.toAbsolutePath()}"
                }
            } catch (e: Exception) {
                Platform.runLater { showError("Export failed", e.message ?: e.toString()) }
            }
        }
    }

    private fun chooseExportDir() {
        val chooser = DirectoryChooser().apply {
            title = "Snapshot export folder"
            initialDirectory = exportDir.toFile().takeIf { it.exists() }
        }
        val dir = chooser.showDialog(stage) ?: return
        exportDir = dir.toPath()
        statusLabel.text = "Export folder: ${exportDir.toAbsolutePath()}"
    }

    private fun copyBestLocator() {
        val el = table.selectionModel.selectedItem ?: return
        val snippet = el.bestLocator()?.snippet ?: return
        val clip = ClipboardContent().apply {
            putString(
                buildString {
                    appendLine("import io.appium.java_client.AppiumBy")
                    appendLine("import org.openqa.selenium.By")
                    appendLine()
                    append("private val locator: By = $snippet")
                },
            )
        }
        Clipboard.getSystemClipboard().setContent(clip)
        statusLabel.text = "Copied best locator to clipboard"
    }

    private fun applyScreenshotFromCapture(capture: ScreenCapture) {
        val png = capture.screenshotPng
        if (png == null || png.isEmpty()) {
            currentScreenshotImage = null
            screenshotPane.setScreenshot(null, hierarchyMetrics)
            showCapturePlaceholder(
                """
                Screenshot missing (tried Appium + adb).

                Elements and XML were captured. To test adb on your machine:
                  adb -s ${session.connectedSettings()?.udid ?: "<udid>"} exec-out screencap -p > /tmp/screen.png
                """.trimIndent(),
            )
            return
        }
        val image = try {
            ScreenshotImageLoader.fromPng(png)
        } catch (e: Exception) {
            log.error("Screenshot decode failed", e)
            screenshotPane.setScreenshot(null, hierarchyMetrics)
            showCapturePlaceholder(
                "Screenshot decode failed (${png.size} bytes): ${e.message}",
            )
            return
        }
        currentScreenshotImage = image
        capturePlaceholder.isVisible = false
        capturePlaceholder.toBack()
        screenshotPane.toFront()
        screenshotPane.setScreenshot(image, hierarchyMetrics)
        javafx.application.Platform.runLater {
            screenshotPane.requestLayout()
            captureStack.requestLayout()
            selectedElementHighlightFromTable()
        }
    }

    private fun showCapturePlaceholder(message: String) {
        capturePlaceholder.text = message
        capturePlaceholder.isVisible = true
        capturePlaceholder.toFront()
    }

    private fun refreshScreenshotFit() {
        val image = currentScreenshotImage ?: return
        screenshotPane.setScreenshot(image, hierarchyMetrics)
        screenshotPane.requestLayout()
        selectedElementHighlightFromTable()
    }

    private fun onCaptureTableSelectionChanged() {
        val focused = table.selectionModel.selectedItem
        val all = currentSelectedElementsFromTable()
        copyBestBtn.isDisable = focused == null
        detailArea.text = when {
            all.size > 1 -> buildString {
                appendLine("${all.size} elements selected (Shift+click range — actions apply to all)")
                appendLine()
                all.forEachIndexed { index, el ->
                    appendLine("${index + 1}. ${el.displayLabel()}")
                    appendLine("   ${el.bestLocator()?.snippet?.substringBefore(" //").orEmpty()}")
                }
            }.trimEnd()
            focused != null -> formatDetail(focused)
            else -> ""
        }
        screenshotPane.highlightElement(focused)
        syncActionsContext()
    }

    private fun selectedElementHighlightFromTable() {
        val selected = table.selectionModel.selectedItem
        if (selected != null) {
            screenshotPane.highlightElement(selected)
        }
    }

    private fun selectElementFromScreenshot(element: UiElement) {
        suppressSelectionSync = true
        val row = table.items.find { it.nodePath == element.nodePath }
        if (row != null) {
            elementTableSelection.selectSingle(row)
            table.scrollTo(row)
        } else {
            table.selectionModel.clearSelection()
            statusLabel.text =
                "Selected on screenshot: ${element.displayLabel()} (hidden by filter — clear Search/filters to see in table)"
        }
        screenshotPane.highlightElement(element)
        copyBestBtn.isDisable = element.suggestedLocators.isEmpty()
        detailArea.text = formatDetail(element)
        suppressSelectionSync = false
        syncActionsContext(elementOverride = element)
    }

    private fun refreshTable() {
        val criteria = FilterCriteria(
            query = searchField.text.orEmpty(),
            clickableOnly = clickableOnly.isSelected,
            editableOnly = editableOnly.isSelected,
        )
        val filtered = ElementFilter.apply(allElements, criteria)
        table.items.setAll(filtered)
        elementCountLabel.text = "${filtered.size} / ${allElements.size} elements"
    }

    private fun formatDetail(el: UiElement): String = buildString {
        appendLine("nodePath: ${el.nodePath}")
        appendLine("bounds: ${el.bounds}")
        appendLine("package: ${el.packageName}")
        appendLine("resource-id: ${el.resourceId.ifBlank { "—" }}")
        if (el.resourceId.isBlank() && el.nearestResourceId.isNotBlank()) {
            appendLine("ancestor resource-id: ${el.nearestResourceId}")
        }
        appendLine("text: ${el.text.ifBlank { "—" }}")
        appendLine("hint: ${el.hint.ifBlank { "—" }}")
        appendLine("content-desc: ${el.contentDesc.ifBlank { "—" }}")
        appendLine("flags: clickable=${el.clickable} enabled=${el.enabled} focused=${el.focused} scrollable=${el.scrollable}")
        appendLine()
        appendLine("Suggested locators (ranked):")
        el.suggestedLocators.forEach { c ->
            appendLine("  [${c.strategy}] unique=${c.unique}")
            appendLine("  ${c.snippet}")
            appendLine()
        }
    }

    private fun setBusy(busy: Boolean, message: String?) {
        connectBtn.isDisable = busy || session.isConnected
        captureBtn.isDisable = busy || !session.isConnected
        if (message != null) statusLabel.text = message
    }

    private fun labeledRow(label: String, node: javafx.scene.Node): HBox =
        HBox(8.0, Label("$label:").apply { minWidth = 110.0 }, node).also {
            HBox.setHgrow(node, Priority.ALWAYS)
            if (node is TextField) {
                node.prefWidth = 400.0
            }
            if (node is RevealableSecretField) {
                node.prefWidth = 400.0
            }
            if (node is ComboBox<*>) {
                node.prefWidth = 400.0
            }
        }

    private fun selectedUdid(): String =
        udidCombo.editor.text.trim().ifBlank { udidCombo.selectionModel.selectedItem.orEmpty() }

    private fun selectedSessionProfileName(): String =
        sessionProfileCombo.editor.text.trim().ifBlank {
            sessionProfileCombo.selectionModel.selectedItem?.trim().orEmpty()
        }.ifBlank { SessionProfileStore.DEFAULT_PROFILE }

    private fun applySessionSettingsToUi(settings: SessionSettings) {
        appiumUrlField.text = settings.appiumUrl
        suppressSessionProfileSwitch = true
        udidCombo.value = settings.udid
        udidCombo.editor.text = settings.udid
        suppressSessionProfileSwitch = false
        deviceNameField.text = settings.deviceName
        appPackageField.text = settings.appPackage
        appActivityField.text = settings.appActivity
        appIdPrefixField.text = settings.appIdPrefix
        attachOnlyCheck.isSelected = settings.attachOnly
    }

    private fun switchSessionProfile() {
        if (session.isConnected) {
            showError("Disconnect first", "Disconnect before switching session profile.")
            suppressSessionProfileSwitch = true
            sessionProfileCombo.value = UserSettingsStore.loadActiveProfileName()
            suppressSessionProfileSwitch = false
            return
        }
        val name = selectedSessionProfileName()
        val settings = UserSettingsStore.loadSessionProfile(name)
        if (settings == null) {
            statusLabel.text = "Profile '$name' not saved yet — edit fields and Save settings"
            UserSettingsStore.activateSessionProfile(name)
            refreshSessionProfileList(name)
            return
        }
        applySessionSettingsToUi(settings)
        UserSettingsStore.activateSessionProfile(name)
        refreshAdbDevices()
        statusLabel.text = "Active session profile: $name"
    }

    private fun refreshSessionProfileList(selectName: String? = null) {
        val names = UserSettingsStore.loadProfileNames()
        suppressSessionProfileSwitch = true
        sessionProfileCombo.items.setAll(names)
        val pick = selectName?.takeIf { it in names } ?: UserSettingsStore.loadActiveProfileName()
        sessionProfileCombo.value = pick
        sessionProfileCombo.editor.text = pick
        suppressSessionProfileSwitch = false
    }

    private fun createSessionProfile() {
        if (session.isConnected) {
            showError("Disconnect first", "Disconnect before creating a session profile.")
            return
        }
        val dialog = javafx.scene.control.TextInputDialog("Emulator")
        dialog.title = "New session profile"
        dialog.headerText = null
        dialog.contentText = "Profile name (e.g. Real device, Emulator):"
        val name = dialog.showAndWait().orElse(null)?.trim().orEmpty()
        if (name.isBlank()) return
        UserSettingsStore.saveSessionProfile(name, readSettingsFromUi(), setActive = true)
        refreshSessionProfileList(name)
        updateSettingsSourceLabel()
        statusLabel.text = "Saved profile '$name' (active on Connect)"
    }

    private fun deleteSessionProfile() {
        if (session.isConnected) {
            showError("Disconnect first", "Disconnect before deleting a session profile.")
            return
        }
        val name = selectedSessionProfileName()
        if (!UserSettingsStore.deleteSessionProfile(name)) {
            showError("Delete profile", "Cannot delete '$name' (need at least one profile).")
            return
        }
        refreshSessionProfileList()
        UserSettingsStore.loadSessionProfile(UserSettingsStore.loadActiveProfileName())?.let {
            applySessionSettingsToUi(it)
        }
        updateSettingsSourceLabel()
        statusLabel.text = "Deleted profile '$name'"
    }

    private fun readSettingsFromUi(): SessionSettings {
        val pkg = appPackageField.text.trim()
        return SessionSettings(
            appiumUrl = appiumUrlField.text.trim(),
            udid = selectedUdid(),
            deviceName = deviceNameField.text.trim(),
            appPackage = pkg,
            appActivity = appActivityField.text.trim(),
            appIdPrefix = appIdPrefixField.text.trim().ifBlank { pkg },
            attachOnly = attachOnlyCheck.isSelected,
        )
    }

    private fun setSessionSettingsEditable(editable: Boolean) {
        settingsInputs.forEach { it.isDisable = !editable }
        saveSettingsBtn.isDisable = !editable
        udidCombo.isDisable = !editable
        sessionProfileCombo.isDisable = !editable
        newSessionProfileBtn.isDisable = !editable
        deleteSessionProfileBtn.isDisable = !editable
    }

    private fun saveSessionSettings() {
        val name = selectedSessionProfileName()
        val settings = readSettingsFromUi()
        UserSettingsStore.saveSessionProfile(name, settings, setActive = true)
        refreshSessionProfileList(name)
        saveProjectSettings()
        updateSettingsSourceLabel()
        statusLabel.text = "Saved profile '$name' → ${UserSettingsStore.settingsFilePath()}"
    }

    private fun saveProjectSettings() {
        val settings = readSettingsFromUi()
        val project = ProjectSettings(
            frameworkRoot = projectRootField.text.trim(),
            geminiApiKey = geminiApiKeyField.text.trim(),
            cursorApiKey = cursorApiKeyField.text.trim(),
            jiraEmail = jiraEmailField.text.trim(),
            jiraApiToken = jiraApiTokenField.text.trim(),
            jiraSiteBase = jiraSiteBaseField.text.trim(),
            jiraTestCaseScenarioFieldId = jiraScenarioFieldIdField.text.trim(),
            customCodegenPrompt = customCodegenPrompt,
        )
        ProjectSettingsStore.save(project, settings, sessionProfileName = selectedSessionProfileName())
        statusLabel.text = "Saved project settings (root, API keys, AI rules)"
        if (::projectFilesWorkspace.isInitialized) {
            projectFilesWorkspace.refreshRootFromSettings()
        }
        scheduleBackgroundAnalyzeIfNeeded()
    }

    private fun scheduleBackgroundAnalyzeIfNeeded() {
        val root = projectRootField.text.trim()
        if (root.isBlank()) return
        val path = runCatching { Path.of(root) }.getOrNull() ?: return
        if (!path.exists()) return
        val indexedPath = projectIndex?.layout?.projectRoot?.toAbsolutePath()?.normalize()
        if (indexedPath == path.toAbsolutePath().normalize()) return
        projectIndexStatus.text = "Indexing project root…"
        executor.submit {
            runCatching { ProjectIndexAnalyzer.analyze(path) }
                .onSuccess { index ->
                    Platform.runLater {
                        projectIndex = index
                        projectIndexStatus.text = index.summaryLines().joinToString(" · ")
                        applyDefaultPagesDirectory(index)
                    }
                }
                .onFailure { e ->
                    log.warn("Background project analyze failed", e)
                    Platform.runLater {
                        projectIndexStatus.text = "Auto-index failed: ${e.message}"
                    }
                }
        }
    }

    private fun currentCodegenRules(): String = customCodegenPrompt.trim()

    private fun openCodegenRulesEditor() {
        ProjectCodegenPromptDialog(
            owner = stage,
            initialText = customCodegenPrompt,
            onSave = { saved ->
                customCodegenPrompt = saved
                saveProjectSettings()
                statusLabel.text = "AI project rules saved"
            },
        ).showAndWait()
    }

    private fun wireProjectAgentPanel() {
        projectAgentPanel.bind(
            ProjectAgentPanel.Binding(
                projectRoot = {
                    val text = projectRootField.text.trim()
                    text.takeIf { it.isNotBlank() }?.let { Path.of(it) }
                },
                geminiApiKey = { geminiApiKeyField.text },
                cursorApiKey = { cursorApiKeyField.text },
                customCodegenRules = { currentCodegenRules() },
                frameworkProfile = { resolveFramework() },
                projectIndex = { projectIndex },
                openFileRelativePath = { projectFilesWorkspace.openFileRelativePath() },
                editorText = { projectKotlinSection.currentText() },
                selectedEditorText = { projectKotlinSection.selectedKotlinText() },
                onApplyKotlinToEditor = { snippet -> applyProjectAgentKotlin(snippet) },
                onPreviewProjectFile = { rel, content ->
                    projectFilesWorkspace.previewProposedFile(rel, content)
                },
                onWriteProjectFile = { rel, content ->
                    projectFilesWorkspace.writeProjectFile(rel, content)
                },
                ownerWindow = { stage },
            ),
        )
    }

    private fun applyProjectAgentKotlin(snippet: String) {
        val editor = projectKotlinSection
        val selected = editor.selectedKotlinText().trim()
        val framework = resolveFramework()
        val validated = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = selected.ifBlank { snippet },
            generated = snippet,
            framework = framework,
            index = projectIndex,
            userHint = "",
        )
        val code = validated.code
        if (selected.isNotBlank()) {
            editor.replaceSelectionWith(
                code,
                "Applied Agent code${if (validated.autoFixed) " (validated)" else ""}",
            )
        } else {
            val caret = editor.textArea.selection.start
            val full = editor.currentText()
            val insert = if (caret in 0..full.length) {
                full.substring(0, caret) + code.trim() + "\n" + full.substring(caret)
            } else {
                full.trimEnd() + "\n" + code.trim() + "\n"
            }
            editor.setTextFromProgram(insert, "Inserted Agent code")
        }
    }

    private fun openDebugAgent(projectFileMode: Boolean) {
        val root = projectRootField.text.trim()
        if (root.isBlank()) {
            showError("Project root required", "Set Project root under Project / framework, then open Debug.")
            return
        }
        val path = Path.of(root)
        if (!path.exists()) {
            showError("Invalid project root", root)
            return
        }
        val framework = resolveFramework()
        val editor = if (projectFileMode) projectKotlinSection else kotlinExportSection
        DebugAgentDialog(
            owner = stage,
            projectRoot = path,
            geminiApiKey = geminiApiKeyField.text.trim(),
            cursorApiKey = cursorApiKeyField.text.trim(),
            kotlinCode = { editor.currentText() },
            stepsSummary = { buildStepsSummaryForAgent() },
            projectIndexSummary = { projectIndex?.summaryLines()?.joinToString("\n").orEmpty() },
            customCodegenRules = currentCodegenRules(),
            projectRefactorContext = {
                projectIndex?.let { idx ->
                    val snippet = editor.selectedKotlinText().ifBlank {
                        editor.currentText().lineSequence().firstOrNull { it.contains("WaitUtils") }.orEmpty()
                    }
                    val tail = KotlinContextTrimmer.fileContextForRewrite(editor.currentText(), snippet, 5000)
                    com.example.locatorexplorer.project.ProjectRefactorContextBuilder.buildForDebugChat(
                        index = idx,
                        framework = framework,
                        snippet = snippet,
                        editorTail = tail,
                    )
                }.orEmpty()
            },
            projectFileMode = projectFileMode,
            openFileRelativePath = {
                if (projectFileMode) projectFilesWorkspace.openFileRelativePath() else null
            },
            onPreviewProjectFile = { rel, content ->
                if (projectFileMode) projectFilesWorkspace.previewProposedFile(rel, content)
            },
            onWriteProjectFile = { rel, content ->
                if (projectFileMode) projectFilesWorkspace.writeProjectFile(rel, content) else "Project mode only"
            },
            onApplyKotlinToEditor = { snippet ->
                if (projectFileMode) {
                    applyProjectAgentKotlin(snippet)
                    statusLabel.text = "Applied Debug fix to project editor"
                } else {
                    val selected = kotlinExportSection.selectedKotlinText().trim()
                    val validated = AppiumCodegenValidator.validateAndRepair(
                        originalSnippet = selected.ifBlank { snippet },
                        generated = snippet,
                        framework = framework,
                        index = projectIndex,
                        userHint = "",
                    )
                    val code = validated.code
                    if (selected.isNotBlank()) {
                        kotlinExportSection.replaceSelectionWith(
                            code,
                            "Applied Debug fix${if (validated.autoFixed) " (validated)" else ""}",
                        )
                    } else {
                        kotlinExportSection.setTextFromProgram(
                            kotlinExportSection.currentText().trimEnd() + "\n" + code.trim() + "\n",
                        )
                    }
                    recordingManager.session?.let { it.savedKotlinDraft = kotlinExportSection.currentText() }
                    statusLabel.text = "Applied Debug agent Kotlin to editor"
                }
            },
            onGeminiKeyCommitted = { key ->
                geminiApiKeyField.text = key
                saveProjectSettings()
            },
            onCursorKeyCommitted = { key ->
                cursorApiKeyField.text = key
                saveProjectSettings()
            },
        ).show()
    }

    private fun buildStepsSummaryForAgent(): String {
        val session = recordingManager.session ?: return ""
        return session.steps.joinToString("\n") { step ->
            "#${step.index} ${step.action} ${step.elementLabel} ${step.locatorSnippet.take(80)}"
        }
    }

    private fun chooseProjectRoot() {
        val chooser = DirectoryChooser().apply {
            title = "Framework / repo root"
            initialDirectory = projectRootField.text.trim().takeIf { it.isNotBlank() }
                ?.let { Path.of(it).toFile().takeIf { f -> f.exists() } }
        }
        val dir = chooser.showDialog(stage) ?: return
        projectRootField.text = dir.toPath().toAbsolutePath().toString()
        scheduleBackgroundAnalyzeIfNeeded()
    }

    private fun openFlowOptimizer(
        selected: String,
        hint: String,
        editorSection: KotlinExportSection,
        llmOnly: Boolean = false,
    ) {
        val index = projectIndex
        if (index == null) {
            showError(
                "Optimizer",
                "Project index required — set project root and click Analyze project.",
            )
            return
        }
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKeyField.text)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKeyField.text)
        val projectRoot = projectRootField.text.trim().takeIf { it.isNotBlank() }?.let {
            runCatching { Path.of(it) }.getOrNull()
        }
        val framework = resolveFramework()
        val full = editorSection.currentText()
        val selectionSnapshot = selected

        val planPreview = KotlinFlowOptimizer.buildDeterministicPlan(selectionSnapshot, index)
        val recordingLabel = recordingPanel.currentRecordingName().ifBlank {
            recordingManager.session?.name.orEmpty()
        }
        val defaultTestClass = defaultOptimizerTestClassName(recordingLabel)
        KotlinTestFileWriter.defaultTestsDirectory(index)?.toString()?.let {
            if (editorSection.testDirectoryField.text.isBlank()) {
                editorSection.setDefaultTestDirectory(it)
            }
        }
        if (editorSection.testNameField.text.isBlank()) {
            editorSection.testNameField.text = defaultTestClass
        }
        val dialog = FlowOptimizerDialog(
            owner = stage,
            initialTestClassName = editorSection.testNameField.text.trim().ifBlank { defaultTestClass },
            initialTestDirectory = editorSection.testDirectoryField.text.trim(),
            windowTitle = if (llmOnly) "Flow Optimizer (LLM)" else "Flow Optimizer (POM)",
            llmOnly = llmOnly,
        )
        var optimizerCancel = AgentOperationHandle()

        dialog.showAndRun(
            initialHint = hint,
            initialPlanPreview = planPreview,
            onCancelOptimize = {
                optimizerCancel.cancel()
                optimizerFuture?.cancel(true)
                Platform.runLater {
                    dialog.notifyCancelled()
                    editorSection.setOptimizerBusy(false)
                }
            },
            runOptimize = { runHint, backend, onStatus, onComplete, onError ->
                val preflightError = if (!llmOnly && OptimizerContractFirstSettings.ENABLED) {
                    null
                } else {
                    when (backend) {
                        OptimizerBackend.GEMINI -> {
                            if (geminiKey.isBlank()) "Gemini API key required in Project settings." else null
                        }
                        OptimizerBackend.CURSOR -> when {
                            cursorKey.isBlank() -> "Cursor API key required in Project settings."
                            projectRoot == null || !projectRoot.toFile().isDirectory ->
                                "Project root required for Cursor Optimizer — set under Project settings."
                            else -> null
                        }
                    }
                }
                if (preflightError != null) {
                    Platform.runLater { onError(IllegalStateException(preflightError)) }
                } else {
                optimizerCancel = AgentOperationHandle()
                val op = optimizerCancel
                editorSection.setOptimizerBusy(true)
                optimizerFuture = optimizerExecutor.submit {
                    try {
                        val result = if (llmOnly) {
                            KotlinFlowOptimizer.optimizeWithModel(
                                selectedFlow = selectionSnapshot,
                                fullKotlinFile = full,
                                framework = framework,
                                projectIndex = index,
                                backend = backend,
                                geminiApiKey = geminiKey,
                                cursorApiKey = cursorKey,
                                projectRoot = projectRoot,
                                userHint = runHint,
                                customCodegenRules = currentCodegenRules(),
                                testClassName = editorSection.testNameField.text.trim().ifBlank { defaultTestClass },
                                recordingLabel = recordingLabel,
                                progress = GeminiTieredChat.Progress { msg ->
                                    Platform.runLater { onStatus(msg) }
                                },
                                isCancelled = op::isCancelled,
                            )
                        } else {
                            KotlinFlowOptimizer.optimize(
                                selectedFlow = selectionSnapshot,
                                fullKotlinFile = full,
                                framework = framework,
                                projectIndex = index,
                                backend = backend,
                                geminiApiKey = geminiKey,
                                cursorApiKey = cursorKey,
                                projectRoot = projectRoot,
                                userHint = runHint,
                                customCodegenRules = currentCodegenRules(),
                                testClassName = editorSection.testNameField.text.trim().ifBlank { defaultTestClass },
                                recordingLabel = recordingLabel,
                                progress = GeminiTieredChat.Progress { msg ->
                                    Platform.runLater { onStatus(msg) }
                                },
                                isCancelled = op::isCancelled,
                            )
                        }
                        Platform.runLater {
                            editorSection.setOptimizerBusy(false)
                            onComplete(result)
                        }
                    } catch (e: CancellationException) {
                        Platform.runLater {
                            editorSection.setOptimizerBusy(false)
                            dialog.notifyCancelled()
                        }
                    } catch (e: Exception) {
                        Platform.runLater {
                            editorSection.setOptimizerBusy(false)
                            onError(e)
                        }
                    }
                }
                }
            },
            onApplyTest = { optimized ->
                applyOptimizedTestToEditor(editorSection, selectionSnapshot, optimized)
            },
            onAddPages = { pages ->
                val dir = editorSection.pageDirectoryField.text.trim()
                if (dir.isBlank()) {
                    showError("Optimizer", "Set Page path in the editor panel before Add page(s).")
                    return@showAndRun
                }
                pages.forEach { (className, source) ->
                    saveGeneratedKotlinPage(dir, className, source)
                }
                statusLabel.text = "Optimizer: saving ${pages.size} page file(s)…"
            },
            onAddTestToProject = { testName, source ->
                editorSection.testNameField.text = testName
                saveGeneratedKotlinTest(
                    editorSection.testDirectoryField.text.trim().ifBlank {
                        KotlinTestFileWriter.defaultTestsDirectory(index)?.toString().orEmpty()
                    },
                    testName,
                    source,
                )
            },
            testDirectoryProvider = { editorSection.testDirectoryField.text.trim() },
            runGenerateLogs = { currentTest, currentPages, onComplete, onError ->
                if (index.automationLogImportFqn(framework) == null) {
                    Platform.runLater {
                        onError(
                            IllegalStateException(
                                "Could not resolve AutomationLog — add utils/AutomationLog.kt and Analyze project.",
                            ),
                        )
                    }
                } else {
                    executor.submit {
                        try {
                            val batch = KotlinAutomationLogGenerator.generateForOptimizer(
                                optimizedTest = currentTest,
                                pages = currentPages,
                                projectIndex = index,
                                framework = framework,
                            )
                            Platform.runLater {
                                onComplete(
                                    batch.optimizedTest,
                                    batch.pages,
                                    batch.stepsAdded,
                                    batch.warnings,
                                )
                            }
                        } catch (e: Exception) {
                            Platform.runLater { onError(e) }
                        }
                    }
                }
            },
            runRefactor = { instructions, currentTest, currentPages, backend, onStatus, onComplete, onError ->
                val preflightError = when (backend) {
                    OptimizerBackend.GEMINI -> {
                        if (geminiKey.isBlank()) "Gemini API key required in Project settings." else null
                    }
                    OptimizerBackend.CURSOR -> when {
                        cursorKey.isBlank() -> "Cursor API key required in Project settings."
                        projectRoot == null || !projectRoot.toFile().isDirectory ->
                            "Project root required for Cursor refactor — set under Project settings."
                        else -> null
                    }
                }
                if (preflightError != null) {
                    Platform.runLater { onError(IllegalStateException(preflightError)) }
                } else {
                    optimizerCancel = AgentOperationHandle()
                    val op = optimizerCancel
                    editorSection.setOptimizerBusy(true)
                    optimizerFuture = optimizerExecutor.submit {
                        try {
                            val result = KotlinOptimizerRefactor.refactor(
                                userInstructions = instructions,
                                currentOptimizedTest = currentTest,
                                currentPages = currentPages,
                                originalRecordedSelection = selectionSnapshot,
                                fullKotlinFile = full,
                                framework = framework,
                                projectIndex = index,
                                backend = backend,
                                geminiApiKey = geminiKey,
                                cursorApiKey = cursorKey,
                                projectRoot = projectRoot,
                                customCodegenRules = currentCodegenRules(),
                                testClassName = editorSection.testNameField.text.trim().ifBlank { defaultTestClass },
                                progress = GeminiTieredChat.Progress { msg ->
                                    Platform.runLater { onStatus(msg) }
                                },
                                isCancelled = op::isCancelled,
                            )
                            Platform.runLater {
                                editorSection.setOptimizerBusy(false)
                                onComplete(result)
                            }
                        } catch (e: CancellationException) {
                            Platform.runLater {
                                editorSection.setOptimizerBusy(false)
                                dialog.notifyCancelled()
                            }
                        } catch (e: Exception) {
                            Platform.runLater {
                                editorSection.setOptimizerBusy(false)
                                onError(e)
                            }
                        }
                    }
                }
            },
        )
    }

    private fun defaultOptimizerTestClassName(recordingLabel: String): String {
        val base = recordingLabel.trim()
            .replace(Regex("""[^\w]+"""), "_")
            .trim('_')
            .ifBlank { "RecordedFlow" }
        return base.split('_').joinToString("") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        } + "Test"
    }

    private fun applyOptimizedTestToEditor(
        editorSection: KotlinExportSection,
        originalSelection: String,
        optimized: String,
    ) {
        val looksLikeFullClass = optimized.contains("package ") && optimized.contains("class ")
        if (looksLikeFullClass) {
            if (!editorSection.confirmReplaceIfNeeded("Replace editor with optimized test class?")) {
                return
            }
            editorSection.setTextFromProgram(
                optimized,
                "Optimizer applied (full test class)",
            )
        } else {
            editorSection.replaceSelectionWith(optimized, "Optimizer applied")
        }
        if (editorSection.surface == KotlinExportSection.EditorSurface.RECORDING_DRAFT) {
            recordingManager.session?.let { it.savedKotlinDraft = editorSection.currentText() }
        }
        statusLabel.text = if (editorSection.surface == KotlinExportSection.EditorSurface.PROJECT_FILE) {
            "Optimized test applied — Save file to write to disk"
        } else {
            "Optimized test applied to editor"
        }
    }

    private fun openProjectIndexPreview() {
        val index = projectIndex
        if (index == null) {
            showError(
                "Index preview",
                "No project index — set project root, save settings, and click Analyze project.",
            )
            return
        }
        ProjectIndexPreviewDialog(owner = stage, index = index).show()
    }

    private fun analyzeProjectFramework() {
        val root = projectRootField.text.trim()
        if (root.isBlank()) {
            showError("Project root required", "Choose the repo or parent folder that contains :automation.")
            return
        }
        val path = Path.of(root)
        if (!path.exists()) {
            showError("Invalid path", "Directory does not exist: $root")
            return
        }
        UserSettingsStore.saveMerged(readSettingsFromUi(), projectFrameworkRoot = root)
        analyzeProjectBtn.isDisable = true
        projectIndexStatus.text = "Analyzing…"
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKeyField.text)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKeyField.text)
        val rules = currentCodegenRules()
        executor.submit {
            try {
                var index = ProjectIndexAnalyzer.analyze(path)
                if (RefactorBackendSelector.useCursor(cursorKey, geminiKey) || geminiKey.isNotBlank()) {
                    Platform.runLater {
                        projectIndexStatus.text = if (RefactorBackendSelector.useCursor(cursorKey, geminiKey)) {
                            "Analyzing + Cursor framework map…"
                        } else {
                            "Analyzing + Gemini framework map…"
                        }
                    }
                    index = ProjectAnalyzeEnricher.enrich(
                        index = index,
                        projectRoot = path,
                        cursorApiKey = cursorKey,
                        geminiApiKey = geminiKey,
                        customCodegenRules = rules,
                        progress = geminiCodegenProgress(),
                    )
                }
                val frameworkProfile = index.toFrameworkExportProfile()
                val scaffold = FrameworkUtilsScaffolder.scaffoldMissing(path, index, frameworkProfile)
                var scaffoldNote = ""
                if (scaffold.created.isNotEmpty()) {
                    index = ProjectIndexAnalyzer.analyze(path)
                    scaffoldNote =
                        " · scaffolded ${scaffold.created.joinToString { it.fileName.toString() }}"
                }
                if (scaffold.warnings.isNotEmpty()) {
                    log.warn("Utils scaffold: {}", scaffold.warnings.joinToString())
                }
                Platform.runLater {
                    projectIndex = index
                    projectIndexStatus.text = index.summaryLines().joinToString(" · ")
                    applyDefaultPagesDirectory(index)
                    statusLabel.text =
                        "Project indexed: ${index.kotlinFileCount} files, ${index.locatorFields.size} locators, ${index.methods.size} methods" +
                            if (index.aiNotes.isNotBlank()) " · AI map (${index.aiBackend})" else "" +
                            scaffoldNote
                }
            } catch (e: Exception) {
                log.error("Project analyze failed", e)
                Platform.runLater {
                    projectIndexStatus.text = "Analyze failed: ${e.message}"
                    showError("Analyze failed", e.message ?: e.toString())
                }
            } finally {
                Platform.runLater { analyzeProjectBtn.isDisable = false }
            }
        }
    }

    private fun updateSettingsSourceLabel() {
        val path = UserSettingsStore.settingsFilePath()
        settingsSourceLabel.text = if (path.exists()) {
            "Using saved settings: $path"
        } else {
            "Defaults from project config.properties until you Save settings"
        }
    }

    private fun refreshAdbDevices() {
        executor.submit {
            val devices = AdbDeviceProbe.listDevices()
            val configured = selectedUdid()
            val text = when {
                devices.isEmpty() ->
                    "ADB: no devices — start an emulator or connect USB; ensure platform-tools on PATH"
                else -> {
                    val lines = devices.joinToString("  |  ") { d ->
                        val marker = if (d.serial == configured) "★" else "○"
                        val extras = listOfNotNull(d.model, d.product).joinToString("/")
                        "$marker ${d.serial} (${d.state}${if (extras.isNotEmpty()) ", $extras" else ""})"
                    }
                    val match = devices.any { it.serial == configured && it.state == "device" }
                    val hint = if (!match && configured.isNotBlank()) {
                        " — selected udid '$configured' not online; pick another device in Session settings"
                    } else {
                        ""
                    }
                    "ADB: $lines$hint"
                }
            }
            val serials = devices.map { it.serial }
            Platform.runLater {
                adbDevicesLabel.text = text
                if (session.isConnected.not()) {
                    udidCombo.items.setAll(serials)
                    if (configured.isNotBlank() && configured in serials) {
                        udidCombo.value = configured
                    }
                }
            }
        }
    }

    private fun showError(title: String, message: String) {
        Alert(Alert.AlertType.ERROR).apply {
            headerText = title
            contentText = message
            showAndWait()
        }
        statusLabel.text = title
    }

    private fun wireActionHandlers() {
        wireElementActionHandlers(actionsPanel)
        wireElementActionHandlers(captureElementActions)

        actionsPanel.onWaitActivity = { recordWaitActivityStep() }
        actionsPanel.onRefreshCapture = { capture() }
        actionsPanel.onOpenRecording = { mainTabs.selectionModel.select(recordingTab) }
    }

    private fun wireElementActionHandlers(target: ActionsPanel) {
        target.bindPrimaryHandlers(
            onTapOnDevice = { tapSelectedElementOnDevice() },
            onRecordClick = { recordElementStep(RecordedActionType.CLICK) },
            onSendKeys = { recordSendKeysStep() },
            onScrollDown = { recordElementStep(RecordedActionType.SCROLL_DOWN) },
            onScrollUp = { recordElementStep(RecordedActionType.SCROLL_UP) },
        )
        wireRecordingMenuHandlers(target.actionHandlers)
    }

    private fun wireElementActionHandlers(target: ElementActionsStrip) {
        target.bindPrimaryHandlers(
            onTapOnDevice = { tapSelectedElementOnDevice() },
            onRecordClick = { recordElementStep(RecordedActionType.CLICK) },
            onSendKeys = { recordSendKeysStep() },
            onScrollDown = { recordElementStep(RecordedActionType.SCROLL_DOWN) },
            onScrollUp = { recordElementStep(RecordedActionType.SCROLL_UP) },
        )
        wireRecordingMenuHandlers(target.actionHandlers)
        if (target is ElementActionsStrip) {
            target.onApplyPrompt = { recordFromPrompt(it) }
            target.onAddStep = { addStepFromActionPrompt(it) }
        }
    }

    private fun addStepFromActionPrompt(prompt: String) {
        if (prompt.isBlank()) {
            statusLabel.text = "Enter Action prompt instructions first"
            return
        }
        val index = projectIndex
        if (index == null) {
            showError(
                "Add Step",
                "Click Analyze project (Project settings) so Add Step can reuse pages, helpers, and locators.",
            )
            return
        }
        val element = currentSelectedElement() ?: captureElementActions.selectedElement()
        val userLocators = selectedLocatorsForElement()
        val resolved = element?.let {
            com.example.locatorexplorer.recording.LocatorSelectionResolver.resolve(it, userLocators)
        }
        val framework = resolveFramework()
        val settings = readSettingsFromUi()
        val locatorExprs = if (resolved != null) {
            val synthetic = RecordedStep(
                index = 1,
                action = RecordedActionType.CLICK,
                locatorSnippet = resolved.primarySnippet,
                locatorFallbackSnippets = resolved.fallbackSnippets,
                userLocatorsPinned = userLocators.isNotEmpty(),
                locatorUnique = resolved.unique,
            )
            com.example.locatorexplorer.recording.LocatorFallbackCodegen.normalizedExprs(
                synthetic,
                settings.appIdPrefix,
                settings.appPackage,
                framework,
            )
        } else {
            emptyList()
        }
        val elementContext = element?.let { el ->
            ActionPromptStepGenerator.ElementContext(
                label = el.displayLabel(),
                primaryLocator = resolved?.primarySnippet.orEmpty(),
                fallbackLocators = resolved?.fallbackSnippets.orEmpty(),
                locatorUnique = resolved?.unique ?: true,
                locatorExprs = locatorExprs,
                userLocatorsPinned = userLocators.isNotEmpty(),
            )
        }
        val geminiKey = geminiApiKeyField.text
        val cursorKey = cursorApiKeyField.text
        val rootText = projectRootField.text.trim()
        val projectRoot = rootText.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        val editorKotlin = kotlinExportSection.currentText()
        val stepIndex = ActionPromptStepGenerator.nextStepIndex(
            editorKotlin,
            recordingManager.session?.steps?.size ?: 0,
        )
        statusLabel.text = "Add Step: generating with project context…"
        kotlinExportSection.textArea.isDisable = true
        executor.submit {
            try {
                val result = ActionPromptStepGenerator.generate(
                    instruction = prompt,
                    element = elementContext,
                    framework = framework,
                    index = index,
                    editorKotlin = editorKotlin,
                    geminiApiKey = geminiKey,
                    cursorApiKey = cursorKey,
                    projectRoot = projectRoot,
                    customCodegenRules = currentCodegenRules(),
                    progress = geminiCodegenProgress(),
                    stepIndex = stepIndex,
                    elementForInterpret = element,
                )
                val commentLabel = elementContext?.label?.takeIf { it.isNotBlank() }
                    ?: "AI step"
                val stepComment = "// Step $stepIndex: $commentLabel"
                Platform.runLater {
                    kotlinExportSection.textArea.isDisable = false
                    refreshCaptureElementActionsContext()
                    kotlinExportSection.insertAgentStepAtCaret(stepComment, result.block)
                    recordingManager.session?.savedKotlinDraft = kotlinExportSection.currentText()
                    val warn = result.warnings.firstOrNull()?.let { " · $it" }.orEmpty()
                    statusLabel.text = "Add Step inserted (${result.source} · ${result.modelUsed})$warn"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    kotlinExportSection.textArea.isDisable = false
                    refreshCaptureElementActionsContext()
                    showError("Add Step", e.message ?: e.toString())
                    statusLabel.text = "Add Step failed"
                }
            }
        }
    }

    private fun refreshCaptureElementActionsContext() {
        captureElementActions.updateContext(
            allElements,
            currentSelectedElement(),
            recordingManager.state,
            recordingManager.session?.steps?.size ?: 0,
            session.isConnected,
        )
    }

    private fun wireRecordingMenuHandlers(handlers: RecordingActionMenus.Handlers) {
        handlers.onAssertVisible = { recordElementStep(RecordedActionType.ASSERT_DISPLAYED) }
        handlers.onAssertEnabled = { recordElementStep(RecordedActionType.ASSERT_ENABLED) }
        handlers.onAssertTextContains = { recordAssertTextStep(RecordedActionType.ASSERT_TEXT_CONTAINS) }
        handlers.onAssertTextEquals = { recordAssertTextStep(RecordedActionType.ASSERT_TEXT_EQUALS) }
        handlers.onAssertNotVisible = { recordElementStep(RecordedActionType.ASSERT_NOT_VISIBLE) }
        handlers.onAssertCount = { recordAssertCountStep() }
        handlers.onLongPress = { recordElementStep(RecordedActionType.LONG_PRESS) }
        handlers.onClear = { recordElementStep(RecordedActionType.CLEAR) }
        handlers.onWaitClickable = { recordElementStep(RecordedActionType.WAIT_CLICKABLE) }
        handlers.onScrollToResourceId = { recordScrollToResourceIdStep() }
        handlers.onTapIfPresent = { recordElementStep(RecordedActionType.TAP_IF_PRESENT) }
        handlers.onFindElement = { recordElementStep(RecordedActionType.FIND_ELEMENT) }
        handlers.onScrollDownUntilVisible = { recordElementStep(RecordedActionType.SCROLL_DOWN) }
        handlers.onScrollUpUntilVisible = { recordElementStep(RecordedActionType.SCROLL_UP) }
        handlers.onSwipeUpUntilVisible = { recordElementStep(RecordedActionType.SWIPE_UP_UNTIL_VISIBLE) }
        handlers.onSwipeDownUntilVisible = { recordElementStep(RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE) }
        handlers.onPressBack = { recordScreenStep(RecordedActionType.PRESS_BACK) }
        handlers.onHideKeyboard = { recordScreenStep(RecordedActionType.HIDE_KEYBOARD) }
    }

    private fun syncActionsContext(
        switchToActionsTab: Boolean = false,
        elementOverride: UiElement? = null,
    ) {
        val tableSelection = if (elementOverride != null) {
            listOf(elementOverride)
        } else {
            currentSelectedElementsFromTable()
        }
        val el = elementOverride ?: tableSelection.firstOrNull() ?: currentSelectedElement()
        val (activity, pkg) = foregroundContext()
        val stepCount = recordingManager.session?.steps?.size ?: 0
        val state = recordingManager.state
        actionsPanel.updateContext(
            element = el,
            activity = activity,
            packageName = pkg,
            recordingState = state,
            stepCount = stepCount,
            deviceConnected = session.isConnected,
            multiSelectCount = tableSelection.size.coerceAtLeast(if (el != null) 1 else 0),
        )
        captureElementActions.updateContext(
            tableSelection,
            el,
            state,
            stepCount,
            deviceConnected = session.isConnected,
        )
        if (switchToActionsTab && el != null) {
            mainTabs.selectionModel.select(actionsTab)
        }
    }

    /** Table multi-select (Capture → Elements); falls back to screenshot / Actions tab. */
    private fun currentSelectedElementsFromTable(): List<UiElement> =
        table.selectionModel.selectedItems
            .filterNotNull()
            .distinctBy { it.nodePath }

    private fun currentSelectedElement(): UiElement? =
        table.selectionModel.selectedItem
            ?: captureElementActions.selectedElement()
            ?: actionsPanel.selectedElement()

    private fun syncRecordingSessionMeta() {
        val settings = readSettingsFromUi()
        recordingPanel.applySessionMeta(settings.appPackage, settings.appIdPrefix)
    }

    private fun foregroundContext(): Pair<String?, String?> =
        lastCapture?.currentActivity to (lastCapture?.currentPackage ?: readSettingsFromUi().appPackage)

    private fun selectedLocatorsForElement(): List<com.example.locatorexplorer.model.LocatorCandidate> {
        val picked = captureElementActions.selectedLocatorCandidates()
            .ifEmpty { actionsPanel.selectedLocatorCandidates() }
        return picked
    }

    private fun tapSelectedElementOnDevice() {
        val element = currentSelectedElement()
        if (element == null) {
            showError("Select element", "Select a row in Elements or tap the screenshot highlight.")
            return
        }
        tapElementOnDevice(element, selectedLocatorsForElement())
    }

    private fun tapElementFromScreenshot(element: UiElement) {
        tapElementOnDevice(element, element.suggestedLocators.take(3).ifEmpty {
            listOfNotNull(element.bestLocator())
        })
    }

    private fun tapElementOnDevice(
        element: UiElement,
        locators: List<com.example.locatorexplorer.model.LocatorCandidate>,
    ) {
        if (!session.isConnected) {
            showError("Not connected", "Connect to Appium, capture the screen, then select an element.")
            return
        }
        setBusy(true, "Tapping ${element.displayLabel()} on device…")
        executor.submit {
            try {
                val result = session.withDriverResult { driver ->
                    com.example.locatorexplorer.device.AppiumElementActions.tap(driver, element, locators)
                }
                Thread.sleep(450)
                Platform.runLater {
                    statusLabel.text = "Tapped on device (${result.method}) — refreshing capture…"
                    capture()
                }
            } catch (e: Exception) {
                log.error("Tap on device failed", e)
                Platform.runLater {
                    showError("Tap failed", e.message ?: e.toString())
                    setBusy(false, null)
                }
            }
        }
    }

    private fun performCoordinateGestureOnDevice(gesture: com.example.locatorexplorer.device.AppiumCoordinateActions.Gesture) {
        if (!session.isConnected) {
            showError("Not connected", "Connect to Appium and capture a screen first.")
            return
        }
        val label = when (gesture.kind) {
            com.example.locatorexplorer.device.AppiumCoordinateActions.Gesture.Kind.TAP ->
                "Tapping (${gesture.startX}, ${gesture.startY})…"
            com.example.locatorexplorer.device.AppiumCoordinateActions.Gesture.Kind.SWIPE ->
                "Swiping (${gesture.startX},${gesture.startY})→(${gesture.endX},${gesture.endY})…"
        }
        setBusy(true, label)
        executor.submit {
            try {
                session.withDriver { driver ->
                    com.example.locatorexplorer.device.AppiumCoordinateActions.perform(driver, gesture)
                }
                Thread.sleep(450)
                Platform.runLater {
                    statusLabel.text = "$label done — refreshing capture…"
                    capture()
                }
            } catch (e: Exception) {
                log.error("Coordinate gesture failed", e)
                Platform.runLater {
                    showError("Gesture failed", e.message ?: e.toString())
                    setBusy(false, null)
                }
            }
        }
    }

    private fun downloadCurrentScreenshotPng() {
        val png = lastCapture?.screenshotPng
        if (png == null || png.isEmpty()) {
            showError("No screenshot", "Capture Current Screen first (image is required for download).")
            return
        }
        val chooser = javafx.stage.FileChooser().apply {
            title = "Download screenshot"
            initialFileName = "capture-${System.currentTimeMillis()}.png"
            extensionFilters.add(javafx.stage.FileChooser.ExtensionFilter("PNG image", "*.png"))
        }
        val window = scene?.window
        val file = chooser.showSaveDialog(window) ?: return
        try {
            java.nio.file.Files.write(file.toPath(), png)
            statusLabel.text = "Saved screenshot: ${file.absolutePath}"
        } catch (e: Exception) {
            showError("Save failed", e.message ?: e.toString())
        }
    }

    private fun recordElementStep(
        action: RecordedActionType,
        textValue: String = "",
        expectedValue: String = "",
        targetElement: UiElement? = null,
    ) {
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        val targets = when {
            targetElement != null -> listOf(targetElement)
            else -> currentSelectedElementsFromTable().ifEmpty {
                currentSelectedElement()?.let { listOf(it) }.orEmpty()
            }
        }
        if (targets.isEmpty()) {
            showError("Select element", "Select one or more rows in Elements (Shift+click for range).")
            return
        }
        val (activity, pkg) = foregroundContext()
        val userLocators = selectedLocatorsForElement()
        targets.forEachIndexed { index, element ->
            commitRecordedElementStep(
                recordingManager.buildStepFromElement(
                    action,
                    element,
                    activity,
                    pkg,
                    textValue = textValue,
                    expectedValue = expectedValue,
                    userLocators = if (index == 0) userLocators else emptyList(),
                ),
                forceAppend = index > 0,
                notifyCompletion = targets.size == 1 && index == targets.lastIndex,
            )
        }
        if (targets.size > 1) {
            afterStepRecorded("Recorded ${action.name} on ${targets.size} elements")
        }
    }

    private fun commitRecordedElementStep(
        builtStep: RecordedStep,
        forceAppend: Boolean = false,
        notifyCompletion: Boolean = true,
    ) {
        val session = recordingManager.session ?: return
        val plan = if (forceAppend) StepMutationPlan.Append else kotlinExportSection.planStepMutation()
        val stepIndex = resolveStepIndex(plan, session.steps.size)
        val step = builtStep.copy(index = stepIndex)
        when (plan) {
            is StepMutationPlan.Replace -> recordingManager.replaceStep(plan.stepIndex, step)
            is StepMutationPlan.InsertAfter -> recordingManager.insertStepAfter(plan.stepIndex, step)
            StepMutationPlan.Append -> recordingManager.addStep(step)
        }
        if (shouldUseProjectAwareStepCodegen()) {
            generateAndApplyStepBlockAsync(step, notifyCompletion)
        } else {
            applyStepToKotlinEditor(step)
            if (notifyCompletion) {
                afterStepRecorded("Recorded ${step.action.name} step #${step.index}")
            }
        }
    }

    private fun shouldUseProjectAwareStepCodegen(): Boolean =
        projectIndex != null || projectRootField.text.trim().isNotBlank()

    private fun generateAndApplyStepBlockAsync(step: RecordedStep, notifyCompletion: Boolean = true) {
        val session = recordingManager.session ?: return
        val framework = resolveFramework()
        val apiKey = geminiApiKeyField.text.trim().ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
        val editorContext = kotlinExportSection.currentText()
        statusLabel.text = "Generating step with project context…"
        executor.submit {
            val result = ProjectAwareStepBlockBuilder.build(
                step = step,
                session = session,
                framework = framework,
                index = projectIndex,
                geminiApiKey = apiKey,
                editorContext = editorContext,
                customCodegenRules = currentCodegenRules(),
            )
            Platform.runLater {
                applyStepToKotlinEditor(step, result.block, result.imports)
                if (notifyCompletion) {
                    afterStepRecorded(
                        "Recorded ${step.action.name} step #${step.index} (${result.source})",
                    )
                }
            }
        }
    }

    private fun resolveStepIndex(plan: StepMutationPlan, currentSize: Int): Int = when (plan) {
        is StepMutationPlan.Replace -> plan.stepIndex
        is StepMutationPlan.InsertAfter -> plan.stepIndex + 1
        StepMutationPlan.Append -> currentSize + 1
    }

    private fun applyStepToKotlinEditor(
        step: RecordedStep,
        blockOverride: String? = null,
        importsOverride: Set<String> = emptySet(),
    ) {
        val session = recordingManager.session ?: return
        val framework = resolveFramework()
        val built = if (blockOverride == null) {
            val index = projectIndex
            if (index != null) {
                ProjectAwareStepBlockBuilder.build(
                    step = step,
                    session = session,
                    framework = framework,
                    index = index,
                    geminiApiKey = "",
                    editorContext = kotlinExportSection.currentText(),
                    customCodegenRules = currentCodegenRules(),
                )
            } else {
                null
            }
        } else {
            null
        }
        val block = blockOverride ?: built?.block ?: KotlinTestExporter.stepBlock(
            step,
            session.appIdPrefix,
            session.appPackage,
            framework,
        )
        val imports = importsOverride.ifEmpty { built?.imports.orEmpty() }
        val editorEmpty = kotlinExportSection.currentText().isBlank()
        if (editorEmpty && !kotlinExportSection.isDirty()) {
            kotlinExportSection.setTextFromProgram(
                exportRecording(projectAware = kotlinExportSection.useProjectCodeCheck.isSelected),
            )
            return
        }

        // stepBlock already includes `// Step N:` — do not add a second comment line
        kotlinExportSection.insertOrReplaceRecordedStep(stepComment = "", block = block, imports = imports)
        session.savedKotlinDraft = kotlinExportSection.currentText()
    }

    private fun recordScreenStep(action: RecordedActionType) {
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        val (activity, pkg) = foregroundContext()
        commitRecordedElementStep(
            recordingManager.buildScreenStep(
                action,
                activity,
                pkg,
                screenLabel = when (action) {
                    RecordedActionType.PRESS_BACK -> "Press Back"
                    RecordedActionType.HIDE_KEYBOARD -> "Hide keyboard"
                    else -> action.name
                },
            ),
        )
    }

    private fun recordScrollToResourceIdStep() {
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        val targets = currentSelectedElementsFromTable().ifEmpty {
            currentSelectedElement()?.let { listOf(it) }.orEmpty()
        }
        if (targets.isEmpty()) {
            showError("Select element", "Select a row in Elements or tap the screenshot.")
            return
        }
        val (activity, pkg) = foregroundContext()
        targets.forEachIndexed { index, element ->
            val userLocators = if (index == 0) selectedLocatorsForElement() else emptyList()
            val resolved = com.example.locatorexplorer.recording.LocatorSelectionResolver.resolve(
                element,
                userLocators,
            )
            val snippets = buildList {
                resolved?.primarySnippet?.takeIf { it.isNotBlank() }?.let { add(it) }
                addAll(resolved?.fallbackSnippets.orEmpty())
            }
            if (snippets.isEmpty() && element.bestLocator() == null) {
                showError(
                    "Scroll to resource-id",
                    "No locator for ${element.displayLabel()} — capture the screen or pick locators.",
                )
                return@forEachIndexed
            }
            val shortId = ScrollResourceIdExtractor.shortIdFromElement(element, snippets)
            val step = recordingManager.buildStepFromElement(
                action = RecordedActionType.SCROLL_TO_RESOURCE_ID,
                element = element,
                activity = activity,
                packageName = pkg,
                textValue = shortId,
                userLocators = if (index == 0) userLocators else emptyList(),
            )
            commitRecordedElementStep(
                builtStep = step,
                forceAppend = index > 0,
                notifyCompletion = targets.size == 1 && index == targets.lastIndex,
            )
        }
        if (targets.size > 1) {
            afterStepRecorded("Scroll to resource-id on ${targets.size} elements")
        }
    }

    private fun recordAssertCountStep() {
        if (!ensureRecordingActive()) return
        val expected = TextInputDialog("1").apply {
            title = "Assert element count"
            headerText = "Expected number of visible elements matching the locator"
            contentText = "Count:"
        }.showAndWait().orElse(null)?.trim() ?: return
        recordElementStep(RecordedActionType.ASSERT_COUNT, expectedValue = expected)
    }

    private fun recordSendKeysStep() {
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        val targets = currentSelectedElementsFromTable().ifEmpty {
            currentSelectedElement()?.let { listOf(it) }.orEmpty()
        }
        if (targets.isEmpty()) {
            showError("Select element", "Select one or more input fields in Elements.")
            return
        }

        if (targets.size == 1) {
            val element = targets.first()
            val fieldName = element.formFieldName()
            val text = TextInputDialog().apply {
                title = "Record send keys"
                headerText = "Text to type into $fieldName"
                contentText = "$fieldName:"
            }.showAndWait().orElse(null)?.trim() ?: return
            recordElementStep(RecordedActionType.SEND_KEYS, textValue = text, targetElement = element)
            return
        }

        val entries = MultiSendKeysDialog.show(table.scene?.window, targets) ?: return
        if (entries.isEmpty()) return
        val (activity, pkg) = foregroundContext()
        val userLocators = selectedLocatorsForElement()
        entries.forEachIndexed { index, entry ->
            commitRecordedElementStep(
                recordingManager.buildStepFromElement(
                    RecordedActionType.SEND_KEYS,
                    entry.element,
                    activity,
                    pkg,
                    textValue = entry.value,
                    userLocators = if (index == 0) userLocators else emptyList(),
                ),
                forceAppend = index > 0,
                notifyCompletion = index == entries.lastIndex,
            )
        }
        afterStepRecorded("Recorded SEND_KEYS on ${entries.size} field(s)")
    }

    private fun recordWaitActivityStep() {
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        executor.submit {
            val (activity, pkg) = session.withDriverResult { driver ->
                runCatching { driver.currentActivity() }.getOrNull() to driver.currentPackage
            }
            Platform.runLater {
                val act = activity.orEmpty().ifBlank { lastCapture?.currentActivity.orEmpty() }
                val packageName = pkg ?: lastCapture?.currentPackage ?: readSettingsFromUi().appPackage
                if (act.isBlank()) {
                    showError("No activity", "Could not read current activity. Capture screen or navigate on device.")
                    return@runLater
                }
                commitRecordedElementStep(
                    recordingManager.buildWaitActivityStep(act, packageName),
                )
            }
        }
    }

    private fun recordAssertTextStep(action: RecordedActionType) {
        if (!ensureRecordingActive()) return
        val targets = currentSelectedElementsFromTable().ifEmpty {
            currentSelectedElement()?.let { listOf(it) }.orEmpty()
        }
        if (targets.isEmpty()) {
            showError("Select element", "Select one or more elements to assert text on.")
            return
        }
        val dialogTitle = when (action) {
            RecordedActionType.ASSERT_TEXT_EQUALS -> "Assert text equals"
            else -> "Assert text contains"
        }
        val header = if (targets.size == 1) {
            "Expected text for ${targets.first().displayLabel()}"
        } else {
            "Expected text for ${targets.size} selected elements"
        }
        val expected = TextInputDialog().apply {
            title = dialogTitle
            headerText = header
        }.showAndWait().orElse(null)?.trim() ?: return
        recordElementStep(action, expectedValue = expected)
    }

    private fun ensureRecordingActive(): Boolean {
        if (recordingManager.canAddSteps()) return true
        showError(
            "Start recording",
            "Open the Recording tab, click New (or Load), then Start before adding steps from Capture or Actions.",
        )
        return false
    }

    private fun afterStepRecorded(statusMessage: String) {
        recordingPanel.refreshSteps()
        if (::elementTableSelection.isInitialized) {
            suppressSelectionSync = true
            elementTableSelection.collapseToFocusedRow()
            suppressSelectionSync = false
        }
        syncActionsContext()
        statusLabel.text = statusMessage
    }

    private fun saveKotlinDraft(text: String) {
        val session = recordingManager.session
        if (session == null) {
            showError("No recording", "Create a recording (Recording tab → New → Start), then Save.")
            return
        }
        session.savedKotlinDraft = text
        session.name = recordingPanel.currentRecordingName().ifBlank { session.name }
        runCatching { RecordingFileStore.save(session) }
            .onSuccess { path ->
                statusLabel.text = "Saved Kotlin draft (${text.lines().size} lines) → context for Generate / prompts"
            }
            .onFailure { e ->
                statusLabel.text = "Draft kept in session; file save failed: ${e.message}"
            }
    }

    private fun restoreKotlinDraftFromSession() {
        val draft = recordingManager.session?.savedKotlinDraft.orEmpty()
        if (draft.isNotBlank()) {
            kotlinExportSection.setTextFromProgram(draft)
        } else if (!kotlinExportSection.isDirty() && recordingManager.session != null) {
            kotlinExportSection.setTextFromProgram(exportRecording(projectAware = false))
        }
    }

    private fun recordFromPrompt(prompt: String) {
        if (prompt.isBlank()) return
        if (!ensureRecordingActive()) return
        syncRecordingSessionMeta()
        val tableSelection = currentSelectedElementsFromTable()
        val selected = tableSelection.firstOrNull() ?: currentSelectedElement()
        val draft = recordingManager.session?.savedKotlinDraft?.ifBlank { null }
            ?: kotlinExportSection.currentText()
        val interpretation = ActionPromptInterpreter.interpret(prompt, selected, draft)
        if (interpretation == null) {
            showError("Action prompt", "Could not interpret: \"$prompt\"")
            return
        }
        when (interpretation.action) {
            RecordedActionType.PRESS_BACK, RecordedActionType.HIDE_KEYBOARD -> {
                recordScreenStep(interpretation.action)
                return
            }
            else -> {
                if (tableSelection.size > 1 && interpretation.findElementByText.isBlank()) {
                    if (interpretation.action == RecordedActionType.SEND_KEYS && interpretation.textValue.isBlank()) {
                        recordSendKeysStep()
                        return
                    }
                    tableSelection.forEach { element ->
                        recordElementStep(
                            interpretation.action,
                            textValue = interpretation.textValue,
                            expectedValue = interpretation.expectedValue,
                            targetElement = element,
                        )
                    }
                    statusLabel.text =
                        "Applied \"${interpretation.summary}\" to ${tableSelection.size} elements"
                    return
                }
                val target = resolvePromptTarget(interpretation, selected)
                if (target == null) {
                    showError(
                        "Action prompt",
                        buildString {
                            if (interpretation.findElementByText.isNotBlank()) {
                                append("No element on screen with text \"${interpretation.findElementByText}\". ")
                                append("Capture the screen, then try again.")
                            } else {
                                append("Select an element for: ${interpretation.summary}")
                            }
                        },
                    )
                    return
                }
                if (interpretation.findElementByText.isNotBlank()) {
                    statusLabel.text = target.matchSummary
                }
                if (interpretation.action == RecordedActionType.SEND_KEYS && interpretation.textValue.isBlank()) {
                    recordSendKeysStep()
                    return
                }
                recordElementStep(
                    interpretation.action,
                    textValue = interpretation.textValue,
                    expectedValue = interpretation.expectedValue,
                    targetElement = target.element,
                )
            }
        }
    }

    private fun resolvePromptTarget(
        interpretation: PromptInterpretation,
        selected: UiElement?,
    ): ResolvedElementTarget? {
        if (interpretation.findElementByText.isNotBlank()) {
            HierarchyElementResolver.findByTextQuery(allElements, interpretation.findElementByText)?.let { return it }
        }
        return selected?.let { ResolvedElementTarget(it, "Using selected element") }
    }

    private fun kotlinDraftContext(session: RecordingSession): String =
        session.savedKotlinDraft.ifBlank { kotlinExportSection.currentText().trim() }

    /**
     * Uses configured project root as source of truth: reuses [projectIndex] when root matches,
     * otherwise analyzes the root on demand (no MyApplication sample packages when root is set).
     */
    private fun resolveFramework(): FrameworkExportProfile {
        val rootText = projectRootField.text.trim()
        val rootPath = rootText.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        val resolved = FrameworkProfileResolver.resolve(rootPath, projectIndex)
        lastFrameworkResolveNote = when (resolved.source) {
            "indexed" -> "Framework packages from analyzed project index"
            "analyzed" -> {
                resolved.index?.let { projectIndex = it }
                resolved.index?.let { idx ->
                    Platform.runLater {
                        projectIndexStatus.text = idx.summaryLines().joinToString(" · ")
                    }
                }
                "Framework packages loaded from project root (auto-analyze)"
            }
            "fallback-sample" -> resolved.warning
            else -> null
        }
        resolved.warning?.let { log.warn(it) }
        return resolved.profile
    }

    private fun geminiCodegenProgress(): GeminiTieredChat.Progress =
        GeminiTieredChat.Progress { msg -> Platform.runLater { statusLabel.text = msg } }

    private fun applyDefaultPagesDirectory(index: ProjectKotlinIndex) {
        KotlinPageFileWriter.defaultPagesDirectory(index)?.toString()?.let {
            kotlinExportSection.setDefaultPageDirectory(it)
        }
        KotlinTestFileWriter.defaultTestsDirectory(index)?.toString()?.let {
            kotlinExportSection.setDefaultTestDirectory(it)
        }
        recordingPanel.currentRecordingName().ifBlank { recordingManager.session?.name.orEmpty() }
            .takeIf { it.isNotBlank() }
            ?.let { name ->
                if (kotlinExportSection.testNameField.text.isBlank()) {
                    kotlinExportSection.testNameField.text = name.replace(Regex("""[^\w]+"""), "_")
                        .trim('_')
                        .split('_')
                        .joinToString("") { part ->
                            part.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
                        }
                }
            }
    }

    private fun reloadGeneratedKotlinPage(
        directory: String,
        pageName: String,
        statusSection: KotlinExportSection = kotlinExportSection,
    ) {
        val dirPath = runCatching { java.nio.file.Path.of(directory) }.getOrElse {
            showError("Reload Page", "Invalid page path: $directory")
            return
        }
        executor.submit {
            try {
                val file = com.example.locatorexplorer.recording.KotlinPageFileWriter.resolvedPageFile(
                    dirPath,
                    pageName,
                )
                if (!file.toFile().exists()) {
                    error("Page file not found: $file")
                }
                val text = readProjectKotlinFile(file)
                Platform.runLater {
                    statusSection.setTextFromProgram(text, "Loaded ${file.fileName} from project")
                    statusLabel.text = "Reloaded page: $file"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    showError("Reload Page", e.message ?: e.toString())
                    statusSection.setSaveStatus("Reload page failed")
                }
            }
        }
    }

    private fun reloadGeneratedKotlinTest(
        directory: String,
        testName: String,
        statusSection: KotlinExportSection = kotlinExportSection,
    ) {
        val dirPath = runCatching { java.nio.file.Path.of(directory) }.getOrElse {
            showError("Reload Test", "Invalid tests path: $directory")
            return
        }
        executor.submit {
            try {
                val file = com.example.locatorexplorer.recording.KotlinTestFileWriter.resolvedTestFile(
                    dirPath,
                    testName,
                )
                if (!file.toFile().exists()) {
                    error("Test file not found: $file")
                }
                val text = readProjectKotlinFile(file)
                Platform.runLater {
                    statusSection.setTextFromProgram(text, "Loaded ${file.fileName} from project")
                    statusLabel.text = "Reloaded test: $file"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    showError("Reload Test", e.message ?: e.toString())
                    statusSection.setSaveStatus("Reload test failed")
                }
            }
        }
    }

    private fun readProjectKotlinFile(file: java.nio.file.Path): String {
        val rootText = projectRootField.text.trim()
        if (rootText.isNotBlank()) {
            val root = runCatching { java.nio.file.Path.of(rootText) }.getOrNull()
                ?.takeIf { it.toFile().isDirectory }
            if (root != null) {
                return runCatching {
                    com.example.locatorexplorer.project.ProjectFileAccess.readTextFile(file, root)
                }.getOrElse { file.readText(Charsets.UTF_8) }
            }
        }
        return file.readText(Charsets.UTF_8)
    }

    private fun saveGeneratedKotlinPage(
        directory: String,
        pageName: String,
        kotlinSource: String,
        markEditorSavedOnDisk: Boolean = false,
        statusSection: KotlinExportSection = kotlinExportSection,
    ) {
        val dirPath = runCatching { Path.of(directory) }.getOrElse {
            showError("Add Page", "Invalid page path: $directory")
            return
        }
        executor.submit {
            try {
                val result = KotlinPageFileWriter.savePage(
                    directory = dirPath,
                    pageClassName = pageName,
                    editorKotlin = kotlinSource,
                    framework = resolveFramework(),
                    index = projectIndex,
                )
                UserSettingsStore.saveMerged(
                    readSettingsFromUi(),
                    projectFrameworkRoot = projectRootField.text.trim(),
                    projectPageDirectory = dirPath.toString(),
                    projectPageClassName = pageName,
                )
                Platform.runLater {
                    val msg = "Saved page ${result.className}.kt → ${result.file}"
                    if (markEditorSavedOnDisk) {
                        statusSection.markSavedOnDisk(msg)
                    } else {
                        statusSection.setSaveStatus(msg)
                    }
                    statusLabel.text = "Page written: ${result.file}"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    val title = if (markEditorSavedOnDisk) "Save Page" else "Add Page"
                    showError(title, e.message ?: e.toString())
                    statusSection.setSaveStatus("$title failed")
                }
            }
        }
    }

    private fun saveGeneratedKotlinTest(
        directory: String,
        testName: String,
        kotlinSource: String,
        markEditorSavedOnDisk: Boolean = false,
        statusSection: KotlinExportSection = kotlinExportSection,
    ) {
        val dirPath = runCatching { Path.of(directory) }.getOrElse {
            showError("Add Test", "Invalid tests path: $directory")
            return
        }
        val recordingLabel = recordingPanel.currentRecordingName().ifBlank {
            recordingManager.session?.name.orEmpty()
        }
        executor.submit {
            try {
                val result = KotlinTestFileWriter.saveTest(
                    directory = dirPath,
                    testClassName = testName,
                    editorKotlin = kotlinSource,
                    framework = resolveFramework(),
                    index = projectIndex,
                    recordingLabel = recordingLabel,
                )
                UserSettingsStore.saveMerged(
                    readSettingsFromUi(),
                    projectFrameworkRoot = projectRootField.text.trim(),
                    projectTestDirectory = dirPath.toString(),
                    projectTestClassName = testName,
                )
                Platform.runLater {
                    val msg = "Saved test ${result.className}.kt (${result.methodName}) → ${result.file}"
                    if (markEditorSavedOnDisk) {
                        statusSection.markSavedOnDisk(msg)
                    } else {
                        statusSection.setSaveStatus(msg)
                    }
                    statusLabel.text = "Test written: ${result.file}"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    val title = if (markEditorSavedOnDisk) "Save Test" else "Add Test"
                    showError(title, e.message ?: e.toString())
                    statusSection.setSaveStatus("$title failed")
                }
            }
        }
    }

    private fun openTestGeneratorDialog() {
        val index = projectIndex
        if (index == null) {
            val root = projectRootField.text.trim()
            if (root.isBlank()) {
                showError("Test Generator", "Set project root, save settings, and click Analyze project.")
            } else {
                showError(
                    "Test Generator",
                    "Project index not ready — click Analyze project or wait for background indexing.",
                )
            }
            return
        }
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKeyField.text)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKeyField.text)
        val useCursor = RefactorBackendSelector.useCursor(cursorKey, geminiKey)
        if (!useCursor && geminiKey.isBlank()) {
            showError(
                "Test Generator",
                "Set a Gemini API key in Project settings, or a Cursor API key to generate with Cursor.",
            )
            return
        }
        val rootText = projectRootField.text.trim()
        if (useCursor && rootText.isBlank()) {
            showError("Test Generator", "Cursor Test Generator requires a project root under Project settings.")
            return
        }
        val projectRoot = rootText.takeIf { it.isNotBlank() }?.let { java.nio.file.Path.of(it) }
        val framework = resolveFramework()
        val jiraAuth = com.example.locatorexplorer.jira.JiraAuth(
            email = jiraEmailField.text.trim().ifBlank { System.getenv("JIRA_EMAIL").orEmpty() },
            apiToken = jiraApiTokenField.text.trim().ifBlank { System.getenv("JIRA_API_TOKEN").orEmpty() },
        )
        val jiraSite = jiraSiteBaseField.text.trim()
        TestGeneratorDialog(owner = stage).showAndRun(
            runExtractJira = { url, onStatus, onSteps, onError ->
                executor.submit {
                    try {
                        Platform.runLater { onStatus("Connecting to JIRA…") }
                        val extracted = com.example.locatorexplorer.jira.JiraIssueService.extractFromUrl(
                            urlOrKey = url,
                            auth = jiraAuth,
                            defaultSiteBase = jiraSite,
                            testCaseScenarioFieldIdOverride = jiraScenarioFieldIdField.text.trim(),
                        )
                        val status = buildString {
                            append("Loaded ${extracted.issueKey}")
                            if (extracted.summary.isNotBlank()) append(" · ${extracted.summary}")
                            if (extracted.testCaseScenarioText.isNotBlank()) append(" · scenario")
                            if (extracted.descriptionText.isNotBlank()) append(" · description")
                        }
                        Platform.runLater {
                            onSteps(extracted.combinedStepsText())
                            onStatus(status)
                        }
                    } catch (e: Exception) {
                        Platform.runLater { onError(e) }
                    }
                }
            },
            runGenerateExecutionSteps = { bdd, onStatus, onComplete, onError ->
                executor.submit {
                    try {
                        Platform.runLater {
                            onStatus(
                                if (useCursor) "Cursor: BDD → execution steps…"
                                else "Gemini: BDD → execution steps…",
                            )
                        }
                        val result = com.example.locatorexplorer.recording.BddToExecutionStepsGenerator.generate(
                            bddCaseText = bdd,
                            geminiApiKey = geminiKey,
                            cursorApiKey = cursorKey,
                            projectRoot = projectRoot,
                            customCodegenRules = currentCodegenRules(),
                            progress = geminiCodegenProgress(),
                        )
                        Platform.runLater { onComplete(result) }
                    } catch (e: Exception) {
                        Platform.runLater { onError(e) }
                    }
                }
            },
            runGenerate = { steps, onStatus, onComplete, onError ->
                executor.submit {
                    try {
                        Platform.runLater {
                            onStatus(
                                if (useCursor) "Cursor: generating test with project index…"
                                else "Generating with Gemini + project index allowlist…",
                            )
                        }
                        val result = KotlinTestCaseGenerator.generate(
                            stepsText = steps,
                            testClassName = kotlinExportSection.testNameField.text,
                            framework = framework,
                            index = index,
                            geminiApiKey = geminiKey,
                            cursorApiKey = cursorKey,
                            projectRoot = projectRoot,
                            editorDraft = kotlinExportSection.currentText(),
                            customCodegenRules = currentCodegenRules(),
                            progress = geminiCodegenProgress(),
                        )
                        Platform.runLater { onComplete(result) }
                    } catch (e: Exception) {
                        Platform.runLater { onError(e) }
                    }
                }
            },
            onApplied = { result ->
                if (kotlinExportSection.isDirty() &&
                    !kotlinExportSection.confirmReplaceIfNeeded("Replace unsaved editor content with generated test?")
                ) {
                    statusLabel.text = "Test generation discarded (editor unchanged)"
                    return@showAndRun
                }
                kotlinExportSection.setTextFromProgram(result.code)
                recordingManager.session?.let { it.savedKotlinDraft = kotlinExportSection.currentText() }
                kotlinExportSection.setSaveStatus(
                    "Test Generator: ${result.source}" +
                        result.modelUsed.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                )
                statusLabel.text = if (result.warnings.isNotEmpty()) {
                    "Test generated — review warnings in save status"
                } else {
                    "Test generated from manual steps"
                }
            },
        )
    }

    private fun cancelRefactorInProgress(editorSection: KotlinExportSection = activeKotlinSection()) {
        activeRefactorCancel?.cancel()
        refactorFuture?.cancel(true)
        Platform.runLater {
            editorSection.setRefactorInProgress(false)
            editorSection.setRefactorBusy(false)
            editorSection.setSaveStatus("Refactor cancelled")
            statusLabel.text = "Refactor cancelled"
        }
    }

    private fun refactorKotlinSelection(
        selected: String,
        hint: String,
        editorSection: KotlinExportSection = activeKotlinSection(),
    ) {
        val framework = resolveFramework()
        val index = projectIndex
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKeyField.text)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKeyField.text)
        val useCursor = RefactorBackendSelector.useCursorForRefactor(cursorApiKeyField.text, geminiApiKeyField.text)
        if (!useCursor && geminiKey.isBlank()) {
            showError(
                "Refactor",
                "Set a Gemini API key in Project settings, or a Cursor API key to refactor with Cursor.",
            )
            return
        }
        val rootText = projectRootField.text.trim()
        if (useCursor && rootText.isBlank()) {
            showError("Refactor", "Cursor refactor requires a project root under Project settings.")
            return
        }
        if (index == null) {
            if (rootText.isBlank()) {
                showError("Refactor", "Set project root and save settings, then Refactor again.")
            } else {
                showError(
                    "Refactor",
                    "Project index not ready — click Analyze project or wait for background indexing.",
                )
            }
            return
        }
        val projectRoot = rootText.takeIf { it.isNotBlank() }?.let { java.nio.file.Path.of(it) }
        val full = editorSection.currentText()
        if (refactorFuture?.isDone == false) {
            statusLabel.text = "Refactor already running — use ✕ to stop"
            return
        }
        val cancelHandle = AgentOperationHandle()
        activeRefactorCancel = cancelHandle
        editorSection.setRefactorBusy(true)
        editorSection.setRefactorInProgress(true)
        statusLabel.text = if (useCursor) {
            "Refactoring selection with Cursor (editor-only)…"
        } else {
            "Refactoring selection with Gemini + project index…"
        }
        refactorFuture = executor.submit {
            try {
                val result = KotlinProjectRefactor.refactor(
                    selected = selected,
                    fullKotlinFile = full,
                    framework = framework,
                    projectIndex = index,
                    geminiApiKey = geminiKey,
                    cursorApiKey = cursorKey,
                    projectRoot = projectRoot,
                    userHint = hint,
                    customCodegenRules = currentCodegenRules(),
                    progress = geminiCodegenProgress(),
                    isCancelled = cancelHandle::isCancelled,
                )
                Platform.runLater {
                    editorSection.setRefactorInProgress(false)
                    editorSection.setRefactorBusy(false)
                    editorSection.replaceSelectionWith(
                        result.code,
                        KotlinProjectRefactor.editorStatusAfterRefactor(result),
                    )
                    if (editorSection.surface == KotlinExportSection.EditorSurface.RECORDING_DRAFT) {
                        recordingManager.session?.let { it.savedKotlinDraft = editorSection.currentText() }
                    }
                    statusLabel.text = "Refactored selection"
                }
            } catch (e: CancellationException) {
                Platform.runLater {
                    editorSection.setRefactorInProgress(false)
                    editorSection.setRefactorBusy(false)
                    editorSection.setSaveStatus("Refactor cancelled")
                    statusLabel.text = "Refactor cancelled"
                }
            } catch (e: Exception) {
                if (cancelHandle.isCancelled()) {
                    Platform.runLater {
                        editorSection.setRefactorInProgress(false)
                        editorSection.setRefactorBusy(false)
                        editorSection.setSaveStatus("Refactor cancelled")
                        statusLabel.text = "Refactor cancelled"
                    }
                    return@submit
                }
                Platform.runLater {
                    editorSection.setRefactorInProgress(false)
                    editorSection.setRefactorBusy(false)
                    showError("Refactor", e.message ?: e.toString())
                    statusLabel.text = "Refactor failed"
                }
            }
        }
    }

    private fun applyKotlinCodePrompt(
        selected: String,
        prompt: String,
        editorSection: KotlinExportSection = activeKotlinSection(),
    ) {
        val framework = resolveFramework()
        val apiKey = geminiApiKeyField.text.trim().ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
        val full = editorSection.currentText()
        statusLabel.text = "Applying prompt to selected code…"
        editorSection.textArea.isDisable = true
        executor.submit {
            try {
                val result = KotlinSnippetRewriter.rewrite(
                    selected = selected,
                    instruction = prompt,
                    framework = framework,
                    fullKotlinFile = full,
                    geminiApiKey = apiKey,
                    projectIndex = projectIndex,
                    customCodegenRules = currentCodegenRules(),
                    progress = geminiCodegenProgress(),
                )
                Platform.runLater {
                    editorSection.textArea.isDisable = false
                    editorSection.replaceSelectionWith(result.code)
                    if (editorSection.surface == KotlinExportSection.EditorSurface.RECORDING_DRAFT) {
                        recordingManager.session?.let { it.savedKotlinDraft = editorSection.currentText() }
                    }
                    val modelNote = result.modelUsed.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                    statusLabel.text = "Updated selected step (${result.source}$modelNote)"
                }
            } catch (e: Exception) {
                Platform.runLater {
                    editorSection.textArea.isDisable = false
                    showError("Kotlin action prompt", e.message ?: e.toString())
                    statusLabel.text = "Prompt apply failed"
                }
            }
        }
    }

    private fun exportRecording(projectAware: Boolean): String {
        val session = recordingManager.session ?: return "// Create a recording and add steps first"
        session.name = recordingPanel.currentRecordingName().ifBlank { session.name }
        val settings = readSettingsFromUi()
        if (session.appPackage.isBlank()) session.appPackage = settings.appPackage
        if (session.appIdPrefix.isBlank()) session.appIdPrefix = settings.appIdPrefix.ifBlank { settings.appPackage }
        val context = kotlinDraftContext(session)
        val framework = resolveFramework()
        val root = projectRootField.text.trim()

        val headerLines = buildList {
            if (root.isNotBlank()) {
                add("// Project root: $root")
                add("// Framework: ${framework.testPackage} · ${framework.baseTestFqn}")
            }
            lastFrameworkResolveNote?.let { add("// $it") }
        }
        val header = if (headerLines.isEmpty()) "" else headerLines.joinToString("\n") + "\n\n"

        if (!projectAware) {
            return header + KotlinTestExporter.export(session, userKotlinContext = context, framework = framework)
        }

        val index = projectIndex
        if (index == null) {
            return header + KotlinTestExporter.export(session, userKotlinContext = context, framework = framework)
        }
        return header + ProjectAwareKotlinExporter.export(session, index, userKotlinContext = context)
    }

    private fun cancelReplayOnDevice(editorSection: KotlinExportSection = activeKotlinSection()) {
        activeReplayCancel?.requestCancel()
        replayOnDeviceFuture?.cancel(true)
        Platform.runLater {
            editorSection.setSaveStatus("Stopping Test on device…")
            statusLabel.text = "Stopping Test on device…"
        }
    }

    private fun verifyGradleCompile(editorSection: KotlinExportSection = activeKotlinSection()) {
        if (!FeatureFlags.IN_TOOL_GRADLE_COMPILE_VERIFY_ENABLED) return
        val rootText = projectRootField.text.trim()
        if (rootText.isBlank()) {
            showError("Verify compile", "Set project root under Project settings.")
            return
        }
        val root = Path.of(rootText)
        if (!root.exists()) {
            showError("Verify compile", "Project root does not exist: $root")
            return
        }
        val layout = projectIndex?.layout
        val overlays = buildCompileEditorOverlays(editorSection, root)
        editorSection.setCompileVerifyRunning(true)
        setBusy(true, "Gradle compile verify…")
        executor.submit {
            try {
                val result = GradleCompileVerifier.compileTestSources(
                    projectRoot = root,
                    layout = layout,
                    editorOverlays = overlays,
                )
                Platform.runLater {
                    editorSection.setCompileVerifyRunning(false)
                    setBusy(false, null)
                    if (result.success) {
                        val overlay = result.overlayNote?.let { " — $it" }.orEmpty()
                        val msg = "Compile OK: ${result.task}$overlay"
                        editorSection.setSaveStatus(msg)
                        statusLabel.text = msg
                    } else {
                        editorSection.setSaveStatus(
                            "Compile failed (${result.diagnostics.size.coerceAtLeast(1)} issue(s))",
                        )
                        statusLabel.text = "Compile verify failed — ${result.task}"
                        val openRel = if (editorSection.surface == KotlinExportSection.EditorSurface.PROJECT_FILE) {
                            projectFilesWorkspace.openFileRelativePath()
                        } else {
                            null
                        }
                        CompileVerifyDialog.show(
                            owner = stage,
                            result = result,
                            projectRoot = root,
                            framework = resolveFramework(),
                            projectIndex = projectIndex,
                            geminiApiKey = geminiApiKeyField.text,
                            customCodegenRules = currentCodegenRules(),
                            editorSection = editorSection,
                            openFileRelative = openRel,
                            editorOverlays = overlays,
                            onPreviewInEditor = { rel, content ->
                                projectFilesWorkspace.previewProposedFile(rel, content)
                            },
                            onWriteToDisk = { rel, content ->
                                projectFilesWorkspace.writeProjectFile(rel, content)
                            },
                        )
                    }
                }
            } catch (e: Exception) {
                log.error("Gradle compile verify failed", e)
                Platform.runLater {
                    editorSection.setCompileVerifyRunning(false)
                    setBusy(false, null)
                    showError("Verify compile", e.message ?: e.toString())
                }
            }
        }
    }

    private fun buildCompileEditorOverlays(
        section: KotlinExportSection,
        projectRoot: Path,
    ): Map<Path, String> {
        if (!section.isDirty()) return emptyMap()
        val root = projectRoot.toAbsolutePath().normalize()
        val out = mutableMapOf<Path, String>()
        if (section.surface == KotlinExportSection.EditorSurface.PROJECT_FILE) {
            projectFilesWorkspace.openFilePath()
                ?.toAbsolutePath()
                ?.normalize()
                ?.takeIf { it.startsWith(root) }
                ?.let { out[it] = section.currentText() }
            return out
        }
        val dir = section.testDirectoryField.text.trim()
        val name = section.testNameField.text.trim()
        if (dir.isNotBlank() && name.isNotBlank()) {
            runCatching {
                KotlinTestFileWriter.resolvedTestFile(Path.of(dir), name)
            }.getOrNull()
                ?.toAbsolutePath()
                ?.normalize()
                ?.takeIf { it.startsWith(root) }
                ?.let { out[it] = section.currentText() }
        }
        return out
    }

    private fun replayKotlinSelection(
        selected: String,
        editorSection: KotlinExportSection = activeKotlinSection(),
    ) {
        if (!session.isConnected) {
            showError("Not connected", "Connect to Appium, open the app on device, then Test on device.")
            return
        }
        if (replayOnDeviceFuture?.isDone == false) {
            statusLabel.text = "Test on device already running — use ✕ to stop"
            return
        }
        val settings = readSettingsFromUi()
        val prefix = settings.appIdPrefix.ifBlank { settings.appPackage }
        setBusy(true, "Running selected step on device…")
        Platform.runLater { editorSection.setTestOnDeviceRunning(true) }
        val cancellation = ReplayCancellation.create()
        activeReplayCancel = cancellation
        replayOnDeviceFuture = executor.submit {
            ReplayCancellation.bind(cancellation)
            try {
                val result = session.withDriverResult { driver ->
                    com.example.locatorexplorer.replay.KotlinStepReplayer.replay(
                        selection = selected,
                        driver = driver,
                        appIdPrefix = prefix,
                        appPackage = settings.appPackage,
                        projectIndex = projectIndex,
                    )
                }
                Thread.sleep(400)
                Platform.runLater {
                    editorSection.setTestOnDeviceRunning(false)
                    editorSection.setSaveStatus("Test on device: ${result.message}")
                    statusLabel.text = "Step replay OK — ${result.message}"
                    setBusy(false, null)
                    capture()
                }
            } catch (e: ReplayCancelledException) {
                Platform.runLater {
                    editorSection.setTestOnDeviceRunning(false)
                    editorSection.setSaveStatus("Test on device cancelled")
                    statusLabel.text = "Test on device cancelled"
                    setBusy(false, null)
                }
            } catch (e: CancellationException) {
                Platform.runLater {
                    editorSection.setTestOnDeviceRunning(false)
                    editorSection.setSaveStatus("Test on device cancelled")
                    statusLabel.text = "Test on device cancelled"
                    setBusy(false, null)
                }
            } catch (e: Exception) {
                if (cancellation.isCancelled()) {
                    Platform.runLater {
                        editorSection.setTestOnDeviceRunning(false)
                        editorSection.setSaveStatus("Test on device cancelled")
                        statusLabel.text = "Test on device cancelled"
                        setBusy(false, null)
                    }
                    return@submit
                }
                log.error("Step replay failed", e)
                val detail = formatReplayFailure(e)
                Platform.runLater {
                    editorSection.setTestOnDeviceRunning(false)
                    editorSection.setSaveStatus("Test on device failed")
                    statusLabel.text = "Step replay failed"
                    setBusy(false, null)
                    StepReplayFailureDialog.showReplayFailure(
                        owner = stage,
                        errorDetail = detail,
                        selectedSnippet = selected,
                        fullKotlinFile = editorSection.currentText(),
                        framework = resolveFramework(),
                        projectIndex = projectIndex,
                        geminiApiKey = geminiApiKeyField.text,
                        customCodegenRules = currentCodegenRules(),
                        onApplyFix = { fix ->
                            val validated = AppiumCodegenValidator.validateAndRepair(
                                originalSnippet = selected,
                                generated = fix,
                                framework = resolveFramework(),
                                index = projectIndex,
                                userHint = detail,
                            )
                            editorSection.replaceSelectionWith(
                                validated.code,
                                "Applied replay debug fix${if (validated.autoFixed) " (validated)" else ""}",
                            )
                            if (editorSection.surface == KotlinExportSection.EditorSurface.RECORDING_DRAFT) {
                                recordingManager.session?.let {
                                    it.savedKotlinDraft = editorSection.currentText()
                                }
                            }
                            statusLabel.text = "Replay debug fix applied — re-run Test on device to verify"
                        },
                    )
                }
            } finally {
                ReplayCancellation.clear(cancellation)
                if (activeReplayCancel === cancellation) {
                    activeReplayCancel = null
                }
            }
        }
    }

    private fun formatReplayFailure(e: Throwable): String {
        val msg = e.message?.trim().orEmpty()
        val cause = e.cause?.message?.trim().orEmpty()
        return buildString {
            appendLine(e.javaClass.simpleName + if (msg.isNotBlank()) ": $msg" else "")
            if (cause.isNotBlank() && cause != msg) {
                appendLine()
                appendLine("Cause: $cause")
            }
            val stack = e.stackTraceToString().lineSequence().take(24).joinToString("\n")
            if (stack.isNotBlank()) {
                appendLine()
                append(stack)
            }
        }.trim()
    }

    private fun generateKotlinAutomationLogs(
        selected: String,
        fullEditor: String,
        editorSection: KotlinExportSection,
    ) {
        val index = projectIndex
        if (index == null) {
            showError(
                "Generate Logs",
                "Project index required — set project root and click Analyze project.",
            )
            return
        }
        val framework = resolveFramework()
        if (index.automationLogImportFqn(framework) == null) {
            showError(
                "Generate Logs",
                "Could not resolve AutomationLog — ensure automation/utils/AutomationLog.kt exists, set project root, and Analyze project.",
            )
            return
        }
        val target = selected.trim().ifBlank { fullEditor }
        if (target.isBlank()) {
            editorSection.setSaveStatus("Nothing to add logs to")
            return
        }
        editorSection.setRefactorBusy(true)
        statusLabel.text = "Generating AutomationLog steps…"
        executor.submit {
            try {
                val result = KotlinAutomationLogGenerator.generate(target, index, framework)
                Platform.runLater {
                    editorSection.setRefactorBusy(false)
                    val note = buildString {
                        append("Generate Logs")
                        if (result.stepsAdded > 0) append(" — ${result.stepsAdded} step(s) added")
                        else if (result.warnings.isNotEmpty()) append(" — ${result.warnings.first()}")
                    }
                    if (selected.trim().isNotBlank()) {
                        editorSection.replaceSelectionWith(result.code, note)
                    } else {
                        editorSection.applyFullEditorText(result.code, note)
                    }
                    if (editorSection.surface == KotlinExportSection.EditorSurface.RECORDING_DRAFT) {
                        recordingManager.session?.let { it.savedKotlinDraft = editorSection.currentText() }
                    }
                    statusLabel.text = note
                }
            } catch (e: Exception) {
                Platform.runLater {
                    editorSection.setRefactorBusy(false)
                    showError("Generate Logs", e.message ?: e.toString())
                    statusLabel.text = "Generate Logs failed"
                }
            }
        }
    }

    private fun wireKotlinExportSection(section: KotlinExportSection) {
        section.onApplyCodePrompt = { selected, prompt -> applyKotlinCodePrompt(selected, prompt, section) }
        section.onVerifyCompile = { verifyGradleCompile(section) }
        section.onTestSelectionOnDevice = { selected -> replayKotlinSelection(selected, section) }
        section.onCancelTestOnDevice = { cancelReplayOnDevice(section) }
        section.onCancelRefactor = { cancelRefactorInProgress(section) }
        section.onRefactorSelection = { selected, hint -> refactorKotlinSelection(selected, hint, section) }
        section.onOptimizeFlow = { selected, hint -> openFlowOptimizer(selected, hint, section) }
        section.onOptimizeFlowLlm = { selected, hint ->
            openFlowOptimizer(selected, hint, section, llmOnly = true)
        }
        section.onGenerateLogs = { selected, full ->
            generateKotlinAutomationLogs(selected, full, section)
        }
        section.onTestGenerator = { openTestGeneratorDialog() }
        section.onAddPage = { directory, pageName, kotlinSource ->
            saveGeneratedKotlinPage(directory, pageName, kotlinSource, statusSection = section)
        }
        section.onAddTest = { directory, testName, kotlinSource ->
            saveGeneratedKotlinTest(directory, testName, kotlinSource, statusSection = section)
        }
        section.onSavePage = { directory, pageName, kotlinSource ->
            saveGeneratedKotlinPage(
                directory,
                pageName,
                kotlinSource,
                markEditorSavedOnDisk = true,
                statusSection = section,
            )
        }
        section.onSaveTest = { directory, testName, kotlinSource ->
            saveGeneratedKotlinTest(
                directory,
                testName,
                kotlinSource,
                markEditorSavedOnDisk = true,
                statusSection = section,
            )
        }
        section.onRefreshPage = { directory, pageName ->
            reloadGeneratedKotlinPage(directory, pageName, statusSection = section)
        }
        section.onRefreshTest = { directory, testName ->
            reloadGeneratedKotlinTest(directory, testName, statusSection = section)
        }
        section.frameworkProfileProvider = { resolveFramework() }
        section.alignGeneratedKotlin = { text ->
            val index = projectIndex
            if (index == null) {
                text
            } else {
                com.example.locatorexplorer.project.PageMethodCallValidator.alignPageMethodCalls(text, index, text)
            }
        }
    }

    private fun syncCodegenFieldDefaults(section: KotlinExportSection) {
        section.pageDirectoryField.text = UserSettingsStore.loadProjectPageDirectory()
        section.pageNameField.text = UserSettingsStore.loadProjectPageClassName()
        section.testDirectoryField.text = UserSettingsStore.loadProjectTestDirectory()
        section.testNameField.text = UserSettingsStore.loadProjectTestClassName()
    }

    private fun syncCodegenFieldsBetweenEditors() {
        val primary = kotlinExportSection
        val secondary = projectKotlinSection
        listOf(
            primary.pageDirectoryField to secondary.pageDirectoryField,
            primary.pageNameField to secondary.pageNameField,
            primary.testDirectoryField to secondary.testDirectoryField,
            primary.testNameField to secondary.testNameField,
        ).forEach { (a, b) ->
            if (b.text.isBlank() && a.text.isNotBlank()) b.text = a.text
            if (a.text.isBlank() && b.text.isNotBlank()) a.text = b.text
        }
        secondary.useProjectCodeCheck.isSelected = primary.useProjectCodeCheck.isSelected
    }

    private fun saveOpenProjectFileFromEditor() {
        if (!::projectFilesWorkspace.isInitialized) return
        projectFilesWorkspace.saveOpenFileToDisk()
    }

    private fun reloadOpenProjectFileContent(): String {
        if (!::projectFilesWorkspace.isInitialized) return ""
        val root = projectRootField.text.trim()
        val file = projectFilesWorkspace.openFilePath() ?: return "// Open a file from the project tree"
        if (root.isBlank()) return "// Set project root in Project settings"
        return try {
            com.example.locatorexplorer.project.ProjectFileAccess.readTextFile(
                file,
                java.nio.file.Path.of(root),
            )
        } catch (e: Exception) {
            "// Reload failed: ${e.message}"
        }
    }
}
