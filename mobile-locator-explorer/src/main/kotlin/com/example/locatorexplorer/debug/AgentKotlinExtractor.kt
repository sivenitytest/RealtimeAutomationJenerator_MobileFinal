package com.example.locatorexplorer.debug

/** Pull Kotlin step snippets from a debug agent reply. */
object AgentKotlinExtractor {

    fun extract(text: String): String? {
        val fenced = Regex("""```(?:kotlin)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { it.contains("WaitUtils") || it.contains("AppiumBy") }
            .maxByOrNull { it.length }
        if (!fenced.isNullOrBlank()) return fenced

        val lines = text.lines()
        val start = lines.indexOfFirst {
            it.trimStart().startsWith("WaitUtils.") ||
                it.trimStart().startsWith("val ") && it.contains("AppiumBy")
        }
        if (start < 0) return null
        val buf = mutableListOf<String>()
        for (i in start until lines.size) {
            val line = lines[i]
            if (buf.isNotEmpty() && line.isBlank()) break
            if (line.trimStart().startsWith("// Step") && buf.isNotEmpty()) break
            buf += line
        }
        return buf.joinToString("\n").trim().takeIf { it.isNotBlank() }
    }
}