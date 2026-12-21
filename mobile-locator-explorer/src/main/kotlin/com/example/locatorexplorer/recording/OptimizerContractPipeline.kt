package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Contract-first optimizer: executable blocks → PAGE_FILEs + test (deterministic, recording-aligned).
 */
object OptimizerContractPipeline {

    fun optimize(
        selectedFlow: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        testClassName: String,
        recordingLabel: String,
        progress: GeminiTieredChat.Progress? = null,
    ): KotlinFlowOptimizer.Result {
        progress?.update("Contract optimizer: analyzing steps…")
        OptimizerPageRegionContractPipeline.tryOptimize(
            selectedFlow = selectedFlow,
            framework = framework,
            projectIndex = projectIndex,
            testClassName = testClassName,
            recordingLabel = recordingLabel,
            progress = progress,
        )?.let { return it }

        OptimizerDataDrivenRegion.tryParse(selectedFlow)?.let { parsed ->
            return OptimizerDataDrivenContractPipeline.optimize(
                parsed = parsed,
                selectedFlow = selectedFlow,
                framework = framework,
                projectIndex = projectIndex,
                testClassName = testClassName,
                recordingLabel = recordingLabel,
                progress = progress,
            )
        }
        val rawBlocks = OptimizerExecutableSelection.splitExecutableBlocks(selectedFlow)
        val warnings = mutableListOf<String>()

        val stripped = OptimizerExecutableSelection.normalize(selectedFlow)
        val fullBlocks = KotlinSelectionStructure.splitBlocks(selectedFlow)
        if (fullBlocks.size > rawBlocks.size) {
            warnings += "Skipped ${fullBlocks.size - rawBlocks.size} step block(s) in block comments or empty chunks"
        }
        require(rawBlocks.isNotEmpty()) {
            "No executable step blocks in selection — uncomment steps or widen selection."
        }

        val outcomes = OptimizerBlockClassifier.classify(rawBlocks, projectIndex)
        val pageMethodOutcomes = outcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()
        val byPage = pageMethodOutcomes.groupBy { it.pageClass }

        progress?.update("Contract optimizer: lifting page methods…")
        val preferredNames = pageMethodOutcomes.associate { "${it.pageClass}.${it.methodName}" to it.methodName }
        var pages = OptimizerContractPageBuilder.buildPages(byPage, framework, projectIndex)
        pages = pages.map { page ->
            var src = KotlinCodegenQuality.polishGeneratedKotlin(page.source, framework).code
            val pagePreferred = preferredNames.filterKeys { it.startsWith("${page.className}.") }
                .mapKeys { it.key.substringAfterLast('.') }
            val (repaired, repairWarnings) = OptimizerPageStructureRepair.repairIfNeeded(
                src,
                framework,
                projectIndex,
                preferredNames = pagePreferred,
            )
            warnings += repairWarnings
            page.copy(source = repaired)
        }

        val (testBody, extraImports) = OptimizerContractTestAssembler.buildTestBody(
            outcomes = outcomes,
            index = projectIndex,
            proposedPages = pages,
        )

        val safeClassName = testClassName.trim().ifBlank { "RecordedFlowTest" }
        var testCode = OptimizerContractTestAssembler.wrapAsTestFile(
            testBody = testBody,
            testClassName = safeClassName,
            framework = framework,
            index = projectIndex,
            proposedPages = pages,
            recordingLabel = recordingLabel,
            extraImports = extraImports,
        )

        warnings += OptimizerContractValidator.validate(outcomes, pages, testCode)

        val deterministicPlan = KotlinFlowOptimizer.buildDeterministicPlan(stripped, projectIndex)
        val planText = buildString {
            appendLine("--- Contract-first (recording-aligned) ---")
            appendLine("Executable blocks: ${rawBlocks.size}")
            appendLine()
            outcomes.forEach { o ->
                when (o) {
                    is OptimizerBlockClassifier.Outcome.PageMethod ->
                        appendLine("Step ${o.stepNum ?: "?"}: ${o.pageClass}.${o.methodName}() ← lifted")
                    is OptimizerBlockClassifier.Outcome.IndexedReuse ->
                        appendLine("Step ${o.stepNum ?: "?"}: REUSE ${o.pageClass}.${o.methodName}()")
                    is OptimizerBlockClassifier.Outcome.DriverUtility ->
                        appendLine("Step ${o.stepNum ?: "?"}: utility ${o.kotlinLine}")
                }
            }
            if (deterministicPlan.isNotBlank()) {
                appendLine()
                appendLine("--- Index hints ---")
                appendLine(deterministicPlan)
            }
        }.trim()

        warnings += "Contract-first optimizer: no model PAGE_FILE / test synthesis"

        return KotlinFlowOptimizer.Result(
            planText = planText,
            optimizedTest = testCode,
            proposedPages = pages,
            warnings = warnings.distinct(),
            source = "optimizer+contract",
            modelUsed = "deterministic",
        )
    }
}