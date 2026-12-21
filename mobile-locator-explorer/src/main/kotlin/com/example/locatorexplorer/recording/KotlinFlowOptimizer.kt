package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import java.nio.file.Path
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.PageCallIndexEnforcer
import com.example.locatorexplorer.project.LocatorKeyExtractor
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder

/**
 * Flow-level POM optimization: new page class(es) + thin orchestration test (Cursor or Gemini + index).
 * Contract-first: [OptimizerContractFirstSettings.ENABLED]. Long legacy flows: [OptimizerChunkedPipeline] via [OptimizerChunkedSettings].
 */
object KotlinFlowOptimizer {

    data class ModelOutput(
        val text: String,
        val sourceTag: String,
        val modelUsed: String,
    )

    data class ModelRequest(
        val backend: OptimizerBackend,
        val system: String,
        val instruction: String,
        val selected: String,
        val framework: FrameworkExportProfile,
        val fullKotlinFile: String,
        val projectIndex: ProjectKotlinIndex,
        val customCodegenRules: String,
        val userPrefix: String,
        val geminiApiKey: String,
        val cursorApiKey: String,
        val projectRoot: Path?,
        val slimContext: Boolean = false,
        val progress: GeminiTieredChat.Progress?,
        val isCancelled: () -> Boolean,
    )

    fun interface ModelInvoker {
        operator fun invoke(request: ModelRequest): ModelOutput
    }

    data class Result(
        val planText: String,
        val optimizedTest: String,
        val proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        val warnings: List<String>,
        val source: String,
        val modelUsed: String,
    )

    fun optimize(
        selectedFlow: String,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        backend: OptimizerBackend = OptimizerBackend.CURSOR,
        geminiApiKey: String = "",
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        userHint: String = "",
        customCodegenRules: String = "",
        testClassName: String = "RecordedFlowTest",
        recordingLabel: String = "",
        progress: GeminiTieredChat.Progress? = null,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val trimmed = selectedFlow.trim()
        require(trimmed.isNotBlank()) { "Select the test body or all step lines in the editor first." }

        if (OptimizerContractFirstSettings.ENABLED) {
            return OptimizerContractPipeline.optimize(
                selectedFlow = trimmed,
                framework = framework,
                projectIndex = projectIndex,
                testClassName = testClassName,
                recordingLabel = recordingLabel,
                progress = progress,
            )
        }

        return optimizeWithModel(
            selectedFlow = trimmed,
            fullKotlinFile = fullKotlinFile,
            framework = framework,
            projectIndex = projectIndex,
            backend = backend,
            geminiApiKey = geminiApiKey,
            cursorApiKey = cursorApiKey,
            projectRoot = projectRoot,
            userHint = userHint,
            customCodegenRules = customCodegenRules,
            testClassName = testClassName,
            recordingLabel = recordingLabel,
            progress = progress,
            isCancelled = isCancelled,
        )
    }

