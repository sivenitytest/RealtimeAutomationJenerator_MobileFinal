package com.example.myapplication.automation.config

import java.util.Properties

object Config {
    private val properties: Properties = Properties().apply {
        val stream = Config::class.java.classLoader.getResourceAsStream("config.properties")
            ?: error("config.properties not found on classpath")
        stream.use { load(it) }
    }

    fun get(key: String, default: String = ""): String {
        val propKey = key.replace('.', '_')
        System.getProperty(key)?.takeIf { it.isNotBlank() }?.let { return it }
        System.getProperty(propKey)?.takeIf { it.isNotBlank() }?.let { return it }
        return properties.getProperty(key, default)
    }

    /** Full Android resource id, e.g. com.marriott.mrt_tst:id/home_signed_out_secondary_button */
    fun resourceId(simpleName: String): String {
        if (simpleName.contains(":id/")) {
            return simpleName
        }
        val prefix = get("app.id.prefix").ifBlank { get("app.package") }
        require(prefix.isNotBlank()) { "Set app.id.prefix or app.package in config.properties" }
        return "$prefix:id/$simpleName"
    }
}
