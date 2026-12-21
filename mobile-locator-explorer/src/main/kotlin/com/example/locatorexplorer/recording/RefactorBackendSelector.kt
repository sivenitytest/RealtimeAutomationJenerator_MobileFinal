package com.example.locatorexplorer.recording

/**
 * Cursor when a Cursor API key is configured; otherwise Gemini (unchanged).
 * Shared by Refactor, Test Generator, and Analyze project.
 */
object RefactorBackendSelector {

    fun resolveCursorKey(stored: String): String =
        stored.trim().ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }

    fun resolveGeminiKey(stored: String): String =
        stored.trim()
            .ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
            .ifBlank { System.getenv("GOOGLE_API_KEY").orEmpty() }

    fun useCursor(cursorKey: String, geminiKey: String = ""): Boolean =
        resolveCursorKey(cursorKey).isNotBlank()

    fun useCursorForRefactor(cursorKey: String, geminiKey: String): Boolean =
        useCursor(cursorKey, geminiKey)
}