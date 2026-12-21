package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

data class KotlinSnippetRewriteResult(
    val code: String,
    val source: String,
    val modelUsed: String = "",
)

object KotlinSnippetRewriter {

    fun rewrite(
        selected: String,
        instruction: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        geminiApiKey: String,
        projectIndex: ProjectKotlinIndex?,
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
    ): KotlinSnippetRewriteResult {
        val trimmed = selected.trim()
        val prompt = instruction.trim()
        require(trimmed.isNotBlank()) { "Select Kotlin step line(s) in the editor first." }
        require(prompt.isNotBlank()) { "Enter an instruction in Action prompt." }

        val skipDeterministicAutofix = hasStrictUserInstructions(prompt)

        if (!skipDeterministicAutofix) {
            ruleBasedRewrite(trimmed, prompt, framework)?.let {
                return KotlinSnippetRewriteResult(it, "rules")
            }

            if (SearchPlaceholderAutoFix.shouldAutoFix(trimmed, prompt)) {
                SearchPlaceholderAutoFix.tryFix(trimmed, framework, projectIndex, prompt)?.let { fixed ->
                    return KotlinSnippetRewriteResult(fixed, "autofix-search")
                }
            }
        }

        val key = geminiApiKey.trim()
        if (key.isNotBlank()) {
            val (fromGemini, model, tier) = rewriteWithGemini(
                trimmed, prompt, framework, fullKotlinFile, projectIndex, key, customCodegenRules, progress,
            )
            val validated = AppiumCodegenValidator.validateAndRepair(
                originalSnippet = trimmed,
                generated = fromGemini,
                framework = framework,
                index = projectIndex,
                userHint = prompt,
                skipSearchAutofix = skipDeterministicAutofix,
            )
            val source = buildString {
                append("gemini")
                if (validated.autoFixed) append("+validator")
                if (tier != "fast") append("+$tier")
            }
            val aligned = if (skipDeterministicAutofix) {
                validated.code
            } else {
                projectIndex?.let {
                    com.example.locatorexplorer.project.PageMethodCallValidator.alignPageMethodCalls(
                        validated.code,
                        it,
                        fullKotlinFile,
                    )
                } ?: validated.code
            }
            return KotlinSnippetRewriteResult(aligned, source, model)
        }

        error(
            "Could not apply prompt with built-in rules. Add a Gemini API key under Project settings for AI rewrites.",
        )
    }

    private fun ruleBasedRewrite(
        selected: String,
        prompt: String,
        framework: FrameworkExportProfile,
    ): String? {
        val lower = prompt.lowercase()
        if ((lower.contains("today") || lower.contains("current date")) &&
            (lower.contains("calendar") || lower.contains("date") || selected.contains("calendar", ignoreCase = true))
        ) {
            return todayCalendarTap(selected, framework)
        }
        if (lower.contains("tomorrow") && lower.contains("calendar")) {
            return offsetCalendarTap(selected, framework, plusDays = 1)
        }
        if (lower.contains("yesterday") && lower.contains("calendar")) {
            return offsetCalendarTap(selected, framework, plusDays = -1)
        }
        return null
    }

    private fun todayCalendarTap(selected: String, framework: FrameworkExportProfile): String =
        calendarDayTap(selected, framework, "java.time.LocalDate.now().dayOfMonth")

    private fun offsetCalendarTap(selected: String, framework: FrameworkExportProfile, plusDays: Long): String =
        calendarDayTap(selected, framework, "java.time.LocalDate.now().plusDays($plusDays).dayOfMonth")

    private fun calendarDayTap(selected: String, framework: FrameworkExportProfile, dayExpr: String): String {
        val resource = parseResourceId(selected, framework)
        val resSelector = uiSelectorResourceClause(resource, framework)
        val indent = leadingIndent(selected)
        return buildString {
            appendLine("${indent}val targetDay = $dayExpr")
            appendLine("${indent}WaitUtils.clickable(")
            appendLine("${indent}    driver,")
            appendLine("${indent}    AppiumBy.androidUIAutomator(")
            appendLine(
                "${indent}        \"\"\"new UiSelector().$resSelector.textContains(\"\${'$'}targetDay\")\"\"\"",
            )
            appendLine("${indent}    ),")
            appendLine("${indent}).click()")
        }.trimEnd()
    }

