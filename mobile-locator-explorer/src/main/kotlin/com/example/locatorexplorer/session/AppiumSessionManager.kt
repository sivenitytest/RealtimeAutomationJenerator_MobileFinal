package com.example.locatorexplorer.session

import com.example.locatorexplorer.config.AppiumHealth
import com.example.locatorexplorer.config.SessionSettings
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.android.options.UiAutomator2Options
import org.slf4j.LoggerFactory
import java.net.URI
import java.time.Duration

class AppiumSessionManager {
    private val log = LoggerFactory.getLogger(AppiumSessionManager::class.java)

    private var driver: AndroidDriver? = null
    private var activeSettings: SessionSettings? = null

    val isConnected: Boolean
        get() = driver != null

    fun sessionId(): String? = driver?.sessionId?.toString()

    fun connectedSettings(): SessionSettings? = activeSettings

    @Synchronized
    fun connect(settings: SessionSettings): AndroidDriver {
        if (driver != null) {
            error("Already connected — Disconnect before changing device or package")
        }
        require(settings.udid.isNotBlank()) { "Device udid is required" }

        val appiumUrlString = settings.appiumUrl.ifBlank { "http://127.0.0.1:4723" }
        AppiumHealth.assertServerReachable(appiumUrlString)
        val appiumUrl = URI(appiumUrlString).toURL()

        val options = UiAutomator2Options()
            .setPlatformName("Android")
            .setAutomationName("UiAutomator2")
            .setUdid(settings.udid)
            .setDeviceName(settings.deviceName.ifBlank { "Android" })
            .setNoReset(true)
            .setNewCommandTimeout(Duration.ofSeconds(300))
        options.setCapability("appium:dontStopAppOnReset", true)

        if (settings.appPackage.isNotBlank()) {
            options.setAppPackage(settings.appPackage)
        }
        if (!settings.attachOnly && settings.appActivity.isNotBlank()) {
            options.setAppActivity(settings.appActivity)
        }

        log.info(
            "Creating Appium session: udid={} package={} appium={}",
            settings.udid,
            settings.appPackage,
            appiumUrlString,
        )

        driver = AndroidDriver(appiumUrl, options)
        activeSettings = settings
        log.info("Appium session ready: sessionId={} udid={}", driver!!.sessionId, settings.udid)
        return driver!!
    }

    @Synchronized
    fun withDriver(block: (AndroidDriver) -> Unit) {
        val d = driver ?: error("Not connected — call Connect first")
        block(d)
    }

    @Synchronized
    fun <T> withDriverResult(block: (AndroidDriver) -> T): T {
        val d = driver ?: error("Not connected — call Connect first")
        return block(d)
    }

    @Synchronized
    fun disconnect() {
        driver?.let {
            log.info("Quitting Appium session")
            runCatching { it.quit() }
        }
        driver = null
        activeSettings = null
    }

    @Synchronized
    fun healthCheck(): Boolean {
        val d = driver ?: return false
        return runCatching {
            d.currentPackage
            true
        }.getOrDefault(false)
    }
}
