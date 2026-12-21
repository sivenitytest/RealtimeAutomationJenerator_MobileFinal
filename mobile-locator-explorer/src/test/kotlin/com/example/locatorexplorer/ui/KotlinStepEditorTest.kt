package com.example.locatorexplorer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinStepEditorTest {

    @Test
    fun replace_selection_updates_step_index_from_comment() {
        val text = """
            fun test() {
                // Step 3: old
                WaitUtils.clickable(driver, By.id("old")).click()
            }
        """.trimIndent()
        val start = text.indexOf("WaitUtils")
        val end = text.indexOf("click()") + "click()".length
        val plan = KotlinStepEditor.planMutation(text, start, end)
        assertEquals(StepMutationPlan.Replace(3), plan)
    }

    @Test
    fun caret_at_end_of_last_step_plans_insert_after() {
        val text = "// Step 2: done\nWaitUtils.visible(driver, By.id(\"a\"))\n"
        val caret = text.length
        val plan = KotlinStepEditor.planMutation(text, caret, caret)
        assertEquals(StepMutationPlan.InsertAfter(2), plan)
        assertEquals(text.length, KotlinStepEditor.offsetAfterStepIndex(text, 2))
    }

    @Test
    fun append_inserts_after_last_step_not_at_caret_zero() {
        val text = """
            fun test() {
                // Step 1: a
                click1()
                // Step 2: b
                click2()
            }
        """.trimIndent()
        val (newText, result) = KotlinStepEditor.applyStepBlock(
            text,
            selectionStart = 0,
            selectionEnd = 0,
            stepComment = "",
            block = "        // Step 3: c\n        click3()",
        )
        assertEquals(StepMutationPlan.Append, result.plan)
        assertTrue(newText.indexOf("// Step 3:") > newText.indexOf("click2()"))
        assertTrue(newText.trimEnd().endsWith("click3()"))
    }

    @Test
    fun apply_block_replaces_selection() {
        val text = "// Step 1: x\noldLine()\n"
        val selStart = text.indexOf("oldLine")
        val selEnd = text.indexOf(")\n") + 2
        val (newText, result) = KotlinStepEditor.applyStepBlock(
            text,
            selStart,
            selEnd,
            "// Step 1: Search",
            "WaitUtils.clickable(driver, By.id(\"search\")).click()",
        )
        assertEquals(StepMutationPlan.Replace(1), result.plan)
        assertTrue(newText.contains("search"))
        assertTrue(!newText.contains("oldLine"))
    }
}