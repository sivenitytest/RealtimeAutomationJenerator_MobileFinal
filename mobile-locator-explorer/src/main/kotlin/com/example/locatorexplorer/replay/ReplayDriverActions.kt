package com.example.locatorexplorer.replay

import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.android.nativekey.AndroidKey
import io.appium.java_client.android.nativekey.KeyEvent

internal object ReplayDriverActions {

    fun hideKeyboard(driver: AndroidDriver) {
        runCatching {
            if (driver.isKeyboardShown) {
                driver.hideKeyboard()
            }
        }
        runCatching {
            @Suppress("UNCHECKED_CAST")
            driver.executeScript("mobile: hideKeyboard", emptyMap<String, Any>())
        }
    }

    fun pressBack(driver: AndroidDriver) {
        driver.pressKey(KeyEvent(AndroidKey.BACK))
    }

    fun navigateBack(driver: AndroidDriver) {
        driver.navigate().back()
    }
}