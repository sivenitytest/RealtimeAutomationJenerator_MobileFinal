package com.example.locatorexplorer.project

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name

data class ProjectLayout(
    val projectRoot: Path,
    val automationModule: Path?,
    val kotlinSourceRoots: List<Path>,
    val hint: String,
)

object ProjectLayoutDetector {

    fun detect(projectRoot: Path): ProjectLayout {
        require(projectRoot.exists() && projectRoot.isDirectory()) { "Project root is not a directory: $projectRoot" }
        val automation = projectRoot.resolve("automation")
        val roots = mutableListOf<Path>()
        val automationModule = automation.takeIf { it.isDirectory() && automation.resolve("build.gradle.kts").exists() }

        listOf(
            automation.resolve("src/test/kotlin"),
            automation.resolve("src/main/kotlin"),
        ).filter { it.exists() }.forEach { roots.add(it) }

        listOf(
            projectRoot.resolve("app/src/test/kotlin"),
            projectRoot.resolve("app/src/main/kotlin"),
        ).filter { it.exists() }.forEach { roots.add(it) }

        if (roots.isEmpty()) {
            findKotlinTrees(projectRoot, maxDepth = 6).forEach { roots.add(it) }
        }

        val hint = when {
            automationModule != null ->
                "Detected :automation module (${roots.size} Kotlin source root(s))"
            roots.isNotEmpty() -> "Kotlin sources under project (${roots.size} root(s))"
            else -> "No Kotlin sources found — check project root"
        }
        return ProjectLayout(projectRoot, automationModule, roots.distinct(), hint)
    }

    private fun findKotlinTrees(root: Path, maxDepth: Int): List<Path> {
        val found = mutableSetOf<Path>()
        if (maxDepth < 0) return emptyList()
        val entries = runCatching { Files.list(root).use { it.toList() } }.getOrNull() ?: return emptyList()
        for (entry in entries) {
            if (!entry.isDirectory()) continue
            if (entry.name in SKIP_DIR_NAMES) continue
            if (entry.endsWith("src/test/kotlin") || entry.endsWith("src/main/kotlin")) {
                found.add(entry)
            } else {
                found.addAll(findKotlinTrees(entry, maxDepth - 1))
            }
        }
        return found.toList()
    }

    private val SKIP_DIR_NAMES = setOf(
        ".git", ".gradle", "build", "node_modules", "out", ".idea", "intermediates", "generated",
    )
}