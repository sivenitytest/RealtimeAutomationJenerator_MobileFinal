package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerPageRegionParserTest {

    @Test
    fun parseNullWhenNoMarkers() {
        assertNull(OptimizerPageRegionParser.parse("run { click() }"))
    }

    @Test
    fun splitsPlainAndTwoMarkedRegions() {
        val text = """
            LandingPage(driver).tapSignIn()
            // Pagestart : Activate My Account
            data class X(val a: String)
            val xs = listOf(X("1"))
            xs.forEach { validationCase ->
                run { }
            }
            // Pageend
            // Pagestart : Password Setting
            data class PasswordValidationCase(val passwordInput: String)
            val passwordValidationCases = listOf(PasswordValidationCase("a"))
            passwordValidationCases.forEach { validationCase ->
                run { }
            }
            //Pageend
        """.trimIndent()
        val segments = OptimizerPageRegionParser.parse(text)
        assertNotNull(segments)
        assertEquals(3, segments!!.size)
        assertTrue(segments[0] is OptimizerPageRegionParser.Segment.Plain)
        assertTrue(segments[1] is OptimizerPageRegionParser.Segment.Marked)
        val marked = segments[1] as OptimizerPageRegionParser.Segment.Marked
        assertEquals("Activate My Account", marked.label)
        assertTrue(marked.text.contains("data class X"))
    }
}