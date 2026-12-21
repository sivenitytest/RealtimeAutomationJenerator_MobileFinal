package com.example.myapplication.automation.base

import com.example.myapplication.automation.config.AppiumHealth
import com.example.myapplication.automation.config.Config
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.android.options.UiAutomator2Options
import com.example.myapplication.automation.utils.AutomationLog
import org.slf4j.LoggerFactory
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import java.net.URI
import java.time.Duration

abstract class BaseTest {
    protected lateinit var driver: AndroidDriver

    private val log = LoggerFactory.getLogger(BaseTest::class.java)

    @BeforeMethod(alwaysRun = true)
    fun setup() {
        AutomationLog.step("Starting Appium session")
        val appiumUrlString = Config.get("appium.url", "http://127.0.0.1:4723")
        log.info(
            "Config: appium.url={} udid={} package={} activity={}",
            appiumUrlString,
            Config.get("device.udid"),
            Config.get("app.package"),
            Config.get("app.activity"),
        )
        AppiumHealth.assertServerReachable(appiumUrlString)
        val appiumUrl = URI(appiumUrlString).toURL()
        val options = UiAutomator2Options()
            .setPlatformName("Android")
            .setAutomationName("UiAutomator2")
            .setUdid(Config.get("device.udid", "emulator-5554"))
            .setDeviceName(Config.get("device.name", "Android"))
            .setAppPackage(Config.get("app.package"))
            .setAppActivity(Config.get("app.activity"))
            .setNoReset(true)
            .setNewCommandTimeout(Duration.ofSeconds(120))

        driver = AndroidDriver(appiumUrl, options)
        log.info("Appium session ready: sessionId={}", driver.sessionId)
    }

    @AfterMethod(alwaysRun = true)
    fun teardown() {
        if (::driver.isInitialized) {
            log.info("Quitting Appium session")
            runCatching { driver.quit() }
        }
    }
}
