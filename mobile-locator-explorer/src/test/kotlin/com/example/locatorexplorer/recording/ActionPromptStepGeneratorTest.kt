package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionPromptStepGeneratorTest {

    @Test
    fun nextStepIndex_usesEditorMax() {
        val editor = """
            class T : BaseTest() {
                // Step 2: click
                // Step 5: type
            }
        """.trimIndent()
        assertEquals(6, ActionPromptStepGenerator.nextStepIndex(editor, 3))
    }

    @Test
    fun normalizeStepBlock_addsIndent() {
        val out = ActionPromptStepGenerator.normalizeStepBlock(
            """
            WaitUtils.clickable(driver, by).click()
            """.trimIndent(),
        )
        assertTrue(out.startsWith("        WaitUtils"))
    }
}