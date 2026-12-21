package com.example.locatorexplorer.debug

import com.example.locatorexplorer.config.CodegenProjectRules
import java.io.BufferedWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Editor-only refactor via Cursor SDK (one-shot [Agent.prompt], no file edits).
 */
object CursorRefactorClient {

    data class Result(
        val text: String,
        val modelUsed: String,
    )

    fun prompt(
        projectRoot: Path,
        cursorApiKey: String,
        systemPrompt: String,
        userMessage: String,
        customCodegenRules: String = "",
        maxWaitMinutes: Long = 18,
        progress: GeminiTieredChat.Progress? = null,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val root = projectRoot.toAbsolutePath().normalize()
        require(root.toFile().exists()) { "Project root does not exist: $root" }
        val key = cursorApiKey.trim()
        require(key.isNotBlank()) { "Cursor API key required" }
        val script = resolveScript()
            ?: error("cursor_refactor_oneshot.py not found in app resources")
        val python = PythonExecutableResolver.forCursorSdk()
            ?: error(
                "Python 3.10+ not found for Cursor refactor. " +
                    "Install from python.org, or set LOCATOR_PYTHON to your python3.10 path.",
            )

        val system = CodegenProjectRules.composeSystemContext(systemPrompt, customCodegenRules)
        val payload = buildString {
            append("{")
            append(""""system":${JsonPayloadEscaper.stringLiteral(system)},""")
            append(""""user":${JsonPayloadEscaper.stringLiteral(userMessage)}""")
            append("}")
        }

        val proc = ProcessBuilder(
            python,
            script.toAbsolutePath().toString(),
            root.toString(),
        ).apply {
            environment()["CURSOR_API_KEY"] = key
            environment()["PATH"] = PythonExecutableResolver.augmentedPathForSubprocess()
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
            ).forEach { name ->
                System.getenv(name)?.takeIf { it.isNotBlank() }?.let { environment()[name] = it }
            }
            environment().putIfAbsent("NODE_USE_SYSTEM_CERTIFICATE_STORE", "1")
            System.getenv("SSL_CERT_FILE")?.takeIf { it.isNotBlank() }?.let { ca ->
                environment().putIfAbsent("NODE_EXTRA_CA_CERTS", ca)
            }
            redirectErrorStream(true)
        }.start()

