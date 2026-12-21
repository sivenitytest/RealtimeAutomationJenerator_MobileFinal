package com.example.myapplication.automation.utils

import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.WebElement

object TapUtils {

    fun tap(driver: AndroidDriver, element: WebElement) {
        runCatching { element.click() }.onFailure { tapAtCenter(driver, element) }
    }

    fun tapAtCenter(driver: AndroidDriver, element: WebElement) {
        val rect = element.rect
        driver.executeScript(
            "mobile: clickGesture",
            mapOf(
                "x" to rect.x + rect.width / 2,
                "y" to rect.y + rect.height / 2,
            ),
        )
    }
}
