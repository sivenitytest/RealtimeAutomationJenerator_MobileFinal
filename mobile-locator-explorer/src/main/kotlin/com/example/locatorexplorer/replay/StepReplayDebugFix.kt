package com.example.locatorexplorer.replay

import com.example.locatorexplorer.debug.AgentKotlinExtractor
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.recording.KotlinSnippetRewriteResult
import com.example.locatorexplorer.recording.KotlinSnippetRewriter

object StepReplayDebugFix {

    fun buildInstruction(
        selectedSnippet: String,
        errorDetail: String,
        userInstructions: String = "",
    ): String {
        val err = errorDetail.trim().take(12_000)
        return buildString {
            appendLine("Test on device failed while running the selected Kotlin on the live Appium session.")
            appendLine()
            appendLine("--- error ---")
            appendLine(err)
            appendLine("--- end error ---")
            appendLine()
            val user = userInstructions.trim()
            if (user.isNotBlank()) {
                appendLine("--- user instructions (follow strictly) ---")
                appendLine(user)
                appendLine("--- end user instructions ---")
                appendLine()
                if (user.contains("config.resourceid", ignoreCase = true)) {
                    appendLine(
                        "User forbids Config.resourceId — use AppiumBy with full or partial resource-id " +
                            "strings / UiAutomator only.",
                    )
                }
                if (user.contains("existing methods", ignoreCase = true)) {
                    appendLine("User forbids project page/helper method calls — inline WaitUtils + locators only.")
                }
                appendLine()
            }
            appendLine("Common causes: wrong locator (label TextView instead of EditText), stale element, not unique id.")
            appendLine("For sendKeys failures: use container resourceId + childSelector(EditText), not text(\"Placeholder\") on TextView.")
            appendLine("Preserve run { }, listOf fallback locators, and unique val names (byOptionsN / elN) when present.")
            appendLine("Return ONLY the corrected Kotlin snippet — no markdown, no explanation outside code.")
        }
    }

    fun suggestFix(
        selectedSnippet: String,
        errorDetail: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        customCodegenRules: String,
        userInstructions: String = "",
        progress: com.example.locatorexplorer.debug.GeminiTieredChat.Progress? = null,
    ): KotlinSnippetRewriteResult {
        val instruction = buildInstruction(selectedSnippet, errorDetail, userInstructions)
        val rewrite = KotlinSnippetRewriter.rewrite(
            selected = selectedSnippet,
            instruction = instruction,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            geminiApiKey = geminiApiKey,
            projectIndex = projectIndex,
            customCodegenRules = customCodegenRules,
            progress = progress,
        )
        val extracted = AgentKotlinExtractor.extract(rewrite.code) ?: rewrite.code.trim()
        return rewrite.copy(code = extracted)
    }
}