package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinOptimizerRefactorTest {

    @Test
    fun `buildCurrentArtifactsBlock includes test and page markers`() {
        val block = KotlinOptimizerRefactor.buildCurrentArtifactsBlock(
            optimizedTest = "package t\nclass FooTest",
            pages = listOf(
                FlowOptimizerResponseParser.ProposedPage("HomePage", "package p\nclass HomePage"),
            ),
        )
        assertTrue(block.contains("---OPTIMIZED_TEST---"))
        assertTrue(block.contains("class FooTest"))
        assertTrue(block.contains("---PAGE_FILE: HomePage---"))
        assertTrue(block.contains("class HomePage"))
    }

    @Test
    fun `mergePages keeps order and applies updates`() {
        val existing = listOf(
            FlowOptimizerResponseParser.ProposedPage("A", "A1"),
            FlowOptimizerResponseParser.ProposedPage("B", "B1"),
        )
        val updated = listOf(
            FlowOptimizerResponseParser.ProposedPage("B", "B2"),
            FlowOptimizerResponseParser.ProposedPage("C", "C1"),
        )
        val merged = KotlinOptimizerRefactor.mergePages(existing, updated)
        assertEquals(listOf("A", "B", "C"), merged.map { it.className })
        assertEquals("B2", merged.first { it.className == "B" }.source)
    }
}