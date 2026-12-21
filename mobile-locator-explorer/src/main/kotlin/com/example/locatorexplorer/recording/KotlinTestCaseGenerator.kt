package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.PageCallIndexEnforcer
import com.example.locatorexplorer.project.PageMethodCallValidator
import com.example.locatorexplorer.project.PageMethodIndexValidator
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder
import java.nio.file.Path

/**
 * Builds a full @Test class from manual test-case steps using Cursor (if key set) or Gemini + project index.
 */
object KotlinTestCaseGenerator {

    data class Result(
        val code: String,
        val source: String,
        val modelUsed: String,
        val warnings: List<String>,
    )

    fun generate(
        stepsText: String,
        testClassName: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        geminiApiKey: String,
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        editorDraft: String = "",
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
    ): Result {
        val steps = stepsText.trim()
        require(steps.isNotBlank()) { "Enter at least one test step." }

        val useCursor = RefactorBackendSelector.useCursor(cursorApiKey, geminiApiKey)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKey)
        if (useCursor) {
            val root = projectRoot ?: error("Project root required for Cursor Test Generator — set under Project settings.")
            require(root.toFile().exists()) { "Project root does not exist: $root" }
        } else {
            require(geminiKey.isNotBlank()) {
                "Test Generator needs a Gemini API key, or a Cursor API key (Project settings)."
            }
        }

        val className = sanitizeClassName(testClassName)
        val methodName = "test_${className.replace(Regex("""(?<=[a-z0-9])(?=[A-Z])"""), "_").lowercase()}"
        val packageName = index.defaultTestPackage ?: framework.testPackage

        val system = CodegenProjectRules.composeSystemContext(
            KotlinGeminiRewrite.baseSystemPromptTestGenerator(),
            customCodegenRules,
        )
        val user = buildString {
            appendLine("Generate a complete TestNG Appium Kotlin test class from the manual test steps.")
            appendLine("Class name: $className")
            appendLine("Test method: $methodName()")
            appendLine("Package: $packageName")
            appendLine("Extend ${framework.baseTestSimpleName}() — driver is available from base test.")
            appendLine()
            appendLine("--- manual test steps ---")
            appendLine(steps)
            appendLine("--- end steps ---")
            appendLine()
            appendLine("--- project context ---")
            appendLine(ProjectRefactorContextBuilder.buildForTestSteps(index, steps, framework, editorDraft))
            appendLine("--- end project context ---")
            if (editorDraft.isNotBlank()) {
                appendLine()
                appendLine("--- editor draft (style reference, trimmed) ---")
                appendLine(KotlinContextTrimmer.fileContextForRewrite(editorDraft, steps, 4000))
            }
        }

        val warnings = mutableListOf<String>()
        val modelText: String
        val modelUsed: String
        val sourcePrefix: String
        if (useCursor) {
            progress?.update("Cursor Test Generator (cloud or local, editor-only)…")
            val cursor = CursorRefactorClient.prompt(
                projectRoot = projectRoot!!,
                cursorApiKey = cursorKey,
                systemPrompt = system + "\nCRITICAL: Return ONLY the Kotlin test file. Do not edit repository files.\n",
                userMessage = user,
                customCodegenRules = customCodegenRules,
            )
            modelText = cursor.text
            modelUsed = cursor.modelUsed
            sourcePrefix = "test-generator+cursor+index"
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
            sourcePrefix = buildString {
                append("test-generator+index")
                if (tiered.tier != "fast") append("+${tiered.tier}")
            }
        }

        var code = KotlinSnippetRewriter.sanitizeModelOutput(modelText, framework)
        val (enforced, enforceWarnings) = PageCallIndexEnforcer.enforce(
            code,
            index,
            context = steps + "\n" + editorDraft,
        )
        code = enforced
        warnings += enforceWarnings
        PageMethodIndexValidator.unresolvedCalls(code, index).forEach { call ->
            warnings += "Unresolved page call (not in index): $call"
        }

        if (!code.contains("@Test") || !code.contains("class ")) {
            code = KotlinTestFileWriter.wrapStepsAsTestFile(
                bodyKotlin = code,
                className = className,
                packageName = packageName,
                methodName = methodName,
                framework = framework,
                label = "Test case steps",
            )
            warnings += "Wrapped output as test class $className"
        }

        val polished = KotlinCodegenQuality.polishGeneratedKotlin(code, framework)
        warnings += polished.warnings

        return Result(
            code = polished.code,
            source = sourcePrefix,
            modelUsed = modelUsed,
            warnings = warnings.distinct(),
        )
    }

    private fun sanitizeClassName(raw: String): String {
        val base = raw.trim()
            .removeSuffix(".kt")
            .replace(Regex("""[^\w]"""), "")
            .ifBlank { "GeneratedTestCase" }
        val titled = base.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        return if (titled.endsWith("Test", ignoreCase = true)) titled else "${titled}Test"
    }
}