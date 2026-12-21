package com.example.myapplication.automation.utils

import org.openqa.selenium.By
import org.openqa.selenium.WebDriver
import org.openqa.selenium.WebElement
import org.openqa.selenium.support.ui.ExpectedConditions
import org.openqa.selenium.support.ui.WebDriverWait
import java.time.Duration

object WaitUtils {

    const val DEFAULT_TIMEOUT_SECONDS = 25L
    const val SHORT_TIMEOUT_SECONDS = 5L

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

    /** Returns the first displayed element matching any of [locators], or throws on timeout. */
    fun anyVisible(
        driver: WebDriver,
        locators: List<By>,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS,
    ): WebElement =
        wait(driver, timeoutSeconds).until { d ->
            locators.firstNotNullOfOrNull { locator ->
                runCatching { d.findElement(locator) }.getOrNull()?.takeIf { it.isDisplayed }
            }
        }
}
