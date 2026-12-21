package com.example.locatorexplorer.config

import java.util.Properties

/** Named Appium session profiles (real device, emulator, etc.) in [UserSettingsStore]. */
object SessionProfileStore {

    private const val NAMES_KEY = "session.profiles"
    private const val ACTIVE_KEY = "session.profile.active"
    private const val DELIM = "\u001f"
    const val DEFAULT_PROFILE: String = "Default"

    fun profilePrefix(name: String): String = "session.profile.${name.trim()}."

    fun migrateLegacyProfilesIfNeeded(properties: Properties) {
        if (properties.containsKey(NAMES_KEY)) return
        val legacy = UserSettingsStore.fromPropertiesPublic(properties)
        properties.setProperty(NAMES_KEY, DEFAULT_PROFILE)
        setActive(properties, DEFAULT_PROFILE)
        writeProfile(properties, DEFAULT_PROFILE, legacy)
        syncLegacyFlatKeys(properties, legacy)
    }

    private fun readProfileNamesRaw(properties: Properties): List<String> {
        val raw = properties.getProperty(NAMES_KEY, "").trim()
        if (raw.isBlank()) return emptyList()
        return raw.split(DELIM).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    fun parseNames(properties: Properties): List<String> {
        migrateLegacyProfilesIfNeeded(properties)
        val names = readProfileNamesRaw(properties)
        return names.ifEmpty { listOf(DEFAULT_PROFILE) }
    }

    fun activeName(properties: Properties): String {
        migrateLegacyProfilesIfNeeded(properties)
        val active = properties.getProperty(ACTIVE_KEY, "").trim()
        val names = parseNames(properties)
        return active.takeIf { it in names } ?: names.first()
    }

    fun readProfile(properties: Properties, name: String): SessionSettings? {
        migrateLegacyProfilesIfNeeded(properties)
        val prefix = profilePrefix(name)
        val slice = Properties()
        var found = false
        for (key in properties.stringPropertyNames()) {
            if (key.startsWith(prefix)) {
                slice.setProperty(key.removePrefix(prefix), properties.getProperty(key))
                found = true
            }
        }
        if (!found && name == DEFAULT_PROFILE && properties.getProperty("appium.url") != null) {
            return UserSettingsStore.fromPropertiesPublic(properties)
        }
        if (!found) return null
        return UserSettingsStore.fromPropertiesPublic(slice)
    }

    fun writeProfile(properties: Properties, name: String, settings: SessionSettings) {
        val trimmed = name.trim().ifBlank { DEFAULT_PROFILE }
        val prefix = profilePrefix(trimmed)
        properties.stringPropertyNames()
            .filter { it.startsWith(prefix) }
            .toList()
            .forEach { properties.remove(it) }
        val sessionProps = UserSettingsStore.toPropertiesPublic(settings)
        for (key in sessionProps.stringPropertyNames()) {
            properties.setProperty(prefix + key, sessionProps.getProperty(key))
        }
        val names = readProfileNamesRaw(properties).toMutableList()
        if (trimmed !in names) {
            names.add(trimmed)
        }
        properties.setProperty(NAMES_KEY, names.joinToString(DELIM))
    }

    fun setActive(properties: Properties, name: String) {
        properties.setProperty(ACTIVE_KEY, name.trim().ifBlank { DEFAULT_PROFILE })
    }

    fun deleteProfile(properties: Properties, name: String): Boolean {
        migrateLegacyProfilesIfNeeded(properties)
        val trimmed = name.trim()
        val names = parseNames(properties).toMutableList()
        if (trimmed !in names || names.size <= 1) return false
        names.remove(trimmed)
        properties.setProperty(NAMES_KEY, names.joinToString(DELIM))
        val prefix = profilePrefix(trimmed)
        properties.stringPropertyNames()
            .filter { it.startsWith(prefix) }
            .toList()
            .forEach { properties.remove(it) }
        if (activeName(properties) == trimmed) {
            setActive(properties, names.first())
            readProfile(properties, names.first())?.let { syncLegacyFlatKeys(properties, it) }
        }
        return true
    }

    fun syncLegacyFlatKeys(properties: Properties, settings: SessionSettings) {
        val sessionProps = UserSettingsStore.toPropertiesPublic(settings)
        for (key in sessionProps.stringPropertyNames()) {
            properties.setProperty(key, sessionProps.getProperty(key))
        }
    }
}