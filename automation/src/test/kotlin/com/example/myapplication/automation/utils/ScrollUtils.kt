package com.example.myapplication.automation.utils

import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement

object ScrollUtils {

    private const val DEFAULT_MAX_SCROLL_ATTEMPTS = 20

    private fun locatorFor(resourceId: String): By =
        AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$resourceId")""")

    fun isResourceIdOnScreen(driver: AndroidDriver, resourceId: String): Boolean {
        val element = WaitUtils.optionalVisible(driver, locatorFor(resourceId), timeoutSeconds = 2)
        return element?.isDisplayed == true
    }

    /** Scroll only when [resourceId] is not already visible (avoids overscrolling past top fields). */
    fun scrollToResourceIdIfNeeded(driver: AndroidDriver, resourceId: String) {
        if (isResourceIdOnScreen(driver, resourceId)) return
        runCatching {
            driver.findElement(
                AppiumBy.androidUIAutomator(
                    """new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().resourceId("$resourceId"));"""
                )
            )
        }
    }

    /** Swipe up on screen until [locator] is visible (reveals content below). */
    fun scrollDownUntilVisible(
        driver: AndroidDriver,
        locator: By,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement = scrollUntilVisible(driver, locator, fingerDirection = "up", maxAttempts = maxAttempts)

    /** Swipe down on screen until [locator] is visible (reveals content above). */
    fun scrollUpUntilVisible(
        driver: AndroidDriver,
        locator: By,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement = scrollUntilVisible(driver, locator, fingerDirection = "down", maxAttempts = maxAttempts)

    fun swipeUpUntilVisible(
        driver: AndroidDriver,
        locator: By,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement = scrollDownUntilVisible(driver, locator, maxAttempts)

    fun swipeDownUntilVisible(
        driver: AndroidDriver,
        locator: By,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement = scrollUpUntilVisible(driver, locator, maxAttempts)

    private fun scrollUntilVisible(
        driver: AndroidDriver,
        locator: By,
        fingerDirection: String,
        maxAttempts: Int,
    ): WebElement {
        WaitUtils.optionalVisible(driver, locator, timeoutSeconds = 2)?.let { return it }
        val size = driver.manage().window().size
        val gesture = mapOf(
            "left" to 0,
            "top" to (size.height * 0.15).toInt(),
            "width" to size.width,
            "height" to (size.height * 0.7).toInt(),
            "direction" to fingerDirection,
            "percent" to 0.75,
        )
        repeat(maxAttempts) {
            WaitUtils.optionalVisible(driver, locator, timeoutSeconds = 1)?.let { return it }
            runCatching { driver.executeScript("mobile: scrollGesture", gesture) }
        }
        return WaitUtils.visible(driver, locator)
    }
}
