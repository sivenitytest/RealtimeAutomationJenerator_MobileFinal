package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile

/**
 * Kotlin lines when a step has multiple user-selected locators (try in order).
 */
object LocatorFallbackCodegen {

    fun normalizedExprs(
        step: RecordedStep,
        appIdPrefix: String,
        appPackage: String,
        framework: FrameworkExportProfile,
    ): List<String> {
        val all = listOf(step.locatorSnippet) + step.locatorFallbackSnippets
        return all
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { snippet ->
                KotlinLocatorExprEscaper.ensureValidKotlinLocatorExpr(
                    KotlinTestExporter.normalizeLocatorExpr(snippet, appIdPrefix, appPackage, framework),
                )
            }
    }

    fun emitClick(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return "${indent}WaitUtils.clickable($driverExpr, ${exprs[0]}).click()"
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine("${indent}        runCatching { WaitUtils.clickable($driverExpr, by, timeoutSeconds = 4) }.getOrNull()")
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendLine("${indent}    $elVar.click()")
            appendLine("${indent}}")
        }.trimEnd()
    }

    fun emitVisible(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitFindElement(driverExpr, exprs, waitKind = "visible", indent, stepIndex)

    fun emitClear(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return "${indent}WaitUtils.visible($driverExpr, ${exprs[0]}).clear()"
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine("${indent}        runCatching { WaitUtils.visible($driverExpr, by, timeoutSeconds = 4) }.getOrNull()")
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendLine("${indent}    $elVar.clear()")
            appendLine("${indent}}")
        }.trimEnd()
    }

    fun emitSendKeys(
        driverExpr: String,
        exprs: List<String>,
        text: String,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return "${indent}WaitUtils.visible($driverExpr, ${exprs[0]}).sendKeys(\"$text\")"
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine("${indent}        runCatching { WaitUtils.visible($driverExpr, by, timeoutSeconds = 4) }.getOrNull()")
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendLine("${indent}    $elVar.sendKeys(\"$text\")")
            appendLine("${indent}}")
        }.trimEnd()
    }

    fun emitClickable(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitFindElement(driverExpr, exprs, waitKind = "clickable", indent, stepIndex)

    fun emitTapIfPresent(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return buildString {
                appendLine("${indent}WaitUtils.optionalVisible($driverExpr, ${exprs[0]}, timeoutSeconds = 5)?.let { el ->")
                appendLine("${indent}    TapUtils.tapAtCenter($driverExpr as AndroidDriver, el)")
                appendLine("${indent}}")
            }.trimEnd()
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine("${indent}        WaitUtils.optionalVisible($driverExpr, by, timeoutSeconds = 3)")
            appendLine("${indent}    }")
            appendLine("${indent}    $elVar?.let { TapUtils.tapAtCenter($driverExpr as AndroidDriver, it) }")
            appendLine("${indent}}")
        }.trimEnd()
    }

    fun emitScrollDownUntilVisible(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitScrollMethod(driverExpr, exprs, "scrollDownUntilVisible", indent, stepIndex)

    fun emitScrollUpUntilVisible(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitScrollMethod(driverExpr, exprs, "scrollUpUntilVisible", indent, stepIndex)

    fun emitSwipeUpUntilVisible(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitScrollMethod(driverExpr, exprs, "swipeUpUntilVisible", indent, stepIndex)

    fun emitSwipeDownUntilVisible(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String = emitScrollMethod(driverExpr, exprs, "swipeDownUntilVisible", indent, stepIndex)

    fun emitDriverFindElement(
        driverExpr: String,
        exprs: List<String>,
        indent: String = "        ",
        stepIndex: Int = 0,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: find element — missing locator"
        if (exprs.size == 1) {
            return "${indent}$driverExpr.findElement(${exprs[0]})"
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine(
                "${indent}        runCatching { $driverExpr.findElement(by) }.getOrNull()?.takeIf { it.isDisplayed }",
            )
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendLine("${indent}    $elVar")
            appendLine("${indent}}")
        }.trimEnd()
    }

    private fun emitScrollMethod(
        driverExpr: String,
        exprs: List<String>,
        scrollMethod: String,
        indent: String,
        stepIndex: Int,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return "${indent}ScrollUtils.$scrollMethod($driverExpr as AndroidDriver, ${exprs[0]})"
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine(
                "${indent}        runCatching { ScrollUtils.$scrollMethod($driverExpr as AndroidDriver, by) }.getOrNull()",
            )
            appendLine("${indent}    }")
            appendLine(
                "${indent}    if ($elVar == null) error(\"Could not scroll to element with selected locators\")",
            )
            appendLine("${indent}}")
        }.trimEnd()
    }

    /**
     * One `run` block: resolve element (multi-locator fallback), then apply [actions] in order on the same element.
     */
    fun emitActionSequence(
        driverExpr: String,
        exprs: List<String>,
        actions: List<PromptInterpretation>,
        stepIndex: Int = 0,
        indent: String = "        ",
    ): String {
        if (exprs.isEmpty() || actions.isEmpty()) return "${indent}// TODO: missing locator or actions"
        if (actions.size == 1) {
            return emitSingleInterpretation(driverExpr, exprs, actions.single(), stepIndex, indent)
        }
        val resolveWait = if (actions.any { it.action == RecordedActionType.CLICK }) "clickable" else "visible"
        if (exprs.size == 1) {
            val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
            return buildString {
                appendLine("${indent}run {")
                appendLine("${indent}    val $elVar = WaitUtils.$resolveWait($driverExpr, ${exprs[0]})")
                appendActionLines(elVar, actions, indent)
                appendLine("${indent}}")
            }.trimEnd()
        }
        val (byOptionsVar, elVar) = fallbackVarNames(stepIndex)
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    val $elVar = $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine(
                "${indent}        runCatching { WaitUtils.$resolveWait($driverExpr, by, timeoutSeconds = 4) }.getOrNull()",
            )
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendActionLines(elVar, actions, indent)
            appendLine("${indent}}")
        }.trimEnd()
    }

    internal fun formatSendKeysArgument(textValue: String): String {
        val t = textValue.trim()
        if (t.isEmpty()) return "\"\""
        if (Regex("""^testData\.[A-Za-z0-9_]+$""").matches(t)) return t
        if (Regex("""^[A-Za-z_][\w.]*$""").matches(t) && t.contains(".")) return t
        return "\"${KotlinTestExporter.escapeKotlinString(t)}\""
    }

    private fun emitSingleInterpretation(
        driverExpr: String,
        exprs: List<String>,
        action: PromptInterpretation,
        stepIndex: Int,
        indent: String,
    ): String = when (action.action) {
        RecordedActionType.CLICK, RecordedActionType.LONG_PRESS -> emitClick(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.CLEAR -> emitClear(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.SEND_KEYS -> emitSendKeys(driverExpr, exprs, action.textValue, indent, stepIndex)
        RecordedActionType.WAIT_CLICKABLE -> emitClickable(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.ASSERT_DISPLAYED -> emitVisible(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.TAP_IF_PRESENT -> emitTapIfPresent(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.SCROLL_DOWN -> emitScrollDownUntilVisible(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.SCROLL_UP -> emitScrollUpUntilVisible(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.SWIPE_UP_UNTIL_VISIBLE -> emitSwipeUpUntilVisible(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE -> emitSwipeDownUntilVisible(driverExpr, exprs, indent, stepIndex)
        RecordedActionType.FIND_ELEMENT -> emitDriverFindElement(driverExpr, exprs, indent, stepIndex)
        else -> "${indent}// TODO: unsupported action ${action.action}"
    }

    private fun StringBuilder.appendActionLines(
        elVar: String,
        actions: List<PromptInterpretation>,
        indent: String,
    ) {
        actions.forEach { action ->
            when (action.action) {
                RecordedActionType.CLICK, RecordedActionType.LONG_PRESS ->
                    appendLine("${indent}    $elVar.click()")
                RecordedActionType.CLEAR ->
                    appendLine("${indent}    $elVar.clear()")
                RecordedActionType.SEND_KEYS -> {
                    val arg = formatSendKeysArgument(action.textValue)
                    appendLine("${indent}    $elVar.sendKeys($arg)")
                }
                else -> appendLine("${indent}    // skipped ${action.action}")
            }
        }
    }

    private fun fallbackVarNames(stepIndex: Int): Pair<String, String> =
        if (stepIndex > 0) "byOptions$stepIndex" to "el$stepIndex" else "byOptions" to "el"

    private fun emitFindElement(
        driverExpr: String,
        exprs: List<String>,
        waitKind: String,
        indent: String,
        stepIndex: Int,
    ): String {
        if (exprs.isEmpty()) return "${indent}// TODO: missing locator"
        if (exprs.size == 1) {
            return "${indent}WaitUtils.$waitKind($driverExpr, ${exprs[0]})"
        }
        val byOptionsVar = fallbackVarNames(stepIndex).first
        return buildString {
            appendLine("${indent}run {")
            appendLine("${indent}    val $byOptionsVar = listOf(")
            exprs.forEach { appendLine("${indent}        $it,") }
            appendLine("${indent}    )")
            appendLine("${indent}    $byOptionsVar.firstNotNullOfOrNull { by ->")
            appendLine("${indent}        runCatching { WaitUtils.$waitKind($driverExpr, by, timeoutSeconds = 4) }.getOrNull()")
            appendLine("${indent}    } ?: error(\"Element not found with selected locators\")")
            appendLine("${indent}}")
        }.trimEnd()
    }
}