package com.example.locatorexplorer.jira

/**
 * Parses Atlassian JIRA issue URLs or bare issue keys (requires explicit site base elsewhere).
 */
object JiraIssueKeyParser {

    data class Parsed(
        /** e.g. https://company.atlassian.net */
        val siteBase: String,
        val issueKey: String,
    )

    private val browseUrl = Regex(
        """https?://([^/\s]+)/browse/([A-Za-z][A-Za-z0-9_]*-\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val selectedIssue = Regex(
        """selectedIssue=([A-Za-z][A-Za-z0-9_]*-\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val bareKey = Regex("""^([A-Za-z][A-Za-z0-9_]*-\d+)$""")

    fun parse(urlOrKey: String, defaultSiteBase: String = ""): Parsed? {
        val raw = urlOrKey.trim()
        if (raw.isBlank()) return null

        browseUrl.find(raw)?.let { m ->
            return Parsed(siteBase = "https://${m.groupValues[1]}", issueKey = m.groupValues[2].uppercase())
        }

        val siteFromUrl = Regex("""https?://([^/\s]+)""").find(raw)?.groupValues?.get(1)
        selectedIssue.find(raw)?.let { m ->
            val host = siteFromUrl ?: return null
            return Parsed(siteBase = "https://$host", issueKey = m.groupValues[1].uppercase())
        }

        bareKey.matchEntire(raw)?.let { m ->
            val base = defaultSiteBase.trim().trimEnd('/')
            if (base.isBlank()) return null
            val normalized = if (base.startsWith("http")) base else "https://$base"
            return Parsed(siteBase = normalized, issueKey = m.groupValues[1].uppercase())
        }

        return null
    }
}