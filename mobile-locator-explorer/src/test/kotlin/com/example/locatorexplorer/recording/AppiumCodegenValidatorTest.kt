package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class AppiumCodegenValidatorTest {

    private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION

    @Test
    fun repairs_refactor_style_bad_output() {
        val original = """AppiumBy.androidUIAutomator("text Where can we take you?")"""
        val badAi = """
            val searchPrompt = WaitUtils.clickable(driver, AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.TextView\").text(\"Where can we take you?\")"))
            TapUtils.tap(driver, searchPrompt)
            searchPrompt.sendKeys(testData.propertyName)
        """.trimIndent()
        val out = AppiumCodegenValidator.validateAndRepair(original, badAi, framework, null, "StaleElementReferenceException").code
        assertTrue(out.contains("booking_search_bar_include"))
        assertTrue(out.contains("EditText"))
    }
}