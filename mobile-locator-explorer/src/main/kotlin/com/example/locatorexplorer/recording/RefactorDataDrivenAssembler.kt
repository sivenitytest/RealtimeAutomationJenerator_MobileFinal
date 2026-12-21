package com.example.locatorexplorer.recording

import com.example.locatorexplorer.recording.RefactorRecordedStepExtractor.StepAction

/**
 * Deterministic data-driven refactor: hoist locators, parse scenarios, emit forEach loop.
 */
object RefactorDataDrivenAssembler {

    data class AssembleResult(
        val code: String,
        val scenarioCount: Int,
        val stepCount: Int,
    )

    fun tryAssemble(
        selection: String,
        userHint: String,
        surroundingKotlin: String = "",
    ): AssembleResult? {
        val steps = RefactorRecordedStepExtractor.extractSteps(selection)
        val scenarios = RefactorScenarioPromptParser.parse(userHint)
        if (steps.isEmpty() || scenarios.size < 2) return null

        val fieldProps = RefactorScenarioPromptParser.allFieldProperties(scenarios)
        if (fieldProps.isEmpty()) return null

        val symbols = RefactorDataDrivenNaming.resolve(fieldProps, surroundingKotlin)

        val mismatchFromHint = RefactorScenarioPromptParser.detectGlobalMismatchMessage(userHint)
        val normalizedScenarios = scenarios.map { s ->
            if (s.expectedMismatchMessage != null && mismatchFromHint != null) {
                s.copy(expectedMismatchMessage = mismatchFromHint)
            } else {
                s
            }
        }

        val hoistGlobalMismatchLocator = mismatchFromHint != null &&
            normalizedScenarios.any { it.expectedMismatchMessage != null }

        val indent = detectIndent(selection)
        val inner = indent + "    "
        val caseParam = symbols.caseParam
        val block = buildString {
            appendLine("${indent}data class ${symbols.caseClass}(")
            for (prop in fieldProps) {
                appendLine("${inner}val $prop: String,")
            }
            appendLine("${inner}val expectedMismatchMessage: String?,")
            appendLine("${inner}val expectSuccessAfterContinue: Boolean,")
            appendLine("${inner}val expectedSuccessUiText: String?,")
            appendLine("${indent})")
            appendLine()

            if (hoistGlobalMismatchLocator) {
                appendLine("${indent}val ${symbols.globalMismatchMessage} =")
                appendLine("${inner}${kotlinStringLiteral(mismatchFromHint!!)}")
                appendLine()
            }

            appendLine("${indent}val ${symbols.casesList} = listOf(")
            normalizedScenarios.forEach { sc ->
                appendLine("${inner}${symbols.caseClass}(")
                for (prop in fieldProps) {
                    val value = sc.fields[prop].orEmpty()
                    appendLine("${inner}    $prop = ${kotlinStringLiteral(value)},")
                }
                val msgExpr = when {
                    sc.expectedMismatchMessage != null && hoistGlobalMismatchLocator ->
                        symbols.globalMismatchMessage
                    sc.expectedMismatchMessage != null ->
                        kotlinStringLiteral(sc.expectedMismatchMessage)
                    else -> "null"
                }
                appendLine("${inner}    expectedMismatchMessage = $msgExpr,")
                appendLine("${inner}    expectSuccessAfterContinue = ${sc.expectSuccessAfterContinue},")
                appendLine(
                    "${inner}    expectedSuccessUiText = ${
                        sc.expectedSuccessUiText?.let { kotlinStringLiteral(it) } ?: "null"
                    },",
                )
                appendLine("${inner}),")
            }
            appendLine("${indent})")
            appendLine()

            if (hoistGlobalMismatchLocator) {
                appendLine("${indent}val ${symbols.mismatchLocator} = AppiumBy.androidUIAutomator(")
                appendLine(
                    uiAutomatorSelectorLine(inner, "\"" + '$' + "${symbols.globalMismatchMessage}\""),
                )
                appendLine("${indent})")
                appendLine()
            }

            appendLine("${indent}${symbols.casesList}.forEach { $caseParam ->")
            val listBodyIndent = inner + "    "
            val runIn = inner + "    "
            for (step in steps) {
                appendLine("${inner}${step.stepCommentLine}")
                appendLine("${inner}val ${step.byOptionsVar} = listOf(")
                step.listOfBody.lines().forEach { line ->
                    appendLine("${listBodyIndent}${line.trim()}")
                }
                appendLine("${inner})")
                appendLine("${inner}run {")
                val waitCall = when (step.action) {
                    StepAction.CLICK -> "WaitUtils.clickable(driver, by, timeoutSeconds = ${step.visibleTimeoutSeconds})"
                    StepAction.SEND_KEYS -> "WaitUtils.visible(driver, by, timeoutSeconds = ${step.visibleTimeoutSeconds})"
                }
                appendLine("${runIn}val el = ${step.byOptionsVar}.firstNotNullOfOrNull { by ->")
                appendLine("${runIn}    runCatching { $waitCall }.getOrNull()")
                appendLine("${runIn}} ?: error(\"Element not found with selected locators\")")
                if (step.action == StepAction.SEND_KEYS) {
                    appendLine("${runIn}el.clear()")
                    val keysExpr = mapSendKeysExpression(step, fieldProps, caseParam)
                    appendLine("${runIn}el.sendKeys($keysExpr)")
                } else {
                    appendLine("${runIn}el.click()")
                }
                appendLine("${inner}}")
                appendLine()
            }

            appendLine("${inner}if ($caseParam.expectedMismatchMessage != null) {")
            if (hoistGlobalMismatchLocator) {
                appendLine("${inner}    val mismatchEl = WaitUtils.visible(driver, ${symbols.mismatchLocator}, timeoutSeconds = 10)")
                appendLine("${inner}    Assert.assertEquals(")
                appendLine("${inner}        $caseParam.expectedMismatchMessage,")
                appendLine("${inner}        mismatchEl.text.trim(),")
                appendLine("${inner}        \"Mismatch message text\",")
                appendLine("${inner}    )")
            } else {
                appendLine("${inner}    val expectedMessage = $caseParam.expectedMismatchMessage")
                appendLine("${inner}    val mismatchEl = WaitUtils.visible(")
                appendLine("${inner}        driver,")
                appendLine("${inner}        AppiumBy.androidUIAutomator(")
                appendLine(
                    inner + "            \"\"\"new UiSelector().text(\"" + '$' + "expectedMessage\")\"\"\",",
                )
                appendLine("${inner}        ),")
                appendLine("${inner}        timeoutSeconds = 10,")
                appendLine("${inner}    )")
                appendLine("${inner}    Assert.assertEquals(")
                appendLine("${inner}        expectedMessage,")
                appendLine("${inner}        mismatchEl.text.trim(),")
                appendLine("${inner}        \"Mismatch message text\",")
                appendLine("${inner}    )")
            }
            appendLine("${inner}} else if ($caseParam.expectSuccessAfterContinue) {")
            appendLine("${inner}    $caseParam.expectedSuccessUiText?.let { successUiText ->")
            appendLine("${inner}        WaitUtils.visible(")
            appendLine("${inner}            driver,")
            appendLine("${inner}            AppiumBy.androidUIAutomator(")
            appendLine(
                inner + "                " + "\"\"\"new UiSelector().text(\"" + '$' + "successUiText\")\"\"\",",
            )
            appendLine("${inner}            ),")
            appendLine("${inner}            timeoutSeconds = 14,")
            appendLine("${inner}        )")
            appendLine("${inner}    }")
            appendLine("${inner}}")
            appendLine("${indent}}")
        }

