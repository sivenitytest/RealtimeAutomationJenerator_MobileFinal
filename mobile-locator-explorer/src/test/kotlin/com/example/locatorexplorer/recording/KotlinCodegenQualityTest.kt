package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinCodegenQualityTest {

    @Test
    fun deduplicate_sameValSameRhs() {
        val input = """
            fun test() {
                val searchCardLocator = AppiumBy.id("x")
                WaitUtils.clickable(driver, searchCardLocator).click()
                val searchCardLocator = AppiumBy.id("x")
                WaitUtils.visible(driver, searchCardLocator).clear()
            }
        """.trimIndent()
        val out = KotlinCodegenQuality.polishGeneratedKotlin(input).code
        assertFalse(out.contains("val searchCardLocator = AppiumBy.id(\"x\")\n        WaitUtils.visible"))
        assertTrue(out.contains("reuses searchCardLocator"))
    }

    @Test
    fun deduplicate_doesNotStripSeparateRunBlocks() {
        val input = """
            fun test() {
                run {
                    val byOptions = listOf(
                        AppiumBy.id("a"),
                    )
                    val el = byOptions.firstNotNullOfOrNull { by -> by }
                    el?.click()
                }
                run {
                    val byOptions = listOf(
                        AppiumBy.id("b"),
                    )
                    val el = byOptions.firstNotNullOfOrNull { by -> by }
                    el?.click()
                }
            }
        """.trimIndent()
        val out = KotlinCodegenQuality.polishGeneratedKotlin(input).code
        assertFalse(out.contains("duplicate declaration removed"))
        assertTrue(out.contains("AppiumBy.id(\"a\")"))
        assertTrue(out.contains("AppiumBy.id(\"b\")"))
    }

    @Test
    fun deduplicate_stackedTestAnnotations() {
        val input = """
            class T : BaseTest() {
                @Test(description = "Recorded: X")
                @Test(description = "Activate My Account")
                fun test_flow() {}
            }
        """.trimIndent()
        val warnings = mutableListOf<String>()
        val out = KotlinCodegenQuality.deduplicateConsecutiveTestAnnotations(input, warnings)
        assertEquals(1, out.lines().count { it.trim().startsWith("@Test") })
        assertTrue(out.contains("Activate My Account"))
        assertTrue(warnings.isNotEmpty())
    }
}