package com.example.locatorexplorer.recording

import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorDataDrivenValidatorTest {

    @Test
    fun flagsUndefinedByOptions() {
        val original = """
            AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\")")
        """.trimIndent()
        val bad = """
            activateMemberNumberEditByOptions.first()
            validationCase.memberNumber
        """.trimIndent()
        val hint = "loop with different test data"
        val issues = RefactorDataDrivenValidator.validateIssues(original, bad, hint)
        assertTrue(issues.any { it.contains("forEach") || it.contains("for (") })
        assertTrue(issues.any { it.contains("activateMemberNumberEditByOptions") })
    }
}