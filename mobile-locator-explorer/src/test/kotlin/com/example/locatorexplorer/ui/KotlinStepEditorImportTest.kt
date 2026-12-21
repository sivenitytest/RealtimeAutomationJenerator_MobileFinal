package com.example.locatorexplorer.ui

import com.example.locatorexplorer.recording.KotlinImportMerger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinStepEditorImportTest {

    @Test
    fun recordedStep_mergesPageImport_andOmitsHintInBody() {
        val source = """
            package com.example.tests

            import com.example.base.BaseTest

            class Recording : BaseTest() {
                @Test
                fun test_flow() {
                }
            }
        """.trimIndent()
        val block = """
            |        // Step 1: Tap sign in
            |        // Reuses LandingPage.tapSignIn() from project
            |        LandingPage(driver).tapSignIn()
        """.trimMargin()

        val withImports = KotlinImportMerger.mergeMissingImports(
            source,
            setOf("com.example.pages.LandingPage"),
        )
        val caret = withImports.indexOf("fun test_flow")
        val (merged, _) = KotlinStepEditor.applyStepBlock(
            text = withImports,
            selectionStart = caret,
            selectionEnd = caret,
            stepComment = "",
            block = block,
        )

        assertTrue(merged.contains("import com.example.pages.LandingPage"))
        assertTrue(merged.contains("LandingPage(driver).tapSignIn()"))
        assertFalse(merged.contains("// import com.example.pages.LandingPage"))
    }
}