package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import java.nio.file.Path

/**
 * Converts BDD test cases (Given/When/Then) into numbered execution steps via Gemini.
 */
object BddToExecutionStepsGenerator {

    data class Result(
        val stepsText: String,
        val modelUsed: String,
        val tier: String,
    )

    fun generate(
        bddCaseText: String,
        geminiApiKey: String,
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
    ): Result {
        val source = bddCaseText.trim()
        require(source.isNotBlank()) { "Enter BDD test case content first." }

        val useCursor = RefactorBackendSelector.useCursor(cursorApiKey, geminiApiKey)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKey)
        if (useCursor) {
            val root = projectRoot ?: error("Project root required for Cursor Test Generator — set under Project settings.")
            require(root.toFile().exists()) { "Project root does not exist: $root" }
        } else {
            require(geminiKey.isNotBlank()) { "Gemini or Cursor API key required (Project settings)." }
        }

        val system = CodegenProjectRules.composeSystemContext(systemPrompt(), customCodegenRules)
        val user = buildString {
            appendLine("Convert the following test case into Pre-conditions and numbered Test Steps.")
            appendLine()
            appendLine("--- test case ---")
            appendLine(source)
            appendLine("--- end test case ---")
        }

        progress?.update("Generating execution steps from BDD…")
        val modelText: String
        val modelUsed: String
        val tier: String
        if (useCursor) {
            progress?.update("Cursor: BDD → execution steps…")
            val cursor = CursorRefactorClient.prompt(
                projectRoot = projectRoot!!,
                cursorApiKey = cursorKey,
                systemPrompt = system + "\nCRITICAL: Return ONLY the execution steps text. Do not edit repository files.\n",
                userMessage = user,
                customCodegenRules = customCodegenRules,
            )
            modelText = cursor.text
            modelUsed = cursor.modelUsed
            tier = "cursor+${cursor.modelUsed}"
        } else {
            val tiered = GeminiTieredChat.chatForCodeEdit(
                apiKey = geminiKey,
                systemContext = system,
                userMessage = user,
                progress = progress,
                forceFullTier = true,
            )
            modelText = tiered.result.text
            modelUsed = tiered.result.modelUsed
            tier = tiered.tier
        }
        val steps = sanitizeStepsOutput(modelText)
        require(steps.isNotBlank()) { "Model returned empty steps — try again or shorten input." }
        return Result(
            stepsText = steps,
            modelUsed = modelUsed,
            tier = tier,
        )
    }

    fun systemPrompt(): String = buildString {
        appendLine("You convert mobile QA test cases from BDD (Given, When, And, Then) into simple numbered execution steps.")
        appendLine("Return ONLY plain text in this structure:")
        appendLine()
        appendLine("Pre-conditions:")
        appendLine("<one bullet or line per precondition>")
        appendLine()
        appendLine("Test Steps:")
        appendLine("1. <step>")
        appendLine("2. <step>")
        appendLine()
        appendLine("Rules:")
        appendLine("- Read the complete test case.")
        appendLine("- Keep pre-conditions under Pre-conditions: (not numbered).")
        appendLine("- Number Test Steps from 1 sequentially.")
        appendLine("- Given → initial state / setup validation (Verify user is on…).")
        appendLine("- When → action (Click, Enter, Select, Navigate, Open…).")
        appendLine("- And (action) → next action step.")
        appendLine("- Then → validation (Verify, Validate, Check…).")
        appendLine("- And (expected) → additional validation step.")
        appendLine("- Simple English; one logical action or validation per step.")
        appendLine("- Preserve exact UI labels, buttons, toggles, messages, CTAs.")
        appendLine("- Do not omit actions, validations, navigation, or expected results.")
        appendLine("- Do not invent steps, assumptions, or combine independent actions.")
        appendLine("- Keep conditional / alternate paths as separate steps in order.")
        appendLine("- No markdown fences, no Kotlin, no explanation.")
    }

    internal fun sanitizeStepsOutput(raw: String): String {
        var t = raw.trim()
        if (t.startsWith("```")) {
            t = t.lines()
                .dropWhile { it.trimStart().startsWith("```") }
                .dropLastWhile { it.trimStart().startsWith("```") }
                .joinToString("\n")
                .trim()
        }
        return t.lines()
            .dropWhile { it.trim().startsWith("//") || it.equals("plaintext", ignoreCase = true) }
            .joinToString("\n")
            .trim()
    }
}