package com.example.testflowexplorer.ui

import com.example.testflowexplorer.config.ExplorerSettings
import com.example.testflowexplorer.config.UserSettingsStore
import com.example.testflowexplorer.export.FlowOutlinePrinter
import com.example.testflowexplorer.export.MermaidExporter
import com.example.testflowexplorer.model.DiscoveredTest
import com.example.testflowexplorer.model.FlowNode
import com.example.testflowexplorer.model.TestFlowResult
import com.example.testflowexplorer.parse.KotlinPsiEnvironment
import com.example.testflowexplorer.parse.KotlinSourceIndex
import com.example.testflowexplorer.parse.TestFlowBuilder
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.SplitPane
import javafx.scene.control.Tab
import javafx.scene.control.TabPane
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.control.TitledPane
import javafx.scene.control.ToolBar
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import javafx.stage.Stage
import org.slf4j.LoggerFactory
import java.util.concurrent.Executors
import kotlin.io.path.exists

class MainView(private val stage: Stage) : BorderPane() {

  private val log = LoggerFactory.getLogger(MainView::class.java)
  private val executor = Executors.newSingleThreadExecutor()

  private var psiEnv: KotlinPsiEnvironment? = null
  private var discoveredTests: List<DiscoveredTest> = emptyList()
  private var lastResult: TestFlowResult? = null

  private val statusLabel = Label("Ready")
  private val repoField = TextField()
  private val sourceGlobField = TextField("automation/src/test/kotlin")
  private val testCombo = ComboBox<DiscoveredTest>().apply {
    isEditable = true
    promptText = "Pick or type test name"
    converter = object : javafx.util.StringConverter<DiscoveredTest>() {
      override fun toString(test: DiscoveredTest?): String =
          test?.let { TestFlowBuilder.displayLabel(it) }.orEmpty()
      override fun fromString(string: String?): DiscoveredTest? = null
    }
  }
  private val flowTree = FlowTreePane()
  private val summaryArea = TextArea().apply { isEditable = false; isWrapText = true }
  private val mermaidArea = TextArea().apply { isEditable = false }
  private val outlineArea = TextArea().apply { isEditable = false; isWrapText = true }

  init {
    padding = Insets(8.0)
    val settings = UserSettingsStore.loadOrDefault()
    repoField.text = settings.repositoryRoot.toString()
    sourceGlobField.text = settings.testSourceGlob

    top = buildToolbar()
    center = buildCenter()
    bottom = statusLabel

    flowTree.onNodeSelected = { showNodeDetail(it) }
    refreshIndex()
  }

  fun shutdown() {
    executor.shutdownNow()
    psiEnv?.close()
    psiEnv = null
  }

  private fun buildToolbar(): ToolBar {
    val scanBtn = Button("Scan repository").apply { setOnAction { refreshIndex() } }
    val analyzeBtn = Button("Build flow diagram").apply { setOnAction { analyzeSelectedTest() } }
    val saveSettingsBtn = Button("Save settings").apply { setOnAction { saveSettings() } }
    val copyMermaidBtn = Button("Copy Mermaid").apply { setOnAction { copyText(mermaidArea.text) } }
    val copyOutlineBtn = Button("Copy outline").apply { setOnAction { copyText(outlineArea.text) } }
    return ToolBar(scanBtn, analyzeBtn, saveSettingsBtn, copyMermaidBtn, copyOutlineBtn)
  }

  private fun buildCenter(): SplitPane {
    val settingsPane = TitledPane(
        "Repository settings",
        VBox(8.0,
            HBox(8.0, Label("Root:"), repoField, Button("Browse…").apply { setOnAction { pickRepo() } }).also {
              HBox.setHgrow(repoField, Priority.ALWAYS)
            },
            HBox(8.0, Label("Test sources (relative):"), sourceGlobField).also {
              HBox.setHgrow(sourceGlobField, Priority.ALWAYS)
            },
        ),
    ).apply { isExpanded = false }

    val inputBox = VBox(
        8.0,
        settingsPane,
        HBox(8.0, Label("Test:"), testCombo, Button("Build flow diagram").apply { setOnAction { analyzeSelectedTest() } }).also {
          HBox.setHgrow(testCombo, Priority.ALWAYS)
        },
    )

    val left = VBox(8.0, inputBox, flowTree).also { VBox.setVgrow(flowTree, Priority.ALWAYS) }

    val detailTabs = TabPane(
        Tab("Summary", summaryArea),
        Tab("Full outline", outlineArea),
        Tab("Mermaid flowchart", mermaidArea),
    )

    val split = SplitPane(left, detailTabs)
    split.setDividerPositions(0.45)
    return split
  }

  private fun pickRepo() {
    val chooser = DirectoryChooser().apply { title = "Select repository root" }
    val current = repoField.text.trim()
    if (current.isNotEmpty() && Path(current).exists()) {
      chooser.initialDirectory = Path(current).toFile()
    }
    val dir = chooser.showDialog(stage) ?: return
    repoField.text = dir.absolutePath
    refreshIndex()
  }

