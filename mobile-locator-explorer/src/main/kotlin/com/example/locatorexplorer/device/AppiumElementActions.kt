package com.example.locatorexplorer.device

import com.example.locatorexplorer.locators.LocatorSnippetParser
import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.UiElement
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.Rectangle
import org.openqa.selenium.WebElement
import org.slf4j.LoggerFactory

object AppiumElementActions {

    private val log = LoggerFactory.getLogger(AppiumElementActions::class.java)

    data class TapResult(
        val method: String,
    )

    /**
     * Taps [element] on the live device using picker locators, best locator, then bounds center.
     */
    fun tap(driver: AndroidDriver, element: UiElement, locators: List<LocatorCandidate>): TapResult {
        val ordered = locators.ifEmpty {
            element.suggestedLocators.take(3).ifEmpty {
                listOfNotNull(element.bestLocator())
            }
        }
        for (candidate in ordered) {
            val by = LocatorSnippetParser.parse(candidate.snippet) ?: continue
            val matches = runCatching { driver.findElements(by) }.getOrElse { emptyList() }
                .filter { runCatching { it.isDisplayed }.getOrDefault(false) }
            if (matches.isEmpty()) continue
            val target = pickBestMatch(matches, element.bounds)
            runCatching {
                target.click()
                log.info("Tapped via locator {} ({})", candidate.strategy, candidate.snippet.take(80))
                return TapResult("locator:${candidate.strategy}")
            }.onFailure { e ->
                log.warn("Click failed for {}, trying next", candidate.snippet.take(60), e)
            }
        }

        val bounds = element.bounds
            ?: error("Could not tap element — no locator matched on device and bounds are missing.")
        tapAtBoundsCenter(driver, bounds)
        return TapResult("coordinates")
    }

    private fun tapAtBoundsCenter(driver: AndroidDriver, bounds: Bounds) {
        val x = (bounds.left + bounds.right) / 2
        val y = (bounds.top + bounds.bottom) / 2
        log.info("Tapping coordinates ({}, {})", x, y)
        @Suppress("UNCHECKED_CAST")
        driver.executeScript(
            "mobile: clickGesture",
            mapOf("x" to x, "y" to y) as Map<String, Any>,
        )
    }

    private fun pickBestMatch(matches: List<WebElement>, captureBounds: Bounds?): WebElement {
        if (matches.size == 1) return matches.first()
        if (captureBounds == null) return matches.first()
        val cx = (captureBounds.left + captureBounds.right) / 2
        val cy = (captureBounds.top + captureBounds.bottom) / 2
        return matches.minByOrNull { el ->
            val rect = runCatching { el.rect }.getOrNull() ?: return@minByOrNull Int.MAX_VALUE
            centerDistance(cx, cy, rect)
        } ?: matches.first()
    }

    private fun centerDistance(cx: Int, cy: Int, rect: Rectangle): Int {
        val ex = rect.x + rect.width / 2
        val ey = rect.y + rect.height / 2
        return kotlin.math.abs(cx - ex) + kotlin.math.abs(cy - ey)
    }
}