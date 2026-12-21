package com.example.locatorexplorer.ui

import com.example.locatorexplorer.recording.BddToExecutionStepsGenerator
import com.example.locatorexplorer.recording.KotlinTestCaseGenerator
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.Label
import javafx.scene.control.Tab
import javafx.scene.control.TabPane
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window

/**
 * Manual test-case steps → full Kotlin test (project index + Gemini).
 */
class TestGeneratorDialog(
    private val owner: Window?,
    initialSteps: String = "",
) {
    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.APPLICATION_MODAL)
        title = "Test Generator"
        minWidth = 520.0
        minHeight = 420.0
    }

    private val bddArea = TextArea(initialSteps).apply {
        promptText = """
            BDD / JIRA content — Pre-conditions, Given, When, And, Then…
            Or numbered steps to generate Kotlin directly (Generate on this tab).
        """.trimIndent()
        isWrapText = true
        style = "-fx-font-family: sans-serif; -fx-font-size: 12px;"
    }

    private val executionStepsArea = TextArea().apply {
        promptText = "Numbered execution steps appear here after Generate Steps — edit before Generate (Kotlin)."
        isWrapText = true
        style = "-fx-font-family: sans-serif; -fx-font-size: 12px;"
    }

    private val statusLabel = Label().apply {
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
        isWrapText = true
    }

    private val jiraUrlField = TextField().apply {
        promptText = "https://yourorg.atlassian.net/browse/PROJ-123"
    }
    private val extractJiraBtn = Button("Extract")
    private val generateStepsBtn = Button("Generate Steps")
    private val generateKotlinFromBddBtn = Button("Generate")
    private val generateKotlinFromStepsBtn = Button("Generate")
    private val cancelFromBddBtn = Button("Cancel")
    private val cancelFromStepsBtn = Button("Cancel")
    private val tabPane = TabPane()

    private var applied = false

    fun showAndRun(
        runGenerate: (
            steps: String,
            onStatus: (String) -> Unit,
            onComplete: (KotlinTestCaseGenerator.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        runExtractJira: (
            ticketUrl: String,
            onStatus: (String) -> Unit,
            onSteps: (String) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        runGenerateExecutionSteps: (
            bddText: String,
            onStatus: (String) -> Unit,
            onComplete: (BddToExecutionStepsGenerator.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        onApplied: (KotlinTestCaseGenerator.Result) -> Unit,
    ) {
        extractJiraBtn.setOnAction {
            val url = jiraUrlField.text.trim()
            if (url.isBlank()) {
                statusLabel.text = "Enter a JIRA ticket URL."
                return@setOnAction
            }
            if (bddArea.text.isNotBlank()) {
                val replace = Alert(Alert.AlertType.CONFIRMATION).apply {
                    title = "Replace steps?"
                    headerText = null
                    contentText = "Replace current BDD content with the JIRA extract?"
                    buttonTypes.setAll(ButtonType.YES, ButtonType.NO)
                }.showAndWait().orElse(ButtonType.NO) == ButtonType.YES
                if (!replace) return@setOnAction
            }
            setBddTabBusy(true)
            statusLabel.text = "Fetching JIRA description…"
            runExtractJira(
                url,
                { statusLabel.text = it },
                { text ->
                    setBddTabBusy(false)
                    bddArea.text = text
                },
                { err ->
                    setBddTabBusy(false)
                    statusLabel.text = err.message ?: err.toString()
                },
            )
        }

        generateStepsBtn.setOnAction {
            val bdd = bddArea.text.trim()
            if (bdd.isBlank()) {
                statusLabel.text = "Enter or Extract BDD test case content first."
                return@setOnAction
            }
            setBddTabBusy(true)
            statusLabel.text = "Converting BDD to execution steps…"
            runGenerateExecutionSteps(
                bdd,
                { statusLabel.text = it },
                { result ->
                    setBddTabBusy(false)
                    executionStepsArea.text = result.stepsText
                    tabPane.selectionModel.select(1)
                    statusLabel.text = buildString {
                        append("Execution steps ready")
                        if (result.modelUsed.isNotBlank()) append(" (${result.modelUsed} · ${result.tier})")
                        append(" — review tab, then Generate.")
                    }
                },
                { err ->
                    setBddTabBusy(false)
                    statusLabel.text = err.message ?: err.toString()
                },
            )
        }

        generateKotlinFromBddBtn.setOnAction {
            runKotlinGenerate(
                steps = bddArea.text.trim(),
                sourceLabel = "BDD",
                setBusy = { setBddTabBusy(it) },
                runGenerate = runGenerate,
                onApplied = onApplied,
            )
        }

        generateKotlinFromStepsBtn.setOnAction {
            runKotlinGenerate(
                steps = executionStepsArea.text.trim(),
                sourceLabel = "execution steps",
                setBusy = { setStepsTabBusy(it) },
                runGenerate = runGenerate,
                onApplied = onApplied,
            )
        }

        cancelFromBddBtn.setOnAction { stage.close() }
        cancelFromStepsBtn.setOnAction { stage.close() }

        val bddHint = Label(
            "BDD / JIRA source. Generate Steps → AI numbered steps (Execution steps tab). " +
                "Generate → Kotlin from this tab (unchanged).",
        ).apply {
            isWrapText = true
            style = "-fx-text-fill: #555; -fx-font-size: 11px;"
        }

        val stepsHint = Label(
            "Edit numbered steps, then Generate to produce Kotlin (uses steps from this tab only).",
        ).apply {
            isWrapText = true
            style = "-fx-text-fill: #555; -fx-font-size: 11px;"
        }

        val jiraRow = HBox(8.0, Label("JIRA ticket"), jiraUrlField, extractJiraBtn).apply {
            HBox.setHgrow(jiraUrlField, Priority.ALWAYS)
        }

        val bddButtonRow = HBox(8.0, generateStepsBtn, generateKotlinFromBddBtn, cancelFromBddBtn).apply {
            val spacer = javafx.scene.layout.Region()
            HBox.setHgrow(spacer, Priority.ALWAYS)
            children.add(1, spacer)
        }

        val stepsButtonRow = HBox(8.0, generateKotlinFromStepsBtn, cancelFromStepsBtn).apply {
            val spacer = javafx.scene.layout.Region()
            HBox.setHgrow(spacer, Priority.ALWAYS)
            children.add(0, spacer)
        }

        val bddTab = Tab("Test case (BDD)").apply {
            isClosable = false
            content = VBox(6.0, bddHint, jiraRow, bddArea, bddButtonRow).apply {
                VBox.setVgrow(bddArea, Priority.ALWAYS)
                bddArea.prefRowCount = 16
            }
        }

        val stepsTab = Tab("Execution steps").apply {
            isClosable = false
            content = VBox(6.0, stepsHint, executionStepsArea, stepsButtonRow).apply {
                VBox.setVgrow(executionStepsArea, Priority.ALWAYS)
                executionStepsArea.prefRowCount = 16
            }
        }

        tabPane.tabs.setAll(bddTab, stepsTab)

        val root = VBox(8.0, tabPane, statusLabel).apply {
            padding = Insets(12.0)
            VBox.setVgrow(tabPane, Priority.ALWAYS)
        }

        stage.scene = Scene(root, 680.0, 520.0)
        stage.showAndWait()
    }

    private fun runKotlinGenerate(
        steps: String,
        sourceLabel: String,
        setBusy: (Boolean) -> Unit,
        runGenerate: (
            steps: String,
            onStatus: (String) -> Unit,
            onComplete: (KotlinTestCaseGenerator.Result) -> Unit,
            onError: (Throwable) -> Unit,
        ) -> Unit,
        onApplied: (KotlinTestCaseGenerator.Result) -> Unit,
    ) {
        if (steps.isBlank()) {
            statusLabel.text = "Enter $sourceLabel first."
            return
        }
        setBusy(true)
        statusLabel.text = "Generating Kotlin from $sourceLabel (project index + Gemini)…"
        runGenerate(
            steps,
            { statusLabel.text = it },
            { result ->
                applied = true
                setBusy(false)
                statusLabel.text = buildString {
                    append("Generated (${result.source}")
                    if (result.modelUsed.isNotBlank()) append(" · ${result.modelUsed}")
                    append(")")
                    if (result.warnings.isNotEmpty()) {
                        appendLine()
                        append(result.warnings.take(4).joinToString(" · "))
                    }
                }
                onApplied(result)
                stage.close()
            },
            { err ->
                setBusy(false)
                statusLabel.text = err.message ?: err.toString()
            },
        )
    }

    private fun setBddTabBusy(busy: Boolean) {
        extractJiraBtn.isDisable = busy
        generateStepsBtn.isDisable = busy
        generateKotlinFromBddBtn.isDisable = busy
        cancelFromBddBtn.isDisable = busy
        bddArea.isEditable = !busy
        jiraUrlField.isEditable = !busy
    }

    private fun setStepsTabBusy(busy: Boolean) {
        generateKotlinFromStepsBtn.isDisable = busy
        cancelFromStepsBtn.isDisable = busy
        executionStepsArea.isEditable = !busy
    }
}