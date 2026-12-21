package com.example.locatorexplorer.project

import java.nio.file.Path
import kotlin.io.path.exists

/**
 * Resolves [FrameworkExportProfile] from the configured project root (primary) and optional cache index.
 */
object FrameworkProfileResolver {

    fun resolve(projectRoot: Path?, index: ProjectKotlinIndex?): ResolveResult {
        if (projectRoot != null && index != null && sameRoot(projectRoot, index.layout.projectRoot)) {
            return ResolveResult(index.toFrameworkExportProfile(), index, "indexed")
        }
        if (projectRoot != null && projectRoot.exists()) {
            val analyzed = runCatching { ProjectIndexAnalyzer.analyze(projectRoot) }.getOrNull()
            if (analyzed != null) {
                return ResolveResult(analyzed.toFrameworkExportProfile(), analyzed, "analyzed")
            }
        }
        if (projectRoot != null && projectRoot.toString().isNotBlank()) {
            return ResolveResult(
                FrameworkExportProfile.SAMPLE_MYAPPLICATION,
                null,
                "fallback-sample",
                warning = "Could not analyze $projectRoot — click Analyze project or fix Kotlin sources.",
            )
        }
        return ResolveResult(FrameworkExportProfile.SAMPLE_MYAPPLICATION, null, "sample-no-root")
    }

    private fun sameRoot(a: Path, b: Path): Boolean =
        a.toAbsolutePath().normalize() == b.toAbsolutePath().normalize()

    data class ResolveResult(
        val profile: FrameworkExportProfile,
        val index: ProjectKotlinIndex?,
        val source: String,
        val warning: String? = null,
    )
}