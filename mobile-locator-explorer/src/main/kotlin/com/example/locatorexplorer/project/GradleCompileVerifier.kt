package com.example.locatorexplorer.project

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.notExists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/**
 * Runs Gradle `compileTestKotlin` on the user's framework project (disk state, with optional
 * short-lived overlays for unsaved editor buffers).
 */
object GradleCompileVerifier {

    data class Diagnostic(
        val file: String,
        val line: Int?,
        val column: Int?,
        val message: String,
        val severity: String = "error",
    )

    data class Result(
        val success: Boolean,
        val gradleRoot: Path,
        val task: String,
        val diagnostics: List<Diagnostic>,
        val exitCode: Int,
        val logTail: String,
        val overlayNote: String? = null,
    )

    private data class StagedOverlay(
        val path: Path,
        val previousBytes: ByteArray?,
        val hadFile: Boolean,
    )

    fun compileTestSources(
        projectRoot: Path,
        layout: ProjectLayout? = null,
        editorOverlays: Map<Path, String> = emptyMap(),
        maxWaitMinutes: Long = 20,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val gradleRoot = findGradleRoot(projectRoot)
            ?: error("No Gradle wrapper (gradlew) found at or above project root: $projectRoot")
        val task = resolveCompileTestTask(gradleRoot, layout)
        val safeOverlays = sanitizeOverlays(gradleRoot, editorOverlays)
        val staged = applyOverlays(safeOverlays)
        val gradlew = gradlewExecutable(gradleRoot)
        val output = StringBuilder()
        val processRef = AtomicReference<Process?>(null)
        try {
            val proc = ProcessBuilder(
                gradlew.toAbsolutePath().toString(),
                task,
                "--console=plain",
                "--no-daemon",
            ).apply {
                directory(gradleRoot.toFile())
                redirectErrorStream(true)
                environment().putIfAbsent("JAVA_HOME", System.getProperty("java.home"))
            }.start()
            processRef.set(proc)

            val reader = Thread {
                proc.inputStream.bufferedReader().use { br ->
                    val buf = CharArray(4096)
                    var n: Int
                    while (br.read(buf).also { n = it } != -1) {
                        if (isCancelled()) break
                        output.append(buf, 0, n)
                    }
                }
            }
            reader.isDaemon = true
            reader.start()

            val finished = proc.waitFor(maxWaitMinutes, TimeUnit.MINUTES)
            if (!finished) {
                proc.destroyForcibly()
                error("Gradle compile timed out after ${maxWaitMinutes}m ($task)")
            }
            if (isCancelled()) {
                proc.destroyForcibly()
                error("Gradle compile cancelled")
            }
            reader.join(5_000)

            val exit = proc.exitValue()
            val log = output.toString()
            val diagnostics = parseDiagnostics(log)
            val overlayNote = overlaySummary(safeOverlays)
            return Result(
                success = exit == 0,
                gradleRoot = gradleRoot,
                task = task,
                diagnostics = diagnostics,
                exitCode = exit,
                logTail = tailLog(log),
                overlayNote = overlayNote,
            )
        } finally {
            restoreOverlays(staged)
            processRef.get()?.takeIf { it.isAlive }?.destroyForcibly()
        }
    }

    fun findGradleRoot(start: Path): Path? {
        var current = start.toAbsolutePath().normalize()
        while (true) {
            if (current.resolve("gradlew").isRegularFile()) return current
            val parent = current.parent ?: return null
            if (parent == current) return null
            current = parent
        }
    }

    fun resolveCompileTestTask(gradleRoot: Path, layout: ProjectLayout?): String {
        layout?.automationModule?.let { moduleDir ->
            val name = moduleDir.fileName.toString()
            if (gradleRoot.resolve("settings.gradle.kts").exists() ||
                gradleRoot.resolve("settings.gradle").exists()
            ) {
                return ":$name:compileTestKotlin"
            }
        }
        if (gradleRoot.resolve("automation").isDirectory() &&
            gradleRoot.resolve("automation/build.gradle.kts").exists()
        ) {
            return ":automation:compileTestKotlin"
        }
        return ":compileTestKotlin"
    }

