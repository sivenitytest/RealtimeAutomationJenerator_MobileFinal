package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.PageCallIndexEnforcer
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.nio.file.Path

/**
 * In-dialog refactor for Flow Optimizer: edits current optimized test + proposed page tabs per user instructions.
 * Does not re-run full POM optimization unless the user prompt asks for that.
 */
object KotlinOptimizerRefactor {

    data class Result(
        val optimizedTest: String,
        val proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        val warnings: List<String>,
        val source: String,
        val modelUsed: String,
    )

    fun refactor(
        userInstructions: String,
        currentOptimizedTest: String,
        currentPages: List<FlowOptimizerResponseParser.ProposedPage>,
        originalRecordedSelection: String,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        backend: OptimizerBackend,
        geminiApiKey: String = "",
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        customCodegenRules: String = "",
        testClassName: String = "RecordedFlowTest",
        progress: GeminiTieredChat.Progress? = null,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val instructions = userInstructions.trim()
        require(instructions.isNotBlank()) { "Enter refactor instructions in the prompt field." }
        val testIn = currentOptimizedTest.trim()
        require(testIn.isNotBlank()) {
            "Optimized test tab is empty — run the optimizer once or paste a test class before refactoring."
        }

        val instruction = buildString {
            appendLine("Apply the user's refactor instructions to the CURRENT optimized test and page class(es) below.")
            appendLine("Do NOT redo POM optimization from the raw recording unless the user explicitly asks.")
            appendLine("Preserve structure, packages, and indexed page reuse unless the instructions require changes.")
            appendLine("Return EVERY page class listed under current artifacts (updated or unchanged).")
            appendLine()
            appendLine("User refactor instructions:")
            appendLine(instructions)
        }

        val system = buildString {
            appendLine(KotlinGeminiRewrite.baseSystemPromptRefactor())
            appendLine()
            appendLine("You are a FLOW OPTIMIZER REFACTOR assistant.")
            appendLine("Output EXACTLY this structure (plain text markers, minimal prose outside markers):")
            appendLine("---OPTIMIZED_TEST---")
            appendLine("```kotlin")
            appendLine("(full updated test class)")
            appendLine("```")
            appendLine("---PAGE_FILE: ClassName---")
            appendLine("```kotlin")
            appendLine("(full updated page class — repeat marker per page)")
            appendLine("```")
            appendLine("Omit ---PLAN--- unless the user asked for a plan. No raw recording rewrite.")
            appendLine("PAGE_FILE methods must compile — no placeholders.")
        }

        val artifacts = buildCurrentArtifactsBlock(testIn, currentPages)
        val userPrefix = buildString {
            appendLine("--- current optimizer artifacts (edit these) ---")
            append(artifacts)
            appendLine("--- end current artifacts ---")
            if (originalRecordedSelection.isNotBlank()) {
                appendLine()
                appendLine("--- original recorded selection (context only; do not replace artifacts with this) ---")
                appendLine(originalRecordedSelection.trim())
                appendLine("--- end original recorded selection ---")
            }
        }

        val modelOutput = invokeModel(
            backend = backend,
            system = system,
            instruction = instruction,
            selected = testIn,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            customCodegenRules = customCodegenRules,
            userPrefix = userPrefix,
            geminiApiKey = geminiApiKey,
            cursorApiKey = cursorApiKey,
            projectRoot = projectRoot,
            progress = progress,
            isCancelled = isCancelled,
        )

        if (isCancelled()) throw java.util.concurrent.CancellationException("Refactor cancelled")

        val parsed = FlowOptimizerResponseParser.parse(modelOutput.text)
        val warnings = mutableListOf<String>()

        var testCode = parsed.optimizedTest.trim().ifBlank { testIn }
        if (parsed.optimizedTest.isNotBlank()) {
            testCode = KotlinSnippetRewriter.sanitizeModelOutput(parsed.optimizedTest, framework)
            testCode = KotlinCodegenQuality.polishGeneratedKotlin(testCode, framework).code
        } else {
            warnings += "Model returned no ---OPTIMIZED_TEST---; kept existing test"
        }

        var pages = mergePages(currentPages, parsed.pages)
        pages = pages.map { page ->
            val src = KotlinSnippetRewriter.sanitizeModelOutput(page.source, framework)
            page.copy(source = KotlinCodegenQuality.polishGeneratedKotlin(src, framework).code)
        }
        if (parsed.pages.isEmpty() && currentPages.isNotEmpty()) {
            warnings += "Model returned no ---PAGE_FILE--- blocks; kept existing page tab(s)"
        }

        val (enforcedTest, enforceWarnings) = PageCallIndexEnforcer.enforce(
            testCode,
            projectIndex,
            context = originalRecordedSelection + "\n" + fullKotlinFile,
            proposedPages = pages,
        )
        warnings += enforceWarnings
        testCode = KotlinCodegenQuality.polishGeneratedKotlin(enforcedTest, framework).code

        val safeClassName = testClassName.trim().ifBlank { "RecordedFlowTest" }
        if (!testCode.contains("package ")) {
            testCode = OptimizerTestAssembler.ensureCompleteTestFile(
                rawTest = testCode,
                testClassName = safeClassName,
                framework = framework,
                index = projectIndex,
                proposedPages = pages,
                recordingLabel = "",
            )
            warnings += "Wrapped refactored snippet as full test class ($safeClassName)"
        }

        require(testCode.isNotBlank()) { "Refactor returned no test class — try clearer instructions." }

        return Result(
            optimizedTest = testCode,
            proposedPages = pages,
            warnings = warnings.distinct(),
            source = "refactor+${modelOutput.sourceTag}",
            modelUsed = modelOutput.modelUsed,
        )
    }

