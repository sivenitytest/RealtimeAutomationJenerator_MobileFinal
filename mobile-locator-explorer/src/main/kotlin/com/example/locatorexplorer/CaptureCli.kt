package com.example.locatorexplorer

import com.example.locatorexplorer.capture.ScreenCaptureService
import com.example.locatorexplorer.filter.ElementFilter
import com.example.locatorexplorer.filter.FilterCriteria
import com.example.locatorexplorer.locators.LocatorGenerator
import com.example.locatorexplorer.parse.PageSourceParser
import com.example.locatorexplorer.config.UserSettingsStore
import com.example.locatorexplorer.session.AppiumSessionManager

/**
 * Headless capture loop for quick verification:
 * ./gradlew :mobile-locator-explorer:captureCli
 */
fun main() {
    val session = AppiumSessionManager()
    val captureService = ScreenCaptureService()
    val parser = PageSourceParser()
    val locators = LocatorGenerator()

    try {
        session.connect(UserSettingsStore.loadOrClasspathDefaults())
        val settings = UserSettingsStore.loadOrClasspathDefaults()
        val capture = session.withDriverResult {
            captureService.capture(it, settings.udid, includeScreenshot = true)
        }
        val elements = locators.enrich(parser.parse(capture.pageSourceXml))
        val filtered = ElementFilter.apply(elements, FilterCriteria(clickableOnly = true))
        println("Captured ${elements.size} nodes (${filtered.size} clickable) at ${capture.capturedAt}")
        println("Package: ${capture.currentPackage}  Activity: ${capture.currentActivity}")
        filtered.take(25).forEach { el ->
            val best = el.bestLocator()?.snippet ?: "-"
            println("  ${el.displayLabel()} -> $best")
        }
    } finally {
        session.disconnect()
    }
}
