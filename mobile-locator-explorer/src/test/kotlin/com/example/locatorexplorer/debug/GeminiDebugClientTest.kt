package com.example.locatorexplorer.debug

import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiDebugClientTest {

    @Test
    fun buildGenerateContentRequest_usesGemini38AndThinking() {
        val json = GeminiDebugClient.buildGenerateContentRequestJson(
            systemContext = "sys",
            history = listOf(GeminiChatTurn("user", "hi")),
            userMessage = "next",
            withThinking = true,
        )
        assertTrue(json.contains("systemInstruction"))
        assertTrue(json.contains("thinkingLevel"))
        assertTrue(json.contains("sys"))
        assertTrue(json.contains("next"))
    }
}