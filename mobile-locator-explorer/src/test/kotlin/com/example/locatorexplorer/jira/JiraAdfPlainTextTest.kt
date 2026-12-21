package com.example.locatorexplorer.jira

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JiraAdfPlainTextTest {

    @Test
    fun extracts_text_nodes_from_adf() {
        val adf = """
            {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"Step 1"}]},
            {"type":"paragraph","content":[{"type":"text","text":"Step 2"}]}]}
        """.trimIndent()
        val plain = JiraAdfPlainText.fromAdfJson(adf)
        assertTrue(plain.contains("Step 1"))
        assertTrue(plain.contains("Step 2"))
    }

    @Test
    fun hard_break_and_multiple_paragraphs() {
        val adf = """
            {"type":"doc","version":1,"content":[
              {"type":"paragraph","content":[
                {"type":"text","text":"Pre-condition: biometrics on"},
                {"type":"hardBreak"},
                {"type":"text","text":"User registered fingerprint"}
              ]},
              {"type":"paragraph","content":[
                {"type":"text","text":"Given: User is on Sign in screen"}
              ]},
              {"type":"paragraph","content":[
                {"type":"text","text":"When: User taps Need Help"}
              ]}
            ]}
        """.trimIndent()
        val plain = JiraAdfPlainText.fromAdfJson(adf)
        assertTrue(plain.contains("Pre-condition: biometrics on"))
        assertTrue(plain.contains("User registered fingerprint"))
        assertTrue(plain.contains("Given: User is on Sign in screen"))
        assertTrue(plain.contains("When: User taps Need Help"))
        assertTrue(plain.indexOf("User registered fingerprint") > plain.indexOf("Pre-condition"))
        assertTrue(plain.indexOf("Given:") > plain.indexOf("User registered fingerprint"))
    }

    @Test
    fun extracts_full_adf_from_issue_json_wrapped_in_fields() {
        val issue = """
            {"fields":{"customfield_10001":{"type":"doc","content":[
              {"type":"paragraph","content":[{"type":"text","text":"Line A"}]},
              {"type":"paragraph","content":[{"type":"text","text":"Line B"}]}
            ]}}}
        """.trimIndent()
        val plain = JiraIssueFieldText.fromIssueJson(issue, "customfield_10001")
        assertTrue(plain.contains("Line A"))
        assertTrue(plain.contains("Line B"))
        assertFalse(plain.contains("\"type\":\"doc\""))
    }
}