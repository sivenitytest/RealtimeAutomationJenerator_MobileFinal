package com.example.locatorexplorer.jira

import org.junit.Assert.assertTrue
import org.junit.Test

class JiraIssueServiceCombinedTest {

    @Test
    fun combined_includes_scenario_and_description() {
        val extracted = JiraIssueService.Extracted(
            issueKey = "QA-1",
            summary = "Login",
            testCaseScenarioText = "1. Open app\n2. Sign in",
            descriptionText = "3. Verify home",
        )
        val text = extracted.combinedStepsText()
        assertTrue(text.contains("Summary"))
        assertTrue(text.contains("Login"))
        assertTrue(text.contains("Test Case Scenario"))
        assertTrue(text.contains("1. Open app"))
        assertTrue(text.contains("Description"))
        assertTrue(text.contains("3. Verify home"))
    }
}