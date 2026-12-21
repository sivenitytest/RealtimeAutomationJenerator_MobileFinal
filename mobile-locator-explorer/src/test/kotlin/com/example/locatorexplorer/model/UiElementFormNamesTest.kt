package com.example.locatorexplorer.model

import org.junit.Assert.assertEquals
import org.junit.Test

class UiElementFormNamesTest {

    @Test
    fun formFieldName_from_resource_id() {
        val el = sample(resourceId = "com.foo:id/first_name_input", hint = "")
        assertEquals("FirstName", el.formFieldName())
    }

    @Test
    fun formFieldName_prefers_hint_when_no_id() {
        val el = sample(resourceId = "", hint = "Last name")
        assertEquals("LastName", el.formFieldName())
    }

    private fun sample(resourceId: String, hint: String) = UiElement(
        nodePath = "/0",
        depth = 0,
        index = 0,
        resourceId = resourceId,
        text = "",
        contentDesc = "",
        hint = hint,
        className = "android.widget.EditText",
        packageName = "com.foo",
        bounds = null,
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