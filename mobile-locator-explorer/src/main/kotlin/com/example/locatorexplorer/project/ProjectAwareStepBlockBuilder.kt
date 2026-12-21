package com.example.locatorexplorer.project

import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.GeminiChatOptions
import com.example.locatorexplorer.debug.GeminiDebugClient
import com.example.locatorexplorer.recording.KotlinCodegenQuality
import com.example.locatorexplorer.recording.KotlinSnippetRewriter
import com.example.locatorexplorer.recording.KotlinTestExporter
import com.example.locatorexplorer.recording.RecordedStep
import com.example.locatorexplorer.recording.RecordingSession
import com.example.locatorexplorer.recording.StepCommentFormatter

data class StepBlockResult(
    val block: String,
    val source: String,
    /** FQNs to merge into the editor import section (page reuse, etc.). */
    val imports: Set<String> = emptySet(),
)

/**
 * Builds Kotlin for a single recorded step using project index and optional Gemini.
 */
object ProjectAwareStepBlockBuilder {

    fun build(
        step: RecordedStep,
        session: RecordingSession,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
        geminiApiKey: String,
        editorContext: String = "",
        customCodegenRules: String = "",
    ): StepBlockResult {
        val baseline = KotlinTestExporter.stepBlock(
            step,
            session.appIdPrefix,
            session.appPackage,
            framework,
        )
        if (index == null) {
            return StepBlockResult(baseline, "baseline")
        }
        if (step.userLocatorsPinned) {
            return StepBlockResult(validateAgainstIndex(baseline, index, editorContext), "user-locators")
        }

        val reusePlan = StepReuseResolver.resolve(
            step,
            index,
            session.appIdPrefix,
            session.appPackage,
            kotlinFileContext = editorContext,
        )
        val fromReuse = formatStepBlock(step, reusePlan, session, framework)
        val deterministic = if (fromReuse.isNotBlank()) fromReuse else baseline

        if (reusePlan.kind == StepReuseKind.PAGE_METHOD && reusePlan.kotlinLine.isNotBlank()) {
            return stepResult(
                validateAgainstIndex(deterministic, index, editorContext),
                "page-method",
                reusePlan,
            )
        }

        val key = geminiApiKey.trim()
        if (key.isBlank()) {
            return stepResult(
                deterministic,
                if (reusePlan.kind != StepReuseKind.INLINE) "project-reuse" else "baseline",
                reusePlan,
            )
        }

        return try {
            val enhanced = enhanceWithGemini(
                baseline = deterministic,
                step = step,
                index = index,
                framework = framework,
                apiKey = key,
                editorContext = editorContext,
                customCodegenRules = customCodegenRules,
            )
            stepResult(validateAgainstIndex(enhanced, index, editorContext), "gemini+index", reusePlan)
        } catch (_: Exception) {
            stepResult(validateAgainstIndex(deterministic, index, editorContext), "project-reuse", reusePlan)
        }
    }

    private fun stepResult(block: String, source: String, plan: StepReusePlan): StepBlockResult {
        val imports = if (plan.kind == StepReuseKind.PAGE_METHOD) plan.imports else emptySet()
        return StepBlockResult(block, source, imports)
    }

    private fun validateAgainstIndex(
        block: String,
        index: ProjectKotlinIndex,
        kotlinFile: String = "",
    ): String = PageMethodCallValidator.alignPageMethodCalls(block, index, kotlinFile)

    private fun formatStepBlock(
        step: RecordedStep,
        plan: StepReusePlan,
        session: RecordingSession,
        framework: FrameworkExportProfile,
    ): String = buildString {
        when {
            plan.kind == StepReuseKind.PAGE_METHOD && plan.kotlinLine.isNotBlank() -> {
                appendStepHeader(step)
                if (plan.comment.isNotBlank()) appendLine("        // ${plan.comment}")
                appendLine("        ${plan.kotlinLine}")
            }
            plan.kind == StepReuseKind.PROJECT_LOCATOR && plan.kotlinLine.isNotBlank() -> {
                appendStepHeader(step)
                if (plan.comment.isNotBlank()) appendLine("        // ${plan.comment}")
                appendLine("        ${plan.kotlinLine}")
            }
            else -> append(
                KotlinTestExporter.stepBlock(
                    step,
                    session.appIdPrefix,
                    session.appPackage,
                    framework,
                ),
            )
        }
        if (!endsWith("\n")) appendLine()
    }.trimEnd()

    private fun StringBuilder.appendStepHeader(step: RecordedStep) {
        appendLine(StepCommentFormatter.commentLine(step))
    }

    private fun enhanceWithGemini(
        baseline: String,
        step: RecordedStep,
        index: ProjectKotlinIndex,
        framework: FrameworkExportProfile,
        apiKey: String,
        editorContext: String,
        customCodegenRules: String,
    ): String {
        val projectContext = ProjectRefactorContextBuilder.build(index, baseline, framework)
        val system = CodegenProjectRules.composeSystemContext(
            buildString {
                appendLine("You write ONE Appium/TestNG Kotlin test step for an existing automation framework.")
                appendLine("Reuse Page object methods, shared locators, WaitUtils/ScrollUtils/TapUtils, Config.resourceId when shown.")
                appendLine("Return only the step block (comments + code). No package/imports unless needed as FQN.")
                appendLine("Same indentation (8 spaces) as baseline.")
                appendLine("Kotlin correctness: do not redeclare the same val name in one @Test method.")
                appendLine("Reuse one locator (inline in WaitUtils or a single val at method start); prefer page methods from project context.")
                appendLine("Use EXACT public method names from context (e.g. openBookTab not tapBookTab). Do not invent new page methods.")
                appendLine("Do not duplicate AutomationLog.step in the test when the page method already logs the action.")
            },
            customCodegenRules,
        )
        val user = buildString {
            appendLine("Recorded action: ${step.action}")
            appendLine("Element: ${step.elementLabel}")
            if (step.textValue.isNotBlank()) appendLine("Input text: ${step.textValue}")
            if (step.expectedValue.isNotBlank()) appendLine("Expected: ${step.expectedValue}")
            appendLine()
            appendLine("--- project context ---")
            appendLine(projectContext)
            appendLine("--- end context ---")
            appendLine()
            appendLine("--- baseline step (improve for reuse) ---")
            appendLine(baseline)
            appendLine("--- end baseline ---")
            val ctx = editorContext.trim()
            if (ctx.length in 1..8000) {
                appendLine()
                appendLine("--- editor file tail ---")
                appendLine(ctx.takeLast(6000))
            }
        }
        val reply = GeminiDebugClient.chat(
            apiKey = apiKey,
            systemContext = system,
            history = emptyList(),
            userMessage = user,
            options = GeminiChatOptions.debugAssistant(),
        )
        return KotlinSnippetRewriter.sanitizeModelOutput(reply.text, framework)
    }
}