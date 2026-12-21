package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.UiElement

/**
 * When the user pinned multiple locators, align Add Step output with [LocatorFallbackCodegen] (same as recorded actions).
 */
object AddStepMultiLocatorEnforcer {

    fun apply(
        block: String,
        instruction: String,
        element: UiElement?,
        locatorExprs: List<String>,
        userLocatorsPinned: Boolean,
        stepIndex: Int,
        draftContext: String = "",
    ): String {
        val exprs = locatorExprs.map { it.trim() }.filter { it.isNotBlank() }
        if (!userLocatorsPinned || exprs.isEmpty()) return block

        val compound = CompoundActionPromptParser.parse(instruction, element, draftContext)
        if (compound.size > 1) {
            val hasAll = blockContainsCompoundActions(block, compound)
            val hasMulti = usesMultiLocatorPattern(block)
            return if (!hasAll || !hasMulti) {
                LocatorFallbackCodegen.emitActionSequence("driver", exprs, compound, stepIndex)
            } else {
                block
            }
        }

        if (exprs.size <= 1) return block
        if (usesMultiLocatorPattern(block)) return block
        if (usesPageObjectOnly(block)) return block

        if (usesOnlyPrimaryLocator(block, exprs)) {
            codegenFromInstruction(instruction, element, exprs, stepIndex, draftContext)?.let { return it }
        }
        return block
    }

    internal fun usesMultiLocatorPattern(block: String): Boolean {
        val t = block
        return t.contains("byOptions") && t.contains("firstNotNullOfOrNull")
    }

    internal fun usesOnlyPrimaryLocator(block: String, exprs: List<String>): Boolean {
        if (exprs.size <= 1) return false
        val primary = exprs.first()
        val othersUsed = exprs.drop(1).any { block.contains(it) }
        return block.contains(primary) && !othersUsed && !usesMultiLocatorPattern(block)
    }

    internal fun blockContainsCompoundActions(
        block: String,
        actions: List<PromptInterpretation>,
    ): Boolean {
        val lower = block.lowercase()
        return actions.all { action ->
            when (action.action) {
                RecordedActionType.CLICK, RecordedActionType.LONG_PRESS ->
                    lower.contains(".click()")
                RecordedActionType.CLEAR ->
                    lower.contains(".clear()")
                RecordedActionType.SEND_KEYS ->
                    lower.contains("sendkeys")
                else -> true
            }
        }
    }

    private fun usesPageObjectOnly(block: String): Boolean {
        val codeLines = block.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .toList()
        if (codeLines.isEmpty()) return false
        return codeLines.none { line ->
            line.contains("WaitUtils") || line.contains("AppiumBy") ||
                line.contains("Config.resourceId") || line.contains("byOptions")
        }
    }

    fun codegenFromInstruction(
        instruction: String,
        element: UiElement?,
        exprs: List<String>,
        stepIndex: Int,
        draftContext: String = "",
    ): String? {
        if (exprs.size <= 1) return null
        val compound = CompoundActionPromptParser.parse(instruction, element, draftContext)
        if (compound.size > 1) {
            return LocatorFallbackCodegen.emitActionSequence("driver", exprs, compound, stepIndex)
        }
        val interp = ActionPromptInterpreter.interpret(instruction, element, draftContext) ?: return null
        return when (interp.action) {
            RecordedActionType.CLICK,
            RecordedActionType.LONG_PRESS,
            -> LocatorFallbackCodegen.emitClick("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.TAP_IF_PRESENT ->
                LocatorFallbackCodegen.emitTapIfPresent("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.SEND_KEYS ->
                LocatorFallbackCodegen.emitActionSequence(
                    "driver",
                    exprs,
                    listOf(interp),
                    stepIndex,
                )
            RecordedActionType.CLEAR ->
                LocatorFallbackCodegen.emitClear("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.WAIT_CLICKABLE ->
                LocatorFallbackCodegen.emitClickable("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.ASSERT_DISPLAYED ->
                LocatorFallbackCodegen.emitVisible("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.SCROLL_DOWN ->
                LocatorFallbackCodegen.emitScrollDownUntilVisible("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.SCROLL_UP ->
                LocatorFallbackCodegen.emitScrollUpUntilVisible("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.SWIPE_UP_UNTIL_VISIBLE ->
                LocatorFallbackCodegen.emitSwipeUpUntilVisible("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE ->
                LocatorFallbackCodegen.emitSwipeDownUntilVisible("driver", exprs, stepIndex = stepIndex)
            RecordedActionType.FIND_ELEMENT ->
                LocatorFallbackCodegen.emitDriverFindElement("driver", exprs, stepIndex = stepIndex)
            else -> null
        }
    }
}