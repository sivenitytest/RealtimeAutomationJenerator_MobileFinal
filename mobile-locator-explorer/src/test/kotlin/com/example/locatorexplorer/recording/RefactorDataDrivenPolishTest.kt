package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorDataDrivenPolishTest {

    @Test
    fun doubleSanitizeMustNotBreakAssemblerOutput() {
        val selection = """
        // Step 6: EditText
        run {
            val byOptions6 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\")"),
            )
            val el6 = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 25) }.getOrNull()
            } ?: error("x")
            el6.sendKeys(testData.membernumber)
        }
        // Step 7: EditText
        run {
            val byOptions7 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"first_name_input\")"),
            )
            val el7 = byOptions7.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el7.sendKeys(testData.firstname)
        }
        // Step 8: EditText
        run {
            val byOptions8 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"last_name_input\")"),
            )
            val el8 = byOptions8.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el8.sendKeys(testData.lastname)
        }
        // Step 9: Continue
        run {
            val byOptions9 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_continue_button\")"),
            )
            val el9 = byOptions9.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el9.click()
        }
        """.trimIndent()

        val hint = """
            1) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="te"
            Expected to display message "Please ensure the information you provided matches your Rewards account information. Otherwise please contact Rewards Guest Services."
            2) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="test"
            3) Expected: it is successful
        """.trimIndent()

        val assembled = RefactorDataDrivenAssembler.tryAssemble(selection, hint)
        assertTrue(assembled != null)
        val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION
        val once = KotlinSnippetRewriter.sanitizeModelOutput(assembled!!.code, framework)
        val twice = KotlinSnippetRewriter.sanitizeModelOutput(once, framework)
        val issuesOnce = RefactorDataDrivenValidator.validateIssues(selection, once, hint)
        val issuesTwice = RefactorDataDrivenValidator.validateIssues(selection, twice, hint)
        assertTrue(issuesOnce.isEmpty())
        assertTrue(
            "Second polish broke output: $issuesTwice\n---\n$twice",
            issuesTwice.isEmpty(),
        )
        assertTrue(twice.contains("activateAccountValidationCases.forEach"))

        val finalizeSanitized = KotlinSnippetRewriter.sanitizeModelOutput(once, framework)
        val afterValidator = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = selection,
            generated = finalizeSanitized,
            framework = framework,
            index = null,
            userHint = hint,
            preserveWholeGeneratedSnippet = true,
        ).code
        val finalizeIssues = RefactorDataDrivenValidator.validateIssues(selection, afterValidator, hint)
        assertTrue(
            "finalize path issues: $finalizeIssues",
            finalizeIssues.isEmpty(),
        )
    }
}