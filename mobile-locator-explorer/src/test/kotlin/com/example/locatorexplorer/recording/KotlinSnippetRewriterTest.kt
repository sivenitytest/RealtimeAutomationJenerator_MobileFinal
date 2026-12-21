package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinSnippetRewriterTest {

    private val selection =
        """WaitUtils.clickable(driver, AppiumBy.androidUIAutomator("new UiSelector().resourceId(\":id/calendar_day_selected_view\")")).click()"""

    @Test
    fun todayCalendar_ruleRewrite() {
        val result = KotlinSnippetRewriter.rewrite(
            selected = selection,
            instruction = "Select today's date from the calender",
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            fullKotlinFile = "",
            geminiApiKey = "",
            projectIndex = null,
        )
        assertTrue(result.source == "rules")
        assertTrue(result.code.contains("LocalDate.now()"))
        assertTrue(result.code.contains("targetDay"))
        assertTrue(result.code.contains("textContains"))
    }

    @Test
    fun sanitize_stripsMarkdownFences() {
        val cleaned = KotlinSnippetRewriter.sanitizeModelOutput(
            "```kotlin\nWaitUtils.visible(driver, By.id(\"x\"))\n```",
        )
        assertTrue(cleaned.contains("WaitUtils.visible"))
        assertTrue(!cleaned.contains("```"))
    }
}