    /** LLM-only POM optimizer (Cursor/Gemini). Used by OptimizerNew; also when contract-first is disabled. */
    fun optimizeWithModel(
        selectedFlow: String,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        backend: OptimizerBackend = OptimizerBackend.CURSOR,
        geminiApiKey: String = "",
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        userHint: String = "",
        customCodegenRules: String = "",
        testClassName: String = "RecordedFlowTest",
        recordingLabel: String = "",
        progress: GeminiTieredChat.Progress? = null,
        isCancelled: () -> Boolean = { false },
    ): Result {
        val trimmed = selectedFlow.trim()
        require(trimmed.isNotBlank()) { "Select the test body or all step lines in the editor first." }

        val deterministicPlan = buildDeterministicPlan(trimmed, projectIndex)
        val blocks = KotlinSelectionStructure.splitBlocks(trimmed)
        val structure = KotlinSelectionStructure.analyze(trimmed)

        val instruction = buildString {
            appendLine("Optimize this recorded flow into Page Object Model (POM).")
            appendLine("Group steps by screen/flow. Reuse indexed pages and methods where they exist.")
            appendLine("Create NEW page class(es) only for locators/actions that have no indexed home.")
            appendLine("Test method must not contain raw AppiumBy / WaitUtils if a page method can own the action.")
            appendLine(
                "If the selection has a data-driven block (ValidationCase data class, validationCases list, " +
                    "forEach { validationCase -> }), keep that structure in the optimized test and move only " +
                    "inner step runs into page methods with validationCase.* parameters.",
            )
            appendLine(
                "Each PAGE_FILE method must include full locator lists from the recording (listOf(AppiumBy…)), " +
                    "not bare byOptionsN references without a local val.",
            )
            if (userHint.isNotBlank()) {
                appendLine()
                appendLine("User hint: $userHint")
            }
        }

        val system = buildString {
            appendLine(KotlinGeminiRewrite.baseSystemPromptRefactor())
            appendLine()
            appendLine("You are an OPTIMIZER (not single-step refactor).")
            appendLine("Output EXACTLY this structure (plain text markers, no extra prose before ---PLAN---):")
            appendLine("---PLAN---")
            appendLine("Bullet plan: REUSE / EXTEND / CREATE PAGE per screen")
            appendLine("---OPTIMIZED_TEST---")
            appendLine("```kotlin")
            appendLine("(full test class: package, imports, class, @Test method — orchestration only)")
            appendLine("```")
            appendLine("---PAGE_FILE: YourNewPage---")
            appendLine("```kotlin")
            appendLine("(full page class with locators + methods; omit if everything fits existing pages)")
            appendLine("```")
            appendLine("Repeat ---PAGE_FILE: Name--- for each new page. Use indexed package for pages.")
            appendLine("Use AutomationLog.step in page methods when AutomationLog exists in project utils.")
            appendLine("Never invent page classes not in index unless you emit a PAGE_FILE block for them.")
            appendLine("Keep test description and step comments as // Step N: … where helpful.")
            appendLine()
            appendLine("PAGE_FILE methods: name each action clearly; locators in page files will be replaced by lifting")
            appendLine("the exact run { listOf / WaitUtils } blocks from the selected recording (do not rely on single private val By).")
            appendLine("Never emit comment-only methods, // ..., or \"same pattern as step\" placeholders in PAGE_FILE — every fun must compile.")
        }

        val userPrefix = buildString {
            appendLine("--- deterministic pre-plan ---")
            appendLine(deterministicPlan)
            appendLine("--- end pre-plan ---")
            appendLine()
            appendLine("Step blocks: ${blocks.size} · multi-step: ${structure.isMultiBlock}")
        }

        val invoker = ModelInvoker { req -> invokeOptimizerModel(req) }
        val useChunked = OptimizerChunkedSettings.shouldUseChunked(blocks.size)
        val modelOutput = if (useChunked) {
            OptimizerChunkedPipeline.run(
                blocks = blocks,
                selectedFlow = trimmed,
                fullKotlinFile = fullKotlinFile,
                framework = framework,
                projectIndex = projectIndex,
                backend = backend,
                geminiApiKey = geminiApiKey,
                cursorApiKey = cursorApiKey,
                projectRoot = projectRoot,
                instruction = instruction.toString(),
                customCodegenRules = customCodegenRules,
                deterministicPlan = deterministicPlan,
                userHint = userHint,
                structure = structure,
                invokeModel = invoker,
                progress = progress,
                isCancelled = isCancelled,
            )
        } else {
            invoker.invoke(
                ModelRequest(
                    backend = backend,
                    system = system,
                    instruction = instruction.toString(),
                    selected = trimmed,
                    framework = framework,
                    fullKotlinFile = fullKotlinFile,
                    projectIndex = projectIndex,
                    customCodegenRules = customCodegenRules,
                    userPrefix = userPrefix,
                    geminiApiKey = geminiApiKey,
                    cursorApiKey = cursorApiKey,
                    projectRoot = projectRoot,
                    slimContext = false,
                    progress = progress,
                    isCancelled = isCancelled,
                ),
            )
        }

        if (isCancelled()) throw java.util.concurrent.CancellationException("Optimizer cancelled")
        progress?.update("LLM optimizer: parsing response…")
        val parsed = FlowOptimizerResponseParser.parse(modelOutput.text)
        val warnings = mutableListOf<String>()
        if (useChunked) {
            warnings += "Chunked optimizer: ${blocks.size} steps in ${blocks.chunked(OptimizerChunkedSettings.BLOCKS_PER_CHUNK).size} page pass(es) + final test"
        }
        val planText = buildString {
            if (deterministicPlan.isNotBlank()) {
                appendLine("--- Index pre-scan ---")
                appendLine(deterministicPlan)
                appendLine()
            }
            if (parsed.plan.isNotBlank()) {
                appendLine("--- Model plan ---")
                appendLine(parsed.plan)
            }
        }.trim()

        var testCode = KotlinSnippetRewriter.sanitizeModelOutput(parsed.optimizedTest, framework)
        progress?.update("LLM optimizer: validating test…")
        val validated = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = trimmed,
            generated = testCode,
            framework = framework,
            index = projectIndex,
            userHint = userHint,
            allowWholeSnippetAutoFix = true,
        )
        testCode = validated.code
        if (validated.autoFixed) warnings += "Test code adjusted by validator"

