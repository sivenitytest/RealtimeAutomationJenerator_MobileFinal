package com.example.locatorexplorer.ui

import com.example.locatorexplorer.recording.FlowOptimizerResponseParser
import com.example.locatorexplorer.recording.KotlinFlowOptimizer
import com.example.locatorexplorer.recording.KotlinOptimizerRefactor
import com.example.locatorexplorer.recording.OptimizerBackend
import javafx.geometry.Orientation
import javafx.scene.control.ComboBox
import javafx.scene.control.SplitPane
import javafx.animation.KeyFrame
import javafx.animation.Timeline
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.Label
import javafx.scene.control.ProgressBar
import javafx.scene.control.Tab
import javafx.scene.control.TabPane
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.Tooltip
import javafx.util.Duration
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window

class FlowOptimizerDialog(
    private val owner: Window?,
    initialTestClassName: String = "",
    private val initialTestDirectory: String = "",
    private val windowTitle: String = "Flow Optimizer (POM)",
    private val llmOnly: Boolean = false,
) {

    private companion object {
        const val GENERATED_TEXT_STYLE =
            "-fx-font-family: monospace; -fx-text-fill: navy; -fx-font-size: 12px; -fx-font-weight: normal;"

        private fun iconGlyphButton(glyph: String, tooltipText: String): Button =
            Button().apply {
                graphic = Label(glyph).apply { style = "-fx-font-size: 15px; -fx-font-weight: bold;" }
                tooltip = Tooltip(tooltipText)
                minWidth = 32.0
                maxWidth = 32.0
                prefWidth = 32.0
            }
    }

    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = windowTitle
        minWidth = 640.0
        minHeight = 560.0
    }

    private val statusLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
    }

    private val progressBar = ProgressBar(0.0).apply {
        maxWidth = Double.MAX_VALUE
        prefHeight = 14.0
    }
    private val progressPercentLabel = Label("0%").apply {
        minWidth = 36.0
        style = "-fx-font-size: 11px; -fx-text-fill: #333;"
    }
    private val progressEtaLabel = Label().apply {
        style = "-fx-font-size: 11px; -fx-text-fill: #666;"
    }
    private val progressBox = VBox(
        4.0,
        HBox(8.0, progressBar, progressPercentLabel).apply {
            HBox.setHgrow(progressBar, Priority.ALWAYS)
        },
        progressEtaLabel,
    ).apply {
        isVisible = false
        isManaged = false
    }

    private val runProgress = OptimizerRunProgress()
    private var progressTimeline: Timeline? = null

    private val planArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        style = GENERATED_TEXT_STYLE
    }

    private val testArea = TextArea().apply {
        isEditable = true
        isWrapText = false
        style = GENERATED_TEXT_STYLE
    }

    private val pagesTabPane = TabPane().apply {
        VBox.setVgrow(this, Priority.ALWAYS)
    }

    private val backendCombo = ComboBox<OptimizerBackend>().apply {
        items.setAll(OptimizerBackend.GEMINI, OptimizerBackend.CURSOR)
        value = OptimizerBackend.GEMINI
        prefWidth = 140.0
        tooltip = Tooltip("Cursor API or Gemini API for the optimization model call")
    }

    private val refactorPromptArea = TextArea().apply {
        promptText =
            "Refactor instructions for Optimized test and New page(s) tabs (e.g. rename methods, split steps, fix imports)"
        prefRowCount = 4
        minHeight = 56.0
        isWrapText = true
        style = "-fx-font-size: 11px;"
    }

    private val refactorBtn = iconGlyphButton(
        glyph = "↵",
        tooltipText = "Run refactor on Optimized test and New page(s)",
    )

    private val generateLogsBtn = Button("Generate Logs").apply {
        tooltip = Tooltip(
            "Add AutomationLog.step to Optimized test and all New page(s) tabs (requires Analyze project).",
        )
    }

    private val runBtn = Button("Run Optimizer")
    private val cancelBtn = Button("✕").apply {
        minWidth = 28.0
        maxWidth = 28.0
        isDisable = true
        isVisible = false
        isManaged = false
        tooltip = Tooltip("Stop optimizer")
    }
    private val applyTestBtn = Button("Apply optimized test").apply { isDisable = true }
    private val addPageBtn = Button("Add page to project").apply {
        isDisable = true
        tooltip = Tooltip("Save the page class in the selected tab to the project page directory")
    }
    private val testClassNameField = TextField(initialTestClassName).apply {
        promptText = "Test class name (e.g. ActivateAccountFlowTest)"
        prefColumnCount = 28
    }
    private val testDirectoryLabel = Label(
        initialTestDirectory.ifBlank { "(set Tests path in Generated Kotlin panel)" },
    ).apply {
        isWrapText = true
        style = "-fx-font-size: 10px; -fx-text-fill: #555;"
    }
    private val addTestToProjectBtn = Button("Add test to project").apply {
        isDisable = true
        tooltip = Tooltip("Write Optimized test tab to the tests folder as a full .kt file")
    }
    private val closeBtn = Button("Close")

    private var lastResult: KotlinFlowOptimizer.Result? = null
    private var onCancelRequested: (() -> Unit)? = null

    fun showAndRun(
        initialHint: String,
        initialPlanPreview: String,
        runOptimize: (
            hint: String,
            backend: OptimizerBackend,
            onStatus: (String) -> Unit,
            onComplete: (KotlinFlowOptimizer.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        onCancelOptimize: () -> Unit,
        onApplyTest: (String) -> Unit,
        onAddPages: (List<Pair<String, String>>) -> Unit,
        onAddTestToProject: (testClassName: String, kotlinSource: String) -> Unit,
        testDirectoryProvider: () -> String = { initialTestDirectory },
        runGenerateLogs: (
            currentTest: String,
            currentPages: List<FlowOptimizerResponseParser.ProposedPage>,
            onComplete: (test: String, pages: List<FlowOptimizerResponseParser.ProposedPage>, stepsAdded: Int, warnings: List<String>) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        runRefactor: (
            instructions: String,
            currentTest: String,
            currentPages: List<FlowOptimizerResponseParser.ProposedPage>,
            backend: OptimizerBackend,
            onStatus: (String) -> Unit,
            onComplete: (KotlinOptimizerRefactor.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
    ) {
        onCancelRequested = onCancelOptimize
        cancelBtn.setOnAction { onCancelRequested?.invoke() }
        showInitialPlan(initialPlanPreview)
        showEmptyPagesTab()

        runBtn.setOnAction {
            startRun(initialHint, runOptimize)
        }
        refactorBtn.setOnAction {
            startRefactor(runRefactor)
        }
        generateLogsBtn.setOnAction {
            val test = testArea.text.trim()
            if (test.isBlank()) {
                statusLabel.text = "Optimized test tab is empty"
                return@setOnAction
            }
            statusLabel.text = "Generating AutomationLog steps…"
            runGenerateLogs(
                test,
                allPagesFromTabs(),
                { newTest, pages, stepsAdded, warnings ->
                    testArea.text = newTest
                    if (pages.isNotEmpty()) rebuildPageTabs(pages)
                    refreshAddPageButton()
                    val warn = warnings.firstOrNull()?.let { " · $it" }.orEmpty()
                    statusLabel.text = "Generate Logs — $stepsAdded step(s) added$warn"
                },
                { err ->
                    statusLabel.text = err.message ?: err.toString()
                    Alert(Alert.AlertType.ERROR, err.message ?: err.toString(), ButtonType.OK).showAndWait()
                },
            )
        }
        applyTestBtn.setOnAction {
            val code = testArea.text.trim()
            if (code.isBlank()) return@setOnAction
            onApplyTest(code)
            statusLabel.text = "Applied optimized test to editor"
        }
        addPageBtn.setOnAction {
            val page = selectedPageFromTabs() ?: run {
                statusLabel.text = "Select a page tab with source to add"
                return@setOnAction
            }
            onAddPages(listOf(page))
            statusLabel.text = "Queued ${page.first}.kt — see status bar for save path"
        }
        addTestToProjectBtn.setOnAction {
            val code = testArea.text.trim()
            val name = testClassNameField.text.trim()
            if (code.isBlank()) {
                statusLabel.text = "Run optimizer and review Optimized test first"
                return@setOnAction
            }
            if (name.isBlank()) {
                statusLabel.text = "Enter a test class name"
                return@setOnAction
            }
            val dir = testDirectoryProvider().trim()
            if (dir.isBlank()) {
                statusLabel.text = "Set Tests path in Generated Kotlin panel"
                return@setOnAction
            }
            onAddTestToProject(name, code)
            statusLabel.text = "Saving test $name.kt to project…"
        }
        closeBtn.setOnAction { stage.close() }

        pagesTabPane.selectionModel.selectedItemProperty().addListener { _, _, _ ->
            refreshAddPageButton()
        }
        refactorPromptArea.textProperty().addListener { _, _, _ -> refreshAddPageButton() }
        testArea.textProperty().addListener { _, _, _ -> refreshAddPageButton() }

        val pagesHost = VBox(4.0, pagesTabPane).apply {
            VBox.setVgrow(pagesTabPane, Priority.ALWAYS)
        }

        val tabs = TabPane().apply {
            tabs.addAll(
                Tab("Plan", planArea).apply { isClosable = false },
                Tab("Optimized test", testArea).apply { isClosable = false },
                Tab("New page(s)", pagesHost).apply { isClosable = false },
            )
            VBox.setVgrow(this, Priority.ALWAYS)
        }

        val testMetaRow = HBox(
            8.0,
            Label("Test class").apply { style = "-fx-font-size: 11px; min-width: 64px;" },
            testClassNameField,
        ).apply { HBox.setHgrow(testClassNameField, Priority.ALWAYS) }

        val backendRow = HBox(
            8.0,
            Label("API").apply { style = "-fx-font-size: 11px; min-width: 64px;" },
            backendCombo,
        )

        val optionsDetailBox = VBox(4.0, backendRow, testDirectoryLabel).apply {
            isVisible = false
            isManaged = false
            padding = Insets(0.0, 0.0, 0.0, 32.0)
        }
        val optionsExpandBtn = Button("+").apply {
            minWidth = 28.0
            maxWidth = 28.0
            tooltip = Tooltip("Show API backend and tests folder path")
        }
        optionsExpandBtn.setOnAction {
            val show = !optionsDetailBox.isVisible
            optionsDetailBox.isVisible = show
            optionsDetailBox.isManaged = show
            optionsExpandBtn.text = if (show) "−" else "+"
        }
        val optionsToggleRow = HBox(8.0, optionsExpandBtn)

        val refactorSubmitRow = HBox(8.0, refactorBtn).apply {
            alignment = Pos.CENTER_LEFT
        }
        val refactorPromptPane = VBox(
            4.0,
            Label("Refactor prompt — drag dividers to resize sections").apply { style = "-fx-font-size: 11px;" },
            refactorPromptArea,
            refactorSubmitRow,
        ).apply {
            VBox.setVgrow(refactorPromptArea, Priority.ALWAYS)
            minHeight = 88.0
        }
        val optimizerControlsPane = VBox(
            8.0,
            testMetaRow,
            optionsToggleRow,
            optionsDetailBox,
            HBox(8.0, runBtn, generateLogsBtn, cancelBtn, applyTestBtn, addTestToProjectBtn, addPageBtn, closeBtn),
        ).apply {
            minHeight = 96.0
        }
        val bottomSplit = SplitPane(refactorPromptPane, optimizerControlsPane).apply {
            orientation = Orientation.VERTICAL
            setDividerPositions(0.55)
            minHeight = 140.0
        }
        val workPane = VBox(
            8.0,
            Label(
                "Select recorded steps in Generated Kotlin, then Run Optimizer. " +
                    "Use Refactor to edit the Optimized test and New page(s) tabs from the prompt (same API).",
            ).apply {
                isWrapText = true
                style = "-fx-font-size: 11px;"
            },
            statusLabel,
            progressBox,
            tabs,
        ).apply {
            VBox.setVgrow(tabs, Priority.ALWAYS)
            minHeight = 200.0
        }
        val contentSplit = SplitPane(workPane, bottomSplit).apply {
            orientation = Orientation.VERTICAL
            setDividerPositions(0.62)
            VBox.setVgrow(this, Priority.ALWAYS)
            minHeight = 360.0
        }
        val root = VBox(contentSplit).apply {
            padding = Insets(12.0)
            VBox.setVgrow(contentSplit, Priority.ALWAYS)
        }

        stage.scene = Scene(root)
        stage.show()
        startRun(initialHint, runOptimize)
    }

    private fun showInitialPlan(preview: String) {
        planArea.text = if (preview.isBlank()) {
            "--- Model plan ---\n(waiting for model…)"
        } else {
            buildString {
                appendLine("--- Index pre-scan (instant) ---")
                appendLine(preview)
                appendLine()
                appendLine("--- Model plan ---")
                appendLine("(waiting for model…)")
            }
        }
    }

    private fun showEmptyPagesTab() {
        pagesTabPane.tabs.clear()
        val placeholder = TextArea(
            "// No new page classes proposed — flow uses existing pages only.",
        ).apply {
            isEditable = false
            isWrapText = false
            style = GENERATED_TEXT_STYLE
        }
        pagesTabPane.tabs.add(
            Tab("(none)", placeholder).apply {
                isClosable = false
                userData = null
            },
        )
    }

    private fun rebuildPageTabs(pages: List<FlowOptimizerResponseParser.ProposedPage>) {
        pagesTabPane.tabs.clear()
        if (pages.isEmpty()) {
            showEmptyPagesTab()
            return
        }
        pages.forEach { page ->
            val editor = TextArea(page.source).apply {
                isEditable = true
                isWrapText = false
                style = GENERATED_TEXT_STYLE
                VBox.setVgrow(this, Priority.ALWAYS)
            }
            val tab = Tab("${page.className}.kt", editor).apply {
                isClosable = false
                userData = page.className
            }
            pagesTabPane.tabs.add(tab)
        }
        pagesTabPane.selectionModel.selectFirst()
    }

    private fun allPagesFromTabs(): List<FlowOptimizerResponseParser.ProposedPage> =
        pagesTabPane.tabs.mapNotNull { tab ->
            val className = tab.userData as? String ?: return@mapNotNull null
            val editor = tab.content as? TextArea ?: return@mapNotNull null
            val src = editor.text.trim()
            if (src.isBlank() || !src.contains("package ")) return@mapNotNull null
            FlowOptimizerResponseParser.ProposedPage(className = className, source = src)
        }

    private fun selectedPageFromTabs(): Pair<String, String>? {
        val tab = pagesTabPane.selectionModel.selectedItem ?: return null
        val className = tab.userData as? String ?: return null
        val editor = tab.content as? TextArea ?: return null
        val src = editor.text.trim()
        if (src.isBlank() || !src.contains("package ")) return null
        return className to src
    }

    private fun refreshAddPageButton() {
        val busy = runBtn.isDisable
        addPageBtn.isDisable = busy || selectedPageFromTabs() == null
        refactorBtn.isDisable = busy || refactorPromptArea.text.isBlank() || testArea.text.isBlank()
    }

    private fun startRefactor(
        runRefactor: (
            instructions: String,
            currentTest: String,
            currentPages: List<FlowOptimizerResponseParser.ProposedPage>,
            backend: OptimizerBackend,
            onStatus: (String) -> Unit,
            onComplete: (KotlinOptimizerRefactor.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
    ) {
        val instructions = refactorPromptArea.text.trim()
        if (instructions.isBlank()) {
            statusLabel.text = "Enter refactor instructions in the prompt"
            return
        }
        val currentTest = testArea.text.trim()
        if (currentTest.isBlank()) {
            statusLabel.text = "Optimized test tab is empty — run optimizer or paste a test first"
            return
        }
        setBusy(true)
        val backend = backendCombo.value ?: OptimizerBackend.GEMINI
        statusLabel.text = "Refactoring optimized test and page tab(s)…"
        runRefactor(
            instructions,
            currentTest,
            allPagesFromTabs(),
            backend,
            { raw -> onOptimizerProgress(raw) },
            { result ->
                runProgress.markPostProcessing()
                refreshProgressDisplay()
                runProgress.markComplete()
                refreshProgressDisplay()
                setBusy(false)
                bindRefactorResult(result)
            },
            { err ->
                setBusy(false)
                val cancelled = err is java.util.concurrent.CancellationException ||
                    err.message?.contains("cancel", ignoreCase = true) == true
                if (cancelled) {
                    statusLabel.text = "Refactor cancelled."
                } else {
                    statusLabel.text = err.message ?: err.toString()
                    Alert(Alert.AlertType.ERROR, err.message ?: err.toString(), ButtonType.OK).showAndWait()
                }
            },
        )
    }

    private fun bindRefactorResult(result: KotlinOptimizerRefactor.Result) {
        testArea.text = result.optimizedTest
        if (result.proposedPages.isNotEmpty()) {
            rebuildPageTabs(result.proposedPages)
        }
        applyTestBtn.isDisable = result.optimizedTest.isBlank()
        addTestToProjectBtn.isDisable = result.optimizedTest.isBlank()
        refreshAddPageButton()
        val warn = result.warnings.takeIf { it.isNotEmpty() }?.joinToString(" · ") { "⚠ $it" }.orEmpty()
        val pageCount = result.proposedPages.size
        statusLabel.text = buildString {
            append("Refactor done - $pageCount page tabs")
            if (warn.isNotBlank()) {
                append(" — ")
                append(warn)
            }
        }
    }

    private fun startRun(
        hint: String,
        runOptimize: (
            hint: String,
            backend: OptimizerBackend,
            onStatus: (String) -> Unit,
            onComplete: (KotlinFlowOptimizer.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
    ) {
        setBusy(true)
        val backend = backendCombo.value ?: OptimizerBackend.GEMINI
        statusLabel.text = when {
            llmOnly -> "Generating POM via LLM (Cursor/Gemini)…"
            com.example.locatorexplorer.recording.OptimizerContractFirstSettings.ENABLED ->
                "Running contract optimizer (deterministic)…"
            else -> "Generating POM plan, optimized test, and page classes…"
        }
        runOptimize(
            hint,
            backend,
            { raw -> onOptimizerProgress(raw) },
            { result ->
                runProgress.markPostProcessing()
                refreshProgressDisplay()
                runProgress.markComplete()
                refreshProgressDisplay()
                setBusy(false)
                bindResult(result)
            },
            { err ->
                setBusy(false)
                val cancelled = err is java.util.concurrent.CancellationException ||
                    err.message?.contains("cancel", ignoreCase = true) == true
                if (cancelled) {
                    statusLabel.text = "Optimizer cancelled."
                } else {
                    statusLabel.text = err.message ?: err.toString()
                    Alert(Alert.AlertType.ERROR, err.message ?: err.toString(), ButtonType.OK).showAndWait()
                }
            },
        )
    }

    fun notifyCancelled() {
        setBusy(false)
        statusLabel.text = "Optimizer cancelled."
    }

    private fun onOptimizerProgress(raw: String) {
        runProgress.onBackendMessage(raw)
        statusLabel.text = optimizerStatusLine(raw)
        refreshProgressDisplay()
    }

    private fun optimizerStatusLine(raw: String): String {
        val t = raw.trim()
        if (t.isBlank()) return statusLabel.text
        val friendly = when {
            t.contains("Cloud agent", ignoreCase = true) -> t
            t.contains("Cursor optimizer", ignoreCase = true) -> t
            t.contains("LLM optimizer:", ignoreCase = true) -> t
            t.contains("Contract optimizer:", ignoreCase = true) -> t
            t.contains("Gemini Optimizer", ignoreCase = true) -> t
            t.contains("Gemini (standard)", ignoreCase = true) -> "Gemini: generating POM (may take a few minutes)…"
            t.contains("Gemini: trying", ignoreCase = true) -> "Gemini: trying another model…"
            else -> return statusLabel.text
        }
        return if (friendly.length <= 120) friendly else friendly.take(117) + "…"
    }

    private fun refreshProgressDisplay() {
        progressBar.progress = runProgress.fraction()
        progressPercentLabel.text = runProgress.percentText()
        progressEtaLabel.text = runProgress.etaText()
    }

    private fun startProgressTicker() {
        progressTimeline?.stop()
        progressTimeline = Timeline(
            KeyFrame(Duration.seconds(1.0), { refreshProgressDisplay() }),
        ).apply {
            cycleCount = Timeline.INDEFINITE
            play()
        }
    }

    private fun stopProgressTicker() {
        progressTimeline?.stop()
        progressTimeline = null
    }

    private fun bindResult(result: KotlinFlowOptimizer.Result) {
        lastResult = result
        val warn = result.warnings.takeIf { it.isNotEmpty() }?.joinToString("\n") { "⚠ $it" }.orEmpty()
        planArea.text = buildString {
            append(result.planText)
            if (warn.isNotBlank()) {
                appendLine()
                appendLine()
                append(warn)
            }
        }
        testArea.text = result.optimizedTest
        rebuildPageTabs(result.proposedPages)
        applyTestBtn.isDisable = result.optimizedTest.isBlank()
        addTestToProjectBtn.isDisable = result.optimizedTest.isBlank()
        refreshAddPageButton()
        val pageCount = result.proposedPages.size
        statusLabel.text = "Done - $pageCount page tabs"
    }

    private fun setBusy(busy: Boolean) {
        runBtn.isDisable = busy
        generateLogsBtn.isDisable = busy
        refactorBtn.isDisable = busy
        backendCombo.isDisable = busy
        cancelBtn.isVisible = busy
        cancelBtn.isManaged = busy
        cancelBtn.isDisable = !busy
        applyTestBtn.isDisable = busy || testArea.text.isBlank()
        refreshAddPageButton()
        progressBox.isVisible = busy
        progressBox.isManaged = busy
        if (busy) {
            runProgress.reset()
            refreshProgressDisplay()
            startProgressTicker()
        } else {
            stopProgressTicker()
            refreshAddPageButton()
        }
    }
}