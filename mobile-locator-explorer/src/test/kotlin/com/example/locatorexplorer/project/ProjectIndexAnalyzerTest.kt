package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.writeText

class ProjectIndexAnalyzerTest {

    @Test
    fun classify_classInTestSourceWithoutTestSuffix_isIndexedAsTest() {
        val dir = Files.createTempDirectory("index-analyzer")
        val pkgDir = dir.resolve("automation/src/test/kotlin/com/example/automation/join")
        Files.createDirectories(pkgDir)
        pkgDir.resolve("ActivateAccount.kt").writeText(
            """
            package com.example.automation.join

            class ActivateAccount {
                fun activateMember() {}
            }
            """.trimIndent(),
        )
        pkgDir.resolve("TripsOcj.kt").writeText(
            """
            package com.example.automation.join

            class TripsOcj {
                fun openTrips() {}
            }
            """.trimIndent(),
        )
        pkgDir.resolve("WaitUtils.kt").writeText(
            """
            package com.example.automation.join

            object WaitUtils {
                fun waitForVisible() {}
            }
            """.trimIndent(),
        )

        val index = ProjectIndexAnalyzer.analyze(dir)

        assertEquals(
            ClassKind.TEST,
            index.classes.single { it.simpleName == "ActivateAccount" }.kind,
        )
        assertEquals(
            ClassKind.TEST,
            index.classes.single { it.simpleName == "TripsOcj" }.kind,
        )
        assertEquals(
            ClassKind.UTIL,
            index.classes.single { it.simpleName == "WaitUtils" }.kind,
        )
    }

    @Test
    fun analyze_localAutomationModule_findsPagesAndUtils() {
        val root = Path.of(System.getProperty("user.dir"))
        if (!root.resolve("automation").exists()) return
        val index = ProjectIndexAnalyzer.analyze(root)
        assertTrue(index.kotlinFileCount > 5)
        assertTrue(index.classes.any { it.simpleName.endsWith("Page") })
        assertTrue(index.utilities.any { it.objectName == "WaitUtils" })
        assertTrue(index.methods.any { it.methodName == "tapJoin" })
    }
}