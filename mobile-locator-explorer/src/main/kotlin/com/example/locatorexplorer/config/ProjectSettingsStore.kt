package com.example.locatorexplorer.config

import java.util.Properties
import kotlin.io.path.exists
import kotlin.io.path.inputStream

object ProjectSettingsStore {

  private val settingsPath get() = UserSettingsStore.settingsFilePath()

  fun load(): ProjectSettings {
    if (!settingsPath.exists()) return ProjectSettings()
    val p = Properties()
    settingsPath.inputStream().use { p.load(it) }
        return ProjectSettings(
            frameworkRoot = p.getProperty("project.framework.root", ""),
            geminiApiKey = p.getProperty("gemini.api.key", "")
                .ifBlank { System.getenv("GEMINI_API_KEY").orEmpty() }
                .ifBlank { System.getenv("GOOGLE_API_KEY").orEmpty() },
            cursorApiKey = p.getProperty("cursor.api.key", System.getenv("CURSOR_API_KEY").orEmpty()),
            jiraEmail = p.getProperty("jira.email", "")
                .ifBlank { System.getenv("JIRA_EMAIL").orEmpty() }
                .ifBlank { System.getenv("ATLASSIAN_EMAIL").orEmpty() },
            jiraApiToken = p.getProperty("jira.api.token", "")
                .ifBlank { System.getenv("JIRA_API_TOKEN").orEmpty() }
                .ifBlank { System.getenv("ATLASSIAN_API_TOKEN").orEmpty() },
            jiraSiteBase = p.getProperty("jira.site.base", "")
                .ifBlank { System.getenv("JIRA_SITE_BASE").orEmpty() },
            jiraTestCaseScenarioFieldId = p.getProperty("jira.testcase.scenario.field", "")
                .ifBlank { System.getenv("JIRA_TEST_CASE_SCENARIO_FIELD").orEmpty() },
            customCodegenPrompt = p.getProperty("project.codegen.prompt", ""),
        )
    }

    fun save(
        settings: ProjectSettings,
        session: SessionSettings,
        sessionProfileName: String = UserSettingsStore.loadActiveProfileName(),
    ) {
        UserSettingsStore.saveMerged(
            session,
            sessionProfileName = sessionProfileName,
            projectFrameworkRoot = settings.frameworkRoot,
            geminiApiKey = settings.geminiApiKey,
            cursorApiKey = settings.cursorApiKey,
            jiraEmail = settings.jiraEmail,
            jiraApiToken = settings.jiraApiToken,
            jiraSiteBase = settings.jiraSiteBase,
            jiraTestCaseScenarioFieldId = settings.jiraTestCaseScenarioFieldId,
            customCodegenPrompt = settings.customCodegenPrompt,
        )
    }
}