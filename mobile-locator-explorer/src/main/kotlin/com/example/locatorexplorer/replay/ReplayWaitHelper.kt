package com.example.locatorexplorer.replay

import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.StaleElementReferenceException
import org.openqa.selenium.TimeoutException
import org.openqa.selenium.WebElement
import org.openqa.selenium.support.ui.ExpectedConditions
import org.openqa.selenium.support.ui.FluentWait
import java.time.Duration

internal object ReplayWaitHelper {

    private const val POLL_MS = 250L

    fun waitVisible(driver: AndroidDriver, by: By, timeoutSeconds: Long): WebElement =
        pollUntil(driver, timeoutSeconds) {
            ExpectedConditions.visibilityOfElementLocated(by).apply(driver)
        }

    fun waitClickable(driver: AndroidDriver, by: By, timeoutSeconds: Long): WebElement =
        pollUntil(driver, timeoutSeconds) {
            ExpectedConditions.elementToBeClickable(by).apply(driver)
        }

    private fun pollUntil(
        driver: AndroidDriver,
        timeoutSeconds: Long,
        condition: () -> WebElement?,
    ): WebElement {
        val deadlineMs = System.currentTimeMillis() + timeoutSeconds.coerceAtLeast(1) * 1000
        while (System.currentTimeMillis() < deadlineMs) {
            ReplayCancellation.current()?.throwIfCancelled()
            runCatching { condition() }.getOrNull()?.let { return it }
            try {
                Thread.sleep(POLL_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ReplayCancelledException()
            }
        }
        ReplayCancellation.current()?.throwIfCancelled()
        condition()?.let { return it }
        throw TimeoutException("Timed out waiting for element")
    }

    fun waitOptionalVisible(driver: AndroidDriver, by: By, timeoutSeconds: Long): WebElement? =
        runCatching { waitVisible(driver, by, timeoutSeconds) }.getOrNull()

    private fun fluentWait(driver: AndroidDriver, timeoutSeconds: Long): FluentWait<AndroidDriver> =
        FluentWait(driver)
            .withTimeout(Duration.ofSeconds(timeoutSeconds.coerceAtLeast(1)))
            .pollingEvery(Duration.ofMillis(250))
            .ignoring(StaleElementReferenceException::class.java)
}