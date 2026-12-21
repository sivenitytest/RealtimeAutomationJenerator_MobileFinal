package com.example.locatorexplorer.config

import java.nio.file.Path
import kotlin.io.path.Path

data class ProjectSettings(
    val frameworkRoot: String = "",
    val geminiApiKey: String = "",
    val cursorApiKey: String = "",
    /** Atlassian account email for JIRA REST (Test Generator → Extract). */
    val jiraEmail: String = "raju.bingi@marriott-mta.com",
    /** Atlassian API token — https://id.atlassian.com/manage-profile/security/api-tokens */
    val jiraApiToken: String = "",
    /** Optional default site when pasting bare issue keys (e.g. https://yourorg.atlassian.net). */
    val jiraSiteBase: String = "https://marriottcloud.atlassian.net",
    /** Optional override when auto-detect fails (e.g. customfield_12345). */
    val jiraTestCaseScenarioFieldId: String = "",
    /** Optional rules prepended to Gemini system context; blank = built-in prompts only. */
    val customCodegenPrompt: String = "",
) {
    fun frameworkRootPath(): Path? =
        frameworkRoot.trim().takeIf { it.isNotBlank() }?.let { Path(it) }
}