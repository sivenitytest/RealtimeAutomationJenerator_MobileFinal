package com.example.locatorexplorer.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class CompileVerifyDebugFixTest {

    @Test
    fun relativePathForDiagnostic_stripsFileUri() {
        val root = Path.of("/proj/root")
        val rel = CompileVerifyDebugFix.relativePathForDiagnostic(
            root,
            "file:///proj/root/automation/src/test/kotlin/Foo.kt",
        )
        assertEquals("automation/src/test/kotlin/Foo.kt", rel)
    }

    @Test
    fun buildUserMessage_includesDefaultPromptWhenBlank() {
        val msg = CompileVerifyDebugFix.buildUserMessage(
            result = GradleCompileVerifierStub.minimalResult(),
            projectRoot = Path.of("/proj/root"),
            userPrompt = "",
            editorOverlays = emptyMap(),
            openFileRelative = null,
        )
        assertTrue(msg.startsWith("Debug and provide the fix."))
        assertTrue(msg.contains("--- Gradle log"))
    }
}

private object GradleCompileVerifierStub {
    fun minimalResult() = com.example.locatorexplorer.project.GradleCompileVerifier.Result(
        success = false,
        gradleRoot = Path.of("/proj/root"),
        task = ":automation:compileTestKotlin",
        diagnostics = emptyList(),
        exitCode = 1,
        logTail = "BUILD FAILED",
    )
}