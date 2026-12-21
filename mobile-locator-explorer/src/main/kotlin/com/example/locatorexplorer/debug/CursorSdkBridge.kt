package com.example.locatorexplorer.debug

import org.slf4j.LoggerFactory
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DebugAgentRequest(
    val instruction: String,
    val errors: String = "",
    val kotlin: String = "",
    val stepsSummary: String = "",
    val projectIndexSummary: String = "",
)

sealed class DebugAgentEvent {
    data class Ready(val cwd: String) : DebugAgentEvent()
    data class TextDelta(val text: String) : DebugAgentEvent()
    data class Done(val status: String, val result: String = "") : DebugAgentEvent()
    data class Error(val message: String) : DebugAgentEvent()
}

class CursorSdkBridge(
    private val projectRoot: Path,
    private val apiKey: String,
) {
    private val log = LoggerFactory.getLogger(CursorSdkBridge::class.java)
    private val running = AtomicBoolean(false)
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private val readerExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    fun start(onEvent: (DebugAgentEvent) -> Unit): Boolean {
        if (running.get()) return true
        val script = resolveBridgeScript()
        if (script == null) {
            onEvent(DebugAgentEvent.Error("debug_agent_bridge.py not found"))
            return false
        }
        val python = PythonExecutableResolver.forCursorSdk() ?: run {
            onEvent(
                DebugAgentEvent.Error(
                    "Python 3.10+ not found for Cursor SDK. Install from python.org or set LOCATOR_PYTHON.",
                ),
            )
            return false
        }
        return try {
            val pb = ProcessBuilder(
                python,
                script.toAbsolutePath().toString(),
                projectRoot.toAbsolutePath().toString(),
            )
            pb.environment()["CURSOR_API_KEY"] = apiKey
            pb.environment()["PATH"] = PythonExecutableResolver.augmentedPathForSubprocess()
            listOf(
                "SSL_CERT_FILE",
                "SSL_CERT_DIR",
                "REQUESTS_CA_BUNDLE",
                "CURL_CA_BUNDLE",
                "HTTPS_PROXY",
                "HTTP_PROXY",
                "NO_PROXY",
                "LOCATOR_PYTHON",
                "NODE_EXTRA_CA_CERTS",
                "CURSOR_FORCE_CLOUD",
            ).forEach { name ->
                System.getenv(name)?.takeIf { it.isNotBlank() }?.let { pb.environment()[name] = it }
            }
            pb.environment().putIfAbsent("NODE_USE_SYSTEM_CERTIFICATE_STORE", "1")
            System.getenv("SSL_CERT_FILE")?.takeIf { it.isNotBlank() }?.let { ca ->
                pb.environment().putIfAbsent("NODE_EXTRA_CA_CERTS", ca)
            }
            pb.redirectErrorStream(true)
            val proc = pb.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            running.set(true)
            readerExecutor.submit { readLoop(proc, onEvent) }
            true
        } catch (e: Exception) {
            log.error("Bridge start failed", e)
            onEvent(DebugAgentEvent.Error(e.message ?: e.toString()))
            false
        }
    }

    fun send(request: DebugAgentRequest) {
        val w = writer ?: error("Bridge not started")
        val json = buildString {
            append("{")
            append(""""type":"message",""")
            append(""""instruction":${q(request.instruction)},""")
            append(""""errors":${q(request.errors)},""")
            append(""""kotlin":${q(request.kotlin)},""")
            append(""""stepsSummary":${q(request.stepsSummary)},""")
            append(""""projectIndexSummary":${q(request.projectIndexSummary)}""")
            append("}")
        }
        synchronized(this) {
            w.write(json)
            w.newLine()
            w.flush()
        }
    }

    fun shutdown() {
        if (!running.compareAndSet(true, false)) return
        try {
            writer?.apply {
                write("""{"type":"shutdown"}""")
                newLine()
                flush()
            }
        } catch (_: Exception) {
        }
        process?.destroy()
        process?.waitFor(3, TimeUnit.SECONDS)
        writer?.close()
        writer = null
        process = null
    }

    private fun readLoop(proc: Process, onEvent: (DebugAgentEvent) -> Unit) {
        try {
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    parseEvent(line)?.let(onEvent)
                }
            }
        } catch (e: Exception) {
            if (running.get()) onEvent(DebugAgentEvent.Error(e.message ?: "Bridge read failed"))
        } finally {
            running.set(false)
        }
    }

    private fun parseEvent(line: String): DebugAgentEvent? {
        val type = jsonField(line, "type") ?: return null
        return when (type) {
            "ready" -> DebugAgentEvent.Ready(jsonField(line, "cwd").orEmpty())
            "text" -> DebugAgentEvent.TextDelta(jsonField(line, "delta").orEmpty())
            "done" -> DebugAgentEvent.Done(
                jsonField(line, "status").orEmpty(),
                jsonField(line, "result").orEmpty(),
            )
            "error" -> DebugAgentEvent.Error(
                CursorNetworkHints.enhance(jsonField(line, "message").orEmpty()),
            )
            else -> null
        }
    }

    private fun jsonField(json: String, name: String): String? {
        val pattern = Regex(""""$name"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return pattern.find(json)?.groupValues?.get(1)?.unescapeJson()
    }

    private fun q(value: String): String = JsonPayloadEscaper.stringLiteral(value)

    private fun String.unescapeJson(): String =
        replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n")

    private fun resolveBridgeScript(): Path? {
        val candidates = listOf(
            Path.of("mobile-locator-explorer/scripts/debug_agent_bridge.py"),
            Path.of(System.getProperty("user.dir")).resolve("mobile-locator-explorer/scripts/debug_agent_bridge.py"),
        )
        for (p in candidates) if (p.toFile().exists()) return p
        val resource = javaClass.classLoader.getResource("scripts/debug_agent_bridge.py") ?: return null
        val tmp = Files.createTempFile("debug-agent-bridge-", ".py")
        Files.copy(resource.openStream(), tmp, StandardCopyOption.REPLACE_EXISTING)
        tmp.toFile().setExecutable(true)
        return tmp
    }
}