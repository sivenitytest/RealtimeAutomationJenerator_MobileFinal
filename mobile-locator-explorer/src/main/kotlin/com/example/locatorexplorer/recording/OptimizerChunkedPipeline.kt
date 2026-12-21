package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.nio.file.Path

/**
 * Multi-call optimizer for long flows: PAGE_FILE chunks, then PLAN + test.
 */
object OptimizerChunkedPipeline {

    fun run(
        blocks: List<String>,
        selectedFlow: String,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        backend: OptimizerBackend,
        geminiApiKey: String,
        cursorApiKey: String,
        projectRoot: Path?,
        instruction: String,
        customCodegenRules: String,
        deterministicPlan: String,
        userHint: String,
        structure: KotlinSelectionStructure.Analysis,
        invokeModel: KotlinFlowOptimizer.ModelInvoker,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): KotlinFlowOptimizer.ModelOutput {
        val chunks = blocks.chunked(OptimizerChunkedSettings.BLOCKS_PER_CHUNK)
        val mergedPages = linkedMapOf<String, FlowOptimizerResponseParser.ProposedPage>()
        var lastModel = ""
        var lastTag = "chunked"

        chunks.forEachIndexed { index, group ->
            if (isCancelled()) throw java.util.concurrent.CancellationException("Optimizer cancelled")
            progress?.update("Optimizer pages ${index + 1}/${chunks.size}…")
            val chunkText = group.joinToString("\n\n")
            val chunkPlan = KotlinFlowOptimizer.buildDeterministicPlan(chunkText, projectIndex)
            val prefix = buildString {
                appendLine("--- chunked optimizer: pages only (${index + 1}/${chunks.size}) ---")
                appendLine(OptimizerSlimContext.compactIndexSummary(projectIndex))
                appendLine()
                appendLine(chunkPlan)
            }
            val out = invokeModel(
                KotlinFlowOptimizer.ModelRequest(
                    backend = backend,
                    system = pagesOnlySystem(),
                    instruction = "Emit PAGE_FILE block(s) only for these ${group.size} step(s). No test class.",
                    selected = chunkText,
                    framework = framework,
                    fullKotlinFile = "",
                    projectIndex = projectIndex,
                    customCodegenRules = customCodegenRules,
                    userPrefix = prefix,
                    geminiApiKey = geminiApiKey,
                    cursorApiKey = cursorApiKey,
                    projectRoot = projectRoot,
                    slimContext = true,
                    progress = progress,
                    isCancelled = isCancelled,
                ),
            )
            lastModel = out.modelUsed
            lastTag = out.sourceTag
            FlowOptimizerResponseParser.parse(out.text).pages.forEach { page ->
                val name = page.className
                val existing = mergedPages[name]
                mergedPages[name] = if (existing == null || page.source.length > existing.source.length) {
                    page
                } else {
                    existing
                }
            }
        }

        if (isCancelled()) throw java.util.concurrent.CancellationException("Optimizer cancelled")
        progress?.update("Optimizer final test class…")
        val pagesList = mergedPages.values.toList()
        val finalPrefix = buildString {
            appendLine("--- chunked optimizer: final test ---")
            appendLine(OptimizerSlimContext.compactIndexSummary(projectIndex))
            appendLine()
            appendLine("--- deterministic pre-plan (full flow) ---")
            appendLine(deterministicPlan)
            appendLine("--- end pre-plan ---")
            appendLine()
            appendLine("Step blocks: ${blocks.size} · multi-step: ${structure.isMultiBlock}")
            if (pagesList.isNotEmpty()) {
                appendLine()
                appendLine(OptimizerSlimContext.proposedPagesDigest(pagesList))
            }
        }
        val finalOut = invokeModel(
            KotlinFlowOptimizer.ModelRequest(
                backend = backend,
                system = testOnlySystem(),
                instruction = instruction,
                selected = selectedFlow,
                framework = framework,
                fullKotlinFile = fullKotlinFile,
                projectIndex = projectIndex,
                customCodegenRules = customCodegenRules,
                userPrefix = finalPrefix,
                geminiApiKey = geminiApiKey,
                cursorApiKey = cursorApiKey,
                projectRoot = projectRoot,
                slimContext = true,
                progress = progress,
                isCancelled = isCancelled,
            ),
        )
        lastModel = finalOut.modelUsed
        lastTag = finalOut.sourceTag

        val finalParsed = FlowOptimizerResponseParser.parse(finalOut.text)
        val combined = buildModelCombinedText(finalParsed.plan, finalParsed.optimizedTest, pagesList)
        return KotlinFlowOptimizer.ModelOutput(
            text = combined,
            sourceTag = "chunked+$lastTag",
            modelUsed = lastModel,
        )
    }

    private fun buildModelCombinedText(
        plan: String,
        optimizedTest: String,
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
    ): String = buildString {
        appendLine("---PLAN---")
        appendLine(plan.ifBlank { "Chunked optimization (${pages.size} page file(s))" })
        appendLine("---OPTIMIZED_TEST---")
        appendLine("```kotlin")
        appendLine(optimizedTest)
        appendLine("```")
        pages.forEach { page ->
            appendLine("---PAGE_FILE: ${page.className}---")
            appendLine("```kotlin")
            appendLine(page.source)
            appendLine("```")
        }
    }

    private fun pagesOnlySystem(): String = buildString {
        appendLine(KotlinGeminiRewrite.baseSystemPromptRefactor())
        appendLine()
        appendLine("You are an OPTIMIZER page-author for a subset of a longer recording.")
        appendLine("Output ONLY ---PAGE_FILE: ClassName--- sections with ```kotlin full page classes.")
        appendLine("Do NOT output ---PLAN--- or ---OPTIMIZED_TEST---.")
        appendLine("Reuse indexed page names when REUSE applies; create new pages only when needed.")
    }

    private fun testOnlySystem(): String = buildString {
        appendLine(KotlinGeminiRewrite.baseSystemPromptRefactor())
        appendLine()
        appendLine("You are an OPTIMIZER finishing a chunked run.")
        appendLine("Output ONLY:")
        appendLine("---PLAN---")
        appendLine("Brief bullets")
        appendLine("---OPTIMIZED_TEST---")
        appendLine("```kotlin")
        appendLine("(full test class — orchestration only, use indexed + proposed page methods)")
        appendLine("```")
        appendLine("Do NOT emit ---PAGE_FILE--- (pages already exist in the user message).")
        appendLine("Test must not contain raw AppiumBy / WaitUtils when a page method can own the action.")
    }
}