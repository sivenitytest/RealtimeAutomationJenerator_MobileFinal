package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BddToExecutionStepsGeneratorTest {

    @Test
    fun sanitize_strips_fences() {
        val out = BddToExecutionStepsGenerator.sanitizeStepsOutput(
            """
            ```text
            Pre-conditions:
            A

            Test Steps:
            1. Click B
            ```
            """.trimIndent(),
        )
        assertTrue(out.contains("Pre-conditions:"))
        assertTrue(out.contains("1. Click B"))
        assertFalse(out.contains("```"))
    }
}