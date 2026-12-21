package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionPromptInterpreterTest {

    @Test
    fun interpret_clickSynonyms() {
        val el = fieldElement("first_name_input")
        val r = ActionPromptInterpreter.interpret("Tap this button", el)!!
        assertEquals(RecordedActionType.CLICK, r.action)
    }

    @Test
    fun interpret_enterText() {
        val el = fieldElement("first_name_input")
        val r = ActionPromptInterpreter.interpret("Enter \"Jane\" in first name", el)!!
        assertEquals(RecordedActionType.SEND_KEYS, r.action)
        assertEquals("Jane", r.textValue)
    }

    @Test
    fun interpret_assertContains() {
        val el = fieldElement("title")
        val r = ActionPromptInterpreter.interpret("Assert text contains Welcome", el)!!
        assertEquals(RecordedActionType.ASSERT_TEXT_CONTAINS, r.action)
        assertEquals("Welcome", r.expectedValue)
    }

    @Test
    fun interpret_findByTextAndTap() {
        val r = ActionPromptInterpreter.interpret(
            """Find for the button with text "Search" and tap on it""",
            null,
        )!!
        assertEquals(RecordedActionType.CLICK, r.action)
        assertEquals("Search", r.findElementByText)
    }

    private fun fieldElement(id: String) = UiElement(
        nodePath = "/EditText[0]",
        depth = 1,
        index = 0,
        resourceId = "com.foo:id/$id",
        text = "",
        contentDesc = "",
        hint = "First Name",
        className = "android.widget.EditText",
        packageName = "com.foo",
        bounds = Bounds(0, 0, 10, 10),
        clickable = true,
        enabled = true,
        focusable = true,
        scrollable = false,
        checked = false,
        checkable = false,
        focused = false,
        selected = false,
        password = false,
        longClickable = false,
    )
}