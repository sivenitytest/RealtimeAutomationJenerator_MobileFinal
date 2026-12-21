package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerPageStubDetectorTest {

    @Test
    fun detectsCommentPlaceholderStub() {
        val body = """
            // same pattern as step 6 — literals from selection: "last_name_input", same listOf + 4s
            // ...
        """.trimIndent()
        assertTrue(OptimizerPageStubDetector.isStubMethodBody(body))
    }

    @Test
    fun acceptsLiftedRunBlock() {
        val body = """
            run {
                val byOptions6 = listOf(AppiumBy.id("last_name_input"))
                val el6 = byOptions6.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el6.sendKeys(lastName)
            }
        """.trimIndent()
        assertFalse(OptimizerPageStubDetector.isStubMethodBody(body))
    }
}