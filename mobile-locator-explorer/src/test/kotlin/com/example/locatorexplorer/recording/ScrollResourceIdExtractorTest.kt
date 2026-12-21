package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollResourceIdExtractorTest {

    @Test
    fun shortId_fromAppiumById() {
        val id = ScrollResourceIdExtractor.shortIdFromSnippet("""AppiumBy.id("com.app:id/check_in_date")""")
        assertEquals("check_in_date", id)
    }

    @Test
    fun shortId_fromConfigResourceId() {
        val id = ScrollResourceIdExtractor.shortIdFromSnippet(
            """AppiumBy.id(Config.resourceId("first_name_text_input"))""",
        )
        assertEquals("first_name_text_input", id)
    }

    @Test
    fun shortId_fromElementResourceId() {
        val el = elementWithResourceId("calendar_day")
        assertEquals(
            "calendar_day",
            ScrollResourceIdExtractor.shortIdFromElement(el, emptyList()),
        )
    }

    private fun elementWithResourceId(shortId: String) = UiElement(
        nodePath = "/View[0]",
        depth = 1,
        index = 0,
        resourceId = "com.foo:id/$shortId",
        text = "",
        contentDesc = "",
        hint = "",
        className = "android.view.View",
        packageName = "com.foo",
        bounds = Bounds(0, 0, 10, 10),
        clickable = false,
        enabled = true,
        focusable = false,
        scrollable = false,
        checked = false,
        checkable = false,
        focused = false,
        selected = false,
        password = false,
        longClickable = false,
    )
}