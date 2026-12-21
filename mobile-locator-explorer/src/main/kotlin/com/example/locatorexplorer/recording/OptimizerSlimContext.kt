package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Compact project index for optimizer prompts (smaller than full refactor context). */
object OptimizerSlimContext {

    fun compactIndexSummary(index: ProjectKotlinIndex, maxMethodsPerPage: Int = 24): String =
        buildString {
            appendLine("Project: ${index.layout.projectRoot.fileName}")
            val pages = index.classes.filter { it.kind == ClassKind.PAGE }.map { it.simpleName }.sorted()
            if (pages.isNotEmpty()) {
                appendLine("Indexed pages: ${pages.joinToString()}")
            }
            index.methods
                .filter { it.isPublic && it.className.endsWith("Page") }
                .groupBy { it.className }
                .toSortedMap()
                .forEach { (page, methods) ->
                    val names = methods.map { it.methodName }.distinct().take(maxMethodsPerPage)
                    appendLine("  $page: ${names.joinToString()}")
                }
            index.baseTestFqn?.let { appendLine("Base test: $it") }
        }.trim()

    fun proposedPagesDigest(pages: List<FlowOptimizerResponseParser.ProposedPage>, maxCharsPerPage: Int = 2_000): String =
        buildString {
            pages.forEach { page ->
                appendLine("--- PAGE_FILE: ${page.className} (already generated) ---")
                appendLine(page.source.take(maxCharsPerPage))
                if (page.source.length > maxCharsPerPage) appendLine("// … truncated …")
                appendLine()
            }
        }.trim()
}