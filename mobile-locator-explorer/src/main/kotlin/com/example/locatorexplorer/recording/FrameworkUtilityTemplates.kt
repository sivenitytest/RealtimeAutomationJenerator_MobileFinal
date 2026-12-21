package com.example.locatorexplorer.recording

/** Default WaitUtils / ScrollUtils sources for [com.example.locatorexplorer.project.FrameworkUtilsScaffolder]. */
object FrameworkUtilityTemplates {

    fun waitUtils(packageName: String): String = """
package $packageName

import org.openqa.selenium.By
import org.openqa.selenium.WebDriver
import org.openqa.selenium.WebElement
import org.openqa.selenium.support.ui.ExpectedConditions
import org.openqa.selenium.support.ui.WebDriverWait
import java.time.Duration

object WaitUtils {

    const val DEFAULT_TIMEOUT_SECONDS = 25L
    const val SHORT_TIMEOUT_SECONDS = 10L

    fun wait(driver: WebDriver, timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS): WebDriverWait =
        WebDriverWait(driver, Duration.ofSeconds(timeoutSeconds))

    fun visible(driver: WebDriver, locator: By, timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS): WebElement =
        wait(driver, timeoutSeconds).until(ExpectedConditions.visibilityOfElementLocated(locator))

    fun clickable(driver: WebDriver, locator: By, timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS): WebElement =
        wait(driver, timeoutSeconds).until(ExpectedConditions.elementToBeClickable(locator))

    fun invisible(driver: WebDriver, locator: By, timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS): Boolean =
        wait(driver, timeoutSeconds).until(ExpectedConditions.invisibilityOfElementLocated(locator))

    fun optionalVisible(driver: WebDriver, locator: By, timeoutSeconds: Long = SHORT_TIMEOUT_SECONDS): WebElement? =
        runCatching { visible(driver, locator, timeoutSeconds) }.getOrNull()

    fun anyVisible(
        driver: WebDriver,
        locators: List<By>,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS,
    ): WebElement =
        wait(driver, timeoutSeconds).until { d ->
            locators.firstOrNullOfOrNull { locator ->
                runCatching { d.findElement(locator) }.getOrNull()?.takeIf { it.isDisplayed }
            }
        }
}
""".trimIndent().replace("firstOrNullOfOrNull", "firstNotNullOfOrNull") + "\n"

    fun scrollUtils(packageName: String): String = """
package $packageName

import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement

object ScrollUtils {

    private const val DEFAULT_MAX_SCROLL_ATTEMPTS = 20

    private fun locatorFor(resourceId: String): By =
        AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"${dollar}resourceId\")")

    fun isResourceIdOnScreen(driver: AndroidDriver, resourceId: String): Boolean {
        val element = WaitUtils.optionalVisible(driver, locatorFor(resourceId), timeoutSeconds = 2)
        return element?.isDisplayed == true
    }

    fun scrollToResourceIdIfNeeded(driver: AndroidDriver, resourceId: String) {
        if (isResourceIdOnScreen(driver, resourceId)) return
        runCatching {
            driver.findElement(
                AppiumBy.androidUIAutomator(
                    "new UiScrollable(new UiSelector().scrollable(true)).scrollIntoView(new UiSelector().resourceId(\"${dollar}resourceId\"));"
                )
            )
        }
    }

    fun scrollDownUntilVisible(
        driver: AndroidDriver,
        locator: By,
        maxAttempts: Int = DEFAULT_MAX_SCROLL_ATTEMPTS,
    ): WebElement = scrollUntilVisible(driver, locator, fingerDirection = "up", maxAttempts = maxAttempts)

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
""".trimIndent().replace(dollar, "\$") + "\n"

    private const val dollar = "DOLLAR_SIGN"
}