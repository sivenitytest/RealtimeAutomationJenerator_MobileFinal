package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorIntentDetectorTest {

    @Test
    fun detectsDataDrivenHint() {
        val hint = "run these steps in loop with different test data combinations"
        assertTrue(RefactorIntentDetector.isDataDrivenRewrite(hint, "// Step 6"))
    }

    @Test
    fun detectsSkipProjectMethods() {
        val hint = "Dont use any existing methods from the project"
        assertTrue(RefactorIntentDetector.skipProjectPageReuse(hint))
    }

    @Test
    fun defaultRefactorHintNotDataDriven() {
        assertFalse(RefactorIntentDetector.isDataDrivenRewrite("use BookingSearchPage", ""))
    }
}