    internal fun buildCurrentArtifactsBlock(
        optimizedTest: String,
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): String = buildString {
        appendLine("---OPTIMIZED_TEST---")
        appendLine(optimizedTest.trim())
        appendLine()
        if (pages.isEmpty()) {
            appendLine("(no page classes in New page(s) tabs)")
        } else {
            pages.forEach { page ->
                appendLine("---PAGE_FILE: ${page.className}---")
                appendLine(page.source.trim())
                appendLine()
            }
        }
    }

    internal fun mergePages(
        existing: List<FlowOptimizerResponseParser.ProposedPage>,
        updated: List<FlowOptimizerResponseParser.ProposedPage>,
    ): List<FlowOptimizerResponseParser.ProposedPage> {
        if (updated.isEmpty()) return existing
        if (existing.isEmpty()) return updated
        val order = existing.map { it.className }
        val byName = existing.associateBy { it.className }.toMutableMap()
        updated.forEach { byName[it.className] = it }
        val ordered = order.mapNotNull { byName.remove(it) }
        val rest = byName.values.sortedBy { it.className }
        return ordered + rest
    }

    private data class ModelOutput(
        val text: String,
        val sourceTag: String,
        val modelUsed: String,
    )

    private fun invokeModel(
        backend: OptimizerBackend,
        system: String,
        instruction: String,
        selected: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex,
        customCodegenRules: String,
        userPrefix: String,
        geminiApiKey: String,
        cursorApiKey: String,
        projectRoot: Path?,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): ModelOutput {
        val contextFlags = KotlinGeminiRewrite.ContextFlags(includeFullFileResourceIds = true)
        val userMessage = KotlinGeminiRewrite.buildUserMessage(
            selected = selected,
            instruction = instruction,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            contextFlags = contextFlags,
            userPrefix = userPrefix,
        )
        return when (backend) {
            OptimizerBackend.GEMINI -> {
                val key = geminiApiKey.trim()
                require(key.isNotBlank()) { "Gemini API key required (Project settings)." }
                progress?.update("Gemini refactor…")
                val tiered = KotlinGeminiRewrite.call(
                    apiKey = key,
                    systemPrompt = system,
                    selected = selected,
                    instruction = instruction,
                    framework = framework,
                    fullKotlinFile = fullKotlinFile,
                    projectIndex = projectIndex,
                    customCodegenRules = customCodegenRules,
                    progress = progress,
                    forceFullTier = true,
                    contextFlags = contextFlags,
                    userPrefix = userPrefix,
                    isCancelled = isCancelled,
                )
                ModelOutput(
                    text = tiered.result.text,
                    sourceTag = tiered.tier,
                    modelUsed = tiered.result.modelUsed,
                )
            }
            OptimizerBackend.CURSOR -> {
                val key = cursorApiKey.trim().ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }
                require(key.isNotBlank()) { "Cursor API key required (Project settings)." }
                val root = projectRoot?.toAbsolutePath()?.normalize()
                    ?: error("Project root required for Cursor refactor — set under Project settings.")
                require(root.toFile().exists()) { "Project root does not exist: $root" }
                if (isCancelled()) throw java.util.concurrent.CancellationException("Refactor cancelled")
                progress?.update("Cursor refactor (editor-only)…")
                val cursor = CursorRefactorClient.prompt(
                    projectRoot = root,
                    cursorApiKey = key,
                    systemPrompt = system,
                    userMessage = userMessage,
                    customCodegenRules = customCodegenRules,
                )
                ModelOutput(
                    text = cursor.text,
                    sourceTag = "cursor",
                    modelUsed = cursor.modelUsed,
                )
            }
        }
    }
}