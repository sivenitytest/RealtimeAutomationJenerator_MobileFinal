package com.example.locatorexplorer.jira

/**
 * Plain text from JIRA Cloud ADF (Atlassian Document Format).
 */
object JiraAdfPlainText {

    private val adfToken = Regex(
        """"type"\s*:\s*"(paragraph|hardBreak|listItem|heading|bulletList|orderedList)"|"text"\s*:\s*"((?:\\.|[^"\\])*)"""",
    )

    fun fromIssueResponseBody(json: String): String {
        val raw = JiraJsonValueExtractor.fieldValue(json, "description") ?: return ""
        return fromAdfValue(raw)
    }

    fun fromAdfValue(raw: String): String {
        val adf = normalizeToDocumentJson(raw)
        if (adf.isBlank()) return ""
        return renderAdfDocument(adf)
    }

    fun fromAdfJson(adfJson: String): String = fromAdfValue(adfJson)

    private fun normalizeToDocumentJson(raw: String): String {
        var t = raw.trim()
        if (t.isBlank()) return ""
        if (t.startsWith("{") && t.contains("\"type\"")) return t
        if (t.startsWith("\"type\"")) return "{${t.trim()}}"
        if (t.startsWith("\"doc\"")) return "{${t.trim()}}"
        // JSON string value containing escaped ADF
        if (t.contains("\\\"type\\\"") || t.contains("\\\"doc\\\"")) {
            return normalizeToDocumentJson(unescapeJson(t))
        }
        return t
    }

    private fun renderAdfDocument(adfJson: String): String {
        val out = StringBuilder()
        var needParagraphBreak = false
        var lineOpen = false

        adfToken.findAll(adfJson).forEach { match ->
            val kind = match.groupValues[1]
            val text = match.groupValues[2]
            when {
                kind == "paragraph" -> {
                    if (needParagraphBreak) {
                        out.append("\n\n")
                        lineOpen = false
                    }
                    needParagraphBreak = true
                }
                kind == "hardBreak" -> {
                    out.append('\n')
                    lineOpen = false
                }
                kind == "heading" -> {
                    if (out.isNotEmpty() && !out.endsWith("\n\n")) out.append("\n\n")
                    lineOpen = false
                }
                kind == "listItem" -> {
                    if (lineOpen) out.append('\n')
                    out.append("• ")
                    lineOpen = true
                }
                kind == "bulletList" || kind == "orderedList" -> Unit
                text.isNotEmpty() -> {
                    out.append(unescapeJson(text))
                    lineOpen = true
                }
            }
        }

        return out.toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun unescapeJson(value: String): String = value
        .replace("\\n", "\n")
        .replace("\\r", "\r")
        .replace("\\t", "\t")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}