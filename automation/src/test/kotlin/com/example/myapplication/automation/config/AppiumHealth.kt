package com.example.myapplication.automation.config

import org.slf4j.LoggerFactory
import java.net.HttpURLConnection
import java.net.URI

object AppiumHealth {

    private val log = LoggerFactory.getLogger(AppiumHealth::class.java)
    /**
     * Appium 2 exposes GET /status when the server is up.
     */
    fun assertServerReachable(appiumUrl: String) {
        val base = appiumUrl.trimEnd('/')
        val statusUrl = "$base/status"
        try {
            val conn = URI(statusUrl).toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = 3_000
            conn.readTimeout = 3_000
            conn.requestMethod = "GET"
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) {
                throw IllegalStateException(
                    "Appium at $appiumUrl returned HTTP $code. Is Appium 2 running?"
                )
            }
            log.info("Appium reachable at {} (HTTP {})", appiumUrl, code)
        } catch (e: Exception) {
            throw IllegalStateException(
                """
                Cannot connect to Appium at $appiumUrl (${e.javaClass.simpleName}: ${e.message}).

                Before running tests:
                1. Start an emulator or connect a device (adb devices).
                2. Install the app: Run from Android Studio or `./gradlew :app:installDebug`
                3. Start Appium 2 in a separate terminal:
                     appium
                   (default port 4723 — must match appium.url in config.properties)
                4. Re-run: ./gradlew :automation:test --tests "*AppSmokeTest*"
                """.trimIndent(),
                e
            )
        }
    }
}
