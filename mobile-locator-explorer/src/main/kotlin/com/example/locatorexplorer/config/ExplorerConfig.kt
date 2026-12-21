package com.example.locatorexplorer.config

import java.util.Properties

object ExplorerConfig {
    private val properties: Properties = Properties().apply {
        val stream = ExplorerConfig::class.java.classLoader.getResourceAsStream("config.properties")
            ?: error("config.properties not found on classpath")
        stream.use { load(it) }
    }

    fun get(key: String, default: String = ""): String {
        val propKey = key.replace('.', '_')
        System.getProperty(key)?.takeIf { it.isNotBlank() }?.let { return it }
        System.getProperty(propKey)?.takeIf { it.isNotBlank() }?.let { return it }
        return properties.getProperty(key, default)
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        get(key, default.toString()).equals("true", ignoreCase = true)

    fun appiumUrl(): String = get("appium.url", "http://127.0.0.1:4723")

    fun udid(): String = get("device.udid", "emulator-5554")

    fun appPackage(): String = get("app.package")

    fun appActivity(): String = get("app.activity")

    fun attachOnly(): Boolean = getBoolean("session.attach.only", true)
}
