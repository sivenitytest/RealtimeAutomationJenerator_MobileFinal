package com.example.locatorexplorer.locators

import io.appium.java_client.AppiumBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorSnippetParserTest {

    @Test
    fun parsesIdWithComment() {
        val by = LocatorSnippetParser.parse("""AppiumBy.id("com.foo:id/sign_on") // unique""")
        assertTrue(by is AppiumBy)
        assertEquals("com.foo:id/sign_on", by.toString().substringAfter("id: "))
    }

    @Test
    fun parsesAndroidUiAutomator() {
        val by = LocatorSnippetParser.parse(
            """AppiumBy.androidUIAutomator("new UiSelector().text(\"Sign On\")")""",
        )
        assertTrue(by is AppiumBy)
    }
}