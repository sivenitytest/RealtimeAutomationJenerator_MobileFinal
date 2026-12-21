package com.example.locatorexplorer.config

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.outputStream

object UserSettingsStore {

    private val settingsPath: Path =
        Path.of(System.getProperty("user.home"), ".locator-explorer", "settings.properties")

    fun loadOrNull(): SessionSettings? {
        if (!settingsPath.exists()) return null
        val properties = loadPropertiesFile()
        SessionProfileStore.migrateLegacyProfilesIfNeeded(properties)
        val active = SessionProfileStore.activeName(properties)
        return SessionProfileStore.readProfile(properties, active)
            ?: fromProperties(properties)
    }

    fun loadOrClasspathDefaults(): SessionSettings =
        loadOrNull() ?: SessionSettings.fromClasspath()

    fun loadPropertiesFile(): Properties {
        val properties = Properties()
        if (settingsPath.exists()) {
            settingsPath.inputStream().use { properties.load(it) }
        }
        return properties
    }

    fun loadProfileNames(): List<String> = SessionProfileStore.parseNames(loadPropertiesFile())

    fun loadActiveProfileName(): String = SessionProfileStore.activeName(loadPropertiesFile())

    fun loadSessionProfile(name: String): SessionSettings? =
        SessionProfileStore.readProfile(loadPropertiesFile(), name)

    fun saveSessionProfile(profileName: String, settings: SessionSettings, setActive: Boolean = true) {
        val properties = loadPropertiesFile()
        val name = profileName.trim().ifBlank { SessionProfileStore.DEFAULT_PROFILE }
        SessionProfileStore.writeProfile(properties, name, settings)
        if (setActive) {
            SessionProfileStore.setActive(properties, name)
            SessionProfileStore.syncLegacyFlatKeys(properties, settings)
        }
        writeProperties(properties)
    }

    fun activateSessionProfile(profileName: String) {
        val name = profileName.trim().ifBlank { return }
        val properties = loadPropertiesFile()
        val settings = SessionProfileStore.readProfile(properties, name) ?: return
        SessionProfileStore.setActive(properties, name)
        SessionProfileStore.syncLegacyFlatKeys(properties, settings)
        writeProperties(properties)
    }

    fun deleteSessionProfile(profileName: String): Boolean {
        val properties = loadPropertiesFile()
        if (!SessionProfileStore.deleteProfile(properties, profileName)) return false
        writeProperties(properties)
        return true
    }

    fun writeProperties(properties: Properties) {
        Files.createDirectories(settingsPath.parent)
        settingsPath.outputStream().use {
            properties.store(it, "Mobile Locator Explorer session settings")
        }
    }

    internal fun fromPropertiesPublic(p: Properties): SessionSettings = fromProperties(p)

    internal fun toPropertiesPublic(s: SessionSettings): Properties = toProperties(s)

    fun save(settings: SessionSettings) {
        saveMerged(settings, projectFrameworkRoot = loadProjectFrameworkRoot(), sessionProfileName = loadActiveProfileName())
    }

