package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompoundActionPromptParserTest {

    @Test
    fun parses_click_clear_sendkeys_with_test_data() {
        val prompt =
            "apply Click, Clear and sendKeys ( testData.confirmationnumber ) actions"
        val parsed = CompoundActionPromptParser.parse(prompt, element = null)
        assertEquals(3, parsed.size)
        assertEquals(RecordedActionType.CLICK, parsed[0].action)
        assertEquals(RecordedActionType.CLEAR, parsed[1].action)
        assertEquals(RecordedActionType.SEND_KEYS, parsed[2].action)
        assertEquals("testData.confirmationnumber", parsed[2].textValue)
    }

    @Test
    fun single_action_returns_empty() {
        assertTrue(CompoundActionPromptParser.parse("click the field", null).isEmpty())
    }
}