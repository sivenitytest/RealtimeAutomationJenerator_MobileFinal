package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinLocatorExprEscaperTest {

    @Test
    fun ensureValid_escapes_unescaped_uiautomator_and_xpath() {
        val brokenUi =
            """AppiumBy.androidUIAutomator("new UiSelector().resourceId("last_name_input").childSelector(new UiSelector().className("android.widget.EditText"))")"""
        val fixedUi = KotlinLocatorExprEscaper.ensureValidKotlinLocatorExpr(brokenUi)
        assertTrue(fixedUi.contains("resourceId(\\\"last_name_input\\\")"))
        assertTrue(fixedUi.contains("className(\\\"android.widget.EditText\\\")"))
        assertFalse(fixedUi.contains("resourceId(\"last_name_input\")"))

        val brokenXpath = """By.xpath("//android.widget.EditText[@index="0"]")"""
        val fixedXpath = KotlinLocatorExprEscaper.ensureValidKotlinLocatorExpr(brokenXpath)
        assertEquals("""By.xpath("//android.widget.EditText[@index=\"0\"]")""", fixedXpath)
    }

    @Test
    fun ensureValid_idempotent_when_already_escaped() {
        val good =
            """AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")")"""
        assertEquals(good, KotlinLocatorExprEscaper.ensureValidKotlinLocatorExpr(good))
    }

    @Test
    fun repairSource_fixes_listOf_line() {
        val block = """
            |        AppiumBy.androidUIAutomator("new UiSelector().className("android.widget.EditText")"),
        """.trimMargin()
        val fixed = KotlinLocatorExprEscaper.repairLocatorLiteralsInSource(block)
        assertTrue(fixed.contains("className(\\\"android.widget.EditText\\\")"))
    }

    @Test
    fun multiLocator_sendKeys_codegen_compilesafe() {
        val step = RecordedStep(
            index = 12,
            action = RecordedActionType.SEND_KEYS,
            textValue = "test",
            locatorSnippet = brokenUiAutomator(),
            locatorFallbackSnippets = listOf(
                """AppiumBy.androidUIAutomator("new UiSelector().className("android.widget.EditText")")""",
                """By.xpath("//android.widget.EditText[@index="0"]")""",
            ),
            userLocatorsPinned = true,
        )
        val code = KotlinTestExporter.stepBlock(
            step,
            "com.app",
            "com.app",
            com.example.locatorexplorer.project.FrameworkExportProfile.SAMPLE_MYAPPLICATION,
        )
        assertTrue(code.contains("byOptions12") || code.contains("byOptions"))
        assertTrue(code.contains("className(\\\"android.widget.EditText\\\")"))
        assertTrue(code.contains("@index=\\\"0\\\""))
    }

    private fun brokenUiAutomator() =
        """AppiumBy.androidUIAutomator("new UiSelector().resourceId("last_name_input").childSelector(new UiSelector().className("android.widget.EditText"))")"""
}