        var pages = parsed.pages.map { page ->
            var src = KotlinSnippetRewriter.sanitizeModelOutput(page.source, framework)
            src = KotlinCodegenQuality.polishGeneratedKotlin(src, framework).code
            page.copy(source = src)
        }
        progress?.update("LLM optimizer: preserving page locators…")
        val preservedPages = OptimizerPagePreserver.preservePages(
            proposedPages = pages,
            selection = trimmed,
            framework = framework,
            index = projectIndex,
        )
        val dataDrivenSelection = OptimizerDataDrivenRegion.tryParse(trimmed) != null
        pages = preservedPages.pages.map { page ->
            if (dataDrivenSelection) {
                page
            } else {
                val (repaired, repairWarnings) = OptimizerPageStructureRepair.repairIfNeeded(
                    page.source,
                    framework,
                    projectIndex,
                )
                warnings += repairWarnings
                page.copy(source = repaired)
            }
        }
        warnings += preservedPages.warnings

        progress?.update("LLM optimizer: post-processing — assembling test…")
        val (enforcedTest, enforceWarnings) = PageCallIndexEnforcer.enforce(
            testCode,
            projectIndex,
            context = trimmed + "\n" + fullKotlinFile,
            proposedPages = pages,
        )
        warnings += enforceWarnings
        testCode = KotlinCodegenQuality.polishGeneratedKotlin(enforcedTest, framework).code

        val safeClassName = testClassName.trim().ifBlank { "RecordedFlowTest" }
        testCode = OptimizerTestAssembler.ensureCompleteTestFile(
            rawTest = testCode,
            testClassName = safeClassName,
            framework = framework,
            index = projectIndex,
            proposedPages = pages,
            recordingLabel = recordingLabel,
        )
        progress?.update("LLM optimizer: post-processing — syncing pages…")
        val (syncedTest, syncWarnings) = OptimizerTestPageSync.sync(
            testCode = testCode,
            proposedPages = pages,
            index = projectIndex,
        )
        testCode = syncedTest
        warnings += syncWarnings
        val (harnessedTest, harnessWarnings) = OptimizerTestPageHarness.ensure(
            testCode = testCode,
            framework = framework,
            index = projectIndex,
            proposedPages = pages,
        )
        testCode = harnessedTest
        warnings += harnessWarnings
        val backfill = OptimizerTestPageMethodBackfill.backfill(
            testCode = testCode,
            selection = trimmed,
            proposedPages = pages,
            index = projectIndex,
            framework = framework,
        )
        pages = backfill.pages
        warnings += backfill.warnings
        if (!parsed.optimizedTest.contains("package ")) {
            warnings += "Wrapped optimizer test as full class ($safeClassName)"
        }

        if (testCode.isBlank()) {
            error("Optimizer returned no test class — try again or narrow selection.")
        }

