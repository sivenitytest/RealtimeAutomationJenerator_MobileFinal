package com.example.testflowexplorer.config

import java.nio.file.Path

data class ExplorerSettings(
    val repositoryRoot: Path,
    val testSourceGlob: String = "automation/src/test/kotlin",
    val pageObjectPackageSuffix: String = ".pages",
) {
    fun testSourceRoot(): Path = repositoryRoot.resolve(testSourceGlob)
}
