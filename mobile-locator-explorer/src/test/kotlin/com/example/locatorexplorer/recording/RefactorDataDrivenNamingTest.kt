package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RefactorDataDrivenNamingTest {

    @Test
    fun passwordBlockAvoidsExistingActivateAccountSymbols() {
        val existing = """
            data class ActivateAccountValidationCase(val memberNumber: String)
            val activateAccountValidationCases = listOf<ActivateAccountValidationCase>()
            val activateAccountMismatchMessage = "msg"
            val activateAccountMismatchLocator = AppiumBy.id("x")
        """.trimIndent()
        val symbols = RefactorDataDrivenNaming.resolve(
            listOf("passwordInput", "confirmPasswordInput"),
            existing,
        )
        assertEquals("PasswordValidationCase", symbols.caseClass)
        assertEquals("passwordValidationCases", symbols.casesList)
        assertNotEquals("activateAccountValidationCases", symbols.casesList)
    }

    @Test
    fun activateAccountUsesDistinctNamesWhenLegacyDataDrivenExists() {
        val existing = """
            data class DataDrivenValidationCase(val x: String)
            val dataDrivenValidationCases = listOf<DataDrivenValidationCase>()
        """.trimIndent()
        val symbols = RefactorDataDrivenNaming.resolve(
            listOf("memberNumber", "firstName", "lastName"),
            existing,
        )
        assertEquals("ActivateAccountValidationCase", symbols.caseClass)
        assertEquals("activateAccountValidationCases", symbols.casesList)
    }
}