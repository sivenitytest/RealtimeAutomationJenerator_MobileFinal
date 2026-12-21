package com.example.locatorexplorer.locators

import io.appium.java_client.AppiumBy
import org.openqa.selenium.By

/** Parses locator strings produced by [LocatorGenerator] into live Selenium [By] instances. */
object LocatorSnippetParser {

    fun parse(snippet: String): By? {
        val expr = snippet.substringBefore("//").trim()
        if (expr.isBlank()) return null

        Regex("""AppiumBy\.id\("((?:\\.|[^"\\])*)"\)""").find(expr)?.let {
            return AppiumBy.id(unescape(it.groupValues[1]))
        }
        Regex("""AppiumBy\.accessibilityId\("((?:\\.|[^"\\])*)"\)""").find(expr)?.let {
            return AppiumBy.accessibilityId(unescape(it.groupValues[1]))
        }
        Regex("""AppiumBy\.androidUIAutomator\("((?:\\.|[^"\\])*)"\)""").find(expr)?.let {
            return AppiumBy.androidUIAutomator(unescape(it.groupValues[1]))
        }
        Regex("""By\.xpath\("((?:\\.|[^"\\])*)"\)""").find(expr)?.let {
            return By.xpath(unescape(it.groupValues[1]))
        }
        return null
    }

    private fun unescape(value: String): String = value
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}