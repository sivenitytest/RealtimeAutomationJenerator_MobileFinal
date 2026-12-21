package com.example.locatorexplorer.ui

import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerRunProgressTest {

    @Test
    fun modelAttempt_increasesFraction() {
        val p = OptimizerRunProgress(expectedMsPerModel = 60_000)
        p.reset()
        val start = p.fraction()
        p.onBackendMessage("Gemini (standard): gemini-3.8-flash…")
        p.onBackendMessage("Gemini: trying gemini-3.8-flash (1/5)…")
        assertTrue(p.fraction() > start)
        assertTrue(p.percentText().endsWith("%"))
    }

    @Test
    fun contractOptimizerMessage_increasesFraction() {
        val p = OptimizerRunProgress(expectedMsPerModel = 60_000)
        p.reset()
        val start = p.fraction()
        p.onBackendMessage("Contract optimizer: analyzing steps…")
        assertTrue(p.fraction() > start)
    }
}