    fun parseDiagnostics(log: String): List<Diagnostic> {
        if (log.isBlank()) return emptyList()
        val found = mutableListOf<Diagnostic>()
        val lines = log.lines()
        val kotlinPlain = Regex("""^e: (.+?):(\d+):(\d+)\s+(.+)$""")
        val kotlinParens = Regex("""^e: (.+?): \((\d+), (\d+)\): (.+)$""")
        val kotlinFileUri = Regex("""^e: file:/+(.+):(\d+):(\d+)\s+(.+)$""")
        val javacStyle = Regex("""^(.+\.kt):(\d+):\s*error:\s*(.+)$""", RegexOption.IGNORE_CASE)

        for (line in lines) {
            val trimmed = line.trim()
            when {
                kotlinFileUri.matches(trimmed) -> {
                    val m = kotlinFileUri.matchEntire(trimmed)!!
                    found += Diagnostic(
                        file = m.groupValues[1],
                        line = m.groupValues[2].toIntOrNull(),
                        column = m.groupValues[3].toIntOrNull(),
                        message = m.groupValues[4],
                    )
                }
                kotlinPlain.matches(trimmed) -> {
                    val m = kotlinPlain.matchEntire(trimmed)!!
                    found += Diagnostic(
                        file = m.groupValues[1],
                        line = m.groupValues[2].toIntOrNull(),
                        column = m.groupValues[3].toIntOrNull(),
                        message = m.groupValues[4],
                    )
                }
                kotlinParens.matches(trimmed) -> {
                    val m = kotlinParens.matchEntire(trimmed)!!
                    found += Diagnostic(
                        file = m.groupValues[1],
                        line = m.groupValues[2].toIntOrNull(),
                        column = m.groupValues[3].toIntOrNull(),
                        message = m.groupValues[4],
                    )
                }
                javacStyle.matches(trimmed) -> {
                    val m = javacStyle.matchEntire(trimmed)!!
                    found += Diagnostic(
                        file = m.groupValues[1],
                        line = m.groupValues[2].toIntOrNull(),
                        column = null,
                        message = m.groupValues[3],
                    )
                }
            }
        }
        return found.distinctBy { "${it.file}:${it.line}:${it.column}:${it.message}" }
    }

    private fun gradlewExecutable(root: Path): Path {
        val unix = root.resolve("gradlew")
        if (unix.isRegularFile()) return unix
        val win = root.resolve("gradlew.bat")
        if (win.isRegularFile()) return win
        error("No gradlew or gradlew.bat in $root")
    }

    private fun sanitizeOverlays(gradleRoot: Path, overlays: Map<Path, String>): Map<Path, String> {
        val root = gradleRoot.toAbsolutePath().normalize()
        return overlays.mapKeys { (path, _) ->
            path.toAbsolutePath().normalize()
        }.filter { (path, content) ->
            path.startsWith(root) && content.isNotBlank()
        }
    }

    private fun applyOverlays(overlays: Map<Path, String>): List<StagedOverlay> {
        if (overlays.isEmpty()) return emptyList()
        val staged = mutableListOf<StagedOverlay>()
        for ((path, content) in overlays) {
            val hadFile = path.isRegularFile()
            val previous = if (hadFile) path.readBytes() else null
            path.parent?.let { Files.createDirectories(it) }
            path.writeBytes(content.toByteArray(StandardCharsets.UTF_8))
            staged += StagedOverlay(path, previous, hadFile)
        }
        return staged
    }

    private fun restoreOverlays(staged: List<StagedOverlay>) {
        for (entry in staged.asReversed()) {
            runCatching {
                when {
                    entry.previousBytes != null -> entry.path.writeBytes(entry.previousBytes)
                    entry.hadFile -> Files.deleteIfExists(entry.path)
                    else -> if (entry.path.notExists()) {
                        /* created only for compile */
                    } else {
                        Files.deleteIfExists(entry.path)
                    }
                }
            }
        }
    }

    private fun overlaySummary(overlays: Map<Path, String>): String? {
        if (overlays.isEmpty()) return null
        val names = overlays.keys.map { it.fileName.toString() }.distinct().take(3)
        val suffix = if (overlays.size > 3) " +${overlays.size - 3} more" else ""
        return "unsaved editor overlay: ${names.joinToString(", ")}$suffix"
    }

    private fun tailLog(log: String, maxChars: Int = 12_000): String {
        if (log.length <= maxChars) return log
        return "…\n" + log.takeLast(maxChars)
    }
}