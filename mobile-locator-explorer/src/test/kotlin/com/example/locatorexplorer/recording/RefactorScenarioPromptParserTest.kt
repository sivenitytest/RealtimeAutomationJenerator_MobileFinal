package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorScenarioPromptParserTest {

    @Test
    fun parseSuccessUiText_fromQuotedExpectedLine() {
        val text = RefactorScenarioPromptParser.parseSuccessUiText(
            """Expected to see "You're All Set" on the next screen""",
        )
        assertEquals("You're All Set", text)
    }

    @Test
    fun parseSuccessUiText_genericSuccessful_returnsNull() {
        assertNull(RefactorScenarioPromptParser.parseSuccessUiText("Expected: it is successful"))
    }

    @Test
    fun parsePasswordFieldAssignmentsWithColonInExpectedLine() {
        val hint = """
            1) password_input = "Marriott0" and confirm_password_input = "Marriott0"
            Expected to display message: "Password dont match."
            2) password_input = "Marriott0" and confirm_password_input = "Marriott0"
            3) Expected: it is successful
        """.trimIndent()
        val scenarios = RefactorScenarioPromptParser.parse(hint)
        assertEquals(2, scenarios.size)
        assertEquals("Marriott0", scenarios[0].fields["passwordInput"])
        assertEquals("Password dont match.", scenarios[0].expectedMismatchMessage)
        assertTrue(scenarios[1].expectSuccessAfterContinue)
    }

    @Test
    fun successTailMergesWithoutInventedStepText() {
        val hint = """
            1) Membernumber = "1" and Firstname = "A" and lastname="te"
            Expected to display message "Please ensure the information"
            2) Membernumber = "1" and Firstname = "A" and lastname="ok"
            3) When clicked continue
            Expected: it is successful
        """.trimIndent()
        val scenarios = RefactorScenarioPromptParser.parse(hint)
        assertTrue(scenarios.size >= 2)
        val successCase = scenarios.last { it.expectSuccessAfterContinue }
        assertNull(successCase.expectedSuccessUiText)
    }
}