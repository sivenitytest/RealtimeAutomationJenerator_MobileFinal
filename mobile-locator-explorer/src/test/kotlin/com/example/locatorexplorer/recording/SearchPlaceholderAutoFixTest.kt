package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPlaceholderAutoFixTest {

    private val framework = FrameworkExportProfile(
        testPackage = "t",
        baseTestFqn = "t.base.BaseTest",
        configFqn = "t.config.Config",
        waitUtilsFqn = "t.utils.WaitUtils",
        scrollUtilsFqn = null,
        tapUtilsFqn = null,
    )

    @Test
    fun fixes_textview_sendkeys_pattern() {
        val broken = """
            run {
                val searchPromptLocator = AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.TextView\").text(\"Where can we take you?\")")
                val searchField = WaitUtils.clickable(driver, searchPromptLocator, timeoutSeconds = 10)
                TapUtils.tap(driver, searchField)
                searchField.sendKeys(testData.propertyName)
            }
        """.trimIndent()
        val fixed = SearchPlaceholderAutoFix.tryFix(broken, framework, null, "")!!
        assertTrue(fixed.contains("booking_search_bar_include"))
        assertTrue(fixed.contains("EditText"))
        assertTrue(!fixed.contains("TextView"))
        assertTrue(fixed.contains("testData.propertyName"))
    }
}