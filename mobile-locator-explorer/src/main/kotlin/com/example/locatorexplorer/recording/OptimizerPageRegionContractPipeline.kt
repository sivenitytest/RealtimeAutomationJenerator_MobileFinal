package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.FeatureFlags
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Optimizer path when `// Pagestart` / `// Pageend` markers are present (feature-flagged).
 */
object OptimizerPageRegionContractPipeline {

    fun tryOptimize(
        selectedFlow: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        testClassName: String,
        recordingLabel: String,
        progress: GeminiTieredChat.Progress?,
    ): KotlinFlowOptimizer.Result? {
        if (!FeatureFlags.OPTIMIZER_PAGE_REGION_MARKERS_ENABLED) return null
        return optimizePageRegions(
            selectedFlow,
            framework,
            projectIndex,
            testClassName,
            recordingLabel,
            progress,
        )
    }

    internal fun optimizePageRegions(
        selectedFlow: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        testClassName: String,
        recordingLabel: String,
        progress: GeminiTieredChat.Progress?,
    ): KotlinFlowOptimizer.Result? {
        val segments = OptimizerPageRegionParser.parse(selectedFlow) ?: return null
        progress?.update("Contract optimizer: page regions…")

        val warnings = mutableListOf<String>()
        warnings += "Page region markers: ${segments.count { it is OptimizerPageRegionParser.Segment.Marked }} region(s)"

        val allPageMethods = mutableListOf<OptimizerBlockClassifier.Outcome.PageMethod>()
        val allLoopHoists = mutableMapOf<String, String>()
        val allOutcomes = mutableListOf<OptimizerBlockClassifier.Outcome>()
        val testBody = StringBuilder()
        val extraImports = mutableSetOf<String>()
        val plan = StringBuilder()
        plan.appendLine("--- Contract-first (page regions) ---")

        for (segment in segments) {
            when (segment) {
                is OptimizerPageRegionParser.Segment.Plain -> {
                    val plain = buildPlainSegment(segment.text, framework, projectIndex, progress, plan, warnings)
                    if (testBody.isNotBlank() && plain.testBodyChunk.isNotBlank()) testBody.appendLine()
                    testBody.append(plain.testBodyChunk)
                    allPageMethods += plain.pageMethods
                    allOutcomes += plain.outcomes
                    extraImports += plain.extraImports
                }
                is OptimizerPageRegionParser.Segment.Marked -> {
                    val pageClass = OptimizerPageRegionNames.toPageClassName(segment.label, projectIndex)
                    plan.appendLine("Region \"${segment.label}\" → $pageClass")
                    val parsed = OptimizerDataDrivenRegion.tryParse(segment.text)
                    if (parsed != null) {
                        val built = OptimizerDataDrivenContractPipeline.buildMarkedDataDrivenRegion(
                            parsed = parsed,
                            forcedPageClass = pageClass,
                            framework = framework,
                            projectIndex = projectIndex,
                            progress = progress,
                        )
                        if (testBody.isNotBlank()) testBody.appendLine()
                        testBody.append(built.testBodyChunk)
                        allPageMethods += built.pageMethods
                        allLoopHoists.putAll(parsed.loopHoists)
                        allOutcomes += built.pageMethods
                        extraImports += built.extraImports
                        warnings += built.warnings
                        built.pageMethods.forEach { pm ->
                            plan.appendLine("  Loop: ${pm.pageClass}.${pm.methodName}(${pm.testCallArgs ?: ""})")
                        }
                        appendPostLoopTail(
                            parsed.postLoopSelection,
                            pageClass,
                            framework,
                            projectIndex,
                            progress,
                            plan,
                            testBody,
                            allPageMethods,
                            allOutcomes,
                            extraImports,
                            warnings,
                        )
                    } else {
                        val plain = buildPlainSegment(
                            segment.text,
                            framework,
                            projectIndex,
                            progress,
                            plan,
                            warnings,
                            forcedPageClass = pageClass,
                        )
                        if (testBody.isNotBlank() && plain.testBodyChunk.isNotBlank()) testBody.appendLine()
                        testBody.append(plain.testBodyChunk)
                        allPageMethods += plain.pageMethods
                        allOutcomes += plain.outcomes
                        extraImports += plain.extraImports
                    }
                }
            }
        }

        val mergedPages = OptimizerProposedPageMerger.buildPagesFromMethods(
            methods = allPageMethods,
            framework = framework,
            index = projectIndex,
            loopHoists = allLoopHoists,
        )
        warnings += OptimizerContractValidator.validate(allOutcomes, mergedPages, testBody.toString())

        val safeClassName = testClassName.trim().ifBlank { "RecordedFlowTest" }
        val testCode = OptimizerContractTestAssembler.wrapDataDrivenTestFile(
            testBody = testBody.toString().trimEnd(),
            testClassName = safeClassName,
            framework = framework,
            index = projectIndex,
            proposedPages = mergedPages,
            recordingLabel = recordingLabel,
            extraImports = extraImports,
        )

        return KotlinFlowOptimizer.Result(
            planText = plan.toString().trim(),
            optimizedTest = testCode,
            proposedPages = mergedPages,
            warnings = warnings.distinct(),
            source = "optimizer+contract+page-regions",
            modelUsed = "deterministic",
        )
    }

