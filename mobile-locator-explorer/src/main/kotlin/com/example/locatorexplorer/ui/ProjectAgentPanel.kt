package com.example.locatorexplorer.ui

import com.example.locatorexplorer.config.AutomationFailurePlaybook
import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.AgentKotlinExtractor
import com.example.locatorexplorer.debug.DebugFixInstructions
import com.example.locatorexplorer.debug.DebugFixResponseParser
import com.example.locatorexplorer.debug.DebugRequestHeartbeat
import com.example.locatorexplorer.recording.KotlinContextTrimmer
import com.example.locatorexplorer.debug.CursorNetworkHints
import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.CursorSdkBridge
import com.example.locatorexplorer.debug.AgentOperationHandle
import com.example.locatorexplorer.debug.DebugAgentEvent
import com.example.locatorexplorer.debug.DebugAgentRequest
import com.example.locatorexplorer.debug.DebugBackend
import com.example.locatorexplorer.debug.GeminiChatOptions
import com.example.locatorexplorer.debug.GeminiChatTurn
import com.example.locatorexplorer.debug.GeminiDebugClient
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Orientation
import javafx.util.StringConverter
import javafx.scene.control.Button
import javafx.scene.control.CheckBox
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.SplitPane
import javafx.scene.control.TextArea
import javafx.scene.control.Tooltip
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.Window
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Android Studio–style project agent: chat beside the file editor using Project / framework API keys.
 */
class ProjectAgentPanel : VBox(6.0) {

    data class Binding(
        val projectRoot: () -> Path?,
        val geminiApiKey: () -> String,
        val cursorApiKey: () -> String,
        val customCodegenRules: () -> String,
        val frameworkProfile: () -> FrameworkExportProfile,
        val projectIndex: () -> ProjectKotlinIndex?,
        val openFileRelativePath: () -> String?,
        val editorText: () -> String,
        val selectedEditorText: () -> String,
        val onApplyKotlinToEditor: (String) -> Unit,
        val onPreviewProjectFile: (relativePath: String, content: String) -> Unit,
        val onWriteProjectFile: (relativePath: String, content: String) -> String?,
        val ownerWindow: () -> Window?,
    )

    private var binding: Binding? = null

