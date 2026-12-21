package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

class FrameworkUtilsScaffolderTest {

    @Test
    fun scaffoldMissing_createsWaitAndScrollWhenAbsent() {
        val dir = Files.createTempDirectory("utils-scaffold")
        Files.createDirectories(dir.resolve("automation/src/test/kotlin"))
        val index = ProjectIndexAnalyzer.analyze(dir)
        val framework = index.toFrameworkExportProfile()
        val utilsPackage = FrameworkUtilsScaffolder.inferUtilsPackage(index, framework)
        val utilsDir = FrameworkUtilsScaffolder.utilsDirectory(index.layout, utilsPackage)!!
        Files.createDirectories(utilsDir)

        val result = FrameworkUtilsScaffolder.scaffoldMissing(dir, index, framework)

        assertEquals(2, result.created.size)
        assertTrue(result.created.any { it.fileName.toString() == "WaitUtils.kt" })
        assertTrue(result.created.any { it.fileName.toString() == "ScrollUtils.kt" })
        assertTrue(utilsDir.resolve("WaitUtils.kt").isRegularFile())
        assertTrue(utilsDir.resolve("ScrollUtils.kt").isRegularFile())
        assertTrue(utilsDir.resolve("ScrollUtils.kt").readText().contains("swipeUpUntilVisible"))
    }

    @Test
    fun scaffoldMissing_skipsExisting() {
        val dir = Files.createTempDirectory("utils-scaffold-skip")
        Files.createDirectories(dir.resolve("automation/src/test/kotlin"))
        val index0 = ProjectIndexAnalyzer.analyze(dir)
        val framework0 = index0.toFrameworkExportProfile()
        val utilsPackage = FrameworkUtilsScaffolder.inferUtilsPackage(index0, framework0)
        val utilsDir = FrameworkUtilsScaffolder.utilsDirectory(index0.layout, utilsPackage)!!
        Files.createDirectories(utilsDir)
        utilsDir.resolve("WaitUtils.kt").writeText(
            """
            package com.example.automation.utils
            object WaitUtils { fun visible() {} }
            """.trimIndent(),
        )
        utilsDir.resolve("ScrollUtils.kt").writeText(
            """
            package com.example.automation.utils
            object ScrollUtils { fun scrollDownUntilVisible() {} }
            """.trimIndent(),
        )
        val index = ProjectIndexAnalyzer.analyze(dir)
        val framework = index.toFrameworkExportProfile()

        val result = FrameworkUtilsScaffolder.scaffoldMissing(dir, index, framework)

        assertTrue(result.created.isEmpty())
        assertEquals(listOf("WaitUtils", "ScrollUtils"), result.skippedExisting)
    }
}