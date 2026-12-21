package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class ProjectAnalyzeEnricherTest {

    @Test
    fun enrichWithoutKeysLeavesIndexUnchanged() {
        val index = minimalIndexForTests("com.example.BaseTest", "com.example.tests")
        val out = ProjectAnalyzeEnricher.enrich(
            index = index,
            projectRoot = Path.of("."),
            cursorApiKey = "",
            geminiApiKey = "",
        )
        assertSame(index, out)
        assertEquals("", out.aiNotes)
    }

    @Test
    fun userMessageIncludesLocalIndexFacts() {
        val index = minimalIndexForTests("com.example.BaseTest", "com.example.tests")
        val msg = ProjectAnalyzeEnricher.userMessage(index)
        assertTrue(msg.contains("Local deterministic index"))
        assertTrue(msg.contains("Base test"))
    }

    @Test
    fun systemPromptForbidsFileEdits() {
        val sys = ProjectAnalyzeEnricher.systemPrompt()
        assertTrue(sys.contains("Do not edit"))
    }
}
