package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.PageCallIndexEnforcer
import com.example.locatorexplorer.project.PageMethodCallValidator
import com.example.locatorexplorer.project.ProjectKotlinIndex
import java.nio.file.Path
import java.util.concurrent.CancellationException

/**
 * Refactors selected Kotlin using indexed project context (pages, locators, utils).
 */
object KotlinProjectRefactor {

    fun editorStatusAfterRefactor(result: KotlinSnippetRewriteResult): String {
        val deterministic = result.modelUsed.isBlank() &&
            (result.source.contains("+deterministic") || result.source.contains("data-driven+assembler"))
        return if (deterministic) {
            "Refactored (data-driven, deterministic — no LLM · ${result.source})"
        } else {
            val modelSuffix = result.modelUsed.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            "Refactored (${result.source}$modelSuffix)"
        }
    }

    fun refactor(
        selected: String,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        cursorApiKey: String = "",
        projectRoot: Path? = null,
        userHint: String = "",
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
        isCancelled: () -> Boolean = { false },
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        val trimmed = selected.trimEnd()
        require(trimmed.isNotBlank()) { "Select Kotlin step line(s) in the editor first." }

        val useCursor = RefactorBackendSelector.useCursorForRefactor(cursorApiKey, geminiApiKey)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKey)
        if (useCursor) {
            val root = projectRoot ?: error("Project root required for Cursor refactor — set under Project settings.")
            require(root.toFile().exists()) { "Project root does not exist: $root" }
        } else {
            require(geminiKey.isNotBlank()) {
                "Refactor needs a Gemini API key (Project settings). Analyze project first for best reuse."
            }
        }

        val structure = KotlinSelectionStructure.analyze(trimmed)
        val dataDriven = RefactorIntentDetector.isDataDrivenRewrite(userHint, trimmed)
        if (dataDriven) {
            return if (useCursor) {
                refactorDataDrivenWithCursor(
                    trimmed = trimmed,
                    structure = structure,
                    fullKotlinFile = fullKotlinFile,
                    framework = framework,
                    projectRoot = projectRoot!!,
                    cursorApiKey = cursorKey,
                    userHint = userHint,
                    customCodegenRules = customCodegenRules,
                    progress = progress,
                    isCancelled = isCancelled,
                )
            } else {
                refactorDataDrivenWithGemini(
                    trimmed = trimmed,
                    structure = structure,
                    fullKotlinFile = fullKotlinFile,
                    framework = framework,
                    projectIndex = projectIndex,
                    geminiApiKey = geminiKey,
                    userHint = userHint,
                    customCodegenRules = customCodegenRules,
                    progress = progress,
                    isCancelled = isCancelled,
                )
            }
        }

        if (useCursor) {
            val root = projectRoot!!
            return if (structure.isMultiBlock) {
                refactorWithCursorMulti(
                    structure = structure,
                    fullKotlinFile = fullKotlinFile,
                    framework = framework,
                    projectIndex = projectIndex,
                    projectRoot = root,
                    cursorApiKey = cursorKey,
                    userHint = userHint,
                    customCodegenRules = customCodegenRules,
                    progress = progress,
                    isCancelled = isCancelled,
                )
            } else {
                refactorSingleWithCursor(
                    trimmed = trimmed,
                    structure = structure,
                    fullKotlinFile = fullKotlinFile,
                    framework = framework,
                    projectIndex = projectIndex,
                    projectRoot = root,
                    cursorApiKey = cursorKey,
                    userHint = userHint,
                    customCodegenRules = customCodegenRules,
                    progress = progress,
                    isCancelled = isCancelled,
                )
            }
        }

        if (structure.isMultiBlock) {
            return refactorMultiBlock(
                structure = structure,
                fullKotlinFile = fullKotlinFile,
                framework = framework,
                projectIndex = projectIndex,
                geminiApiKey = geminiKey,
                userHint = userHint,
                customCodegenRules = customCodegenRules,
                progress = progress,
                isCancelled = isCancelled,
            )
        }

