package com.example.locatorexplorer.recording

/**
 * Fixes common LLM / JSON transport artifacts in Kotlin snippets (e.g. `-\u003e` instead of `->`).
 */
object KotlinModelOutputTextRepair {

    fun repair(source: String): String {
        if (source.isBlank()) return source
        var t = source
        // Literal backslash-u escapes leaked into source (not valid Kotlin)
        t = t.replace(Regex("""-\s*\\u003e""", RegexOption.IGNORE_CASE), "->")
        t = t.replace(Regex("""=\s*\\u003e""", RegexOption.IGNORE_CASE), "=>")
        // Occasionally models emit hyphen + unicode GT without backslash
        t = t.replace(Regex("""-\s*\u003e"""), "->")
        // Generics / comparisons: List\u003cString\u003e, Set\\u003cInt\\u003e
        t = t.replace(Regex("""\\u003[cC]"""), "<")
        t = t.replace(Regex("""\\u003[eE]"""), ">")
        t = t.replace("\u003c", "<")
        t = t.replace("\u003e", ">")
        return t
    }
}