    private data class ParsedResourceId(val shortId: String, val fullId: String, val fromConfigCall: Boolean)

    private fun parseResourceId(selected: String, framework: FrameworkExportProfile): ParsedResourceId {
        Regex("""Config\.resourceId\("([^"]+)"\)""").find(selected)?.let {
            return ParsedResourceId(it.groupValues[1], it.groupValues[1], fromConfigCall = true)
        }
        Regex("""resourceId\(\s*\\?":id/([^"\\]+)\\?"\s*\)""").find(selected)?.let {
            val short = it.groupValues[1]
            return ParsedResourceId(short, short, fromConfigCall = false)
        }
        Regex("""resourceId\(\s*"([^"]+)"\s*\)""").find(selected)?.let {
            val raw = it.groupValues[1]
            val short = raw.substringAfter(":id/", raw)
            return ParsedResourceId(short, raw, fromConfigCall = false)
        }
        return ParsedResourceId("calendar_day_selected_view", "calendar_day_selected_view", fromConfigCall = false)
    }

    private fun uiSelectorResourceClause(resource: ParsedResourceId, framework: FrameworkExportProfile): String {
        val useConfig = resource.fromConfigCall || framework.usesConfigShorthand
        return if (useConfig) {
            """resourceId(\"${'$'}{Config.resourceId(\"${resource.shortId}\")}\")"""
        } else {
            """resourceId(\"${resource.fullId}\")"""
        }
    }

    private fun leadingIndent(text: String): String {
        val line = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return "        "
        val i = line.takeWhile { it == ' ' || it == '\t' }.length
        return if (i > 0) " ".repeat(i) else "        "
    }

    private fun rewriteWithGemini(
        selected: String,
        instruction: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex?,
        apiKey: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
    ): Triple<String, String, String> {
        val systemExtra = buildString {
            append(KotlinGeminiRewrite.baseSystemPromptEditor())
            appendLine("- WaitUtils: ${framework.waitUtilsFqn.substringAfterLast('.')}")
            framework.scrollUtilsFqn?.let { appendLine("- ScrollUtils: ${it.substringAfterLast('.')}") }
            appendLine("- Base test package: ${framework.testPackage}")
            projectIndex?.baseTestFqn?.let { appendLine("- Base test: $it") }
        }
        val tiered = KotlinGeminiRewrite.call(
            apiKey = apiKey,
            systemPrompt = systemExtra,
            selected = selected,
            instruction = instruction,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            customCodegenRules = customCodegenRules,
            progress = progress,
        )
        return Triple(
            sanitizeModelOutput(tiered.result.text, framework),
            tiered.result.modelUsed,
            tiered.tier,
        )
    }

    internal fun hasStrictUserInstructions(prompt: String): Boolean =
        prompt.contains("--- user instructions (follow strictly) ---")

    fun sanitizeModelOutput(
        raw: String,
        framework: FrameworkExportProfile? = null,
        preserveDataDrivenWholeBlock: Boolean = false,
    ): String {
        var t = raw.trim()
        if (t.startsWith("```")) {
            t = t.lines().dropWhile { it.trimStart().startsWith("```") }.dropLastWhile { it.trimStart().startsWith("```") }
                .joinToString("\n").trim()
        }
        t = t.lines().dropWhile { it.startsWith("//") && it.contains("replacement", ignoreCase = true) }
            .joinToString("\n").trim()
        t = KotlinModelOutputTextRepair.repair(t)
        return KotlinCodegenQuality.polishGeneratedKotlin(
            t,
            framework,
            preserveDataDrivenWholeBlock = preserveDataDrivenWholeBlock,
        ).code
    }
}