package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.LocatorStrategy
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorSelectionResolverTest {

    private fun element(vararg locators: LocatorCandidate) = UiElement(
        nodePath = "0",
        depth = 1,
        index = 0,
        resourceId = "com.app:id/booking",
        text = "Book",
        contentDesc = "Book",
        className = "android.widget.TextView",
        packageName = "com.app",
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
        suggestedLocators = locators.toList(),
    )

    @Test
    fun empty_picks_best() {
        val id = LocatorCandidate(LocatorStrategy.ID, """AppiumBy.id("a")""", true, 1)
        val xpath = LocatorCandidate(LocatorStrategy.XPATH, """By.xpath("//a")""", true, 5)
        val resolved = LocatorSelectionResolver.resolve(element(id, xpath), emptyList())!!
        assertEquals("""AppiumBy.id("a")""", resolved.primarySnippet)
        assertTrue(resolved.fallbackSnippets.isEmpty())
    }

    @Test
    fun multiple_user_order_is_primary_and_fallbacks() {
        val id = LocatorCandidate(LocatorStrategy.ID, """AppiumBy.id("a")""", true, 1)
        val acc = LocatorCandidate(LocatorStrategy.ACCESSIBILITY_ID, """AppiumBy.accessibilityId("Book")""", true, 2)
        val resolved = LocatorSelectionResolver.resolve(element(id, acc), listOf(acc, id))!!
        assertEquals("""AppiumBy.accessibilityId("Book")""", resolved.primarySnippet)
        assertEquals(listOf("""AppiumBy.id("a")"""), resolved.fallbackSnippets)
    }
}