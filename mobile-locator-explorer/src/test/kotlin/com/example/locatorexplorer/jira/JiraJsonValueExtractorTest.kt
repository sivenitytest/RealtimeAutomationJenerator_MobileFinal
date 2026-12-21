package com.example.locatorexplorer.jira

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JiraJsonValueExtractorTest {

    @Test
    fun reads_full_string_value_with_embedded_quotes() {
        val json = """{"customfield_1":"{\"type\":\"doc\",\"content\":[{\"type\":\"text\",\"text\":\"Hello\"}]}"}"""
        val raw = JiraJsonValueExtractor.fieldValue(json, "customfield_1")!!
        assertTrue(raw.startsWith("{"))
        assertTrue(raw.contains("\"type\":\"doc\""))
    }

    @Test
    fun reads_full_json_object_value() {
        val json = """{"customfield_1":{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"A"}]}]}}"""
        val raw = JiraJsonValueExtractor.fieldValue(json, "customfield_1")!!
        assertTrue(JiraAdfPlainText.fromAdfJson(raw).contains("A"))
    }
}