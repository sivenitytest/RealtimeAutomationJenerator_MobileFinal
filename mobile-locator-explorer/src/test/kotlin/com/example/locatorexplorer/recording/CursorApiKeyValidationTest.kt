package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mirrors Python key acceptance: grok_ and crsr_ are valid Cursor key shapes in Project settings.
 */
class CursorApiKeyValidationTest {

    @Test
    fun useCursorWhenGrokKeySet() {
        assertTrue(RefactorBackendSelector.useCursor("grok_test_key", ""))
    }

    @Test
    fun useCursorWhenCrsrKeySet() {
        assertTrue(RefactorBackendSelector.useCursor("crsr_abc", ""))
    }

    @Test
    fun noCursorWhenKeyBlank() {
        assertFalse(RefactorBackendSelector.useCursor("", "gemini"))
    }
}