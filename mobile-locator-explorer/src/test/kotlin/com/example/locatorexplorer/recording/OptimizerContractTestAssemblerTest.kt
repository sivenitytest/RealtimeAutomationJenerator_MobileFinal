package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OptimizerContractTestAssemblerTest {

    @Test
    fun stripRedundantPageVarDeclarations_removesDuplicateActivateVar() {
        val existing = """
            val activateAccountPage = ActivateAccountPage(driver)
            activateAccountPage.tapContinue()
        """.trimIndent()
        val chunk = """
            val activateAccountPage = ActivateAccountPage(driver)
            // Step 8
            activateAccountPage.enterPassword("x")
        """.trimIndent()
        val stripped = OptimizerContractTestAssembler.stripRedundantPageVarDeclarations(chunk, existing)
        assertFalse(stripped.contains("val activateAccountPage ="))
        assertEquals(
            """
            // Step 8
            activateAccountPage.enterPassword("x")
            """.trimIndent(),
            stripped,
        )
    }
}