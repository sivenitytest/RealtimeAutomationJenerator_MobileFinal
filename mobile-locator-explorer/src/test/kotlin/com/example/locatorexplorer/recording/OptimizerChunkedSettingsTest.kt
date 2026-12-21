package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerChunkedSettingsTest {

    @Test
    fun shouldUseChunked_whenAboveThreshold() {
        assertFalse(OptimizerChunkedSettings.shouldUseChunked(OptimizerChunkedSettings.BLOCK_THRESHOLD))
        assertTrue(OptimizerChunkedSettings.shouldUseChunked(OptimizerChunkedSettings.BLOCK_THRESHOLD + 1))
    }
}