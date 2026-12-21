package com.example.locatorexplorer.recording

/**
 * Unique `data class` / `val` symbols for data-driven refactor blocks in a test method
 * (avoids colliding when multiple loops exist in one `@Test`).
 */
object RefactorDataDrivenNaming {

    data class Symbols(
        val caseClass: String,
        val casesList: String,
        val caseParam: String = "validationCase",
        val globalMismatchMessage: String,
        val mismatchLocator: String,
    )

    private val dataClassPattern = Regex("""\bdata\s+class\s+(\w+)\b""")
    private val valNamePattern = Regex("""\bval\s+(\w+)\s*=""")
    private val legacyCasesList = setOf(
        "dataDrivenValidationCases",
        "activateAccountValidationCases",
    )
    private val legacyCaseClasses = setOf(
        "DataDrivenValidationCase",
        "ActivateAccountValidationCase",
    )

    fun resolve(fieldProps: List<String>, surroundingKotlin: String): Symbols {
        val taken = collectTakenIdentifiers(surroundingKotlin)
        val prefix = inferNamePrefix(fieldProps)
        val caseClass = uniquify("${prefix}ValidationCase", taken)
        val casesBase = caseClass.removeSuffix("ValidationCase")
        val casesList = uniquify(
            casesBase.replaceFirstChar { it.lowercaseChar() } + "ValidationCases",
            taken,
        )
        val flowBase = casesList.removeSuffix("ValidationCases")
        val globalMismatchMessage = uniquify("${flowBase}MismatchMessage", taken)
        val mismatchLocator = uniquify("${flowBase}MismatchLocator", taken)
        return Symbols(
            caseClass = caseClass,
            casesList = casesList,
            globalMismatchMessage = globalMismatchMessage,
            mismatchLocator = mismatchLocator,
        )
    }

    fun collectTakenIdentifiers(kotlin: String): MutableSet<String> {
        val taken = mutableSetOf<String>()
        if (kotlin.isBlank()) return taken
        dataClassPattern.findAll(kotlin).forEach { taken += it.groupValues[1] }
        valNamePattern.findAll(kotlin).forEach { taken += it.groupValues[1] }
        legacyCasesList.filter { kotlin.contains(it) }.forEach { taken += it }
        legacyCaseClasses.filter { kotlin.contains(it) }.forEach { taken += it }
        if (kotlin.contains("globalExpectedMismatchMessage")) taken += "globalExpectedMismatchMessage"
        if (kotlin.contains("mismatchMessageLocator")) taken += "mismatchMessageLocator"
        return taken
    }

    private fun inferNamePrefix(fieldProps: List<String>): String {
        val props = fieldProps.toSet()
        return when {
            props.contains("passwordInput") || props.contains("confirmPasswordInput") -> "Password"
            props.contains("memberNumber") && props.contains("firstName") -> "ActivateAccount"
            props.contains("memberNumber") -> "MemberAccount"
            props.contains("email") && props.contains("password") -> "SignIn"
            else -> "DataDriven"
        }
    }

    private fun uniquify(base: String, taken: Set<String>): String {
        if (base !in taken) return base
        var n = 2
        while ("$base$n" in taken) n++
        return "$base$n"
    }
}