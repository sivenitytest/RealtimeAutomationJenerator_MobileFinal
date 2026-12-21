package com.example.locatorexplorer.config

import org.slf4j.LoggerFactory
import java.net.HttpURLConnection
import java.net.URI

object AppiumHealth {
    private val log = LoggerFactory.getLogger(AppiumHealth::class.java)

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
                throw IllegalStateException("Appium at $appiumUrl returned HTTP $code")
            }
            log.info("Appium reachable at {} (HTTP {})", appiumUrl, code)
        } catch (e: Exception) {
            throw IllegalStateException(
                "Cannot connect to Appium at $appiumUrl (${e.message}). Start Appium 2 and check appium.url.",
                e,
            )
        }
    }

    fun isReachable(appiumUrl: String): Boolean =
        runCatching { assertServerReachable(appiumUrl); true }.getOrDefault(false)
}