        return AssembleResult(
            code = block.trimEnd(),
            scenarioCount = normalizedScenarios.size,
            stepCount = steps.size,
        )
    }

    private fun mapSendKeysExpression(
        step: RefactorRecordedStepExtractor.StepBlock,
        fieldProps: List<String>,
        caseParam: String,
    ): String {
        val original = step.sendKeysArg
        val resolved = RefactorDataDrivenFieldNames.resolveSendKeysProperty(original, fieldProps)
            ?: RefactorDataDrivenFieldNames.inferPropertyFromLocatorBlob(step.listOfBody, fieldProps)
        if (resolved != null) return "$caseParam.$resolved"
        if (original.isNullOrBlank()) {
            return fieldProps.firstOrNull()?.let { "$caseParam.$it" }
                ?: "error(\"No sendKeys target\")"
        }
        return original.replace("testData.", "$caseParam.")
    }

    private fun detectIndent(selection: String): String {
        val line = selection.lineSequence().firstOrNull { it.isNotBlank() } ?: return "        "
        val prefix = line.takeWhile { it.isWhitespace() }
        return if (prefix.isNotEmpty()) prefix else "        "
    }

    private fun kotlinStringLiteral(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** Emits one indented line: `"""new UiSelector().text(<textExpr>)""",` */
    private fun uiAutomatorSelectorLine(indent: String, textExpr: String): String =
        indent + "\"\"\"new UiSelector().text(" + textExpr + ")\"\"\","
}