package com.example.locatorexplorer.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class JsonPayloadEscaperTest {

    @Test
    fun escapesCarriageReturnAndTab() {
        val raw = "line1\r\nline2\tend"
        val encoded = JsonPayloadEscaper.stringLiteral(raw)
        assertFalse("raw CR must not appear in JSON literal", encoded.contains("\r"))
        assertEquals("\"line1\\r\\nline2\\tend\"", encoded)
    }

    @Test
    fun escapesOtherControlChars() {
        val encoded = JsonPayloadEscaper.stringLiteral("before\u0000after")
        assertEquals("\"before\\u0000after\"", encoded)
    }
}