package com.example.locatorexplorer.jira

import java.net.URLEncoder

data class JiraAuth(
    val email: String,
    val apiToken: String,
)

/**
 * Fetches issue description + Test Case Scenario for Test Generator (Atlassian Cloud REST API v3).
 * Remove this package to disable JIRA integration.
 */
object JiraIssueService {

    data class Extracted(
        val issueKey: String,
        val summary: String,
        val testCaseScenarioText: String,
        val descriptionText: String,
    ) {
        fun combinedStepsText(): String = buildString {
            if (summary.isNotBlank()) {
                appendLine("Summary")
                appendLine(summary)
                appendLine()
            }
            if (testCaseScenarioText.isNotBlank()) {
                appendLine("Test Case Scenario")
                appendLine(testCaseScenarioText)
                appendLine()
            }
            if (descriptionText.isNotBlank()) {
                appendLine("Description")
                appendLine(descriptionText)
            }
        }.trim()
    }

    fun extractFromUrl(
        urlOrKey: String,
        auth: JiraAuth,
        defaultSiteBase: String = "",
        testCaseScenarioFieldIdOverride: String = "",
    ): Extracted {
        val email = auth.email.trim()
        val token = auth.apiToken.trim()
        require(email.isNotBlank() && token.isNotBlank()) {
            "JIRA email and API token required — set under Project settings (+) or env JIRA_EMAIL / JIRA_API_TOKEN"
        }
        val parsed = JiraIssueKeyParser.parse(urlOrKey, defaultSiteBase)
            ?: error("Invalid JIRA URL or key. Example: https://yourorg.atlassian.net/browse/PROJ-123")

        val scenarioFieldId = JiraCustomFieldResolver.testCaseScenarioFieldId(
            siteBase = parsed.siteBase,
            auth = auth,
            overrideFieldId = testCaseScenarioFieldIdOverride,
        )

        val fields = buildList {
            add("summary")
            add("description")
            if (scenarioFieldId != null) add(scenarioFieldId)
        }.joinToString(",")

        val issueKeyEnc = URLEncoder.encode(parsed.issueKey, Charsets.UTF_8)
        val body = JiraRestClient.get(
            siteBase = parsed.siteBase,
            path = "/rest/api/3/issue/$issueKeyEnc?fields=$fields",
            auth = auth,
        )

        val summary = JiraIssueFieldText.fromIssueJson(body, "summary")

        val description = JiraAdfPlainText.fromIssueResponseBody(body).trim()
        val scenario = scenarioFieldId?.let { JiraIssueFieldText.fromIssueJson(body, it) }.orEmpty().trim()

        if (summary.isBlank() && description.isBlank() && scenario.isBlank()) {
            val hint = if (scenarioFieldId == null) {
                " Could not find a custom field named \"Test Case Scenario\" — set JIRA scenario field id under Project settings (+)."
            } else {
                ""
            }
            error("Issue ${parsed.issueKey} has no summary, description, or Test Case Scenario.$hint")
        }

        return Extracted(
            issueKey = parsed.issueKey,
            summary = summary,
            testCaseScenarioText = scenario,
            descriptionText = description,
        )
    }
}