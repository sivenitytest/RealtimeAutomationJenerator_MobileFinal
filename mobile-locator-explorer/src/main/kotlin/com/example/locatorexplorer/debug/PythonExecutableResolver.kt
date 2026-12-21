package com.example.locatorexplorer.debug

import java.util.concurrent.TimeUnit

/**
 * GUI-launched JVM processes often have a minimal PATH (no /usr/local/bin),
 * so "python3" resolves to Apple Python 3.9 and breaks HTTPS / cursor-sdk.
 */
object PythonExecutableResolver {

    fun forCursorSdk(): String? =
        candidateExecutables().firstOrNull(::isPython310OrNewer)

    fun augmentedPathForSubprocess(): String {
        val extra = listOf(
            "/usr/local/bin",
            "/Library/Frameworks/Python.framework/Versions/3.10/bin",
            "/Library/Frameworks/Python.framework/Versions/3.11/bin",
            "/Library/Frameworks/Python.framework/Versions/3.12/bin",
        )
        val current = System.getenv("PATH").orEmpty()
        return (extra + current.split(":").filter { it.isNotBlank() })
            .distinct()
            .joinToString(":")
    }

    private fun candidateExecutables(): List<String> = buildList {
        System.getenv("LOCATOR_PYTHON")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        addAll(
            listOf(
                "/usr/local/bin/python3.10",
                "/usr/local/bin/python3",
                "/Library/Frameworks/Python.framework/Versions/3.10/bin/python3.10",
                "/Library/Frameworks/Python.framework/Versions/3.11/bin/python3.11",
                "/Library/Frameworks/Python.framework/Versions/3.12/bin/python3.12",
                "python3.10",
                "python3",
                "python",
            ),
        )
    }

    private fun isPython310OrNewer(executable: String): Boolean {
        return runCatching {
            val proc = ProcessBuilder(executable, "--version")
                .redirectErrorStream(true)
                .start()
            val done = proc.waitFor(10, TimeUnit.SECONDS)
            if (!done) {
                proc.destroyForcibly()
                return false
            }
            if (proc.exitValue() != 0) return false
            val out = proc.inputStream.bufferedReader().readText()
            val match = Regex("""Python (\d+)\.(\d+)""").find(out) ?: return false
            val major = match.groupValues[1].toInt()
            val minor = match.groupValues[2].toInt()
            major > 3 || (major == 3 && minor >= 10)
        }.getOrDefault(false)
    }
}