package com.example.locatorexplorer.ui

import com.example.locatorexplorer.config.AutomationFailurePlaybook
import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.AgentKotlinExtractor
import com.example.locatorexplorer.debug.DebugFixInstructions
import com.example.locatorexplorer.debug.DebugFixResponseParser
import com.example.locatorexplorer.debug.DebugRequestHeartbeat
import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.CursorSdkBridge
import com.example.locatorexplorer.debug.DebugAgentEvent
import com.example.locatorexplorer.debug.DebugAgentRequest
import com.example.locatorexplorer.debug.DebugBackend
import com.example.locatorexplorer.debug.GeminiChatTurn
import com.example.locatorexplorer.debug.GeminiDebugClient
import com.example.locatorexplorer.debug.GeminiChatOptions
import com.example.locatorexplorer.debug.GeminiDefaults
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Orientation
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.PasswordField
import javafx.scene.control.SplitPane
import javafx.scene.control.TextArea
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import java.nio.file.Path
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Interactive debug: Gemini API (default) or Cursor SDK for local file edits.
 */
class DebugAgentDialog(
    private val owner: Stage,
    private val projectRoot: Path,
    private val geminiApiKey: String,
    private val cursorApiKey: String,
    private val kotlinCode: () -> String,
    private val stepsSummary: () -> String,
    private val projectIndexSummary: () -> String,
    private val onGeminiKeyCommitted: (String) -> Unit = {},
    private val onCursorKeyCommitted: (String) -> Unit = {},
    private val customCodegenRules: String = "",
    private val projectRefactorContext: () -> String = { "" },
    private val onApplyKotlinToEditor: ((String) -> Unit)? = null,
    private val projectFileMode: Boolean = false,
    private val openFileRelativePath: () -> String? = { null },
    private val onPreviewProjectFile: (relativePath: String, content: String) -> Unit = { _, _ -> },
    private val onWriteProjectFile: (relativePath: String, content: String) -> String? = { _, _ -> "Not wired" },
) {
    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.NONE)
        title = "Debug assistant"
    }

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    private val backendCombo = ComboBox<DebugBackend>().apply {
        items.setAll(DebugBackend.GEMINI, DebugBackend.CURSOR_SDK)
        value = DebugBackend.GEMINI
        setOnAction { refreshApiKeyPrompt() }
    }

    private val statusDetailLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #444; -fx-font-size: 11px;"
    }
    private val statusDetailBox = VBox(statusDetailLabel).apply {
        isVisible = false
        isManaged = false
    }
    private val statusExpandBtn = Button("+").apply {
        minWidth = 28.0
        tooltip = javafx.scene.control.Tooltip("Show connection / backend status")
        setOnAction { toggleStatusDetails() }
    }
    private val footerDetailLabel = Label(
        "Gemini: aistudio.google.com/apikey · Cursor SDK: Python 3.10+ and pip install cursor-sdk",
    ).apply {
        isWrapText = true
        style = "-fx-text-fill: #666; -fx-font-size: 11px;"
    }
    private val footerDetailBox = VBox(footerDetailLabel).apply {
        isVisible = false
        isManaged = false
    }
    private val footerExpandBtn = Button("+").apply {
        minWidth = 28.0
        tooltip = javafx.scene.control.Tooltip("Show API setup hints")
        setOnAction { toggleFooterDetails() }
    }
    private val apiKeyField = PasswordField()
    private val connectBtn = Button("Connect")
    private val apiDetailBox = VBox(
        6.0,
        HBox(8.0, Label("Backend:"), backendCombo),
        HBox(8.0, Label("Key:").apply { minWidth = 36.0 }, apiKeyField).apply {
            HBox.setHgrow(apiKeyField, Priority.ALWAYS)
        },
    ).apply {
        isVisible = false
        isManaged = false
        padding = Insets(4.0, 0.0, 0.0, 0.0)
    }
    private val apiExpandBtn = Button("+").apply {
        minWidth = 28.0
        tooltip = javafx.scene.control.Tooltip("Show backend and API key")
        setOnAction { toggleApiDetails() }
    }
    private val errorsArea = TextArea().apply {
        promptText = "Paste compile errors, test failures, logcat, stack traces…"
        prefRowCount = 4
        isWrapText = true
        minHeight = 48.0
    }
    private val chatArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        minHeight = 80.0
        style = DEBUG_CHAT_STYLE
    }
    private val promptArea = TextArea().apply {
        promptText = "e.g. Explain this TestNG failure and suggest Kotlin fixes (no file edits)"
        prefRowCount = 3
        isWrapText = true
        minHeight = 48.0
    }

    private val sendBtn = Button("Send").apply { isDisable = true }
    private val applyKotlinBtn = Button("Apply last code to Kotlin editor").apply {
        isDisable = true
        setOnAction { applyLastAgentKotlin() }
    }
    private val structuredFixesCheck = CheckBox("Structured multi-file fix output").apply { isSelected = true }
    private val reviewFixesBtn = Button("Review proposed fixes…").apply {
        isDisable = true
        setOnAction { openFixReviewDialog() }
    }
    private val closeBtn = Button("Close")
    private var lastAgentReply: String = ""
    private var bridge: CursorSdkBridge? = null
    private var busy = false
    private var agentReady = false
    private val geminiHistory = mutableListOf<GeminiChatTurn>()
    private var geminiLastInteractionId: String? = null
    private var requestHeartbeat: DebugRequestHeartbeat? = null
    private var cursorStreamedText = false

    init {
        refreshApiKeyPrompt()
    }

    fun show() {
        sendBtn.setOnAction { sendMessage() }
        closeBtn.setOnAction { close() }
        connectBtn.setOnAction { connectAgent() }
        stage.setOnCloseRequest { close() }

        val errorsPane = VBox(4.0, Label("Errors / logs"), errorsArea).apply {
            VBox.setVgrow(errorsArea, Priority.ALWAYS)
            minHeight = 72.0
        }
        val conversationPane = VBox(4.0, Label("Conversation"), chatArea).apply {
            VBox.setVgrow(chatArea, Priority.ALWAYS)
            minHeight = 100.0
        }
        val instructionPane = VBox(4.0, Label("Instruction"), promptArea).apply {
            VBox.setVgrow(promptArea, Priority.ALWAYS)
            minHeight = 72.0
        }
        val bodySplit = SplitPane(errorsPane, conversationPane, instructionPane).apply {
            orientation = Orientation.VERTICAL
            setDividerPositions(0.24, 0.62)
            minHeight = 360.0
            VBox.setVgrow(this, Priority.ALWAYS)
        }

        val connectRow = HBox(8.0, apiExpandBtn, connectBtn).apply {
            val spacer = javafx.scene.layout.Region()
            HBox.setHgrow(spacer, Priority.ALWAYS)
            children.add(1, spacer)
        }

        val statusRow = HBox(4.0, statusExpandBtn, statusDetailBox).apply {
            HBox.setHgrow(statusDetailBox, Priority.ALWAYS)
        }
        val footerRow = HBox(4.0, footerExpandBtn, footerDetailBox).apply {
            HBox.setHgrow(footerDetailBox, Priority.ALWAYS)
        }

        structuredFixesCheck.isVisible = projectFileMode
        structuredFixesCheck.isManaged = projectFileMode
        reviewFixesBtn.isVisible = projectFileMode
        reviewFixesBtn.isManaged = projectFileMode
        val buttons = HBox(8.0, sendBtn, applyKotlinBtn).apply {
            if (projectFileMode) children.add(reviewFixesBtn)
            children.add(closeBtn)
        }
        val actionBlock: javafx.scene.Parent = if (projectFileMode) {
            VBox(4.0, structuredFixesCheck, buttons)
        } else {
            buttons
        }

        val root = VBox(
            8.0,
            Label(
                if (projectFileMode) {
                    "Project file debug — ${projectRoot.toAbsolutePath()}"
                } else {
                    "Capture draft debug — ${projectRoot.toAbsolutePath()}"
                },
            ).apply { isWrapText = true },
            statusRow,
            connectRow,
            apiDetailBox,
            bodySplit,
            actionBlock,
            footerRow,
        ).apply {
            padding = Insets(12.0)
            prefWidth = 720.0
            prefHeight = if (projectFileMode) 700.0 else 680.0
        }

        stage.minWidth = 520.0
        stage.minHeight = 480.0
        stage.scene = Scene(root)
        stage.show()

        if (resolvedApiKey().isNotBlank()) {
            setStatusDetail("Click Connect")
            connectAgent()
        } else {
            setStatusDetail(
                "Choose Gemini (recommended), paste API key, Connect, then Send. " +
                    "Gemini does not edit files on disk — use Cursor SDK for automatic project edits.",
            )
        }
    }

    private fun toggleApiDetails() {
        val show = !apiDetailBox.isVisible
        apiDetailBox.isVisible = show
        apiDetailBox.isManaged = show
        apiExpandBtn.text = if (show) "−" else "+"
    }

    private fun toggleStatusDetails() {
        val show = !statusDetailBox.isVisible
        statusDetailBox.isVisible = show
        statusDetailBox.isManaged = show
        statusExpandBtn.text = if (show) "−" else "+"
    }

    private fun toggleFooterDetails() {
        val show = !footerDetailBox.isVisible
        footerDetailBox.isVisible = show
        footerDetailBox.isManaged = show
        footerExpandBtn.text = if (show) "−" else "+"
    }

    private fun setStatusDetail(text: String) {
        statusDetailLabel.text = text
    }

    private fun refreshApiKeyPrompt() {
        when (backendCombo.value) {
            DebugBackend.GEMINI -> {
                apiKeyField.promptText = "Gemini API key (Google AI Studio)"
                apiKeyField.text = geminiApiKey.ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
                    .ifBlank { System.getenv("GOOGLE_API_KEY").orEmpty() }
            }
            DebugBackend.CURSOR,
            DebugBackend.CURSOR_SDK -> {
                apiKeyField.promptText = "Cursor API key"
                apiKeyField.text = cursorApiKey.ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }
            }
            null -> Unit
        }
        agentReady = false
        sendBtn.isDisable = true
    }

    private fun connectAgent() {
        val key = resolvedApiKey()
        if (key.isBlank()) {
            setStatusDetail("API key required — enter key, then Connect.")
            return
        }
        when (backendCombo.value) {
            DebugBackend.GEMINI -> connectGemini(key)
            DebugBackend.CURSOR -> connectCursorApi(key)
            DebugBackend.CURSOR_SDK -> connectCursorSdk(key)
            null -> Unit
        }
    }

    private fun connectGemini(key: String) {
        onGeminiKeyCommitted(key)
        bridge?.shutdown()
        bridge = null
        agentReady = false
        sendBtn.isDisable = true
        setStatusDetail("Validating Gemini key…")
        geminiLastInteractionId = null
        executor.submit {
            try {
                val ping = GeminiDebugClient.validateApiKey(key)
                geminiLastInteractionId = null
                Platform.runLater {
                    agentReady = true
                    sendBtn.isDisable = false
                    setStatusDetail(
                        "Gemini connected (${ping.modelUsed}). " +
                            "Send uses ${GeminiDefaults.MODEL} with model fallback.",
                    )
                }
            } catch (e: Exception) {
                Platform.runLater {
                    agentReady = false
                    sendBtn.isDisable = true
                    setStatusDetail("Gemini connection failed: ${e.message ?: e}")
                }
            }
        }
    }

    private fun connectCursorApi(key: String) {
        onCursorKeyCommitted(key)
        bridge?.shutdown()
        bridge = null
        agentReady = true
        sendBtn.isDisable = false
        setStatusDetail("Cursor API ready — chat only (no automatic file edits).")
    }

    private fun connectCursorSdk(key: String) {
        onCursorKeyCommitted(key)
        bridge?.shutdown()
        bridge = null
        agentReady = false
        sendBtn.isDisable = true
        setStatusDetail("Starting Cursor SDK bridge…")
        val b = CursorSdkBridge(projectRoot, key)
        bridge = b
        b.start { event -> Platform.runLater { handleCursorEvent(event) } }
    }

    private fun resolvedApiKey(): String = apiKeyField.text.trim().ifBlank {
        when (backendCombo.value) {
            DebugBackend.GEMINI -> geminiApiKey.ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
                .ifBlank { System.getenv("GOOGLE_API_KEY").orEmpty() }
            DebugBackend.CURSOR,
            DebugBackend.CURSOR_SDK -> cursorApiKey.ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }
            null -> ""
        }
    }

    private fun handleCursorEvent(event: DebugAgentEvent) {
        when (event) {
            is DebugAgentEvent.Ready -> {
                agentReady = true
                setStatusDetail("Cursor SDK connected — can edit files under project root.")
                sendBtn.isDisable = false
            }
            is DebugAgentEvent.TextDelta -> {
                cursorStreamedText = true
                appendChat("AGENT", event.text)
            }
            is DebugAgentEvent.Done -> {
                stopRequestHeartbeat()
                busy = false
                sendBtn.isDisable = !agentReady
                setStatusDetail("Cursor agent done (${event.status})")
                if (event.result.isNotBlank()) {
                    lastAgentReply = event.result
                    refreshApplyButtons(event.result)
                    if (!cursorStreamedText) {
                        appendChat("AGENT", event.result)
                    }
                }
                cursorStreamedText = false
            }
            is DebugAgentEvent.Error -> {
                stopRequestHeartbeat()
                busy = false
                agentReady = false
                sendBtn.isDisable = true
                setStatusDetail("Cursor SDK error: ${event.message}")
                cursorStreamedText = false
            }
        }
    }

    private fun sendMessage() {
        if (!agentReady || busy) return
        val instruction = promptArea.text.trim()
        if (instruction.isBlank()) return
        busy = true
        sendBtn.isDisable = true
        appendChat("YOU", instruction)
        promptArea.clear()
        when (backendCombo.value) {
            DebugBackend.GEMINI -> sendGemini(instruction)
            DebugBackend.CURSOR -> sendCursorApi(instruction)
            DebugBackend.CURSOR_SDK -> sendCursorSdk(instruction)
            null -> Unit
        }
    }

    private fun sendGemini(instruction: String) {
        beginRequestHeartbeat("Gemini thinking…")
        val key = resolvedApiKey()
        val system = buildGeminiSystemContext()
        executor.submit {
            try {
                val heartbeat = requestHeartbeat
                val result = GeminiDebugClient.chat(
                    apiKey = key,
                    systemContext = system,
                    history = geminiHistory.toList(),
                    userMessage = buildUserPayload(instruction),
                    previousInteractionId = null,
                    options = GeminiChatOptions.debugAssistant(),
                    onProgress = { msg -> heartbeat?.statusLine = msg },
                )
                geminiLastInteractionId = null
                geminiHistory += GeminiChatTurn("user", instruction)
                geminiHistory += GeminiChatTurn("model", result.text)
                Platform.runLater {
                    stopRequestHeartbeat()
                    busy = false
                    sendBtn.isDisable = !agentReady
                    setStatusDetail("Ready (${result.modelUsed} · ${result.apiUsed})")
                    lastAgentReply = result.text
                    refreshApplyButtons(result.text)
                    appendChat("AGENT", result.text)
                }
            } catch (e: Exception) {
                Platform.runLater {
                    stopRequestHeartbeat()
                    busy = false
                    sendBtn.isDisable = !agentReady
                    setStatusDetail("Gemini request failed: ${e.message ?: e}")
                }
            }
        }
    }

    private fun sendCursorApi(instruction: String) {
        beginRequestHeartbeat("Cursor thinking…")
        val key = resolvedApiKey()
        val system = buildGeminiSystemContext() + "\nChat only — do not modify files on disk.\n"
        val user = buildUserPayload(instruction)
        executor.submit {
            try {
                val result = CursorRefactorClient.prompt(
                    projectRoot = projectRoot,
                    cursorApiKey = key,
                    systemPrompt = system,
                    userMessage = user,
                    customCodegenRules = customCodegenRules,
                    maxWaitMinutes = 6,
                )
                Platform.runLater {
                    stopRequestHeartbeat()
                    busy = false
                    sendBtn.isDisable = !agentReady
                    setStatusDetail("Ready (Cursor · ${result.modelUsed})")
                    lastAgentReply = result.text
                    refreshApplyButtons(result.text)
                    appendChat("AGENT", result.text)
                }
            } catch (e: Exception) {
                Platform.runLater {
                    stopRequestHeartbeat()
                    busy = false
                    sendBtn.isDisable = !agentReady
                    setStatusDetail("Cursor request failed: ${e.message ?: e}")
                }
            }
        }
    }

    private fun sendCursorSdk(instruction: String) {
        cursorStreamedText = false
        val activeBridge = bridge
        if (activeBridge == null) {
            busy = false
            sendBtn.isDisable = !agentReady
            setStatusDetail("Cursor bridge not running — click Connect.")
            return
        }
        beginRequestHeartbeat("Cursor SDK working…")
        try {
            activeBridge.send(
                DebugAgentRequest(
                    instruction = instruction,
                    errors = errorsArea.text,
                    kotlin = kotlinCode(),
                    stepsSummary = stepsSummary(),
                    projectIndexSummary = projectIndexSummary(),
                ),
            )
        } catch (e: Exception) {
            stopRequestHeartbeat()
            busy = false
            sendBtn.isDisable = !agentReady
            setStatusDetail("Cursor send failed: ${e.message ?: e}")
        }
    }

    private fun beginRequestHeartbeat(initialStatus: String) {
        stopRequestHeartbeat()
        setStatusDetail(initialStatus)
        val hb = DebugRequestHeartbeat { elapsed, line ->
            Platform.runLater { setStatusDetail("$line (${elapsed}s)") }
        }
        hb.statusLine = initialStatus
        hb.start()
        requestHeartbeat = hb
    }

    private fun stopRequestHeartbeat() {
        requestHeartbeat?.stop()
        requestHeartbeat = null
    }

    private fun buildGeminiSystemContext(): String {
        val base = buildString {
            appendLine(AutomationFailurePlaybook.systemSection())
            appendLine()
            appendLine("You help debug Android Appium/TestNG Kotlin automation.")
            appendLine("Project root: ${projectRoot.toAbsolutePath()}")
            appendLine("Answer clearly: issue, root cause, fix steps, and Kotlin code to paste into the test.")
            appendLine("When providing Kotlin fixes, include a ```kotlin fence with runnable step code (WaitUtils / Config.resourceId).")
            appendLine("For Marriott search failures: use booking_search_bar_include + EditText, not sendKeys on placeholder TextView.")
            appendLine("Do not claim to have edited files unless using Cursor SDK.")
            val index = projectIndexSummary()
            if (index.isNotBlank()) appendLine(index)
            val refactor = projectRefactorContext().trim()
            if (refactor.isNotBlank()) {
                appendLine()
                appendLine("--- indexed project locators/pages ---")
                appendLine(refactor)
            }
        }
        val withRules = CodegenProjectRules.composeSystemContext(base, customCodegenRules)
        return if (projectFileMode && structuredFixesCheck.isSelected) {
            withRules + "\n" + DebugFixInstructions.systemAppendix
        } else {
            withRules
        }
    }

    private fun applyLastAgentKotlin() {
        val extracted = AgentKotlinExtractor.extract(lastAgentReply) ?: run {
            setStatusDetail("No Kotlin block found in last reply")
            return
        }
        onApplyKotlinToEditor?.invoke(extracted)
            ?: run { setStatusDetail("Editor hook not configured") }
    }

    private fun buildUserPayload(instruction: String): String = buildString {
        appendLine(instruction)
        if (projectFileMode && structuredFixesCheck.isSelected && errorsArea.text.trim().isNotBlank()) {
            appendLine()
            appendLine(DebugFixInstructions.userNudge())
        }
        val err = truncateTail(errorsArea.text.trim(), MAX_ERROR_CHARS)
        if (err.isNotBlank()) {
            appendLine()
            appendLine("--- errors / logs (tail) ---")
            appendLine(err)
        }
        openFileRelativePath()?.trim()?.takeIf { it.isNotBlank() }?.let { rel ->
            appendLine()
            appendLine("--- open file (relative) ---")
            appendLine(rel)
        }
        val kotlin = truncateTail(kotlinCode().trim(), MAX_KOTLIN_CHARS)
        if (kotlin.isNotBlank()) {
            appendLine()
            appendLine(
                if (projectFileMode) "--- open file content (tail) ---" else "--- generated kotlin (tail) ---",
            )
            appendLine(kotlin)
        }
        val steps = stepsSummary().trim()
        if (steps.isNotBlank()) {
            appendLine()
            appendLine("--- recorded steps ---")
            appendLine(steps)
        }
    }

    private fun truncateTail(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        return "[… ${text.length - maxChars} chars omitted …]\n" + text.takeLast(maxChars)
    }

    companion object {
        private const val MAX_ERROR_CHARS = 12_000
        private const val MAX_KOTLIN_CHARS = 14_000
        private const val DEBUG_CHAT_STYLE =
            "-fx-font-family: monospace; -fx-text-fill: navy; -fx-font-size: 13px; -fx-font-weight: normal;"
    }

    private fun appendChat(role: String, text: String) {
        if (role != "YOU" && role != "AGENT") return
        chatArea.appendText("$role: $text\n")
        chatArea.positionCaret(chatArea.text.length)
    }

    private fun refreshApplyButtons(reply: String) {
        applyKotlinBtn.isDisable = AgentKotlinExtractor.extract(reply) == null
        reviewFixesBtn.isDisable = !projectFileMode || !DebugFixResponseParser.hasProposals(reply)
    }

    private fun openFixReviewDialog() {
        val parsed = DebugFixResponseParser.parse(lastAgentReply)
        DebugFixReviewDialog(stage, projectRoot).show(
            parsed = parsed,
            onPreviewInEditor = onPreviewProjectFile,
            onWriteToDisk = onWriteProjectFile,
        )
    }

    private fun close() {
        stopRequestHeartbeat()
        bridge?.shutdown()
        bridge = null
        executor.shutdownNow()
        stage.close()
    }
}