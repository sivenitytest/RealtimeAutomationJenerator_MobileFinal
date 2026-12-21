package com.example.locatorexplorer.project

import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.recording.RefactorBackendSelector
import java.nio.file.Path

/**
 * Optional Cursor/Gemini pass after local indexing. Local index is always kept;
 * AI failure does not discard it. Cursor is used when a Cursor API key is set.
 */
object ProjectAnalyzeEnricher {

    fun enrich(
        index: ProjectKotlinIndex,
        projectRoot: Path,
        cursorApiKey: String,
        geminiApiKey: String,
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
    ): ProjectKotlinIndex {
        val useCursor = RefactorBackendSelector.useCursor(cursorApiKey, geminiApiKey)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKey)
        if (!useCursor && geminiKey.isBlank()) return index

        val system = systemPrompt()
        val user = userMessage(index)
        return runCatching {
            if (useCursor) {
                progress?.update("Cursor: mapping framework (read-only)…")
                val result = CursorRefactorClient.prompt(
                    projectRoot = projectRoot,
                    cursorApiKey = cursorKey,
                    systemPrompt = system,
                    userMessage = user,
                    customCodegenRules = customCodegenRules,
                )
                index.copy(aiNotes = result.text.trim(), aiBackend = "cursor")
            } else {
                progress?.update("Gemini: mapping framework…")
                val tiered = GeminiTieredChat.chatForCodeEdit(
                    apiKey = geminiKey,
                    systemContext = system,
                    userMessage = user,
                    progress = progress,
                    forceFullTier = false,
                )
                index.copy(
                    aiNotes = tiered.result.text.trim(),
                    aiBackend = "gemini" + if (tiered.tier != "fast") "+${tiered.tier}" else "",
                )
            }
        }.getOrDefault(index)
    }

    internal fun systemPrompt(): String = buildString {
        appendLine("You map an existing Appium Kotlin (TestNG) automation framework for later codegen.")
        appendLine("CRITICAL: Do not edit, create, or delete files. Return plain text only — no markdown fences.")
        appendLine("Cover: test package, BaseTest, page objects and important methods, WaitUtils/Config,")
        appendLine("test data objects, and naming conventions. Prefer facts from the repo over guesses.")
        appendLine("Keep the map under 80 lines.")
    }

    internal fun userMessage(index: ProjectKotlinIndex): String = buildString {
        appendLine("Local deterministic index (always trust this for method/locator names):")
        index.summaryLines().forEach { appendLine(it) }
        appendLine()
        appendLine("Page classes: ${index.classes.filter { it.kind == ClassKind.PAGE }.joinToString { it.simpleName }}")
        appendLine("Utils: ${index.utilities.joinToString { it.objectName }}")
        appendLine("Read the project at cwd if needed, then return the framework map.")
    }
}
