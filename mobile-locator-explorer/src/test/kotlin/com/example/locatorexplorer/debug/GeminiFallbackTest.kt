package com.example.locatorexplorer.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFallbackTest {

    @Test
    fun modelCandidates_prefersPrimaryThenFallbacks() {
        val list = GeminiDefaults.modelCandidates("gemini-3.8-flash")
        assertEquals("gemini-3.8-flash", list.first())
        assertTrue(list.contains("gemini-2.5-flash"))
    }

    @Test
    fun isRetryable_detects503HighDemand() {
        assertTrue(
            GeminiDebugClient.isRetryableHttp(
                503,
                """{"error":{"status":"UNAVAILABLE","message":"high demand"}}""",
            ),
        )
    }

    @Test
    fun isRetryableHttp_detects429() {
        assertTrue(GeminiDebugClient.isRetryableHttp(429, "RESOURCE_EXHAUSTED"))
    }

    @Test
    fun isAuthFailure_detectsInvalidKey() {
        assertTrue(GeminiDebugClient.isAuthFailure(403, "API_KEY_INVALID"))
    }

    @Test
    fun minimalPingRequest_isCompact() {
        val json = GeminiDebugClient.buildMinimalPingRequestJson()
        assertTrue(json.contains("ping"))
        assertTrue(!json.contains("thinking"))
    }
}