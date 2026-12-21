package com.example.locatorexplorer.replay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HelperCallParserTest {

    @Test
    fun parsePrimary_calendarHelper() {
        val sel = """
            // Step 12: View
            CalendarHelper.tapCalendarDay("December 30, 2026")
        """.trimIndent()
        val call = HelperCallParser.parsePrimary(sel)
        requireNotNull(call)
        assertEquals("CalendarHelper", call.receiver)
        assertEquals("tapCalendarDay", call.method)
        assertEquals("December 30, 2026", call.stringArgs.single())
    }

    @Test
    fun parsePrimary_skipsPageObjectLine() {
        val sel = """BookingSearchPage(driver).startNewHotelSearch("x", "a", "b")"""
        assertNull(HelperCallParser.parsePrimary(sel))
    }
}