  private fun settings(): ExplorerSettings {
    val root = repoField.text.trim()
    require(root.isNotEmpty()) { "Repository root is required" }
    return ExplorerSettings(
        repositoryRoot = Path(root),
        testSourceGlob = sourceGlobField.text.trim().ifEmpty { "automation/src/test/kotlin" },
    )
  }

  private fun saveSettings() {
    runCatching {
      UserSettingsStore.save(settings())
      status("Settings saved to ${UserSettingsStore.settingsFilePath()}")
    }.onFailure { showError(it.message ?: it.toString()) }
  }

  private fun refreshIndex() {
    status("Scanning tests…")
    executor.execute {
      runCatching {
        psiEnv?.close()
        val env = KotlinPsiEnvironment()
        val index = KotlinSourceIndex(settings(), env)
        val tests = index.discoverTests()
        Pair(env to index, tests)
      }.onSuccess { (pair, tests) ->
        psiEnv = pair.first
        discoveredTests = tests
        Platform.runLater {
          testCombo.items.setAll(tests)
          if (tests.isNotEmpty() && testCombo.value == null) {
            testCombo.value = tests.first()
          }
          status("Found ${tests.size} TestNG test(s) under ${settings().testSourceRoot()}")
        }
      }.onFailure { err ->
        log.error("Scan failed", err)
        Platform.runLater { showError(err.message ?: err.toString()) }
      }
    }
  }

  private fun analyzeSelectedTest() {
    val editorText = testCombo.editor.text?.trim().orEmpty()
    val selected = testCombo.value
    val query = when {
      selected != null &&
          (editorText.isEmpty() || editorText == TestFlowBuilder.displayLabel(selected)) ->
        "${selected.className}.${selected.methodName}"
      editorText.isNotEmpty() -> TestFlowBuilder.normalizeTestQuery(editorText)
      selected != null -> "${selected.className}.${selected.methodName}"
      else -> ""
    }
    if (query.isEmpty()) {
      showError("Enter or select a test name")
      return
    }
    status("Building flow for '$query'…")
    executor.execute {
      runCatching {
        val env = psiEnv ?: KotlinPsiEnvironment().also { psiEnv = it }
        val index = KotlinSourceIndex(settings(), env)
        TestFlowBuilder(index).buildForQuery(query, index.discoverTests())
      }.onSuccess { result ->
        Platform.runLater { applyResult(result) }
      }.onFailure { err ->
        log.error("Analyze failed", err)
        Platform.runLater { showError(err.message ?: err.toString()) }
      }
    }
  }

  private fun applyResult(result: TestFlowResult) {
    lastResult = result
    flowTree.setFlowRoot(result.root)
    mermaidArea.text = MermaidExporter.flowchart(result.root)
    outlineArea.text = FlowOutlinePrinter.print(result.root)
    summaryArea.text = buildSummary(result)
    status(
        "Flow: ${result.testClass}.${result.testMethod} — " +
            "${result.root.descendantCount()} steps/actions/assertions in tree",
    )
  }

  private fun buildSummary(result: TestFlowResult): String = buildString {
    appendLine("Test: ${result.testClass}.${result.testMethod}")
    if (result.testDescription.isNotBlank()) appendLine("Description: ${result.testDescription}")
    appendLine("Source: ${result.sourceFile}")
    appendLine()
    appendLine("How to read this tree")
    appendLine("• Expand Main steps to see page objects and implementation detail.")
    appendLine("• Green = assertions/validation; orange = actions/waits; purple = page objects.")
    appendLine("• Select any node for source line hints and locators.")
    appendLine()
    appendLine("Use Full outline or Mermaid tabs to explain the test in reviews or documentation.")
  }

  private fun showNodeDetail(node: FlowNode) {
    summaryArea.text = buildString {
      appendLine("${node.kind.label}: ${node.title}")
      if (node.detail.isNotBlank()) {
        appendLine()
        appendLine(node.detail.trim())
      }
      if (node.sourceFile != null) {
        appendLine()
        val line = node.sourceLine?.let { ":$it" }.orEmpty()
        append("Source: ${node.sourceFile}$line")
      }
      if (node.locators.isNotEmpty()) {
        appendLine()
        appendLine()
        appendLine("Locators / resource IDs:")
        node.locators.forEach { appendLine("  • $it") }
      }
      if (node.children.isNotEmpty()) {
        appendLine()
        appendLine("Children (${node.children.size}):")
        node.children.take(12).forEach { appendLine("  • [${it.kind.label}] ${it.title}") }
        if (node.children.size > 12) appendLine("  • …")
      }
    }
  }

  private fun status(msg: String) {
    statusLabel.text = msg
  }

  private fun showError(msg: String) {
    status(msg)
    Alert(Alert.AlertType.ERROR, msg).showAndWait()
  }

  private fun copyText(text: String) {
    if (text.isBlank()) return
    Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString(text) })
    status("Copied to clipboard")
  }

  private fun Path(path: String) = java.nio.file.Path.of(path)
}