        return Result(
            planText = planText,
            optimizedTest = testCode,
            proposedPages = pages,
            warnings = warnings.distinct(),
            source = "optimizer+llm+${modelOutput.sourceTag}",
            modelUsed = modelOutput.modelUsed,
        )
    }

    private fun invokeOptimizerModel(request: ModelRequest): ModelOutput {
        val contextFlags = if (request.slimContext) {
            KotlinGeminiRewrite.ContextFlags(includeFullFileResourceIds = false)
        } else {
            KotlinGeminiRewrite.ContextFlags(includeFullFileResourceIds = true)
        }
        val fileForContext = if (request.slimContext) "" else request.fullKotlinFile
        val userMessage = KotlinGeminiRewrite.buildUserMessage(
            selected = request.selected,
            instruction = request.instruction,
            framework = request.framework,
            fullKotlinFile = fileForContext,
            projectIndex = request.projectIndex,
            contextFlags = contextFlags,
            userPrefix = request.userPrefix,
        )
        return when (request.backend) {
            OptimizerBackend.GEMINI -> {
                val key = request.geminiApiKey.trim()
                require(key.isNotBlank()) { "Gemini API key required (Project settings)." }
                request.progress?.update(
                    if (request.slimContext) "Gemini Optimizer (chunk)…" else "Gemini Optimizer…",
                )
                val tiered = KotlinGeminiRewrite.call(
                    apiKey = key,
                    systemPrompt = request.system,
                    selected = request.selected,
                    instruction = request.instruction,
                    framework = request.framework,
                    fullKotlinFile = fileForContext,
                    projectIndex = request.projectIndex,
                    customCodegenRules = request.customCodegenRules,
                    progress = request.progress,
                    forceFullTier = true,
                    contextFlags = contextFlags,
                    userPrefix = request.userPrefix,
                    isCancelled = request.isCancelled,
                )
                ModelOutput(
                    text = tiered.result.text,
                    sourceTag = tiered.tier,
                    modelUsed = tiered.result.modelUsed,
                )
            }
            OptimizerBackend.CURSOR -> {
                val key = request.cursorApiKey.trim().ifBlank { System.getenv("CURSOR_API_KEY").orEmpty() }
                require(key.isNotBlank()) { "Cursor API key required (Project settings)." }
                val root = request.projectRoot?.toAbsolutePath()?.normalize()
                    ?: error("Project root required for Cursor Optimizer — set under Project settings.")
                require(root.toFile().exists()) { "Project root does not exist: $root" }
                if (request.isCancelled()) throw java.util.concurrent.CancellationException("Optimizer cancelled")
                request.progress?.update(
                    if (request.slimContext) "Cursor Optimizer (chunk)…" else "Cursor Optimizer (editor-only)…",
                )
                val cursor = CursorRefactorClient.prompt(
                    projectRoot = root,
                    cursorApiKey = key,
                    systemPrompt = request.system,
                    userMessage = userMessage,
                    customCodegenRules = request.customCodegenRules,
                    progress = request.progress,
                    isCancelled = request.isCancelled,
                )
                ModelOutput(
                    text = cursor.text,
                    sourceTag = "cursor",
                    modelUsed = cursor.modelUsed,
                )
            }
        }
    }

    fun buildDeterministicPlan(selection: String, index: ProjectKotlinIndex): String {
        val blocks = KotlinSelectionStructure.splitBlocks(selection)
        if (blocks.isEmpty()) return ""
        return buildString {
            blocks.forEachIndexed { i, block ->
                val ids = ProjectRefactorContextBuilder.resourceIdsInSnippet(block)
                appendLine("Block ${i + 1}: ${block.lineSequence().firstOrNull { it.trim().startsWith("//") }?.trim().orElse("actions")}")
                if (ids.isEmpty()) {
                    appendLine("  - No resource ids detected (may need new page methods)")
                } else {
                    appendLine("  - Resource ids: ${ids.take(8).joinToString()}")
                    val methods = index.methods.filter { m ->
                        m.isPublic && m.resourceIds.any { id ->
                            ids.contains(id) || ids.contains(LocatorKeyExtractor.simpleName(id))
                        }
                    }.take(5)
                    if (methods.isEmpty()) {
                        appendLine("  - CREATE: no indexed public method — candidate for new page class")
                    } else {
                        methods.forEach { m ->
                            appendLine("  - REUSE: ${m.className}.${m.methodName}()")
                        }
                    }
                }
            }
        }.trim()
    }

    private fun String?.orElse(fallback: String): String = this?.takeIf { it.isNotBlank() } ?: fallback
}