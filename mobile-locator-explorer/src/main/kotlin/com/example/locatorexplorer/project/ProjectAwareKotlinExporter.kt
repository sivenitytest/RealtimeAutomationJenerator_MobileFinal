package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.KotlinTestExporter
import com.example.locatorexplorer.recording.StepCommentFormatter
import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.RecordingSession

object ProjectAwareKotlinExporter {

    fun export(
        session: RecordingSession,
        index: ProjectKotlinIndex,
        className: String? = null,
        userKotlinContext: String = "",
    ): String {
        if (userKotlinContext.isNotBlank() && looksLikeCompleteDraft(userKotlinContext)) {
            return mergeDraftWithSteps(userKotlinContext, session, index, className)
        }

        val framework = index.toFrameworkExportProfile()
        val baseline = KotlinTestExporter.export(session, className, userKotlinContext, framework)
        if (session.steps.isEmpty()) {
            return indexHeader(index, userKotlinContext) + "\n" + baseline
        }

        val safeClass = KotlinTestExporter.resolveClassName(session, className)
        val methodName = "test_${session.name.replace(Regex("""[^\w]+"""), "_").lowercase()}"
        val pkg = framework.testPackage

        val imports = linkedSetOf<String>()
        val pageTypes = linkedSetOf<String>()
        val stepPlans = session.steps.map { step ->
            val plan = StepReuseResolver.resolve(
                step,
                index,
                session.appIdPrefix,
                session.appPackage,
                kotlinFileContext = userKotlinContext,
            )
            imports += plan.imports
            pageTypes += plan.pageTypes
            step to plan
        }

        imports += defaultImports(session, index, pageTypes)

        val bodyLines = buildString {
            for ((step, plan) in stepPlans) {
                appendLine(StepCommentFormatter.commentLine(step))
                if (plan.comment.isNotBlank()) {
                    appendLine("        // ${plan.comment}")
                }
                when {
                    plan.kind == StepReuseKind.PAGE_METHOD && plan.kotlinLine.isNotBlank() ->
                        appendLine("        ${plan.kotlinLine}")
                    plan.kind == StepReuseKind.PROJECT_LOCATOR && plan.kotlinLine.isNotBlank() ->
                        appendLine("        ${plan.kotlinLine}")
                    else -> appendFallbackStep(step, session, framework)
                }
                appendLine()
            }
        }.trimEnd()
        val validatedBody = PageMethodCallValidator.alignPageMethodCalls(
            bodyLines,
            index,
            userKotlinContext,
        )

        return buildString {
            appendLine(indexHeader(index, userKotlinContext))
            appendLine("package $pkg")
            appendLine()
            imports.sorted().forEach { appendLine("import $it") }
            appendLine()
            appendLine("/**")
            appendLine(" * Generated with project-aware reuse — review before merge.")
            appendLine(" * Recording: ${session.name}")
            appendLine(" * Indexed: ${index.kotlinFileCount} Kotlin files")
            appendLine(" */")
            appendLine("class $safeClass : ${framework.baseTestSimpleName}() {")
            appendLine()
            appendLine("    @Test(description = \"Recorded: ${session.name}\")")
            appendLine("    fun $methodName() {")
            appendLine(validatedBody)
            appendLine("    }")
            appendLine("}")
        }
    }

    private fun looksLikeCompleteDraft(text: String): Boolean =
        text.contains("fun test_") || text.contains("@Test") || text.contains("class ")

    private fun mergeDraftWithSteps(
        draft: String,
        session: RecordingSession,
        index: ProjectKotlinIndex,
        className: String?,
    ): String = buildString {
        appendLine(indexHeader(index, draft))
        appendLine(draft.trimEnd())
        if (session.steps.isNotEmpty()) {
            appendLine()
            appendLine("// --- Appended from recorded steps (${session.steps.size}) ---")
            append(KotlinTestExporter.export(session, className, draft, index.toFrameworkExportProfile()).lineSequence()
                .filter { it.trimStart().startsWith("// Step") || it.trimStart().startsWith("WaitUtils") ||
                    it.trimStart().startsWith("Assert") || it.trimStart().startsWith("ScrollUtils") ||
                    it.trimStart().startsWith("JoinFormPage") || it.trimStart().startsWith("runCatching")
                }
                .joinToString("\n"))
        }
    }

    private fun indexHeader(index: ProjectKotlinIndex, userContext: String = ""): String =
        buildString {
            appendLine("/*")
            index.summaryLines().forEach { appendLine(" * $it") }
            if (userContext.isNotBlank()) {
                appendLine(" * User saved draft: ${userContext.lineSequence().count()} lines")
            }
            appendLine(" */")
        }

    private fun defaultImports(
        session: RecordingSession,
        index: ProjectKotlinIndex,
        pageTypes: Set<String>,
    ): Set<String> {
        val fw = index.toFrameworkExportProfile()
        val out = linkedSetOf<String>()
        out += fw.baseTestFqn
        fw.configFqn?.let { out += it }
        out += fw.waitUtilsFqn
        fw.scrollUtilsFqn?.let { out += it }
        fw.tapUtilsFqn?.let { out += it }
        index.utilities.firstOrNull { it.objectName == "AutomationLog" }?.let {
            out += "${it.packageName}.AutomationLog"
        }
        if (
            session.steps.any {
                it.action.name.contains("SCROLL") ||
                    it.action.name.contains("SWIPE") ||
                    it.action == RecordedActionType.TAP_IF_PRESENT
            }
        ) {
            out += "io.appium.java_client.android.AndroidDriver"
        }
        out += "io.appium.java_client.AppiumBy"
        out += "org.openqa.selenium.By"
        out += "org.testng.Assert"
        out += "org.testng.annotations.Test"
        for (page in pageTypes) {
            index.classes.firstOrNull { it.simpleName == page }?.let { out += it.fqn }
        }
        return out
    }

    private fun StringBuilder.appendFallbackStep(
        step: com.example.locatorexplorer.recording.RecordedStep,
        session: RecordingSession,
        framework: FrameworkExportProfile,
    ) {
        val block = KotlinTestExporter.stepBlock(
            step,
            session.appIdPrefix,
            session.appPackage,
            framework,
            includeStepComment = false,
        )
        block.lineSequence().forEach { line -> appendLine(line) }
    }
}