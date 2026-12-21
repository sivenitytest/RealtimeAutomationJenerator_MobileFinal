package com.example.locatorexplorer.replay

import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayCalendarHelperTest {

    @Test
    fun dateSearchNeedles_longUsDate() {
        val needles = ReplayCalendarHelper.dateSearchNeedles("December 30, 2026")
        assertTrue(needles.contains("December 30, 2026"))
        assertTrue(needles.any { it.contains("Dec") && it.contains("30") })
    }
}