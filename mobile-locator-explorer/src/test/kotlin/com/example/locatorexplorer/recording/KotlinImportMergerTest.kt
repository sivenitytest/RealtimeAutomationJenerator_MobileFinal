package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinImportMergerTest {

    @Test
    fun mergeMissingImports_afterPackage() {
        val source = """
            package com.example.tests

            class T {
            }
        """.trimIndent()
        val merged = KotlinImportMerger.mergeMissingImports(
            source,
            listOf("com.example.pages.LandingPage"),
        )
        assertTrue(merged.contains("import com.example.pages.LandingPage"))
        assertFalse(merged.contains("// import"))
        assertTrue(merged.indexOf("import com.example.pages.LandingPage") < merged.indexOf("class T"))
    }

    @Test
    fun mergeMissingImports_appendsAfterExistingImports() {
        val source = """
            package com.example.tests

            import com.example.base.BaseTest

            class T
        """.trimIndent()
        val merged = KotlinImportMerger.mergeMissingImports(
            source,
            listOf("com.example.pages.LandingPage", "com.example.base.BaseTest"),
        )
        assertEquals(1, Regex("""import com.example.base.BaseTest""").findAll(merged).count())
        assertTrue(merged.contains("import com.example.pages.LandingPage"))
    }

    @Test
    fun stripImportHints_fromStepBlock() {
        val block = """
            // Step 1: Tap
            // Reuses LandingPage.tapSignIn() from project
            // import com.example.pages.LandingPage
            LandingPage(driver).tapSignIn()
        """.trimIndent()
        val stripped = KotlinImportMerger.stripImportHintComments(block)
        assertFalse(stripped.contains("// import"))
        assertTrue(stripped.contains("LandingPage(driver)"))
        assertEquals(
            setOf("com.example.pages.LandingPage"),
            KotlinImportMerger.parseImportHints(block),
        )
    }

    @Test
    fun adjustOffset_shiftsOnlyAfterInsertPoint() {
        val source = "package p\n\nclass T\n"
        val result = KotlinImportMerger.mergeMissingImportsWithShift(source, listOf("a.B"))
        assertTrue(result.addedChars > 0)
        assertEquals(0, result.adjustOffset(0))
        assertEquals(10 + result.addedChars, result.adjustOffset(10))
    }
}