    fun saveMerged(
        settings: SessionSettings,
        sessionProfileName: String = loadActiveProfileName(),
        projectFrameworkRoot: String = "",
        geminiApiKey: String? = null,
        cursorApiKey: String? = null,
        customCodegenPrompt: String? = null,
        jiraEmail: String? = null,
        jiraApiToken: String? = null,
        jiraSiteBase: String? = null,
        jiraTestCaseScenarioFieldId: String? = null,
        projectPageDirectory: String? = null,
        projectPageClassName: String? = null,
        projectTestDirectory: String? = null,
        projectTestClassName: String? = null,
    ) {
        Files.createDirectories(settingsPath.parent)
        val properties = loadPropertiesFile()
        val profile = sessionProfileName.trim().ifBlank { "Default" }
        SessionProfileStore.writeProfile(properties, profile, settings)
        SessionProfileStore.setActive(properties, profile)
        SessionProfileStore.syncLegacyFlatKeys(properties, settings)
        if (projectFrameworkRoot.isNotBlank()) {
            properties.setProperty("project.framework.root", projectFrameworkRoot.trim())
        }
        if (geminiApiKey != null && geminiApiKey.isNotBlank()) {
            properties.setProperty("gemini.api.key", geminiApiKey.trim())
        }
        if (cursorApiKey != null && cursorApiKey.isNotBlank()) {
            properties.setProperty("cursor.api.key", cursorApiKey.trim())
        }
        if (customCodegenPrompt != null) {
            properties.setProperty("project.codegen.prompt", customCodegenPrompt.trim())
        }
        if (jiraEmail != null && jiraEmail.isNotBlank()) {
            properties.setProperty("jira.email", jiraEmail.trim())
        }
        if (jiraApiToken != null && jiraApiToken.isNotBlank()) {
            properties.setProperty("jira.api.token", jiraApiToken.trim())
        }
        if (jiraSiteBase != null && jiraSiteBase.isNotBlank()) {
            properties.setProperty("jira.site.base", jiraSiteBase.trim().trimEnd('/'))
        }
        if (jiraTestCaseScenarioFieldId != null && jiraTestCaseScenarioFieldId.isNotBlank()) {
            properties.setProperty("jira.testcase.scenario.field", jiraTestCaseScenarioFieldId.trim())
        }
        if (projectPageDirectory != null) {
            properties.setProperty("project.page.directory", projectPageDirectory.trim())
        }
        if (projectPageClassName != null) {
            properties.setProperty("project.page.class", projectPageClassName.trim())
        }
        if (projectTestDirectory != null) {
            properties.setProperty("project.test.directory", projectTestDirectory.trim())
        }
        if (projectTestClassName != null) {
            properties.setProperty("project.test.class", projectTestClassName.trim())
        }
        writeProperties(properties)
    }

    fun loadProjectFrameworkRoot(): String {
        if (!settingsPath.exists()) return ""
        val properties = Properties()
        settingsPath.inputStream().use { properties.load(it) }
        return properties.getProperty("project.framework.root", "").trim()
    }

    fun loadProjectPageDirectory(): String =
        loadSettingsProperty("project.page.directory")

    fun loadProjectPageClassName(): String =
        loadSettingsProperty("project.page.class")

    fun loadProjectTestDirectory(): String =
        loadSettingsProperty("project.test.directory")

    fun loadProjectTestClassName(): String =
        loadSettingsProperty("project.test.class")

    private fun loadSettingsProperty(key: String): String {
        if (!settingsPath.exists()) return ""
        val properties = Properties()
        settingsPath.inputStream().use { properties.load(it) }
        return properties.getProperty(key, "").trim()
    }

    fun settingsFilePath(): Path = settingsPath

    private fun fromProperties(p: Properties): SessionSettings = SessionSettings(
        appiumUrl = p.getProperty("appium.url", "http://127.0.0.1:4723"),
        udid = p.getProperty("device.udid", ""),
        deviceName = p.getProperty("device.name", "Android"),
        appPackage = p.getProperty("app.package", ""),
        appActivity = p.getProperty("app.activity", ""),
        appIdPrefix = p.getProperty("app.id.prefix", p.getProperty("app.package", "")),
        attachOnly = p.getProperty("session.attach.only", "true").equals("true", ignoreCase = true),
    )

    private fun toProperties(s: SessionSettings): Properties = Properties().apply {
        setProperty("appium.url", s.appiumUrl)
        setProperty("device.udid", s.udid)
        setProperty("device.name", s.deviceName)
        setProperty("app.package", s.appPackage)
        setProperty("app.activity", s.appActivity)
        setProperty("app.id.prefix", s.appIdPrefix)
        setProperty("session.attach.only", s.attachOnly.toString())
    }
}
