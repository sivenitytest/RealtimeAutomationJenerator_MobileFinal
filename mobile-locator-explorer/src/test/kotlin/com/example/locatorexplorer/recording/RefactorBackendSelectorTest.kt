package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorBackendSelectorTest {

    @Test
    fun useCursorWhenCursorKeyPresentIgnoresGeminiPresence() {
        assertTrue(RefactorBackendSelector.useCursor("cursor-key", ""))
        assertTrue(RefactorBackendSelector.useCursorForRefactor("cursor-key", "gemini-key"))
    }

    @Test
    fun useGeminiWhenCursorKeyBlank() {
        assertFalse(RefactorBackendSelector.useCursorForRefactor("", "gemini-key"))
        assertFalse(RefactorBackendSelector.useCursorForRefactor("  ", "gemini-key"))
    }

    @Test
    fun resolveTrimsStoredKeys() {
        assertEquals("abc", RefactorBackendSelector.resolveCursorKey("  abc  "))
        assertEquals("g", RefactorBackendSelector.resolveGeminiKey("g"))
    }
}