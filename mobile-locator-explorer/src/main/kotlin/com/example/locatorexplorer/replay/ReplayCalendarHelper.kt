package com.example.locatorexplorer.replay

import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.WebElement
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object ReplayCalendarHelper {

    fun tapCalendarDay(driver: AndroidDriver, dateLabel: String, timeoutSeconds: Long = 15) {
        val needles = dateSearchNeedles(dateLabel)
        var lastError: Throwable? = null
        for (needle in needles) {
            ReplayCancellation.current()?.throwIfCancelled()
            runCatching {
                val el = findClickableDay(driver, needle, timeoutSeconds)
                el.click()
                return
            }.onFailure { lastError = it }
        }
        error(
            "Calendar day not found for '$dateLabel' (tried labels: ${needles.joinToString()}). " +
                (lastError?.message?.let { "Last: $it" } ?: ""),
        )
    }

    internal fun dateSearchNeedles(dateLabel: String): List<String> {
        val label = dateLabel.trim()
        val out = linkedSetOf<String>()
        if (label.isNotBlank()) out += label
        runCatching {
            val patterns = listOf(
                DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT),
            )
            for (pattern in patterns) {
                runCatching {
                    val ld = LocalDate.parse(label, pattern)
                    out += DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).format(ld)
                    out += DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH).format(ld)
                    out += ld.dayOfMonth.toString()
                }
            }
        }
        return out.filter { it.isNotBlank() }.toList()
    }

    private fun findClickableDay(driver: AndroidDriver, needle: String, timeoutSeconds: Long): WebElement {
        val escaped = needle.replace("\\", "\\\\").replace("\"", "\\\"")
        val scripts = listOf(
            """new UiSelector().descriptionContains("$escaped").clickable(true)""",
            """new UiSelector().textContains("$escaped").clickable(true)""",
            """new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().descriptionContains("$escaped").clickable(true))""",
            """new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().textContains("$escaped").clickable(true))""",
        )
        var last: Throwable? = null
        for (script in scripts) {
            val by = AppiumBy.androidUIAutomator(script)
            runCatching {
                ReplayWaitHelper.waitOptionalVisible(driver, by, 3)?.let { return it }
                return ReplayScrollHelper.scrollDownUntilVisible(driver, by)
            }.onFailure { last = it }
            runCatching {
                return ReplayWaitHelper.waitClickable(driver, by, timeoutSeconds)
            }.onFailure { last = it }
        }
        throw last ?: IllegalStateException("No matching day for '$needle'")
    }
}