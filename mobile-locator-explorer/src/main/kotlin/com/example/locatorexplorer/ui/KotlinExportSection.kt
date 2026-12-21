package com.example.locatorexplorer.ui

import com.example.locatorexplorer.config.FeatureFlags
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.recording.KotlinCodegenQuality
import javafx.geometry.Insets
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.CheckBox
import javafx.scene.control.Label
import com.example.locatorexplorer.ui.editor.CodeEditorTextFacade
import com.example.locatorexplorer.ui.editor.KotlinCodeEditorPane
import com.example.locatorexplorer.ui.editor.KotlinEditorCaretMapper
import com.example.locatorexplorer.ui.editor.KotlinEditorInsertUxSettings
import com.example.locatorexplorer.ui.editor.KotlinEditorSearch
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.Tooltip
import javafx.geometry.Orientation
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.scene.control.SplitPane

/**
 * Kotlin draft on Capture tab: save, generate, refresh, and editor.
 */
class KotlinExportSection(
    private val onRefresh: () -> String,
    private val onGenerate: () -> String,
    private val onSave: (String) -> Unit,
    private val onDebug: () -> Unit,
    private val panelTitle: String = "Generated Kotlin (copy into :automation)",
    private val fileEditorMode: Boolean = false,
) : VBox(6.0) {

    enum class EditorSurface { RECORDING_DRAFT, PROJECT_FILE }
    val surface: EditorSurface =
        if (fileEditorMode) EditorSurface.PROJECT_FILE else EditorSurface.RECORDING_DRAFT

    var onApplyCodePrompt: ((selectedText: String, prompt: String) -> Unit)? = null
    var onRefactorSelection: ((selectedText: String, hint: String) -> Unit)? = null
    var onTestGenerator: (() -> Unit)? = null
    var onAddPage: ((directory: String, pageClassName: String, kotlinSource: String) -> Unit)? = null
    var onAddTest: ((directory: String, testClassName: String, kotlinSource: String) -> Unit)? = null
    var onSavePage: ((directory: String, pageClassName: String, kotlinSource: String) -> Unit)? = null
    var onSaveTest: ((directory: String, testClassName: String, kotlinSource: String) -> Unit)? = null
    var onRefreshPage: ((directory: String, pageClassName: String) -> Unit)? = null
    var onRefreshTest: ((directory: String, testClassName: String) -> Unit)? = null
    var onIndexPreview: (() -> Unit)? = null
    var onOptimizeFlow: ((selectedText: String, hint: String) -> Unit)? = null
    /** LLM-only optimizer (OptimizerNew); always uses Cursor/Gemini, not contract pipeline. */
    var onOptimizeFlowLlm: ((selectedText: String, hint: String) -> Unit)? = null
    var onGenerateLogs: ((selectedText: String, fullEditorText: String) -> Unit)? = null
    var onTestSelectionOnDevice: ((selectedText: String) -> Unit)? = null
    var onCancelTestOnDevice: (() -> Unit)? = null
    var onCancelRefactor: (() -> Unit)? = null
    var onVerifyCompile: (() -> Unit)? = null
    var frameworkProfileProvider: (() -> FrameworkExportProfile?)? = null
    /** Optional full-file pass (e.g. page method arguments from project index). */
    var alignGeneratedKotlin: ((String) -> String)? = null

    private fun polish(text: String): KotlinCodegenQuality.PolishResult {
        if (fileEditorMode && !looksLikeKotlinBuffer(text)) {
            return KotlinCodegenQuality.PolishResult(code = text, warnings = emptyList())
        }
        var body = text
        alignGeneratedKotlin?.let { body = it(body) }
        return KotlinCodegenQuality.polishGeneratedKotlin(body, frameworkProfileProvider?.invoke())
    }

    private fun looksLikeKotlinBuffer(text: String): Boolean =
        text.contains("fun ") || text.contains("class ") || text.contains("package ") ||
            text.contains("import ") || text.trimStart().startsWith("@Test")

    val useProjectCodeCheck = CheckBox("Use existing project code").apply {
        style = "-fx-font-size: 11px;"
        isSelected = true
    }

    private val kotlinEditor = KotlinCodeEditorPane()
    /** TextArea-compatible facade for selection, caret, and external callers. */
    val textArea = CodeEditorTextFacade(kotlinEditor)

    private val statusLabel = Label().apply { style = "-fx-text-fill: #555; -fx-font-size: 10px;" }

    private var programmaticUpdate = false
    private var dirty = false

    private val saveBtn = Button(if (fileEditorMode) "Save file" else "Save").apply {
        setOnAction { saveDraft() }
    }

    private val verifyCompileBtn = Button("Verify compile").apply {
        tooltip = Tooltip(
            "Run Gradle compileTestKotlin on project root (on disk; unsaved open file overlaid briefly).",
        )
        isVisible = FeatureFlags.IN_TOOL_GRADLE_COMPILE_VERIFY_ENABLED
        isManaged = FeatureFlags.IN_TOOL_GRADLE_COMPILE_VERIFY_ENABLED
        setOnAction { onVerifyCompile?.invoke() }
    }

    private val refreshBtn = Button(if (fileEditorMode) "Reload file" else "Refresh export").apply {
        setOnAction {
            val msg = if (fileEditorMode) {
                "Reload file from disk and discard unsaved edits?"
            } else {
                "Replace editor with a fresh export from recorded steps?"
            }
            if (!confirmDiscardDirty(msg)) return@setOnAction
            setTextFromProgram(onRefresh(), if (fileEditorMode) "Reloaded" else "In sync with recording")
        }
    }

    private val generateBtn = Button("Generate Code").apply {
        setOnAction {
            if (dirty && !confirmDiscardDirty("Replace unsaved edits with generated code?")) return@setOnAction
            setTextFromProgram(onGenerate())
        }
    }

    private val debugBtn = Button("Debug").apply {
        setOnAction { onDebug() }
    }

    private val codeActionPromptField = TextArea().apply {
        promptText = "Multi-line instructions (e.g. fix stale locator, use BookingSearchPage with testData args)"
        prefRowCount = 4
        minHeight = 56.0
        maxHeight = 280.0
        isWrapText = true
        style = "-fx-font-size: 11px;"
    }

    private val applyCodePromptBtn = Button("Apply prompt").apply {
        setOnAction { applyCodePromptFromUi() }
    }

    private val refactorBtn = Button("Refactor").apply {
        setOnAction { refactorFromUi() }
        style = "-fx-font-weight: bold;"
    }

    private val cancelRefactorBtn = iconGlyphButton("✕", "Stop Refactor") {
        onCancelRefactor?.invoke()
    }.apply {
        isVisible = false
        isManaged = false
    }

    private val testOnDeviceBtn = Button("Test on device").apply {
        tooltip = javafx.scene.control.Tooltip(
            "Run selected step on device: WaitUtils, ScrollUtils, TapUtils, supported helpers (e.g. CalendarHelper.tapCalendarDay), hide keyboard, Back",
        )
        setOnAction { testSelectionFromUi() }
    }

    private val cancelTestOnDeviceBtn = iconGlyphButton("✕", "Stop Test on device") {
        onCancelTestOnDevice?.invoke()
    }.apply {
        isVisible = false
        isManaged = false
    }

    private val optimizerBtn = Button("Optimizer").apply {
        setOnAction { optimizeFromUi() }
    }

    private val optimizerNewBtn = Button("OptimizerNew").apply {
        tooltip = Tooltip("LLM-only POM optimizer (Cursor/Gemini); skips contract-first pipeline")
        setOnAction { optimizeNewFromUi() }
    }

    private val editorFindField = TextField().apply {
        promptText = "Find"
        prefColumnCount = 12
        maxWidth = Double.MAX_VALUE
        setOnAction { findNextInEditor() }
    }

    private val editorReplaceField = TextField().apply {
        promptText = "Replace with"
        prefColumnCount = 12
        maxWidth = Double.MAX_VALUE
        setOnAction { replaceOnceInEditor() }
    }

    private val editorFindBtn = Button("Find").apply {
        tooltip = Tooltip("Find next in Generated Kotlin (wraps, ignores case)")
        setOnAction { findNextInEditor() }
    }

    private val editorReplaceBtn = Button("Replace").apply {
        tooltip = Tooltip("Replace selected match, then find next")
        setOnAction { replaceOnceInEditor() }
    }

    private val editorReplaceAllBtn = Button("Replace all").apply {
        tooltip = Tooltip("Replace all matches in the editor")
        setOnAction { replaceAllInEditor() }
    }

    private val editorFindReplacePanel = HBox(
        6.0,
        editorFindField,
        editorFindBtn,
        editorReplaceField,
        editorReplaceBtn,
        editorReplaceAllBtn,
    ).apply {
        isVisible = false
        isManaged = false
        HBox.setHgrow(editorFindField, Priority.SOMETIMES)
        HBox.setHgrow(editorReplaceField, Priority.SOMETIMES)
    }

    private val editorFindReplaceBtn = Button("Find / Replace").apply {
        tooltip = Tooltip("Show find and replace in the Kotlin editor")
        setOnAction {
            val open = !editorFindReplacePanel.isVisible
            editorFindReplacePanel.isVisible = open
            editorFindReplacePanel.isManaged = open
            if (open) {
                editorFindField.requestFocus()
            }
        }
    }

    private val generateLogsBtn = Button("Generate Logs").apply {
        tooltip = Tooltip(
            "Add AutomationLog.step lines to selection or entire editor (tests + pages). Requires Analyze project.",
        )
        setOnAction { generateLogsFromUi() }
    }

    private val testGeneratorBtn = Button("Test Generator").apply {
        setOnAction { onTestGenerator?.invoke() }
    }

    val pageDirectoryField = TextField().apply {
        promptText = "Pages folder (e.g. …/src/test/kotlin/…/pages)"
    }

    val pageNameField = TextField().apply {
        promptText = "Page class name (e.g. RoomReservation)"
    }

    private val addPageBtn = Button("Add Page").apply {
        setOnAction { addPageFromUi() }
    }

    private val savePageBtn = iconDiskButton("Save page to Page name file (overwrite)") {
        savePageFromUi()
    }

    private val refreshPageBtn = iconGlyphButton("↻", "Reload page file from project into editor") {
        refreshPageFromUi()
    }

    val testDirectoryField = TextField().apply {
        promptText = "Tests folder (e.g. …/src/test/kotlin/…/tests)"
    }

    val testNameField = TextField().apply {
        promptText = "Test class name (e.g. RoomReservation)"
    }

    private val addTestBtn = Button("Add Test").apply {
        setOnAction { addTestFromUi() }
    }

    private val saveTestBtn = iconDiskButton("Save test to Test name file (overwrite)") {
        saveTestFromUi()
    }

    private val refreshTestBtn = iconGlyphButton("↻", "Reload test file from project into editor") {
        refreshTestFromUi()
    }

    private val undoBtn = Button("Undo").apply {
        setOnAction { kotlinUndo.undo() }
        isDisable = true
    }

    private val redoBtn = Button("Redo").apply {
        setOnAction { kotlinUndo.redo() }
        isDisable = true
    }

    private val indexPreviewBtn = Button("Index preview").apply {
        isVisible = !fileEditorMode
        isManaged = !fileEditorMode
        setOnAction { onIndexPreview?.invoke() }
    }

    private val pageRow = HBox(
        8.0,
        Label("Page path").apply { style = "-fx-font-size: 11px; min-width: 70px;" },
        pageDirectoryField,
    ).apply {
        HBox.setHgrow(pageDirectoryField, Priority.ALWAYS)
    }

    private val pageNameRow = HBox(
        8.0,
        Label("Page name").apply { style = "-fx-font-size: 11px; min-width: 70px;" },
        pageNameField,
        addPageBtn,
        savePageBtn,
        refreshPageBtn,
    ).apply {
        HBox.setHgrow(pageNameField, Priority.ALWAYS)
    }

    private val testRow = HBox(
        8.0,
        Label("Tests path").apply { style = "-fx-font-size: 11px; min-width: 70px;" },
        testDirectoryField,
    ).apply {
        HBox.setHgrow(testDirectoryField, Priority.ALWAYS)
    }

    private val testNameRow = HBox(
        8.0,
        Label("Test name").apply { style = "-fx-font-size: 11px; min-width: 70px;" },
        testNameField,
        addTestBtn,
        saveTestBtn,
        refreshTestBtn,
    ).apply {
        HBox.setHgrow(testNameField, Priority.ALWAYS)
    }

    private val promptActionRow = HBox(
        8.0,
        applyCodePromptBtn,
        testOnDeviceBtn,
        cancelTestOnDeviceBtn,
        refactorBtn,
        cancelRefactorBtn,
        generateLogsBtn,
        optimizerBtn,
        optimizerNewBtn,
        editorFindReplaceBtn,
    )

    private lateinit var kotlinUndo: TextAreaUndoSupport

    init {
        padding = Insets(0.0)
        minWidth = 180.0
        kotlinUndo = TextAreaUndoSupport(textArea.asTextUndoHost(), isProgrammatic = { programmaticUpdate })
        kotlinUndo.bind()
        kotlinEditor.onHighlightFinished = {
            javafx.application.Platform.runLater {
                if (!programmaticUpdate && dirty) {
                    statusLabel.text = unsavedStatusLine()
                }
            }
        }
        textArea.textProperty().addListener { _, _, _ ->
            if (!programmaticUpdate) {
                dirty = true
                statusLabel.text = unsavedStatusLine()
            }
            undoBtn.isDisable = !kotlinUndo.canUndo
            redoBtn.isDisable = !kotlinUndo.canRedo
        }
        val actionRow = HBox(
            8.0,
            useProjectCodeCheck,
            generateBtn,
            testGeneratorBtn,
            debugBtn,
            verifyCompileBtn,
            refreshBtn,
            undoBtn,
            redoBtn,
            saveBtn,
            indexPreviewBtn,
        ).apply {
            HBox.setHgrow(useProjectCodeCheck, Priority.ALWAYS)
        }
        val toolbarSection = CollapsibleSection(
            sectionTitle = "Toolbar",
            body = VBox(4.0, actionRow, statusLabel),
        )
        val actionPromptBody = VBox(
            4.0,
            Label("Drag split below to resize editor vs prompts.").apply { style = "-fx-font-size: 10px; -fx-text-fill: #666;" },
            codeActionPromptField,
            promptActionRow,
            editorFindReplacePanel,
        ).apply {
            VBox.setVgrow(codeActionPromptField, Priority.ALWAYS)
        }
        val actionPromptSection = CollapsibleSection(
            sectionTitle = "Action prompt",
            body = actionPromptBody,
        )
        val pathsSection = CollapsibleSection(
            sectionTitle = "Page & test paths",
            body = VBox(4.0, pageRow, pageNameRow, testRow, testNameRow),
        )
        val promptPane = VBox(
            4.0,
            actionPromptSection,
            pathsSection,
        ).apply {
            minHeight = 48.0
        }
        val editorPane = VBox(
            4.0,
            Label(
                if (fileEditorMode) {
                    "Edit project sources — Apply / Refactor / Optimizer (POM); Save file writes to disk"
                } else {
                    "Select code: Test on device, Apply prompt, Refactor, Generate Logs, or Optimizer (POM — whole flow + new pages)."
                },
            ).apply { style = "-fx-text-fill: #555; -fx-font-size: 10px;" },
            textArea.node,
        ).apply {
            VBox.setVgrow(textArea.node, Priority.ALWAYS)
            minHeight = 120.0
        }
        val editorSplit = SplitPane(promptPane, editorPane).apply {
            setOrientation(Orientation.VERTICAL)
            setDividerPositions(0.22)
        }
        VBox.setVgrow(editorSplit, Priority.ALWAYS)
        children.addAll(
            Label(panelTitle),
            toolbarSection,
            editorSplit,
        )
    }

    fun setText(text: String) = setTextFromProgram(text)

    fun setTextFromProgram(text: String, statusBase: String = "In sync with recording") {
        val polished = polish(text)
        programmaticUpdate = true
        val caret = if (text.isNotBlank()) KotlinStepEditor.caretAfterLastStep(text) else polished.code.length
        kotlinEditor.setTextProgrammatic(polished.code, caret)
        programmaticUpdate = false
        dirty = false
        kotlinUndo.resetHistory(polished.code)
        undoBtn.isDisable = !kotlinUndo.canUndo
        redoBtn.isDisable = !kotlinUndo.canRedo
        statusLabel.text = editorStatusLine(statusBase, polished.warnings)
    }

    private fun codegenStatusLine(base: String, warnings: List<String>): String =
        if (warnings.isEmpty()) base else "$base · Auto-fix: ${warnings.first()}${if (warnings.size > 1) " (+${warnings.size - 1})" else ""}"

    private fun unsavedStatusLine(): String = editorStatusLine("Unsaved edits", emptyList())

    private fun editorStatusLine(base: String, warnings: List<String>): String {
        val parts = mutableListOf<String>()
        parts += codegenStatusLine(base, warnings)
        val syntax = kotlinEditor.syntaxStatusLine()
        if (syntax.isNotBlank()) parts += syntax
        return parts.joinToString(" · ")
    }

    fun currentText(): String = textArea.text

    fun isDirty(): Boolean = dirty

    fun confirmReplaceIfNeeded(message: String): Boolean = confirmDiscardDirty(message)

    private fun applyPolishedBuffer(
        prePolishText: String,
        polished: KotlinCodegenQuality.PolishResult,
        caretOnPrePolish: Int,
        selectionOnPrePolish: Pair<Int, Int>? = null,
    ) {
        val code = polished.code
        programmaticUpdate = true
        if (KotlinEditorInsertUxSettings.ENABLED) {
            val caret = KotlinEditorCaretMapper.mapCaret(prePolishText, code, caretOnPrePolish)
            if (selectionOnPrePolish != null) {
                val (selStart, selEnd) = selectionOnPrePolish
                val mappedStart = KotlinEditorCaretMapper.mapCaret(prePolishText, code, selStart)
                val mappedEnd = KotlinEditorCaretMapper.mapCaret(prePolishText, code, selEnd)
                kotlinEditor.setTextAndRevealCaret(
                    text = code,
                    caret = caret,
                    selectionStart = mappedStart,
                    selectionEnd = mappedEnd,
                )
            } else {
                kotlinEditor.setTextAndRevealCaret(code, caret)
            }
        } else {
            textArea.text = code
            val caret = KotlinEditorCaretMapper.mapCaret(prePolishText, code, caretOnPrePolish)
            textArea.positionCaret(caret.coerceIn(0, code.length))
            if (selectionOnPrePolish != null) {
                val (selStart, selEnd) = selectionOnPrePolish
                val mappedStart = KotlinEditorCaretMapper.mapCaret(prePolishText, code, selStart)
                val mappedEnd = KotlinEditorCaretMapper.mapCaret(prePolishText, code, selEnd)
                textArea.selectRange(mappedStart, mappedEnd)
            }
        }
        programmaticUpdate = false
    }

    fun insertAgentStepAtCaret(stepComment: String, block: String): StepEditorApplyResult {
        val start = textArea.selection.start
        val end = textArea.selection.end
        kotlinUndo.captureForUndo(textArea.text)
        val (newText, result) = KotlinStepEditor.applyStepBlock(
            text = textArea.text,
            selectionStart = start,
            selectionEnd = end,
            stepComment = stepComment,
            block = block,
        )
        val polished = polish(newText)
        applyPolishedBuffer(newText, polished, result.caretAfter)
        dirty = true
        undoBtn.isDisable = !kotlinUndo.canUndo
        redoBtn.isDisable = !kotlinUndo.canRedo
        statusLabel.text = editorStatusLine("AI step inserted", polished.warnings)
        return result
    }

    fun insertOrReplaceRecordedStep(
        stepComment: String,
        block: String,
        imports: Set<String> = emptySet(),
    ): StepEditorApplyResult {
        kotlinUndo.captureForUndo(textArea.text)
        val merger = com.example.locatorexplorer.recording.KotlinImportMerger
        val cleanedBlock = merger.stripImportHintComments(block)
        val hinted = merger.parseImportHints(block)
        val mergedImports = (imports + hinted).filter { it.isNotBlank() }.toSet()
        val importMerge = merger.mergeMissingImportsWithShift(textArea.text, mergedImports)
        val withImports = importMerge.text
        val selStart = importMerge.adjustOffset(textArea.selection.start)
        val selEnd = importMerge.adjustOffset(textArea.selection.end)
        val (newText, result) = KotlinStepEditor.applyStepBlock(
            text = withImports,
            selectionStart = selStart,
            selectionEnd = selEnd,
            stepComment = stepComment,
            block = cleanedBlock,
        )
        val polished = polish(newText)
        applyPolishedBuffer(newText, polished, result.caretAfter)
        dirty = true
        undoBtn.isDisable = !kotlinUndo.canUndo
        redoBtn.isDisable = !kotlinUndo.canRedo
        statusLabel.text = editorStatusLine("Unsaved edits", polished.warnings)
        return result
    }

    fun planStepMutation(): StepMutationPlan =
        KotlinStepEditor.planMutation(
            text = textArea.text,
            selectionStart = textArea.selection.start,
            selectionEnd = textArea.selection.end,
        )

    fun selectedKotlinText(): String = textArea.selectedText

    fun codeActionPromptText(): String = codeActionPromptField.text.trimEnd()

    fun setCompileVerifyRunning(running: Boolean) {
        verifyCompileBtn.isDisable = running
        if (running) {
            statusLabel.text = "Gradle compile verify…"
        }
    }

    fun setTestOnDeviceRunning(running: Boolean) {
        testOnDeviceBtn.isDisable = running
        cancelTestOnDeviceBtn.isVisible = running
        cancelTestOnDeviceBtn.isManaged = running
        cancelTestOnDeviceBtn.isDisable = !running
        if (running) {
            statusLabel.text = "Running step on device… (✕ to stop)"
        }
    }

    fun setRefactorInProgress(running: Boolean) {
        refactorBtn.isDisable = running
        cancelRefactorBtn.isVisible = running
        cancelRefactorBtn.isManaged = running
        cancelRefactorBtn.isDisable = !running
        if (running) {
            statusLabel.text = "Refactoring… (✕ to stop)"
        }
    }

    fun setRefactorBusy(busy: Boolean) {
        refactorBtn.isDisable = busy
        generateLogsBtn.isDisable = busy
        optimizerBtn.isDisable = busy
        optimizerNewBtn.isDisable = busy
        applyCodePromptBtn.isDisable = busy
        if (!cancelTestOnDeviceBtn.isVisible) {
            testOnDeviceBtn.isDisable = busy
        }
        addPageBtn.isDisable = busy
        addTestBtn.isDisable = busy
        savePageBtn.isDisable = busy
        saveTestBtn.isDisable = busy
        refreshPageBtn.isDisable = busy
        refreshTestBtn.isDisable = busy
        if (FeatureFlags.IN_TOOL_GRADLE_COMPILE_VERIFY_ENABLED) {
            verifyCompileBtn.isDisable = busy
        }
        textArea.isDisable = busy
        statusLabel.text = if (busy) "Optimizer / refactor in progress…" else statusLabel.text
    }

    fun setDefaultPageDirectory(path: String) {
        if (pageDirectoryField.text.isBlank() && path.isNotBlank()) {
            pageDirectoryField.text = path
        }
    }

    fun setDefaultTestDirectory(path: String) {
        if (testDirectoryField.text.isBlank() && path.isNotBlank()) {
            testDirectoryField.text = path
        }
    }

    fun setSaveStatus(message: String) {
        statusLabel.text = message
    }

    fun markSavedOnDisk(message: String) {
        dirty = false
        statusLabel.text = message
    }

    @Deprecated("Use setSaveStatus", ReplaceWith("setSaveStatus(message)"))
    fun setPageSaveStatus(message: String) = setSaveStatus(message)

    private fun addPageFromUi() {
        val dir = pageDirectoryField.text.trim()
        val name = pageNameField.text.trim()
        val source = currentText()
        if (dir.isBlank()) {
            statusLabel.text = "Enter project page path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter page class name"
            return
        }
        if (source.isBlank()) {
            statusLabel.text = "Generate or record Kotlin before Add Page"
            return
        }
        onAddPage?.invoke(dir, name, source)
    }

    private fun savePageFromUi() {
        val dir = pageDirectoryField.text.trim()
        val name = pageNameField.text.trim()
        val source = currentText()
        if (dir.isBlank()) {
            statusLabel.text = "Enter project page path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter page class name"
            return
        }
        if (source.isBlank()) {
            statusLabel.text = "Nothing to save — editor is empty"
            return
        }
        onSavePage?.invoke(dir, name, source)
    }

    private fun refreshPageFromUi() {
        val dir = pageDirectoryField.text.trim()
        val name = pageNameField.text.trim()
        if (dir.isBlank()) {
            statusLabel.text = "Enter project page path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter page class name"
            return
        }
        if (!confirmDiscardDirty("Reload page file from project and discard unsaved edits?")) return
        onRefreshPage?.invoke(dir, name)
    }

    private fun addTestFromUi() {
        val dir = testDirectoryField.text.trim()
        val name = testNameField.text.trim()
        val source = currentText()
        if (dir.isBlank()) {
            statusLabel.text = "Enter tests path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter test class name"
            return
        }
        if (source.isBlank()) {
            statusLabel.text = "Generate or record Kotlin before Add Test"
            return
        }
        onAddTest?.invoke(dir, name, source)
    }

    private fun saveTestFromUi() {
        val dir = testDirectoryField.text.trim()
        val name = testNameField.text.trim()
        val source = currentText()
        if (dir.isBlank()) {
            statusLabel.text = "Enter tests path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter test class name"
            return
        }
        if (source.isBlank()) {
            statusLabel.text = "Nothing to save — editor is empty"
            return
        }
        onSaveTest?.invoke(dir, name, source)
    }

    private fun refreshTestFromUi() {
        val dir = testDirectoryField.text.trim()
        val name = testNameField.text.trim()
        if (dir.isBlank()) {
            statusLabel.text = "Enter tests path (folder)"
            return
        }
        if (name.isBlank()) {
            statusLabel.text = "Enter test class name"
            return
        }
        if (!confirmDiscardDirty("Reload test file from project and discard unsaved edits?")) return
        onRefreshTest?.invoke(dir, name)
    }

    private fun iconDiskButton(tooltipText: String, onAction: () -> Unit): Button =
        iconGlyphButton("💾", tooltipText, onAction)

    private fun iconGlyphButton(glyph: String, tooltipText: String, onAction: () -> Unit): Button =
        Button().apply {
            graphic = Label(glyph).apply { style = "-fx-font-size: 13px;" }
            tooltip = Tooltip(tooltipText)
            minWidth = 28.0
            maxWidth = 28.0
            prefWidth = 28.0
            setOnAction { onAction() }
        }

    private fun refactorFromUi() {
        val selected = textArea.selectedText
        if (selected.trim().isBlank()) {
            statusLabel.text = "Select one or more lines / steps to refactor"
            return
        }
        onRefactorSelection?.invoke(selected, codeActionPromptField.text.trimEnd())
    }

    private fun generateLogsFromUi() {
        val full = textArea.text
        if (full.isBlank()) {
            statusLabel.text = "Nothing to add logs to"
            return
        }
        val selected = textArea.selectedText
        onGenerateLogs?.invoke(selected, full)
    }

    private fun optimizeFromUi() {
        val selected = textArea.selectedText
        if (selected.trim().isBlank()) {
            statusLabel.text = "Select test body or all // Step lines for Optimizer"
            return
        }
        onOptimizeFlow?.invoke(selected, codeActionPromptField.text.trimEnd())
    }

    private fun optimizeNewFromUi() {
        val selected = textArea.selectedText
        if (selected.trim().isBlank()) {
            statusLabel.text = "Select test body or all // Step lines for OptimizerNew"
            return
        }
        onOptimizeFlowLlm?.invoke(selected, codeActionPromptField.text.trimEnd())
    }

    fun setOptimizerBusy(busy: Boolean) = setRefactorBusy(busy)

    fun applyFullEditorText(newText: String, statusNote: String) {
        kotlinUndo.captureForUndo(textArea.text)
        val polished = polish(newText)
        programmaticUpdate = true
        textArea.text = polished.code
        programmaticUpdate = false
        dirty = true
        undoBtn.isDisable = !kotlinUndo.canUndo
        redoBtn.isDisable = !kotlinUndo.canRedo
        statusLabel.text = editorStatusLine(statusNote, polished.warnings)
    }

    fun replaceSelectionWith(newText: String, statusNote: String = "Unsaved edits — step updated") {
        val start = textArea.selection.start
        val end = textArea.selection.end
        if (end <= start) return
        val before = textArea.text.substring(0, start)
        val after = textArea.text.substring(end)
        kotlinUndo.captureForUndo(textArea.text)
        val merged = before + newText + after
        val polished = if (com.example.locatorexplorer.recording.RefactorDataDrivenValidator
                .looksLikeWholeDataDrivenSnippet(newText)
        ) {
            KotlinCodegenQuality.polishGeneratedKotlin(
                merged,
                frameworkProfileProvider?.invoke(),
                preserveDataDrivenWholeBlock = true,
            )
        } else {
            polish(merged)
        }
        val insertEndOnMerged = (start + newText.length).coerceAtMost(merged.length)
        applyPolishedBuffer(
            prePolishText = merged,
            polished = polished,
            caretOnPrePolish = insertEndOnMerged,
            selectionOnPrePolish = start to insertEndOnMerged,
        )
        dirty = true
        undoBtn.isDisable = !kotlinUndo.canUndo
        redoBtn.isDisable = !kotlinUndo.canRedo
        statusLabel.text = editorStatusLine(statusNote, polished.warnings)
    }

    private fun testSelectionFromUi() {
        val selected = textArea.selectedText
        if (selected.trim().isBlank()) {
            statusLabel.text = "Select step line(s) to test on device"
            return
        }
        onTestSelectionOnDevice?.invoke(selected)
    }

    private fun findNextInEditor() {
        val query = editorFindField.text
        val result = KotlinEditorSearch.findNext(kotlinEditor, query)
        statusLabel.text = result.message.ifBlank { if (result.found) "Found" else "Not found" }
    }

    private fun replaceOnceInEditor() {
        kotlinUndo.captureForUndo(textArea.text)
        val result = KotlinEditorSearch.replaceSelection(
            kotlinEditor,
            editorFindField.text,
            editorReplaceField.text,
        )
        if (result.found || result.message.contains("jumped")) {
            dirty = true
            statusLabel.text = result.message
        } else {
            statusLabel.text = result.message
        }
    }

    private fun replaceAllInEditor() {
        val find = editorFindField.text
        if (find.isBlank()) {
            statusLabel.text = "Enter text to find"
            return
        }
        kotlinUndo.captureForUndo(textArea.text)
        val result = KotlinEditorSearch.replaceAll(kotlinEditor, find, editorReplaceField.text)
        if (result.found) {
            dirty = true
            statusLabel.text = result.message
        } else {
            statusLabel.text = result.message
        }
    }

    private fun applyCodePromptFromUi() {
        val selected = textArea.selectedText
        if (selected.trim().isBlank()) {
            statusLabel.text = "Select step line(s) in the editor first"
            return
        }
        val prompt = codeActionPromptField.text.trimEnd()
        if (prompt.isBlank()) {
            statusLabel.text = "Enter an instruction in Action prompt"
            return
        }
        onApplyCodePrompt?.invoke(selected, prompt)
    }

    private fun saveDraft() {
        onSave(textArea.text)
        if (!fileEditorMode) {
            dirty = false
            statusLabel.text = "Saved — used as generation context"
        }
    }

    private fun confirmDiscardDirty(message: String): Boolean {
        if (!dirty) return true
        val alert = Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL)
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK
    }
}