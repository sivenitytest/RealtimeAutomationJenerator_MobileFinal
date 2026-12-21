package com.example.locatorexplorer.device

import io.appium.java_client.android.AndroidDriver
import org.slf4j.LoggerFactory

/** Tap / swipe at hierarchy (device) pixel coordinates from the screenshot mapper. */
object AppiumCoordinateActions {

    private val log = LoggerFactory.getLogger(AppiumCoordinateActions::class.java)

    data class Gesture(
        val kind: Kind,
        val startX: Int,
        val startY: Int,
        val endX: Int,
        val endY: Int,
    ) {
        enum class Kind { TAP, SWIPE }
    }

    fun tapAt(driver: AndroidDriver, x: Int, y: Int) {
        log.info("Coordinate tap at ({}, {})", x, y)
        @Suppress("UNCHECKED_CAST")
        driver.executeScript(
            "mobile: clickGesture",
            mapOf("x" to x, "y" to y) as Map<String, Any>,
        )
    }

    /**
     * Coordinate drag/swipe — UiAutomator2 [mobile: swipeGesture] expects direction+percent;
     * use [mobile: dragGesture] for explicit start/end points (Appium Inspector–style).
     */
    fun swipe(driver: AndroidDriver, startX: Int, startY: Int, endX: Int, endY: Int, speedPxPerSec: Int? = null) {
        log.info("Coordinate drag ({},{}) → ({},{})", startX, startY, endX, endY)
        val args = linkedMapOf<String, Any>(
            "startX" to startX,
            "startY" to startY,
            "endX" to endX,
            "endY" to endY,
        )
        speedPxPerSec?.takeIf { it > 0 }?.let { args["speed"] = it }
        @Suppress("UNCHECKED_CAST")
        driver.executeScript("mobile: dragGesture", args as Map<String, Any>)
    }

    fun perform(driver: AndroidDriver, gesture: Gesture) {
        when (gesture.kind) {
            Gesture.Kind.TAP -> tapAt(driver, gesture.startX, gesture.startY)
            Gesture.Kind.SWIPE -> swipe(
                driver,
                gesture.startX,
                gesture.startY,
                gesture.endX,
                gesture.endY,
            )
        }
    }
}