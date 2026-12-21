package com.example.locatorexplorer.recording

/** LLM backend for Flow Optimizer (dialog choice; independent of global Refactor routing). */
enum class OptimizerBackend(val label: String) {
    CURSOR("Cursor API"),
    GEMINI("Gemini API"),
    ;

    override fun toString(): String = label
}