        return refactorSingleSelection(
            trimmed = trimmed,
            structure = structure,
            fullKotlinFile = fullKotlinFile,
            framework = framework,
            projectIndex = projectIndex,
            geminiApiKey = geminiKey,
            userHint = userHint,
            customCodegenRules = customCodegenRules,
            progress = progress,
            isCancelled = isCancelled,
        )
    }

    private fun assertNotCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) throw CancellationException("Refactor cancelled")
    }

    private fun refactorSingleWithCursor(
        trimmed: String,
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        projectRoot: Path,
        cursorApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        if (SearchPlaceholderAutoFix.shouldAutoFix(trimmed, userHint)) {
            SearchPlaceholderAutoFix.tryFix(trimmed, framework, projectIndex, userHint)?.let { fixed ->
                return KotlinSnippetRewriteResult(code = fixed, source = "autofix-search", modelUsed = "")
            }
        }
        progress?.update("Cursor refactor (editor-only)…")
        assertNotCancelled(isCancelled)
        val (systemExtra, userMessage) = buildRefactorPrompts(
            structure = structure,
            userHint = userHint,
            trimmed = trimmed,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            multiBlockExtra = null,
        )
        val cursor = CursorRefactorClient.prompt(
            projectRoot = projectRoot,
            cursorApiKey = cursorApiKey,
            systemPrompt = systemExtra,
            userMessage = userMessage,
            customCodegenRules = customCodegenRules,
        )
        return finalizeRefactor(
            originalSnippet = trimmed,
            rawModelText = cursor.text,
            framework = framework,
            projectIndex = projectIndex,
            fullKotlinFile = fullKotlinFile,
            userHint = userHint,
            sourceBase = "refactor+cursor+editor",
            modelUsed = cursor.modelUsed,
            allowWholeSnippetAutoFix = true,
        )
    }

    private fun refactorWithCursorMulti(
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        projectRoot: Path,
        cursorApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        val combinedInput = structure.blocks.joinToString("\n\n")
        progress?.update("Cursor refactor — ${structure.blocks.size} blocks (editor-only)…")
        assertNotCancelled(isCancelled)
        val multiExtra = buildString {
            appendLine("The user selected ${structure.blocks.size} block(s), ${structure.lineCount} lines.")
            appendLine("Refactor ALL blocks in order — do not drop steps.")
        }
        val (systemExtra, userMessage) = buildRefactorPrompts(
            structure = structure,
            userHint = userHint,
            trimmed = combinedInput,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            multiBlockExtra = multiExtra,
        )
        val cursor = CursorRefactorClient.prompt(
            projectRoot = projectRoot,
            cursorApiKey = cursorApiKey,
            systemPrompt = systemExtra,
            userMessage = userMessage,
            customCodegenRules = customCodegenRules,
        )
        return finalizeRefactor(
            originalSnippet = combinedInput,
            rawModelText = cursor.text,
            framework = framework,
            projectIndex = projectIndex,
            fullKotlinFile = fullKotlinFile,
            userHint = userHint,
            sourceBase = "refactor+cursor+multi",
            modelUsed = cursor.modelUsed,
            allowWholeSnippetAutoFix = false,
        )
    }

    private fun buildRefactorPrompts(
        structure: KotlinSelectionStructure.Analysis,
        userHint: String,
        trimmed: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex?,
        multiBlockExtra: String?,
    ): Pair<String, String> {
        val userPrefix = buildString { appendSelectionRefactorHeader(structure, userHint) }
        val systemExtra = buildString {
            append(KotlinGeminiRewrite.baseSystemPromptRefactor())
            multiBlockExtra?.let { appendLine(it) }
            appendLine("Goals: reuse Page objects, shared locators, WaitUtils / Config.resourceId from context.")
            appendLine("Replace raw AppiumBy with page.method() when a match exists.")
            appendLine("For search destination: booking_search_bar_include + EditText — not TextView sendKeys.")
            appendLine("Must compile: unique val names; hoist shared locators.")
        }
        val userMessage = buildString {
            append(userPrefix.trimEnd())
            if (userPrefix.isNotBlank()) appendLine().appendLine()
            append(
                KotlinGeminiRewrite.buildUserMessage(
                    selected = trimmed,
                    instruction = userHint,
                    framework = framework,
                    fullKotlinFile = fullKotlinFile,
                    projectIndex = projectIndex,
                    contextFlags = KotlinGeminiRewrite.ContextFlags(),
                ),
            )
        }
        return systemExtra to userMessage
    }

    private fun refactorDataDrivenWithGemini(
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
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        progress?.update("Data-driven refactor (deterministic)…")
        val surrounding = surroundingKotlinContext(fullKotlinFile, trimmed)
        tryDeterministicDataDrivenAssembly(trimmed, userHint, framework, surrounding)?.let { return it }
        return runDataDrivenGeminiFallback(
            trimmed = trimmed,
            structure = structure,
            fullKotlinFile = fullKotlinFile,
            framework = framework,
            projectIndex = projectIndex,
            geminiApiKey = geminiApiKey,
            userHint = userHint,
            customCodegenRules = customCodegenRules,
            progress = progress,
            isCancelled = isCancelled,
        )
    }

    private fun refactorDataDrivenWithCursor(
        trimmed: String,
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectRoot: Path,
        cursorApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        progress?.update("Data-driven refactor (deterministic)…")
        assertNotCancelled(isCancelled)
        val surrounding = surroundingKotlinContext(fullKotlinFile, trimmed)
        tryDeterministicDataDrivenAssembly(trimmed, userHint, framework, surrounding)?.let { return it }
        dataDrivenAssemblerPreludeFailure(trimmed, userHint)
    }

    private fun surroundingKotlinContext(fullKotlinFile: String, selected: String): String {
        if (fullKotlinFile.isBlank()) return ""
        if (selected.isBlank()) return fullKotlinFile
        val idx = fullKotlinFile.indexOf(selected)
        return if (idx >= 0) {
            fullKotlinFile.removeRange(idx, idx + selected.length)
        } else {
            fullKotlinFile
        }
    }

    private fun tryDeterministicDataDrivenAssembly(
        trimmed: String,
        userHint: String,
        framework: FrameworkExportProfile,
        surroundingKotlin: String,
    ): KotlinSnippetRewriteResult? {
        val assembled = RefactorDataDrivenAssembler.tryAssemble(trimmed, userHint, surroundingKotlin)
            ?: return null
        val polished = KotlinSnippetRewriter.sanitizeModelOutput(
            assembled.code,
            framework,
            preserveDataDrivenWholeBlock = true,
        )
        val assemblyIssues = RefactorDataDrivenValidator.validateIssues(trimmed, polished, userHint)
        if (assemblyIssues.isEmpty()) {
            return completeDataDrivenAssemblerRefactor(polished, assembled)
        }
        throw IllegalStateException(
            "Data-driven assembler validation failed:\n${assemblyIssues.joinToString("\n") { "• $it" }}\n\n" +
                "Tip: Select only the recorded // Step blocks (with byOptionsN), and use numbered scenarios in the action prompt.",
        )
    }

    private fun runDataDrivenGeminiFallback(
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
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        progress?.update("Data-driven refactor (LLM fallback)…")
        val skipPages = RefactorIntentDetector.skipProjectPageReuse(userHint)
        val userPrefix = buildDataDrivenUserPrefix(structure, userHint)
        val systemExtra = buildString {
            append(KotlinGeminiRewrite.baseSystemPromptRefactor())
            appendLine("DATA-DRIVEN REFACTOR: Replace the selection with hoisted byOptions lists, a data class, listOf validation cases from the prompt, forEach { validationCase -> steps }, and per-scenario assertions from Expected lines.")
            appendLine("Do not drop locator resourceIds from the selection. Must compile.")
        }
        val outcome = RefactorDataDrivenPipeline.runGeminiFallback(
            trimmed = trimmed,
            structure = structure,
            fullKotlinFile = fullKotlinFile,
            framework = framework,
            projectIndex = projectIndex,
            geminiApiKey = geminiApiKey,
            userHint = userHint,
            customCodegenRules = customCodegenRules,
            progress = progress,
            isCancelled = isCancelled,
            skipPages = skipPages,
            systemExtra = systemExtra,
            userPrefix = userPrefix,
        )
        return finalizeRefactor(
            originalSnippet = trimmed,
            rawModelText = outcome.code,
            framework = framework,
            projectIndex = projectIndex,
            fullKotlinFile = fullKotlinFile,
            userHint = userHint,
            sourceBase = outcome.sourceBase,
            modelUsed = outcome.modelUsed,
            allowWholeSnippetAutoFix = true,
            enforcePageIndex = !skipPages,
            skipCodegenPolish = true,
        )
    }

    private fun completeDataDrivenAssemblerRefactor(
        polished: String,
        assembled: RefactorDataDrivenAssembler.AssembleResult,
    ): KotlinSnippetRewriteResult =
        KotlinSnippetRewriteResult(
            code = polished,
            source = "refactor+data-driven+assembler(${assembled.scenarioCount}cases,${assembled.stepCount}steps)+deterministic",
            modelUsed = "",
        )

    private fun dataDrivenAssemblerPreludeFailure(trimmed: String, userHint: String): Nothing {
        val steps = RefactorRecordedStepExtractor.extractSteps(trimmed)
        val scenarios = RefactorScenarioPromptParser.parse(userHint)
        throw IllegalStateException(
            buildString {
                appendLine("Could not build a deterministic data-driven refactor from the current selection.")
                appendLine("Parsed ${steps.size} recorded step block(s) and ${scenarios.size} scenario(s) from the action prompt.")
                appendLine()
                appendLine("Need:")
                appendLine("• Selection: // Step N lines with run { val byOptionsN = listOf(...) } and .sendKeys(...) and/or .click()")
                appendLine("• Prompt: at least two numbered scenarios (1) … 2) …) with field assignments like name = \"value\" and optional Expected lines")
                if (steps.isEmpty()) {
                    appendLine()
                    appendLine("No steps parsed — check that each selected step declares byOptionsN and ends with sendKeys or click.")
                }
                if (scenarios.size < 2) {
                    appendLine()
                    appendLine("Fewer than two scenarios parsed — use lines like 1) field = \"value\" and 2) … (success-only tails attach to the previous case).")
                }
            }.trimEnd(),
        )
    }

    private fun buildDataDrivenUserPrefix(
        structure: KotlinSelectionStructure.Analysis,
        userHint: String,
    ): String = buildString {
        appendLine("DATA-DRIVEN REFACTOR")
        appendLine("The user selected ${structure.lineCount} lines (${structure.stepCommentCount} step comment(s)).")
        appendLine("Replace the ENTIRE selection with one compilable block (loop + data + hoisted locators + steps).")
        appendLine("Follow the instruction literally for test data values and expected messages.")
        if (userHint.isNotBlank()) {
            appendLine()
        }
    }

    private fun finalizeRefactor(
        originalSnippet: String,
        rawModelText: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        fullKotlinFile: String,
        userHint: String,
        sourceBase: String,
        modelUsed: String,
        allowWholeSnippetAutoFix: Boolean,
        enforcePageIndex: Boolean = true,
        skipCodegenPolish: Boolean = false,
    ): KotlinSnippetRewriteResult {
        val dataDrivenRewrite = RefactorIntentDetector.isDataDrivenRewrite(userHint, originalSnippet)
        val sanitized = if (skipCodegenPolish || dataDrivenRewrite) {
            KotlinSnippetRewriter.sanitizeModelOutput(
                rawModelText,
                framework,
                preserveDataDrivenWholeBlock = true,
            )
        } else {
            KotlinSnippetRewriter.sanitizeModelOutput(rawModelText, framework)
        }
        val validated = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = originalSnippet,
            generated = sanitized,
            framework = framework,
            index = projectIndex,
            userHint = userHint,
            allowWholeSnippetAutoFix = allowWholeSnippetAutoFix,
            preserveWholeGeneratedSnippet = dataDrivenRewrite,
        )
        var enforceWarnings = emptyList<String>()
        val aligned = if (enforcePageIndex && projectIndex != null) {
            val idx = projectIndex
            val (enforced, ew) = PageCallIndexEnforcer.enforce(
                validated.code,
                idx,
                context = userHint + "\n" + fullKotlinFile,
            )
            enforceWarnings = ew
            enforced
        } else {
            validated.code
        }
        if (dataDrivenRewrite) {
            val postIssues = RefactorDataDrivenValidator.validateIssues(
                originalSnippet,
                aligned,
                userHint,
            )
            if (postIssues.isNotEmpty()) {
                throw IllegalStateException(
                    "Data-driven refactor failed validation:\n${postIssues.joinToString("\n") { "• $it" }}",
                )
            }
        }
        val source = buildString {
            append(sourceBase)
            if (projectIndex != null) append("+index")
            if (validated.autoFixed) append("+validator")
            if (enforceWarnings.isNotEmpty()) append("+enforced")
            if (dataDrivenRewrite && modelUsed.isBlank()) append("+deterministic")
        }
        return KotlinSnippetRewriteResult(
            code = aligned,
            source = source,
            modelUsed = modelUsed,
        )
    }

    private fun refactorSingleSelection(
        trimmed: String,
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean = { false },
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        if (SearchPlaceholderAutoFix.shouldAutoFix(trimmed, userHint)) {
            SearchPlaceholderAutoFix.tryFix(trimmed, framework, projectIndex, userHint)?.let { fixed ->
                return KotlinSnippetRewriteResult(
                    code = fixed,
                    source = "autofix-search",
                    modelUsed = "",
                )
            }
        }

        val userPrefix = buildString { appendSelectionRefactorHeader(structure, userHint) }
        val systemExtra = buildString {
            append(KotlinGeminiRewrite.baseSystemPromptRefactor())
            appendLine("Goals: reuse Page objects, shared locators, WaitUtils / Config.resourceId from context.")
            appendLine("Replace raw AppiumBy with page.method() when a match exists.")
            appendLine("For search destination: booking_search_bar_include + EditText — not TextView sendKeys.")
            appendLine("Must compile: unique val names; hoist shared locators.")
        }
        val tiered = KotlinGeminiRewrite.call(
            apiKey = geminiApiKey,
            systemPrompt = systemExtra,
            selected = trimmed,
            instruction = userHint,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            customCodegenRules = customCodegenRules,
            progress = progress,
            userPrefix = userPrefix,
            isCancelled = isCancelled,
        )
        assertNotCancelled(isCancelled)
        val sourceBase = buildString {
            append("refactor")
            if (tiered.tier != "fast") append("+${tiered.tier}")
        }
        return finalizeRefactor(
            originalSnippet = trimmed,
            rawModelText = tiered.result.text,
            framework = framework,
            projectIndex = projectIndex,
            fullKotlinFile = fullKotlinFile,
            userHint = userHint,
            sourceBase = sourceBase,
            modelUsed = tiered.result.modelUsed,
            allowWholeSnippetAutoFix = true,
        )
    }

    private fun refactorMultiBlock(
        structure: KotlinSelectionStructure.Analysis,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): KotlinSnippetRewriteResult {
        assertNotCancelled(isCancelled)
        val combinedInput = structure.blocks.joinToString("\n\n")
        val userPrefix = buildString { appendSelectionRefactorHeader(structure, userHint) }
        val systemExtra = buildString {
            append(KotlinGeminiRewrite.baseSystemPromptRefactor())
            appendLine("The user selected ${structure.blocks.size} block(s), ${structure.lineCount} lines, ${structure.stepCommentCount} step comment(s).")
            appendLine("You MUST refactor and return ALL blocks in the same order — do not drop, merge, or skip any step.")
            appendLine("Keep a blank line between logical step blocks when present in the input.")
        }

        fun callGemini(
            forceFull: Boolean,
            flags: KotlinGeminiRewrite.ContextFlags,
        ) = KotlinGeminiRewrite.call(
            apiKey = geminiApiKey,
            systemPrompt = systemExtra,
            selected = combinedInput,
            instruction = userHint,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            customCodegenRules = customCodegenRules,
            progress = progress,
            forceFullTier = forceFull,
            contextFlags = flags,
            userPrefix = userPrefix,
            isCancelled = isCancelled,
        )

        var tiered = callGemini(forceFull = false, flags = KotlinGeminiRewrite.ContextFlags())
        assertNotCancelled(isCancelled)
        var sanitized = KotlinSnippetRewriter.sanitizeModelOutput(tiered.result.text, framework)
        var sourceTag = "refactor+multi-block"

        if (!outputPreservesStructure(combinedInput, sanitized)) {
            progress?.update("Retrying refactor with expanded context…")
            assertNotCancelled(isCancelled)
            tiered = callGemini(
                forceFull = true,
                flags = KotlinGeminiRewrite.ContextFlags(
                    includeFullFileResourceIds = true,
                    maxFileChars = KotlinContextTrimmer.ESCALATED_MAX_FILE_CHARS,
                ),
            )
            sanitized = KotlinSnippetRewriter.sanitizeModelOutput(tiered.result.text, framework)
            sourceTag = "refactor+multi-block+escalated"
        }

        if (!outputPreservesStructure(combinedInput, sanitized)) {
            progress?.update("Refactoring ${structure.blocks.size} blocks individually…")
            sanitized = refactorBlocksIndividually(
                structure.blocks,
                fullKotlinFile,
                framework,
                projectIndex,
                geminiApiKey,
                userHint,
                customCodegenRules,
                progress,
                isCancelled,
            )
            return finalizeRefactor(
                originalSnippet = combinedInput,
                rawModelText = sanitized,
                framework = framework,
                projectIndex = projectIndex,
                fullKotlinFile = fullKotlinFile,
                userHint = userHint,
                sourceBase = "refactor+multi-block-fallback",
                modelUsed = tiered.result.modelUsed,
                allowWholeSnippetAutoFix = false,
            )
        }

        val sourceBase = buildString {
            append(sourceTag)
            if (tiered.tier != "fast" && !sourceTag.endsWith("escalated")) append("+${tiered.tier}")
        }
        return finalizeRefactor(
            originalSnippet = combinedInput,
            rawModelText = sanitized,
            framework = framework,
            projectIndex = projectIndex,
            fullKotlinFile = fullKotlinFile,
            userHint = userHint,
            sourceBase = sourceBase,
            modelUsed = tiered.result.modelUsed,
            allowWholeSnippetAutoFix = false,
        )
    }

    private fun refactorBlocksIndividually(
        blocks: List<String>,
        fullKotlinFile: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex?,
        geminiApiKey: String,
        userHint: String,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress?,
        isCancelled: () -> Boolean,
    ): String {
        return blocks.mapIndexed { i, block ->
            assertNotCancelled(isCancelled)
            progress?.update("Gemini refactor block ${i + 1}/${blocks.size}…")
            val blockHint = buildString {
                append(userHint)
                append(" Block ${i + 1}/${blocks.size}: refactor only this fragment; keep one step.")
            }
            refactorSingleSelection(
                trimmed = block,
                structure = KotlinSelectionStructure.analyze(block),
                fullKotlinFile = fullKotlinFile,
                framework = framework,
                projectIndex = projectIndex,
                geminiApiKey = geminiApiKey,
                userHint = blockHint,
                customCodegenRules = customCodegenRules,
                progress = progress,
                isCancelled = isCancelled,
            ).code
        }.joinToString("\n\n")
    }

    private fun outputPreservesStructure(original: String, generated: String): Boolean {
        val origSteps = Regex("""//\s*Step\s+\d+""", RegexOption.IGNORE_CASE).findAll(original).count()
        val genSteps = Regex("""//\s*Step\s+\d+""", RegexOption.IGNORE_CASE).findAll(generated).count()
        if (origSteps > 1 && genSteps < origSteps) return false
        val origActions = KotlinSelectionStructure.analyze(original).actionStatementCount
        val genActions = KotlinSelectionStructure.analyze(generated).actionStatementCount
        if (origActions > 1 && genActions < (origActions * 0.5)) return false
        return generated.lines().size >= (original.lines().size * 0.4).toInt()
    }

    private fun StringBuilder.appendSelectionRefactorHeader(
        structure: KotlinSelectionStructure.Analysis,
        userHint: String,
    ) {
        if (userHint.isNotBlank()) {
            appendLine("User note: $userHint")
            appendLine()
        } else {
            appendLine("Refactor for reuse, modularity, and maintainability using the project context below.")
            appendLine()
        }
        if (structure.isMultiBlock) {
            appendLine(
                "Selection stats: ${structure.lineCount} lines, ${structure.stepCommentCount} step comment(s), " +
                    "${structure.blocks.size} block(s), ~${structure.actionStatementCount} action call(s).",
            )
            appendLine("Refactor ALL of the selected code — output must cover every block and statement.")
            appendLine()
        }
    }

}