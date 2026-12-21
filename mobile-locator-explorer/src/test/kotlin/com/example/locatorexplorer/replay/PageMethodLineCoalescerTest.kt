package com.example.locatorexplorer.replay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMethodLineCoalescerTest {

    @Test
    fun coalesce_optionalVisibleTapAtCenter_mergesBlock() {
        val body = """
            runCatching {
                if (driver.isKeyboardShown) {
                    driver.hideKeyboard()
                }
            }
            runCatching {
                driver.executeScript("mobile: hideKeyboard", emptyMap<String, Any>())
            }
            WaitUtils.optionalVisible(driver, joinPageTitle, timeoutSeconds = 10)?.let { header ->
                TapUtils.tapAtCenter(driver, header)
            }
        """.trimIndent()
        val merged = PageMethodLineCoalescer.coalesce(body)
        assertTrue(merged.contains(PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER))
        assertFalse(merged.contains("?.let { header ->"))
        val kind = KotlinStepReplayer.stepKindForTests(
            merged.lineSequence()
                .map { it.trim() }
                .first { PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER in it },
        )
        assertEquals("OPTIONAL_TAP_AT_CENTER", kind)
    }
}