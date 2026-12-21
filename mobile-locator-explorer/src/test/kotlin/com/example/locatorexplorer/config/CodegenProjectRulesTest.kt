package com.example.locatorexplorer.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodegenProjectRulesTest {

    @Test
    fun compose_leavesBaseWhenCustomBlank() {
        val base = "You write Kotlin."
        assertEquals(base, CodegenProjectRules.composeSystemContext(base, ""))
        assertEquals(base, CodegenProjectRules.composeSystemContext(base, "   "))
        assertEquals(base, CodegenProjectRules.composeSystemContext(base, null))
    }

    @Test
    fun compose_prependsCustomRules() {
        val out = CodegenProjectRules.composeSystemContext("Base", "Rule A")
        assertTrue(out.startsWith("--- PROJECT CODE GENERATION RULES"))
        assertTrue(out.contains("Rule A"))
        assertTrue(out.trimEnd().endsWith("Base"))
    }
}