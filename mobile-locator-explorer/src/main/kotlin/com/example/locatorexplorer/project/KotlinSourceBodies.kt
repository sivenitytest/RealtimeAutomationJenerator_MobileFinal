package com.example.locatorexplorer.project

import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads Kotlin source and extracts balanced `{ ... }` method bodies.
 */
object KotlinSourceBodies {

    fun readMethodBody(file: Path, methodName: String): String? {
        if (!Files.isRegularFile(file)) return null
        val text = Files.readString(file)
        val header = Regex(
            """\bfun\s+${Regex.escape(methodName)}\s*\([^)]*\)\s*(?::\s*[^={]+)?\s*\{""",
        )
        val match = header.find(text) ?: return null
        return extractBalancedBody(text, match.range.last + 1)
    }

    fun extractBalancedBody(text: String, fromIndex: Int): String? {
        var depth = 0
        val start = text.indexOf('{', fromIndex - 1).takeIf { it >= 0 } ?: return null
        for (i in start until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start + 1, i)
                }
            }
        }
        return null
    }
}