        val outputBuffer = StringBuilder()
        val readerDone = AtomicReference(false)
        val reader = Thread(
            {
                try {
                    proc.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEach { line ->
                            synchronized(outputBuffer) {
                                outputBuffer.appendLine(line)
                            }
                            parseProgressPayload(line)?.let { msg ->
                                progress?.update(msg)
                            }
                        }
                    }
                } finally {
                    readerDone.set(true)
                }
            },
            "cursor-refactor-stdout",
        ).apply { isDaemon = true }
        reader.start()

        BufferedWriter(proc.outputStream.bufferedWriter(Charsets.UTF_8)).use { w ->
            w.write(payload)
        }

        val waitMinutes = maxWaitMinutes.coerceIn(1, 18)
        val deadlineNanos = System.nanoTime() + TimeUnit.MINUTES.toNanos(waitMinutes)
        var lastHeartbeatMs = 0L
        val startedMs = System.currentTimeMillis()
        while (System.nanoTime() < deadlineNanos) {
            if (isCancelled()) {
                proc.destroyForcibly()
                reader.interrupt()
                throw CancellationException("Optimizer cancelled")
            }
            if (proc.waitFor(2, TimeUnit.SECONDS)) break
            val elapsedSec = ((System.currentTimeMillis() - startedMs) / 1000).toInt()
            if (elapsedSec >= lastHeartbeatMs + 15) {
                lastHeartbeatMs = elapsedSec.toLong()
                progress?.update("Cursor optimizer: still working… (${elapsedSec}s)")
            }
        }
        if (proc.isAlive) {
            proc.destroyForcibly()
            error("Cursor request timed out after ${waitMinutes}m — try Gemini or a shorter prompt.")
        }
        reader.join(TimeUnit.SECONDS.toMillis(5))
        if (!readerDone.get()) {
            reader.interrupt()
        }

        val output = synchronized(outputBuffer) { outputBuffer.toString() }
        if (proc.exitValue() != 0) {
            error(enhanceNetworkMessage(parseError(output) ?: output.take(2000).ifBlank { "Cursor refactor failed (exit ${proc.exitValue()})" }))
        }

        val text = parseText(output)
        require(text.isNotBlank()) {
            enhanceNetworkMessage(parseError(output) ?: "Cursor returned empty refactor output")
        }
        return Result(text = text, modelUsed = parseModel(output).ifBlank { "composer-2.5" })
    }

    private fun parseProgressPayload(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("{")) return null
        return Regex(""""progress"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .find(trimmed)?.groupValues?.get(1)
            ?.unescapeJson()
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseText(stdout: String): String {
        val lines = stdout.lines().filter { it.trimStart().startsWith("{") }
        for (line in lines.asReversed()) {
            if (line.contains("\"error\"")) continue
            val text = Regex(""""text"\s*:\s*"((?:\\.|[^"\\])*)"""")
                .find(line)?.groupValues?.get(1)
                ?.unescapeJson()
            if (!text.isNullOrBlank()) return text
        }
        return ""
    }

    private fun parseModel(stdout: String): String {
        val lines = stdout.lines().filter { it.trimStart().startsWith("{") }
        for (line in lines.asReversed()) {
            val model = Regex(""""model"\s*:\s*"((?:\\.|[^"\\])*)"""")
                .find(line)?.groupValues?.get(1)
                .orEmpty()
            if (model.isNotBlank()) return model
        }
        return ""
    }

    private fun parseError(stdout: String): String? =
        stdout.lines()
            .asReversed()
            .firstNotNullOfOrNull { line ->
                Regex(""""error"\s*:\s*"((?:\\.|[^"\\])*)"""")
                    .find(line.trim())?.groupValues?.get(1)
                    ?.unescapeJson()
                    ?.takeIf { it.isNotBlank() }
            }

    private fun String.unescapeJson(): String = replace("\\n", "\n")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")

    private fun enhanceNetworkMessage(message: String): String {
        if (message.contains("401 Unauthorized", ignoreCase = true) ||
            message.contains("crsr_", ignoreCase = true) ||
            message.contains("API Keys", ignoreCase = true) ||
            message.contains("HTTPS and API key", ignoreCase = true)
        ) {
            return message
        }
        if (!message.contains("Network request failed", ignoreCase = true) &&
            !message.contains("CERTIFICATE", ignoreCase = true)
        ) {
            return message
        }
        if (message.contains("Install Certificates", ignoreCase = true) ||
            message.contains("truststore", ignoreCase = true)
        ) {
            return message
        }
        return buildString {
            append(message)
            append("\n\n")
            append(
                "If HTTPS works in Terminal but the app fails: restart the app after rebuild.\n" +
                    "Corporate Mac: python3.10 -m pip install truststore\n" +
                    "Cursor API key: crsr_... (dashboard → API Keys) or grok_... (org/agent). Gemini key goes in Gemini field.",
            )
        }
    }

    private fun resolveScript(): Path? {
        val candidates = listOf(
            Path.of("mobile-locator-explorer/scripts/cursor_refactor_oneshot.py"),
            Path.of(System.getProperty("user.dir")).resolve("mobile-locator-explorer/scripts/cursor_refactor_oneshot.py"),
        )
        for (p in candidates) if (p.toFile().exists()) return p
        val resource = CursorRefactorClient::class.java.classLoader
            .getResource("scripts/cursor_refactor_oneshot.py") ?: return null
        val tmp = Files.createTempFile("cursor-refactor-", ".py")
        Files.copy(resource.openStream(), tmp, StandardCopyOption.REPLACE_EXISTING)
        tmp.toFile().setExecutable(true)
        return tmp
    }
}