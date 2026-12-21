package com.example.locatorexplorer.capture

import com.example.locatorexplorer.device.AdbScreenCapture
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.OutputType
import org.slf4j.LoggerFactory
import java.time.Instant

data class ScreenCapture(
    val pageSourceXml: String,
    val capturedAt: Instant,
    val screenshotPng: ByteArray? = null,
    val screenshotSource: ScreenshotSource = ScreenshotSource.NONE,
    val currentPackage: String? = null,
    val currentActivity: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ScreenCapture
        return pageSourceXml == other.pageSourceXml && capturedAt == other.capturedAt
    }

    override fun hashCode(): Int = pageSourceXml.hashCode()
}

enum class ScreenshotSource {
    NONE,
    APPIUM,
    ADB,
}

class ScreenCaptureService {
    private val log = LoggerFactory.getLogger(ScreenCaptureService::class.java)

    fun capture(driver: AndroidDriver, deviceUdid: String, includeScreenshot: Boolean = false): ScreenCapture {
        val xml = driver.pageSource
        var screenshot: ByteArray? = null
        var source = ScreenshotSource.NONE

        if (includeScreenshot) {
            screenshot = runCatching { driver.getScreenshotAs(OutputType.BYTES) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
            if (screenshot != null) {
                source = ScreenshotSource.APPIUM
            } else {
                log.info("Appium screenshot empty — trying adb screencap on {}", deviceUdid)
                screenshot = AdbScreenCapture.capturePng(deviceUdid)
                if (screenshot != null) {
                    source = ScreenshotSource.ADB
                }
            }
        }

        val pkg = runCatching { driver.currentPackage }.getOrNull()
        val activity = runCatching { driver.currentActivity() }.getOrNull()
        return ScreenCapture(
            pageSourceXml = xml,
            capturedAt = Instant.now(),
            screenshotPng = screenshot,
            screenshotSource = source,
            currentPackage = pkg,
            currentActivity = activity,
        )
    }
}
