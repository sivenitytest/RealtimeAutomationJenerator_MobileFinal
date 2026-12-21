package com.example.locatorexplorer.debug

enum class DebugBackend {
    GEMINI,
    /** Cursor API key — chat via one-shot Agent (no long-lived SDK bridge). */
    CURSOR,
    CURSOR_SDK,
    ;

    val label: String
        get() = when (this) {
            GEMINI -> "Gemini"
            CURSOR -> "Cursor"
            CURSOR_SDK -> "Cursor SDK"
        }
}