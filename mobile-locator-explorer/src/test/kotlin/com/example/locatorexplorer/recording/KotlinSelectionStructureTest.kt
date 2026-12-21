package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinSelectionStructureTest {

    @Test
    fun splits_on_step_markers() {
        val input = """
            // Step 1: a
            HomePage(driver).openBookTab()
            
            // Step 2: b
            WaitUtils.clickable(driver, By.id("x")).click()
        """.trimIndent()
        val blocks = KotlinSelectionStructure.splitBlocks(input)
        assertEquals(2, blocks.size)
        assertTrue(blocks[0].contains("openBookTab"))
        assertTrue(blocks[1].contains("Step 2"))
    }

    @Test
    fun detects_multi_block() {
        val analysis = KotlinSelectionStructure.analyze(
            """
            // Step 1
            foo()
            // Step 2
            bar()
            """.trimIndent(),
        )
        assertTrue(analysis.isMultiBlock)
        assertEquals(2, analysis.stepCommentCount)
    }
}