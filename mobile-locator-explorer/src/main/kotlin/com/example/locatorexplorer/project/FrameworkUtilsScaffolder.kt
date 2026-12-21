package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.FrameworkUtilityTemplates
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

/**
 * Creates [WaitUtils] / [ScrollUtils] under the automation test utils package when missing (Option A).
 */
object FrameworkUtilsScaffolder {

    data class Result(
        val created: List<Path>,
        val skippedExisting: List<String>,
        val warnings: List<String>,
    )

    fun scaffoldMissing(
        projectRoot: Path,
        index: ProjectKotlinIndex,
        framework: FrameworkExportProfile,
    ): Result {
        val layout = index.layout
        val utilsPackage = inferUtilsPackage(index, framework)
        val utilsDir = utilsDirectory(layout, utilsPackage)
        if (utilsDir == null) {
            return Result(
                created = emptyList(),
                skippedExisting = emptyList(),
                warnings = listOf("Could not resolve automation utils directory — add WaitUtils/ScrollUtils manually"),
            )
        }
        val created = mutableListOf<Path>()
        val skipped = mutableListOf<String>()
        val waitFile = utilsDir.resolve("WaitUtils.kt")
        val scrollFile = utilsDir.resolve("ScrollUtils.kt")
        val hasWait = index.utilities.any { it.objectName == "WaitUtils" } || waitFile.isRegularFile()
        val hasScroll = index.utilities.any { it.objectName == "ScrollUtils" } || scrollFile.isRegularFile()

        if (!hasWait) {
            ProjectFileAccess.writeTextFile(
                waitFile,
                projectRoot,
                FrameworkUtilityTemplates.waitUtils(utilsPackage),
            )
            created.add(waitFile)
        } else {
            skipped.add("WaitUtils")
        }
        if (!hasScroll) {
            ProjectFileAccess.writeTextFile(
                scrollFile,
                projectRoot,
                FrameworkUtilityTemplates.scrollUtils(utilsPackage),
            )
            created.add(scrollFile)
        } else {
            skipped.add("ScrollUtils")
        }
        return Result(created = created, skippedExisting = skipped, warnings = emptyList())
    }

    fun inferUtilsPackage(index: ProjectKotlinIndex, framework: FrameworkExportProfile): String {
        index.utilities.firstOrNull { it.objectName == "WaitUtils" }?.packageName?.let { return it }
        index.utilities.firstOrNull { it.objectName == "ScrollUtils" }?.packageName?.let { return it }
        index.utilities.firstOrNull()?.packageName?.let { return it }
        return framework.waitUtilsFqn.substringBeforeLast('.')
    }

    fun utilsDirectory(layout: ProjectLayout, utilsPackage: String): Path? {
        val module = layout.automationModule
            ?: layout.projectRoot.resolve("automation").takeIf { it.exists() }
            ?: return null
        val rel = utilsPackage.replace('.', '/')
        return module.resolve("src/test/kotlin").resolve(rel)
    }
}