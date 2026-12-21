package com.example.locatorexplorer.replay

import com.example.locatorexplorer.recording.KotlinSnippetRewriter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepReplayDebugFixTest {

    @Test
    fun buildInstruction_includes_strict_user_block() {
        val prompt = StepReplayDebugFix.buildInstruction(
            selectedSnippet = "WaitUtils.clickable(driver, x)",
            errorDetail = "IllegalStateException: bad",
            userInstructions = "dont use config.resourceId",
        )
        assertTrue(KotlinSnippetRewriter.hasStrictUserInstructions(prompt))
        assertTrue(prompt.contains("dont use config.resourceId"))
        assertTrue(prompt.contains("User forbids Config.resourceId"))
    }

    @Test
    fun buildInstruction_without_user_omits_strict_block() {
        val prompt = StepReplayDebugFix.buildInstruction(
            selectedSnippet = "x",
            errorDetail = "err",
            userInstructions = "",
        )
        assertFalse(KotlinSnippetRewriter.hasStrictUserInstructions(prompt))
    }
}