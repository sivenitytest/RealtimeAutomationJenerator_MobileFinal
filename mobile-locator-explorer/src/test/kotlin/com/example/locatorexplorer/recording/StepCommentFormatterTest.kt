package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepCommentFormatterTest {

    @Test
    fun stepBlock_omitsLocatorWarningAndFallbackComments() {
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            elementLabel = "Continue",
            locatorSnippet = "AppiumBy.androidUIAutomator(\"new UiSelector().text(\\\"Continue\\\")\")",
            locatorFallbackSnippets = listOf("By.id(\"btn\")"),
            locatorUnique = false,
        )
        val block = KotlinTestExporter.stepBlock(step, "", "", FrameworkExportProfile.SAMPLE_MYAPPLICATION)
        assertTrue(block.startsWith("// Step 1: Tap Continue"))
        assertFalse(block.contains("WARNING: locator may not be unique"))
        assertFalse(block.contains("Locator fallbacks"))
    }

    @Test
    fun sendKeysCommentIncludesTextPreview() {
        val step = RecordedStep(
            index = 2,
            action = RecordedActionType.SEND_KEYS,
            elementLabel = "Member number",
            textValue = "690153038",
        )
        assertTrue(StepCommentFormatter.describe(step).contains("690153038"))
    }
}