package com.example.myapplication.automation.data

import java.util.Properties

/**
 * Join flow test data from [join-test-data.properties], with optional JVM overrides (-Djoin.*).
 */
object JoinTestData {

    private val joinProperties = Properties().apply {
        val stream =
            JoinTestData::class.java.classLoader.getResourceAsStream("join-test-data.properties")
        requireNotNull(stream) { "join-test-data.properties not found on classpath" }
        stream.use { load(it) }
    }

    fun firstName(): String = joinProperty("join.firstName")

    fun lastName(): String = joinProperty("join.lastName")

    fun password(): String = joinProperty("join.password")

    fun email(): String = joinProperty("join.email")

    fun country(): String = joinProperty("join.country")

    fun zipCode(): String = joinProperty("join.zipCode")

    fun phone(): String = joinProperty("join.phone")

    fun homeSignedInResourceId(): String =
        joinProperty("home.signedIn.resourceId", "marriott_bottom_navigation_view")

    /** Join/home keys: file first; override only via -Djoin.firstName / -Djoin_firstName etc. */
    private fun joinProperty(key: String, default: String = ""): String {
        systemProperty(key)?.let { return it }
        return joinProperties.getProperty(key, default)?.trim().orEmpty().ifBlank { default }
    }

    private fun systemProperty(key: String): String? {
        val underscoreKey = key.replace('.', '_')
        return System.getProperty(key)?.takeIf { it.isNotBlank() }
            ?: System.getProperty(underscoreKey)?.takeIf { it.isNotBlank() }
    }

// latest changes for welcome confetti
    fun welcomeCelebrationResourceId(): String =
        joinProperty("home.welcome.resourceId", "welcome_iv")
}
