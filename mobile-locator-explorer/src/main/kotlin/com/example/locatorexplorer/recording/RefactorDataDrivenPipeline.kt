package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.util.concurrent.CancellationException

/**
 * Data-driven refactor: deterministic assembler first, Gemini/Cursor fallback with fail-closed validation.
 */
internal object RefactorDataDrivenPipeline {

    data class Outcome(
        val code: String,
        val sourceBase: String,
        val modelUsed: String,
    )

    fun runDeterministicOrThrow(
        selection: String,
        userHint: String,
        framework: FrameworkExportProfile?,
    ): Outcome? {
        val assembled = RefactorDataDrivenAssembler.tryAssemble(selection, userHint) ?: return null
        val polished = KotlinSnippetRewriter.sanitizeModelOutput(
            assembled.code,
            framework,
            preserveDataDrivenWholeBlock = true,
        )
        val issues = RefactorDataDrivenValidator.validateIssues(selection, polished, userHint)
        if (issues.isNotEmpty()) {
            throw IllegalStateException(
                "Data-driven assembler validation failed:\n${issues.joinToString("\n") { "• $it" }}",
            )
        }
        return Outcome(
            code = polished,
            sourceBase = "refactor+data-driven+assembler(${assembled.scenarioCount}cases,${assembled.stepCount}steps)",
            modelUsed = "",
        )
    }

    fun runGeminiFallback(
        trimmed: String,
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
        skipPages: Boolean,
        systemExtra: String,
        userPrefix: String,
    ): Outcome {
        fun invoke(forceFull: Boolean, retryIssues: List<String> = emptyList()): GeminiTieredChat.TieredResult {
            val instruction = if (retryIssues.isEmpty()) {
                userHint
            } else {
                userHint + "\n\nFix these problems in your output:\n" + retryIssues.joinToString("\n") { "- $it" }
            }
            return KotlinGeminiRewrite.call(
                apiKey = geminiApiKey,
                systemPrompt = systemExtra,
                selected = trimmed,
                instruction = instruction,
                framework = framework,
                fullKotlinFile = fullKotlinFile,
                projectIndex = projectIndex,
                customCodegenRules = customCodegenRules,
                progress = progress,
                forceFullTier = forceFull || structure.stepCommentCount > 1,
                contextFlags = KotlinGeminiRewrite.ContextFlags(
                    maxFileChars = KotlinContextTrimmer.ESCALATED_MAX_FILE_CHARS,
                ),
                userPrefix = userPrefix,
                isCancelled = isCancelled,
                includeProjectContext = !skipPages,
            )
        }

        if (isCancelled()) throw CancellationException("Refactor cancelled")
        var tiered = invoke(forceFull = structure.stepCommentCount > 1)
        var sanitized = KotlinSnippetRewriter.sanitizeModelOutput(
            tiered.result.text,
            framework,
            preserveDataDrivenWholeBlock = true,
        )
        var issues = RefactorDataDrivenValidator.validateIssues(trimmed, sanitized, userHint)
        if (issues.isNotEmpty()) {
            progress?.update("Data-driven refactor retry (${issues.size} fix(es))…")
            if (isCancelled()) throw CancellationException("Refactor cancelled")
            tiered = invoke(forceFull = true, retryIssues = issues)
            sanitized = KotlinSnippetRewriter.sanitizeModelOutput(
                tiered.result.text,
                framework,
                preserveDataDrivenWholeBlock = true,
            )
            issues = RefactorDataDrivenValidator.validateIssues(trimmed, sanitized, userHint)
        }
        if (issues.isNotEmpty()) {
            throw IllegalStateException(
                "Data-driven refactor did not produce a valid loop + locators block. Issues:\n" +
                    issues.joinToString("\n") { "• $it" } +
                    "\n\nTip: Use numbered scenarios (1) … 2) …) with field = \"value\" assignments and Expected … lines.",
            )
        }
        val sourceBase = buildString {
            append("refactor+data-driven+llm")
            if (skipPages) append("+inline-only")
            if (tiered.tier != "fast") append("+${tiered.tier}")
        }
        return Outcome(code = sanitized, sourceBase = sourceBase, modelUsed = tiered.result.modelUsed)
    }
}