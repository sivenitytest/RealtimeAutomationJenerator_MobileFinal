package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Builds one PAGE_FILE per class from accumulated page methods (no duplicate package/class headers). */
object OptimizerProposedPageMerger {

    fun buildPagesFromMethods(
        methods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        loopHoists: Map<String, String> = emptyMap(),
    ): List<FlowOptimizerResponseParser.ProposedPage> {
        if (methods.isEmpty()) return emptyList()
        val byPage = linkedMapOf<String, MutableList<OptimizerBlockClassifier.Outcome.PageMethod>>()
        for (pm in methods) {
            byPage.getOrPut(pm.pageClass) { mutableListOf() } += pm
        }
        var pages = OptimizerContractPageBuilder.buildPages(
            pageMethods = byPage,
            framework = framework,
            index = index,
            loopHoists = loopHoists,
        )
        pages = pages.map { page ->
            val src = KotlinCodegenQuality.polishGeneratedKotlin(
                page.source,
                framework,
                preserveDataDrivenWholeBlock = true,
            ).code
            page.copy(source = src)
        }
        return pages
    }
}