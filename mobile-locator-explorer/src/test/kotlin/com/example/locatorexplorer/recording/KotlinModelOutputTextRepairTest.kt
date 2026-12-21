package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinModelOutputTextRepairTest {

    @Test
    fun repairsLeakedLambdaArrowEscape() {
        val broken = """byOptions8.firstNotNullOfOrNull { by -\u003e runCatching { } }"""
        val fixed = KotlinModelOutputTextRepair.repair(broken)
        assertTrue(fixed.contains("by ->"))
        assertEquals(-1, fixed.indexOf("\\u003e"))
    }

    @Test
    fun repairsLeakedGenericBrackets() {
        val broken = "private fun generateTestEmails(): List\\u003cString\\u003e {"
        val fixed = KotlinModelOutputTextRepair.repair(broken)
        assertEquals("private fun generateTestEmails(): List<String> {", fixed)
    }

    @Test
    fun sanitizeModelOutput_repairsGenericsInHelper() {
        val raw = """
            ```kotlin
            private fun generateTestEmails(): List\u003cString\u003e {
                val xs = listOf<String>()
            }
            ```
        """.trimIndent()
            .replace("List<String>", "List\\u003cString\\u003e")
        val out = KotlinSnippetRewriter.sanitizeModelOutput(raw, null)
        assertTrue(out.contains("List<String>"))
        assertEquals(-1, out.indexOf("\\u003c"))
    }

    @Test
    fun sanitizeModelOutput_repairsArrow() {
        val raw = """
            ```kotlin
            val el8 = byOptions8.firstNotNullOfOrNull { by -\u003e
                runCatching { WaitUtils.visible(driver, by, 10) }.getOrNull()
            }
            ```
        """.trimIndent()
        val out = KotlinSnippetRewriter.sanitizeModelOutput(raw, null)
        assertTrue(out.contains("by ->"))
    }
}