package com.example.locatorexplorer.recording

/** Detects refactor instructions that ask for data-driven / loop rewrites (not POM extraction). */
object RefactorIntentDetector {

    fun isDataDrivenRewrite(userHint: String, selection: String = ""): Boolean {
        if (userHint.isBlank()) return false
        val h = userHint.lowercase()
        val signals = listOf(
            "loop",
            "for each",
            "foreach",
            "for different",
            "different test data",
            "test data combination",
            "combinations",
            "business rule",
            "scenarios",
            "validation case",
            "run these steps",
            "multiple data",
            "data validation",
            "run selected steps",
        )
        if (signals.any { h.contains(it) }) return true
        if (Regex("""don't use any existing""", RegexOption.IGNORE_CASE).containsMatchIn(userHint)) return true
        if (Regex("""do not use any existing""", RegexOption.IGNORE_CASE).containsMatchIn(userHint)) return true
        if (Regex("""don't use .*project""", RegexOption.IGNORE_CASE).containsMatchIn(userHint)) return true
        if (Regex("""do not use .*project""", RegexOption.IGNORE_CASE).containsMatchIn(userHint)) return true
        if (selection.contains("// Step") && (h.contains("membernumber") || h.contains("firstname"))) return true
        return false
    }

    fun skipProjectPageReuse(userHint: String): Boolean {
        if (userHint.isBlank()) return false
        return Regex(
            """don'?t use any existing|do not use any existing|no page object|don'?t use .*project method|do not use .*project method""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(userHint)
    }
}