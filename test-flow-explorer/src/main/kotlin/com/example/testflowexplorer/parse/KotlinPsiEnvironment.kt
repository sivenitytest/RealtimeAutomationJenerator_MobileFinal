package com.example.testflowexplorer.parse

import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.nio.file.Path
import kotlin.io.path.readText

class KotlinPsiEnvironment : AutoCloseable {

    private val disposable = Disposer.newDisposable()
    private val config = CompilerConfiguration()
    private val environment = KotlinCoreEnvironment.createForProduction(
        disposable,
        config,
        EnvironmentConfigFiles.JVM_CONFIG_FILES,
    )
    private val psiFactory = KtPsiFactory(environment.project)

    fun parseFile(path: Path): KtFile =
        psiFactory.createFile(path.fileName.toString(), path.readText()).also { file ->
            file.virtualFile?.let { /* keep virtual file tied to name */ }
        }

    override fun close() {
        Disposer.dispose(disposable)
    }
}
