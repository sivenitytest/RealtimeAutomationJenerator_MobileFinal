package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppiumCodegenValidatorDataDrivenTest {

    private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION

    private val fourStepSelection = """
        // Step 6: EditText
        run {
            val byOptions6 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"field_member\")"),
            )
            val el6 = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("missing")
            el6.sendKeys(testData.membernumber)
        }
        // Step 7: EditText
        run {
            val byOptions7 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"field_first\")"),
            )
            val el7 = byOptions7.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("missing")
            el7.sendKeys(testData.firstname)
        }
        // Step 8: EditText
        run {
            val byOptions8 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"field_last\")"),
            )
            val el8 = byOptions8.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("missing")
            el8.sendKeys(testData.lastname)
        }
        // Step 9: Continue
        run {
            val byOptions9 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"continue_btn\")"),
            )
            val el9 = byOptions9.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("missing")
            el9.click()
        }
    """.trimIndent()

    private val hint = """
        1) Membernumber = "1" and Firstname = "A" and lastname="b"
        Expected to display message "Mismatch"
        2) Membernumber = "1" and Firstname = "A" and lastname="c"
        3) Expected: it is successful
    """.trimIndent()

    @Test
    fun preservesWholeDataDrivenAssemblerOutputForMultiStepSelection() {
        val assembled = RefactorDataDrivenAssembler.tryAssemble(fourStepSelection, hint)
        assertTrue(assembled != null)
        val full = assembled!!.code

        val preserved = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = fourStepSelection,
            generated = full,
            framework = framework,
            index = null,
            userHint = hint,
            preserveWholeGeneratedSnippet = false,
        ).code

        assertTrue(preserved.contains("data class ActivateAccountValidationCase"))
        assertTrue(preserved.contains("activateAccountValidationCases.forEach"))
        for (n in 6..9) {
            assertTrue("missing byOptions$n", preserved.contains("val byOptions$n = listOf("))
        }

        val innerOnlyGenerated = """
            // Step 6: EditText
            run { val el = byOptions6.first() }
            // Step 7: EditText
            run { val el = byOptions7.first() }
        """.trimIndent()
        val truncated = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = fourStepSelection,
            generated = innerOnlyGenerated,
            framework = framework,
            index = null,
            userHint = hint,
            preserveWholeGeneratedSnippet = false,
        ).code
        assertFalse(truncated.contains("data class"))
        assertTrue(truncated.contains("// Step 6"))
        assertTrue(truncated.contains("// Step 7"))
    }
}