    private data class PlainSegmentBuild(
        val pageMethods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
        val testBodyChunk: String,
        val outcomes: List<OptimizerBlockClassifier.Outcome>,
        val extraImports: Set<String>,
    )

    private fun buildPlainSegment(
        text: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        progress: GeminiTieredChat.Progress?,
        plan: StringBuilder,
        warnings: MutableList<String>,
        forcedPageClass: String? = null,
    ): PlainSegmentBuild {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return PlainSegmentBuild(emptyList(), "", emptyList(), emptySet())
        }
        val blocks = OptimizerExecutableSelection.splitExecutableBlocks(trimmed)
        if (blocks.isEmpty()) {
            warnings += "Unmarked/plain segment had no executable blocks — kept as comments/calls only"
            return PlainSegmentBuild(emptyList(), trimmed, emptyList(), emptySet())
        }
        progress?.update("Contract optimizer: classifying ${blocks.size} step block(s)…")
        var outcomes = OptimizerBlockClassifier.classify(blocks, projectIndex)
        if (forcedPageClass != null) {
            outcomes = outcomes.map { o ->
                if (o is OptimizerBlockClassifier.Outcome.PageMethod) {
                    o.copy(pageClass = forcedPageClass)
                } else {
                    o
                }
            }
        }
        outcomes.forEach { o ->
            when (o) {
                is OptimizerBlockClassifier.Outcome.PageMethod ->
                    plan.appendLine("Step ${o.stepNum ?: "?"}: ${o.pageClass}.${o.methodName}()")
                is OptimizerBlockClassifier.Outcome.IndexedReuse ->
                    plan.appendLine("Step ${o.stepNum ?: "?"}: REUSE ${o.pageClass}.${o.methodName}()")
                is OptimizerBlockClassifier.Outcome.DriverUtility ->
                    plan.appendLine("Step ${o.stepNum ?: "?"}: utility")
            }
        }
        val pageMethods = outcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()
        val byPage = pageMethods.groupBy { it.pageClass }
        var pages = if (byPage.isEmpty()) {
            emptyList()
        } else {
            OptimizerContractPageBuilder.buildPages(byPage, framework, projectIndex)
        }
        pages = pages.map { page ->
            val src = KotlinCodegenQuality.polishGeneratedKotlin(page.source, framework).code
            page.copy(source = src)
        }
        val (body, imports) = OptimizerContractTestAssembler.buildTestBodyFromOutcomes(
            outcomes,
            projectIndex,
            pages,
        )
        return PlainSegmentBuild(pageMethods, body, outcomes, imports)
    }

    private fun appendPostLoopTail(
        postLoopSelection: String,
        pageClass: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        progress: GeminiTieredChat.Progress?,
        plan: StringBuilder,
        testBody: StringBuilder,
        allPageMethods: MutableList<OptimizerBlockClassifier.Outcome.PageMethod>,
        allOutcomes: MutableList<OptimizerBlockClassifier.Outcome>,
        extraImports: MutableSet<String>,
        warnings: MutableList<String>,
    ) {
        val tail = OptimizerDataDrivenContractPipeline.buildPostLoopTail(
            postLoopSelection = postLoopSelection,
            forcedPageClass = pageClass,
            framework = framework,
            projectIndex = projectIndex,
            progress = progress,
        ) ?: return
        warnings += tail.warnings
        allPageMethods += tail.outcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()
        allOutcomes += tail.outcomes
        extraImports += tail.extraImports
        tail.outcomes.forEach { o ->
            when (o) {
                is OptimizerBlockClassifier.Outcome.PageMethod ->
                    plan.appendLine("  Post-loop: ${o.pageClass}.${o.methodName}()")
                is OptimizerBlockClassifier.Outcome.IndexedReuse ->
                    plan.appendLine("  Post-loop: REUSE ${o.pageClass}.${o.methodName}()")
                is OptimizerBlockClassifier.Outcome.DriverUtility ->
                    plan.appendLine("  Post-loop: utility")
            }
        }
        val chunk = tail.testBodyChunk.trim()
        if (chunk.isBlank()) return
        val stripped = OptimizerContractTestAssembler.stripRedundantPageVarDeclarations(
            chunk,
            testBody.toString(),
        )
        if (stripped.isBlank()) return
        if (testBody.isNotBlank()) testBody.appendLine()
        testBody.append(stripped)
    }

}