package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class GradleCompileVerifierTest {

    @Test
    fun parseDiagnostics_kotlinPlainAndFileUri() {
        val log = """
            e: /proj/automation/src/test/kotlin/Foo.kt:12:3 Unresolved reference 'bar'
            e: file:///proj/automation/src/test/kotlin/Bar.kt:5:1 Expecting member declaration
        """.trimIndent()
        val d = GradleCompileVerifier.parseDiagnostics(log)
        assertEquals(2, d.size)
        assertTrue(d[0].file.endsWith("Foo.kt"))
        assertEquals(12, d[0].line)
        assertEquals(3, d[0].column)
        assertTrue(d[0].message.contains("Unresolved"))
    }

    @Test
    fun resolveCompileTestTask_prefersAutomationModule() {
        val root = repoRootOrNull() ?: return
        val layout = ProjectLayoutDetector.detect(root)
        val task = GradleCompileVerifier.resolveCompileTestTask(root, layout)
        assertEquals(":automation:compileTestKotlin", task)
    }

    @Test
    fun findGradleRoot_fromSubmodule() {
        val root = repoRootOrNull() ?: return
        val automation = root.resolve("automation")
        val found = GradleCompileVerifier.findGradleRoot(automation)
        assertEquals(root.toAbsolutePath().normalize(), found)
    }

    private fun repoRootOrNull(): Path? {
        var dir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize()
        repeat(8) {
            if (dir.resolve("gradlew").toFile().isFile &&
                dir.resolve("settings.gradle.kts").toFile().isFile
            ) {
                return dir
            }
            dir.parent ?: return null
            dir = dir.parent!!.normalize()
        }
        return null
    }
}