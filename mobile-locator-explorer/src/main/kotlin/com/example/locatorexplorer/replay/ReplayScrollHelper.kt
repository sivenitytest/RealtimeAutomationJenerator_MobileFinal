package com.example.locatorexplorer.replay

import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement

internal object ReplayScrollHelper {

    private const val DEFAULT_MAX_SCROLL_ATTEMPTS = 20

    fun scrollDownUntilVisible(driver: AndroidDriver, locator: By): WebElement =
        scrollUntilVisible(driver, locator, fingerDirection = "up")

    fun scrollUpUntilVisible(driver: AndroidDriver, locator: By): WebElement =
        scrollUntilVisible(driver, locator, fingerDirection = "down")

    fun scrollToResourceIdIfNeeded(driver: AndroidDriver, resourceId: String) {
        val simple = resourceId.substringAfter(":id/", resourceId)
        if (isResourceIdOnScreen(driver, simple)) return
        runCatching {
            driver.findElement(
                AppiumBy.androidUIAutomator(
                    """new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().resourceId("$simple"));""",
                ),
            )
        }
        if (!resourceId.contains(":id/")) {
            runCatching {
                driver.findElement(
                    AppiumBy.androidUIAutomator(
                        """new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().resourceId("$resourceId"));""",
                    ),
                )
            }
        }
    }

    private fun isResourceIdOnScreen(driver: AndroidDriver, resourceId: String): Boolean {
        val element = ReplayWaitHelper.waitOptionalVisible(driver, locatorFor(resourceId), 2)
        return element?.isDisplayed == true
    }

    private fun locatorFor(resourceId: String): By =
        AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$resourceId")""")

    private fun scrollUntilVisible(
        driver: AndroidDriver,
        locator: By,
        fingerDirection: String,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement {
        ReplayWaitHelper.waitOptionalVisible(driver, locator, 2)?.let { return it }
        val size = driver.manage().window().size
        @Suppress("UNCHECKED_CAST")
        val gesture = mapOf(
            "left" to 0,
            "top" to (size.height * 0.15).toInt(),
            "width" to size.width,
            "height" to (size.height * 0.7).toInt(),
            "direction" to fingerDirection,
            "percent" to 0.75,
        ) as Map<String, Any>
        repeat(maxAttempts) {
            ReplayCancellation.current()?.throwIfCancelled()
            ReplayWaitHelper.waitOptionalVisible(driver, locator, 1)?.let { return it }
            runCatching { driver.executeScript("mobile: scrollGesture", gesture) }
        }
        return ReplayWaitHelper.waitVisible(driver, locator, 15)
    }
}