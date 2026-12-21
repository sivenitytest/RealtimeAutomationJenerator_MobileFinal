package com.example.locatorexplorer.debug

/** Prompt appendix for Project-tab multi-file debug fixes (Capture Debug unchanged). */
object DebugFixInstructions {

    val systemAppendix: String = """
        |
        |When fixing failures that may touch multiple repo files, keep normal markdown explanation first, then append:
        |
        |---DEBUG_SUMMARY---
        |Brief issue, root cause, and plan (plain text).
        |
        |For each file to replace or create (full Kotlin source per file):
        |---PROPOSED_FILE: <path relative to project root, e.g. app/src/androidTest/kotlin/com/example/tests/FooTest.kt>---
        |KIND: TEST|PAGE|UTIL|OTHER
        |SUMMARY: one-line description
        |```kotlin
        |<entire file contents>
        |```
        |
        |Use paths under the project root only. Prefer REUSE/EXTEND of indexed page/test classes. Each PROPOSED_FILE block must be a complete compilable Kotlin file.
    """.trimMargin()

    fun userNudge(): String =
        "If multiple files need changes, include ---DEBUG_SUMMARY--- and ---PROPOSED_FILE: <relative/path.kt>--- sections with full file sources."
}