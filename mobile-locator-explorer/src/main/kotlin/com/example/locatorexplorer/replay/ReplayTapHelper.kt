package com.example.locatorexplorer.replay

import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.WebElement

internal object ReplayTapHelper {

    fun tapAtCenter(driver: AndroidDriver, element: WebElement) {
        val rect = element.rect
        @Suppress("UNCHECKED_CAST")
        driver.executeScript(
            "mobile: clickGesture",
            mapOf(
                "x" to rect.x + rect.width / 2,
                "y" to rect.y + rect.height / 2,
            ) as Map<String, Any>,
        )
    }

    fun tap(driver: AndroidDriver, element: WebElement) {
        runCatching { element.click() }.onFailure { tapAtCenter(driver, element) }
    }
}