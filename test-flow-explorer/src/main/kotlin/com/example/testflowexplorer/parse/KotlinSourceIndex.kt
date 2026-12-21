package com.example.testflowexplorer.parse

import com.example.testflowexplorer.config.ExplorerSettings
import com.example.testflowexplorer.model.DiscoveredTest
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.psiUtil.containingClass
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.streams.asSequence

class KotlinSourceIndex(
    private val settings: ExplorerSettings,
    private val psi: KotlinPsiEnvironment,
) {

    private val files: List<Path> by lazy { collectKotlinFiles(settings.testSourceRoot()) }

    private val parsedFiles: MutableMap<Path, org.jetbrains.kotlin.psi.KtFile> = mutableMapOf()

    fun allKotlinFiles(): List<Path> = files

    fun ktFile(path: Path): org.jetbrains.kotlin.psi.KtFile =
        parsedFiles.getOrPut(path) { psi.parseFile(path) }

    fun findClass(classBaseName: String): Pair<Path, KtClass>? {
        for (path in files) {
            val file = ktFile(path)
            val match = file.declarations.filterIsInstance<KtClass>()
                .firstOrNull { it.name == classBaseName }
            if (match != null) return path to match
        }
        return null
    }

    fun discoverTests(): List<DiscoveredTest> {
        val results = mutableListOf<DiscoveredTest>()
        for (path in files) {
            val file = ktFile(path)
            for (decl in file.declarations.filterIsInstance<KtClass>()) {
                val className = decl.name ?: continue
                for (member in decl.declarations.filterIsInstance<KtNamedFunction>()) {
                    val isTest = member.annotationEntries.any {
                        it.typeReference?.text?.endsWith("Test") == true
                    }
                    if (!isTest) continue
                    val description = member.annotationEntries
                        .firstOrNull { it.shortName?.asString() == "Test" }
                        ?.valueArguments
                        ?.firstOrNull()
                        ?.getArgumentExpression()
                        ?.text
                        ?.trim('"')
                        .orEmpty()
                    val methodName = member.name ?: continue
                    results += DiscoveredTest(
                        className = className,
                        methodName = methodName,
                        description = description,
                        sourceFile = path,
                    )
                }
            }
        }
        return results.sortedWith(compareBy({ it.className }, { it.methodName }))
    }

    private fun collectKotlinFiles(root: Path): List<Path> {
        if (!Files.exists(root)) return emptyList()
        return Files.walk(root)
            .asSequence()
            .filter { it.isRegularFile() && it.toString().endsWith(".kt") }
            .toList()
    }
}