    private val executor: ExecutorService = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "project-agent").apply { isDaemon = true }
    }

    private val backendCombo = ComboBox<DebugBackend>().apply {
        items.setAll(DebugBackend.GEMINI, DebugBackend.CURSOR, DebugBackend.CURSOR_SDK)
        value = DebugBackend.GEMINI
        maxWidth = Double.MAX_VALUE
        style = AGENT_FIELD_STYLE
        converter = object : StringConverter<DebugBackend>() {
            override fun toString(item: DebugBackend?): String = item?.label.orEmpty()
            override fun fromString(string: String?): DebugBackend? =
                DebugBackend.entries.find { it.label == string }
        }
        setOnAction {
            cancelActiveOperation(userInitiated = false)
            refreshBackendState()
        }
    }

    private val statusLabel = Label("Set project root and API keys in Project settings.").apply {
        isWrapText = true
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
    }

    private val backendDetailBox = VBox(4.0).apply {
        isVisible = false
        isManaged = false
    }

    private val backendExpandBtn = Button("+").apply {
        minWidth = 28.0
        tooltip = Tooltip("Show backend and connection status")
        setOnAction { toggleBackendDetails() }
    }

    private val chatArea = TextArea().apply {
        isEditable = false
        isWrapText = true
        style = AGENT_CHAT_STYLE
        minHeight = 200.0
        prefHeight = 320.0
        prefRowCount = 14
    }

    private val promptArea = TextArea().apply {
        promptText = "Ask about code, debugging, fixes, or automation plans…"
        prefRowCount = 5
        minHeight = 72.0
        isWrapText = true
        style = AGENT_FIELD_STYLE
    }

    private val includeSelectionCheck = CheckBox("Include editor selection").apply {
        isSelected = true
        style = AGENT_FIELD_STYLE
    }
    private val includeFullFileCheck = CheckBox("Include open file").apply {
        isSelected = true
        style = AGENT_FIELD_STYLE
    }
    private val errorsArea = TextArea().apply {
        promptText = "Optional: paste errors / stack trace"
        prefRowCount = 3
        minHeight = 56.0
        isWrapText = true
        style = AGENT_FIELD_STYLE
    }

    private val connectBtn = Button("Connect")
    private val cancelOpBtn = Button("✕").apply {
        minWidth = 28.0
        maxWidth = 28.0
        isDisable = true
        isVisible = false
        isManaged = false
        tooltip = Tooltip("Stop connect or in-flight request")
        setOnAction { cancelActiveOperation(userInitiated = true) }
    }
    private val sendBtn = Button("Send").apply { isDisable = true }
    private val newChatBtn = Button("New chat")
    private val applyCodeBtn = Button("Apply code").apply {
        isDisable = true
        tooltip = Tooltip("Apply Kotlin from the last agent reply (selection or insert at caret)")
    }
    private val structuredFixesCheck = CheckBox("Structured multi-file fix output").apply {
        isSelected = true
        style = AGENT_FIELD_STYLE
        tooltip = Tooltip("Ask the model for ---PROPOSED_FILE--- sections; review before writing to disk")
    }
    private val reviewFixesBtn = Button("Review proposed fixes…").apply {
        isDisable = true
        tooltip = Tooltip("Open per-file preview and controlled write (Project tab only)")
    }

    private var bridge: CursorSdkBridge? = null
    private var busy = false
    private var connecting = false
    private var agentReady = false
    private var activeOperation: AgentOperationHandle? = null
    private var activeOperationFuture: Future<*>? = null
    private var activeOperationBackend: DebugBackend? = null
    private val geminiHistory = mutableListOf<GeminiChatTurn>()
    private var lastAgentReply = ""
    private var requestHeartbeat: DebugRequestHeartbeat? = null
    private var cursorStreamedText = false

    init {
        padding = Insets(6.0)
        minWidth = 260.0
        prefWidth = 320.0

        val titleRow = HBox(
            8.0,
            Label("Agent").apply { style = "-fx-font-weight: bold;" },
            Region().also { HBox.setHgrow(it, Priority.ALWAYS) },
            newChatBtn,
        )

        val backendRow = HBox(8.0, Label("Backend:"), backendCombo).apply {
            HBox.setHgrow(backendCombo, Priority.ALWAYS)
        }
        backendDetailBox.children.setAll(backendRow, statusLabel)

        val backendToggleRow = HBox(4.0, backendExpandBtn, backendDetailBox).apply {
            HBox.setHgrow(backendDetailBox, Priority.ALWAYS)
        }

        val responsePane = VBox(4.0, Label("Response").apply { style = AGENT_FIELD_STYLE }, chatArea).apply {
            VBox.setVgrow(chatArea, Priority.ALWAYS)
            minHeight = 220.0
        }

        val errorsPane = VBox(4.0, Label("Errors / logs (optional)").apply { style = AGENT_FIELD_STYLE }, errorsArea).apply {
            VBox.setVgrow(errorsArea, Priority.ALWAYS)
            minHeight = 80.0
        }

        val promptPane = VBox(
            4.0,
            includeSelectionCheck,
            includeFullFileCheck,
            structuredFixesCheck,
            Label("Prompt").apply { style = AGENT_FIELD_STYLE },
            promptArea,
        ).apply {
            VBox.setVgrow(promptArea, Priority.ALWAYS)
            minHeight = 120.0
        }

        val inputSplit = SplitPane(errorsPane, promptPane).apply {
            orientation = Orientation.VERTICAL
            setDividerPositions(0.42)
            minHeight = 120.0
        }

        val agentSplit = SplitPane(responsePane, inputSplit).apply {
            orientation = Orientation.VERTICAL
            setDividerPositions(0.62)
            minHeight = 320.0
            VBox.setVgrow(this, Priority.ALWAYS)
        }

        val actionRow = HBox(8.0, connectBtn, cancelOpBtn, sendBtn, applyCodeBtn, reviewFixesBtn).apply {
            HBox.setHgrow(Region(), Priority.ALWAYS)
        }

        minHeight = 360.0
        children.addAll(
            titleRow,
            backendToggleRow,
            agentSplit,
            actionRow,
        )

        connectBtn.setOnAction { connectAgent() }
        sendBtn.setOnAction { sendMessage() }
        newChatBtn.setOnAction { startNewChat() }
        applyCodeBtn.setOnAction { applyLastKotlin() }
        reviewFixesBtn.setOnAction { openFixReviewDialog() }

        refreshBackendState()
    }

    fun bind(binding: Binding) {
        this.binding = binding
        refreshBackendState()
    }

    fun shutdown() {
        cancelActiveOperation(userInitiated = false)
        bridge?.shutdown()
        bridge = null
        executor.shutdownNow()
    }

    private fun toggleBackendDetails() {
        val show = !backendDetailBox.isVisible
        backendDetailBox.isVisible = show
        backendDetailBox.isManaged = show
        backendExpandBtn.text = if (show) "−" else "+"
    }

    private fun startNewChat() {
        geminiHistory.clear()
        chatArea.clear()
        lastAgentReply = ""
        applyCodeBtn.isDisable = true
        reviewFixesBtn.isDisable = true
        setStatus("New chat — history cleared.")
    }

    private fun refreshBackendState() {
        agentReady = false
        when (backendCombo.value) {
            DebugBackend.GEMINI -> {
                connectBtn.isDisable = connecting
                if (resolvedGeminiKey().isNotBlank()) {
                    agentReady = true
                    setStatus("Gemini — keys from Project settings. Click Connect to verify, or Send directly.")
                } else {
                    setStatus("Add Gemini API key under Project / framework settings.")
                }
            }
            DebugBackend.CURSOR -> {
                connectBtn.isDisable = connecting
                if (resolvedCursorKey().isNotBlank()) {
                    agentReady = true
                    setStatus("Cursor API — key from Project settings. Chat only (no file edits); Connect optional.")
                } else {
                    setStatus("Add Cursor API key under Project / framework settings.")
                }
            }
            DebugBackend.CURSOR_SDK -> {
                if (resolvedCursorKey().isBlank()) {
                    setStatus("Add Cursor API key under Project / framework settings, then Connect.")
                } else {
                    setStatus("Cursor SDK — click Connect to edit files under project root.")
                }
                connectBtn.isDisable = connecting
            }
            null -> Unit
        }
        refreshActionButtons()
    }

    private fun connectAgent() {
        if (busy) {
            setStatus("Request in progress — wait, or press ✕ to cancel before Connect.")
            return
        }
        if (connecting) {
            cancelActiveOperation(userInitiated = false)
        }
        val root = binding?.projectRoot?.invoke()
        if (root == null || !root.toFile().exists()) {
            setStatus("Set a valid project root first.")
            return
        }
        when (backendCombo.value) {
            DebugBackend.GEMINI -> connectGemini()
            DebugBackend.CURSOR -> connectCursorApi(root)
            DebugBackend.CURSOR_SDK -> connectCursorSdk(root)
            null -> Unit
        }
    }

    private fun connectGemini() {
        val key = resolvedGeminiKey()
        if (key.isBlank()) {
            setStatus("Gemini API key required in Project settings.")
            return
        }
        bridge?.shutdown()
        bridge = null
        val op = beginTrackedOperation(DebugBackend.GEMINI, connect = true)
        setStatus("Validating Gemini key…")
        beginConnectHeartbeat("Validating Gemini key…")
        activeOperationFuture = executor.submit {
            try {
                val heartbeat = requestHeartbeat
                val ping = GeminiDebugClient.validateApiKey(
                    apiKey = key,
                    isCancelled = op::isCancelled,
                    onProgress = { msg -> heartbeat?.statusLine = msg },
                )
                Platform.runLater {
                    if (op.isCancelled()) return@runLater
                    finishConnectAttempt()
                    agentReady = true
                    setStatus("Gemini ready (${ping.modelUsed}).")
                    refreshActionButtons()
                }
            } catch (e: CancellationException) {
                Platform.runLater { finishConnectCancelled(userInitiated = false) }
            } catch (e: Exception) {
                Platform.runLater {
                    if (op.isCancelled()) {
                        finishConnectCancelled(userInitiated = false)
                        return@runLater
                    }
                    finishConnectAttempt()
                    agentReady = resolvedGeminiKey().isNotBlank()
                    setStatus("Gemini: ${e.message ?: e} — you can still try Send.")
                    refreshActionButtons()
                }
            }
        }
    }

    private fun connectCursorApi(root: Path) {
        val key = resolvedCursorKey()
        if (key.isBlank()) {
            setStatus("Cursor API key required in Project settings.")
            return
        }
        bridge?.shutdown()
        bridge = null
        agentReady = true
        setStatus("Cursor API ready — project ${root.fileName}. Chat responses only.")
        refreshActionButtons()
    }

    private fun connectCursorSdk(root: Path) {
        val key = resolvedCursorKey()
        if (key.isBlank()) {
            setStatus("Cursor API key required in Project settings.")
            return
        }
        bridge?.shutdown()
        bridge = null
        beginTrackedOperation(DebugBackend.CURSOR_SDK, connect = true)
        agentReady = false
        setStatus("Starting Cursor SDK…")
        beginConnectHeartbeat("Starting Cursor SDK…")
        refreshActionButtons()
        val b = CursorSdkBridge(root, key)
        bridge = b
        b.start { event -> Platform.runLater { handleCursorSdkEvent(event) } }
    }

    private fun handleCursorSdkEvent(event: DebugAgentEvent) {
        when (event) {
            is DebugAgentEvent.Ready -> {
                finishConnectAttempt()
                agentReady = true
                setStatus("Cursor connected — can modify project files.")
                refreshActionButtons()
            }
            is DebugAgentEvent.TextDelta -> {
                cursorStreamedText = true
                appendChat("Agent", event.text)
            }
            is DebugAgentEvent.Done -> {
                stopRequestHeartbeat()
                busy = false
                clearActiveOperationIfIdle()
                setStatus("Cursor done (${event.status})")
                if (event.result.isNotBlank()) {
                    lastAgentReply = event.result
                    refreshApplyButtons(event.result)
                    if (!cursorStreamedText) {
                        appendChat("Agent", event.result)
                    }
                }
                cursorStreamedText = false
                refreshActionButtons()
            }
            is DebugAgentEvent.Error -> {
                stopRequestHeartbeat()
                busy = false
                clearActiveOperationIfIdle()
                if (connecting) {
                    finishConnectAttempt()
                } else {
                    agentReady = false
                }
                setStatus(CursorNetworkHints.enhance("Cursor error: ${event.message}"))
                cursorStreamedText = false
                refreshActionButtons()
            }
        }
    }

    private fun sendMessage() {
        if (busy) {
            setStatus("Request already in progress…")
            ensureStatusVisible()
            return
        }
        if (backendCombo.value == DebugBackend.CURSOR_SDK && !agentReady) {
            setStatus("Connect Cursor SDK first.")
            return
        }
        if (backendCombo.value == DebugBackend.CURSOR && resolvedCursorKey().isBlank()) {
            setStatus("Cursor API key required in Project settings.")
            return
        }
        if (backendCombo.value == DebugBackend.CURSOR) {
            val root = binding?.projectRoot?.invoke()
            if (root == null || !root.toFile().exists()) {
                setStatus("Set a valid project root first.")
                return
            }
        }
        if (backendCombo.value == DebugBackend.GEMINI && resolvedGeminiKey().isBlank()) {
            setStatus("Gemini API key required.")
            return
        }
        val instruction = promptArea.text.trim()
        if (instruction.isBlank()) return
        busy = true
        beginTrackedOperation(backendCombo.value!!, connect = false)
        refreshActionButtons()
        appendChat("You", instruction)
        setStatus(
            when (backendCombo.value) {
                DebugBackend.GEMINI -> "Gemini thinking…"
                DebugBackend.CURSOR -> "Cursor thinking…"
                DebugBackend.CURSOR_SDK -> "Cursor SDK working…"
                null -> "Sending…"
            },
        )
        ensureStatusVisible()
        promptArea.clear()
        when (backendCombo.value) {
            DebugBackend.GEMINI -> sendGemini(instruction)
            DebugBackend.CURSOR -> sendCursorApi(instruction)
            DebugBackend.CURSOR_SDK -> sendCursorSdk(instruction)
            null -> abortSendBeforeDispatch("Choose a backend.")
        }
    }

    private fun sendGemini(instruction: String) {
        beginRequestHeartbeat("Gemini thinking…")
        val key = resolvedGeminiKey()
        val system = buildSystemContext()
        val user = buildUserPayload(instruction)
        val op = activeOperation ?: AgentOperationHandle()
        activeOperationFuture = executor.submit {
            try {
                val heartbeat = requestHeartbeat
                val result = GeminiDebugClient.chat(
                    apiKey = key,
                    systemContext = system,
                    history = geminiHistory.toList(),
                    userMessage = user,
                    previousInteractionId = null,
                    options = GeminiChatOptions.debugAssistant(),
                    onProgress = { msg -> heartbeat?.statusLine = msg },
                    isCancelled = op::isCancelled,
                )
                geminiHistory += GeminiChatTurn("user", instruction)
                geminiHistory += GeminiChatTurn("model", result.text)
                Platform.runLater {
                    if (op.isCancelled()) {
                        finishSendCancelled(interrupted = true)
                        return@runLater
                    }
                    stopRequestHeartbeat()
                    busy = false
                    clearActiveOperationIfIdle()
                    agentReady = true
                    if (result.text.isBlank()) {
                        reportSendFailure("Gemini returned an empty response — try again.")
                    } else {
                        lastAgentReply = result.text
                        refreshApplyButtons(result.text)
                        setStatus("Ready (${result.modelUsed})")
                        appendChat("Agent", result.text)
                    }
                    refreshActionButtons()
                }
            } catch (e: CancellationException) {
                Platform.runLater { finishSendCancelled(interrupted = true) }
            } catch (e: Exception) {
                Platform.runLater {
                    if (op.isCancelled()) {
                        finishSendCancelled(interrupted = true)
                        return@runLater
                    }
                    stopRequestHeartbeat()
                    busy = false
                    clearActiveOperationIfIdle()
                    reportSendFailure("Request failed: ${e.message ?: e}")
                    refreshActionButtons()
                }
            }
        }
    }

    private fun sendCursorApi(instruction: String) {
        val b = binding
        if (b == null) {
            abortSendBeforeDispatch("Agent is not wired to the project UI.")
            return
        }
        val root = b.projectRoot()
        if (root == null || !root.toFile().exists()) {
            abortSendBeforeDispatch("Set a valid project root first.")
            return
        }
        val key = resolvedCursorKey()
        beginRequestHeartbeat("Cursor thinking…")
        val system = buildString {
            append(buildSystemContext())
            appendLine()
            appendLine("Chat-only: do not create or modify files. Answer in plain text and ```kotlin fences when needed.")
        }
        val userMessage = buildCursorApiUserMessage(instruction)
        val op = activeOperation ?: AgentOperationHandle()
        activeOperationFuture = executor.submit {
            try {
                if (op.isCancelled()) throw CancellationException("Cancelled")
                val result = CursorRefactorClient.prompt(
                    projectRoot = root,
                    cursorApiKey = key,
                    systemPrompt = system,
                    userMessage = userMessage,
                    customCodegenRules = b.customCodegenRules(),
                    maxWaitMinutes = 6,
                )
                if (op.isCancelled()) throw CancellationException("Cancelled")
                geminiHistory += GeminiChatTurn("user", instruction)
                geminiHistory += GeminiChatTurn("model", result.text)
                Platform.runLater {
                    stopRequestHeartbeat()
                    busy = false
                    clearActiveOperationIfIdle()
                    agentReady = true
                    lastAgentReply = result.text
                    refreshApplyButtons(result.text)
                    setStatus("Ready (Cursor · ${result.modelUsed})")
                    appendChat("Agent", result.text)
                    refreshActionButtons()
                }
            } catch (e: CancellationException) {
                Platform.runLater { finishSendCancelled(interrupted = true) }
            } catch (e: Exception) {
                Platform.runLater {
                    if (op.isCancelled()) {
                        finishSendCancelled(interrupted = true)
                        return@runLater
                    }
                    stopRequestHeartbeat()
                    busy = false
                    clearActiveOperationIfIdle()
                    reportSendFailure("Cursor request failed: ${e.message ?: e}")
                    refreshActionButtons()
                }
            }
        }
    }

    private fun buildCursorApiUserMessage(instruction: String): String = buildString {
        if (geminiHistory.isNotEmpty()) {
            appendLine("--- conversation ---")
            geminiHistory.forEach { turn ->
                appendLine("${turn.role}: ${turn.text}")
            }
            appendLine("--- end conversation ---")
            appendLine()
        }
        append(buildUserPayload(instruction))
    }

    private fun sendCursorSdk(instruction: String) {
        val b = binding
        if (b == null) {
            abortSendBeforeDispatch("Agent is not wired to the project UI.")
            return
        }
        val root = b.projectRoot()
        if (root == null || !root.toFile().exists()) {
            abortSendBeforeDispatch("Set a valid project root first.")
            return
        }
        cursorStreamedText = false
        beginRequestHeartbeat("Cursor SDK working…")
        bridge?.send(
            DebugAgentRequest(
                instruction = buildUserPayload(instruction),
                errors = errorsArea.text.trim(),
                kotlin = editorPayloadForCursor(),
                stepsSummary = "",
                projectIndexSummary = b.projectIndex()?.summaryLines()?.joinToString("\n").orEmpty(),
            ),
        ) ?: run {
            stopRequestHeartbeat()
            busy = false
            clearActiveOperationIfIdle()
            setStatus("Cursor bridge not running — Connect first.")
            refreshActionButtons()
        }
    }

    private fun beginTrackedOperation(backend: DebugBackend, connect: Boolean): AgentOperationHandle {
        val op = AgentOperationHandle()
        activeOperation?.cancel()
        activeOperationFuture?.cancel(true)
        activeOperation = op
        activeOperationBackend = backend
        if (connect) {
            connecting = true
        } else {
            connecting = false
        }
        refreshActionButtons()
        return op
    }

    private fun cancelActiveOperation(userInitiated: Boolean) {
        if (connecting && backendCombo.value == DebugBackend.CURSOR_SDK) {
            bridge?.shutdown()
            bridge = null
            agentReady = false
        }
        activeOperation?.cancel()
        activeOperationFuture?.cancel(true)
        activeOperationFuture = null
        val wasConnect = connecting
        val wasBusy = busy
        connecting = false
        busy = false
        stopRequestHeartbeat()
        activeOperation = null
        activeOperationBackend = null
        if (userInitiated) {
            setStatus(
                when {
                    wasConnect -> "Connect cancelled."
                    wasBusy -> "Request cancelled."
                    else -> "Nothing in progress."
                },
            )
            if (wasBusy) {
                appendChat("Agent", "[cancelled] Stopped by user.")
            }
            when (backendCombo.value) {
                DebugBackend.GEMINI -> agentReady = resolvedGeminiKey().isNotBlank()
                DebugBackend.CURSOR -> agentReady = resolvedCursorKey().isNotBlank()
                DebugBackend.CURSOR_SDK -> Unit
                null -> Unit
            }
            refreshActionButtons()
        } else {
            if (wasBusy) {
                appendChat(
                    "Agent",
                    "[cancelled] Request interrupted (backend changed or new Connect). Press Send again.",
                )
            }
            refreshBackendState()
        }
    }

    private fun finishConnectAttempt() {
        connecting = false
        stopRequestHeartbeat()
        activeOperation = null
        activeOperationFuture = null
        activeOperationBackend = null
        connectBtn.isDisable = false
        updateCancelButton()
    }

    private fun finishConnectCancelled(userInitiated: Boolean) {
        finishConnectAttempt()
        if (userInitiated) {
            setStatus("Connect cancelled.")
        }
        refreshActionButtons()
    }

    private fun finishSendCancelled(interrupted: Boolean) {
        stopRequestHeartbeat()
        busy = false
        clearActiveOperationIfIdle()
        if (interrupted) {
            setStatus("Request did not complete — see Response below.")
            ensureStatusVisible()
            appendChat(
                "Agent",
                "[cancelled] Request was interrupted before a reply arrived. Press Send again.",
            )
        }
        refreshActionButtons()
    }

    private fun abortSendBeforeDispatch(message: String) {
        busy = false
        activeOperation?.cancel()
        activeOperation = null
        activeOperationFuture = null
        activeOperationBackend = null
        connecting = false
        stopRequestHeartbeat()
        reportSendFailure(message)
        refreshActionButtons()
    }

    private fun reportSendFailure(message: String) {
        setStatus(message)
        ensureStatusVisible()
        appendChat("Agent", message)
    }

    private fun clearActiveOperationIfIdle() {
        if (!connecting && !busy) {
            activeOperation = null
            activeOperationFuture = null
            activeOperationBackend = null
        }
        updateCancelButton()
    }

    private fun refreshActionButtons() {
        val backend = backendCombo.value
        val canSend = when (backend) {
            DebugBackend.GEMINI -> resolvedGeminiKey().isNotBlank()
            DebugBackend.CURSOR -> resolvedCursorKey().isNotBlank()
            DebugBackend.CURSOR_SDK -> agentReady
            null -> false
        }
        val blockedByInFlight = (busy || connecting) &&
            activeOperationBackend != null &&
            activeOperationBackend == backend
        sendBtn.isDisable = !canSend || blockedByInFlight
        connectBtn.isDisable = connecting && activeOperationBackend == backend
        updateCancelButton()
    }

    private fun updateCancelButton() {
        val show = (busy || connecting) && activeOperation != null
        cancelOpBtn.isVisible = show
        cancelOpBtn.isManaged = show
        cancelOpBtn.isDisable = !show
    }

    private fun beginConnectHeartbeat(initialStatus: String) {
        beginRequestHeartbeat(initialStatus)
    }

    private fun beginRequestHeartbeat(initialStatus: String) {
        stopRequestHeartbeat()
        setStatus(initialStatus)
        val hb = DebugRequestHeartbeat { elapsed, line ->
            Platform.runLater { setStatus("$line (${elapsed}s)") }
        }
        hb.statusLine = initialStatus
        hb.start()
        requestHeartbeat = hb
    }

    private fun stopRequestHeartbeat() {
        requestHeartbeat?.stop()
        requestHeartbeat = null
    }

    private fun buildSystemContext(): String {
        val b = binding
        val root = b?.projectRoot()?.toAbsolutePath()?.toString().orEmpty()
        val base = buildString {
            appendLine(AutomationFailurePlaybook.systemSection())
            appendLine()
            appendLine("You are a project-aware coding assistant for Android Appium/TestNG Kotlin automation.")
            if (root.isNotBlank()) appendLine("Project root on disk: $root")
            appendLine("Help with: explaining code, debugging, suggesting fixes, and crisp automation plans.")
            appendLine("For plans: state REUSE vs EXTEND (which class/method) vs CREATE PAGE vs CREATE METHOD; cite indexed APIs only.")
            appendLine("Prefer WaitUtils, page objects, and indexed locators over inventing new types.")
            appendLine("Use markdown and ```kotlin fences when showing code. Do not claim file edits unless the user uses Cursor backend.")
            b?.projectIndex()?.summaryLines()?.forEach { appendLine(it) }
            val refactor = projectRefactorContextSnippet()
            if (refactor.isNotBlank()) {
                appendLine()
                appendLine("--- indexed project context ---")
                appendLine(refactor)
            }
        }
        val withRules = CodegenProjectRules.composeSystemContext(base, b?.customCodegenRules().orEmpty())
        return if (structuredFixesCheck.isSelected) {
            withRules + "\n" + DebugFixInstructions.systemAppendix
        } else {
            withRules
        }
    }

    private fun projectRefactorContextSnippet(): String {
        val b = binding ?: return ""
        val index = b.projectIndex() ?: return ""
        val selected = b.selectedEditorText().trim()
        val snippet = selected.ifBlank {
            b.editorText().lineSequence().firstOrNull { it.contains("Page") || it.contains("WaitUtils") }.orEmpty()
        }
        val editorTail = KotlinContextTrimmer.fileContextForRewrite(
            b.editorText(),
            snippet,
            5000,
        )
        return ProjectRefactorContextBuilder.buildForDebugChat(
            index = index,
            framework = b.frameworkProfile(),
            snippet = snippet,
            editorTail = editorTail,
        )
    }

    private fun buildUserPayload(instruction: String): String = buildString {
        appendLine(instruction)
        if (structuredFixesCheck.isSelected && errorsArea.text.trim().isNotBlank()) {
            appendLine()
            appendLine(DebugFixInstructions.userNudge())
        }
        val b = binding
        val rel = b?.openFileRelativePath()?.trim().orEmpty()
        if (rel.isNotBlank()) {
            appendLine()
            appendLine("--- open file (relative to project root) ---")
            appendLine(rel)
        }
        val err = truncateTail(errorsArea.text.trim(), MAX_ERROR_CHARS)
        if (err.isNotBlank()) {
            appendLine()
            appendLine("--- errors / logs ---")
            appendLine(err)
        }
        if (includeSelectionCheck.isSelected) {
            val sel = b?.selectedEditorText()?.trim().orEmpty()
            if (sel.isNotBlank()) {
                appendLine()
                appendLine("--- editor selection ---")
                appendLine(truncateTail(sel, MAX_SELECTION_CHARS))
            }
        }
        if (includeFullFileCheck.isSelected) {
            val file = truncateTail(b?.editorText()?.trim().orEmpty(), MAX_FILE_CHARS)
            if (file.isNotBlank()) {
                appendLine()
                appendLine("--- open file content ---")
                appendLine(file)
            }
        }
    }

    private fun editorPayloadForCursor(): String {
        val b = binding ?: return ""
        val rel = b.openFileRelativePath()?.trim().orEmpty()
        val body = truncateTail(b.editorText().trim(), MAX_FILE_CHARS)
        return buildString {
            if (rel.isNotBlank()) appendLine("File: $rel")
            append(body)
        }
    }

    private fun applyLastKotlin() {
        val extracted = AgentKotlinExtractor.extract(lastAgentReply) ?: run {
            setStatus("No Kotlin block in last reply.")
            return
        }
        binding?.onApplyKotlinToEditor?.invoke(extracted)
            ?: setStatus("Editor not wired.")
    }

    private fun refreshApplyButtons(reply: String) {
        applyCodeBtn.isDisable = AgentKotlinExtractor.extract(reply) == null
        reviewFixesBtn.isDisable = !DebugFixResponseParser.hasProposals(reply)
    }

    private fun openFixReviewDialog() {
        val b = binding ?: return
        val root = b.projectRoot()?.takeIf { it.toFile().exists() } ?: run {
            setStatus("Set a valid project root first.")
            return
        }
        val parsed = DebugFixResponseParser.parse(lastAgentReply)
        DebugFixReviewDialog(b.ownerWindow(), root).show(
            parsed = parsed,
            onPreviewInEditor = { rel, content -> b.onPreviewProjectFile(rel, content) },
            onWriteToDisk = { rel, content -> b.onWriteProjectFile(rel, content) },
        )
    }

    private fun resolvedGeminiKey(): String =
        binding?.geminiApiKey()?.trim().orEmpty()
            .ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
            .ifBlank { System.getenv("GOOGLE_API_KEY").orEmpty() }

    private fun resolvedCursorKey(): String =
        binding?.cursorApiKey()?.trim().orEmpty()
            .ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }

    private fun setStatus(text: String) {
        statusLabel.text = text
    }

    private fun appendChat(role: String, text: String) {
        chatArea.appendText("$role:\n$text\n\n")
        chatArea.positionCaret(chatArea.text.length)
    }

    private fun ensureStatusVisible() {
        if (!backendDetailBox.isVisible) {
            toggleBackendDetails()
        }
    }

    private fun truncateTail(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        return "[… ${text.length - maxChars} chars omitted …]\n" + text.takeLast(maxChars)
    }

    companion object {
        private const val MAX_ERROR_CHARS = 10_000
        private const val MAX_FILE_CHARS = 16_000
        private const val MAX_SELECTION_CHARS = 8_000
        private const val AGENT_FIELD_STYLE =
            "-fx-text-fill: navy; -fx-font-size: 12px; -fx-font-weight: bold;"
        private const val AGENT_CHAT_STYLE =
            "-fx-font-family: monospace; -fx-text-fill: navy; -fx-font-size: 14px; -fx-font-weight: bold;"
    }
}