package com.example.locatorexplorer.jira

/**
 * Reads plain text from standard or custom fields in a JIRA issue JSON response.
 */
object JiraIssueFieldText {

    fun fromIssueJson(issueJson: String, fieldKey: String): String {
        if (fieldKey.isBlank()) return ""
        val raw = JiraJsonValueExtractor.fieldValue(issueJson, fieldKey) ?: return ""
        return fromRawFieldValue(raw).trim()
    }

    fun fromRawFieldValue(raw: String): String {
        val t = raw.trim()
        if (t.isBlank()) return ""
        return when {
            t.startsWith("{") || t.contains("\"type\":\"doc\"") || t.contains("\"type\": \"doc\"") ->
                JiraAdfPlainText.fromAdfValue(t)
            t.startsWith("\"type\"") -> JiraAdfPlainText.fromAdfValue(t)
            else -> t
        }
    }
}