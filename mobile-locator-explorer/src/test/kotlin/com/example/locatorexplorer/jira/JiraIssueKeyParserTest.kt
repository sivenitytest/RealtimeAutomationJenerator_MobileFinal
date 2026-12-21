package com.example.locatorexplorer.jira

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JiraIssueKeyParserTest {

    @Test
    fun parse_browse_url() {
        val p = JiraIssueKeyParser.parse("https://acme.atlassian.net/browse/QA-42")!!
        assertEquals("https://acme.atlassian.net", p.siteBase)
        assertEquals("QA-42", p.issueKey)
    }

    @Test
    fun parse_selected_issue_query() {
        val p = JiraIssueKeyParser.parse(
            "https://acme.atlassian.net/jira/software/projects/QA/boards/1?selectedIssue=qa-99",
        )!!
        assertEquals("QA-99", p.issueKey)
    }

    @Test
    fun parse_bare_key_needs_site() {
        assertNull(JiraIssueKeyParser.parse("QA-1"))
        val p = JiraIssueKeyParser.parse("QA-1", "https://acme.atlassian.net")!!
        assertEquals("QA-1", p.issueKey)
    }
}