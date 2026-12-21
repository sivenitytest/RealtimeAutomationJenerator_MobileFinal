package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.RecordedStep

enum class StepReuseKind {
    PAGE_METHOD,
    PROJECT_LOCATOR,
    INLINE,
}

data class StepReusePlan(
    val kind: StepReuseKind,
    val comment: String,
    val kotlinLine: String,
    val imports: Set<String> = emptySet(),
    val pageTypes: Set<String> = emptySet(),
)

object StepReuseResolver {

    fun resolve(
        step: RecordedStep,
        index: ProjectKotlinIndex,
        appIdPrefix: String,
        appPackage: String,
        kotlinFileContext: String = "",
    ): StepReusePlan {
        val stepIds = LocatorKeyExtractor.resourceIdsFromSnippet(step.locatorSnippet) +
            step.locatorFallbackSnippets.flatMap { LocatorKeyExtractor.resourceIdsFromSnippet(it) }
        val simpleIds = stepIds.map { LocatorKeyExtractor.simpleName(it) }.toSet()

        var method = index.methods
            .filter { it.isPublic }
            .filter { m -> m.resourceIds.any { id -> simpleIds.contains(LocatorKeyExtractor.simpleName(id)) || stepIds.contains(id) } }
            .filter { actionMatches(step.action, it) }
            .filter { m ->
                m.parameterNames.isEmpty() ||
                    PageMethodArgumentResolver.canResolveAllArguments(m, step, kotlinFileContext)
            }
            .maxByOrNull { scoreMethod(it, step, kotlinFileContext) }

        if (method == null) {
            method = matchPageMethodByLabelAndLocator(step, index, simpleIds, stepIds)
                ?.takeIf { m ->
                    m.parameterNames.isEmpty() ||
                        PageMethodArgumentResolver.canResolveAllArguments(m, step, kotlinFileContext)
                }
        }

        if (method != null && method.className.endsWith("Page")) {
            val call = PageMethodArgumentResolver.formatCall(method, step, kotlinFileContext)
            return StepReusePlan(
                kind = StepReuseKind.PAGE_METHOD,
                comment = "Reuses ${method.className}.${method.methodName}() from project",
                kotlinLine = call,
                imports = setOf("${method.packageName}.${method.className}"),
                pageTypes = setOf(method.className),
            )
        }

        val field = index.locatorFields
            .filter { f ->
                f.resourceIds.any { id ->
                    simpleIds.contains(LocatorKeyExtractor.simpleName(id)) || stepIds.contains(id)
                }
            }
            .maxByOrNull { if (!it.isPrivate) 2 else 1 }

        if (field != null) {
            val expr = normalizeLocatorExpr(field.locatorExpression, appIdPrefix, appPackage)
            val line = lineForAction(step, expr)
            val hint = if (field.isPrivate) {
                "Mirror locator from ${field.className}.${field.fieldName} (private in project)"
            } else {
                "Same locator as ${field.className}.${field.fieldName}"
            }
            return StepReusePlan(
                kind = StepReuseKind.PROJECT_LOCATOR,
                comment = hint,
                kotlinLine = line,
                pageTypes = emptySet(),
            )
        }

        val utilPlan = utilityLine(step, index)
        if (utilPlan != null) return utilPlan

        return StepReusePlan(
            kind = StepReuseKind.INLINE,
            comment = "",
            kotlinLine = "",
        )
    }

    private fun actionMatches(action: RecordedActionType, method: IndexedMethod): Boolean = when (action) {
        RecordedActionType.CLICK, RecordedActionType.TAP_IF_PRESENT, RecordedActionType.LONG_PRESS ->
            method.callsClick ||
                method.methodName.startsWith("tap", ignoreCase = true) ||
                method.methodName.startsWith("open", ignoreCase = true) ||
                method.methodName.startsWith("select", ignoreCase = true) ||
                method.methodName.startsWith("click", ignoreCase = true)
        RecordedActionType.SEND_KEYS, RecordedActionType.CLEAR ->
            method.callsSendKeys || method.methodName.contains("fill", ignoreCase = true) ||
                method.methodName.contains("type", ignoreCase = true)
        RecordedActionType.SCROLL_DOWN, RecordedActionType.SCROLL_UP, RecordedActionType.SCROLL_TO_RESOURCE_ID,
        RecordedActionType.SWIPE_UP_UNTIL_VISIBLE, RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE,
        ->
            method.callsScroll || method.methodName.contains("scroll", ignoreCase = true) ||
                method.methodName.contains("swipe", ignoreCase = true)
        RecordedActionType.FIND_ELEMENT -> method.callsWaitUtils || method.callsClick
        RecordedActionType.ASSERT_DISPLAYED, RecordedActionType.ASSERT_TEXT_CONTAINS,
        RecordedActionType.ASSERT_TEXT_EQUALS, RecordedActionType.ASSERT_ENABLED,
        ->
            method.methodName.startsWith("assert", ignoreCase = true) || method.methodName.startsWith("wait", ignoreCase = true)
        RecordedActionType.WAIT_CLICKABLE -> method.callsWaitUtils
        else -> method.callsWaitUtils || method.callsClick
    }

    private fun scoreMethod(method: IndexedMethod, step: RecordedStep, kotlinFile: String): Int {
        var s = 0
        if (method.className.endsWith("Page")) s += 10
        if (method.methodName.startsWith("tap") && step.action == RecordedActionType.CLICK) s += 5
        if (method.methodName.startsWith("assert") && step.action.name.startsWith("ASSERT")) s += 5
        s += method.resourceIds.size
        s += labelOverlapScore(step, method.methodName)
        if (method.parameterNames.isNotEmpty()) {
            if (PageMethodArgumentResolver.canResolveAllArguments(method, step, kotlinFile)) {
                s += 8
            } else {
                s -= 20
            }
            if (method.parameterNames.size >= 2 && step.action == RecordedActionType.CLICK && step.textValue.isBlank()) {
                s -= 5
            }
        }
        return s
    }

    private fun matchPageMethodByLabelAndLocator(
        step: RecordedStep,
        index: ProjectKotlinIndex,
        simpleIds: Set<String>,
        stepIds: Set<String>,
    ): IndexedMethod? {
        val fieldMatch = index.locatorFields
            .filter { f ->
                f.resourceIds.any { id ->
                    simpleIds.contains(LocatorKeyExtractor.simpleName(id)) || stepIds.contains(id)
                }
            }
            .map { it.className }
            .toSet()
        return index.methods
            .filter { it.isPublic && it.className.endsWith("Page") }
            .filter { actionMatches(step.action, it) }
            .filter { m -> fieldMatch.isEmpty() || m.className in fieldMatch }
            .maxByOrNull { labelOverlapScore(step, it.methodName) }
            ?.takeIf { labelOverlapScore(step, it.methodName) >= 3 }
    }

    private fun labelOverlapScore(step: RecordedStep, methodName: String): Int {
        val labelTokens = tokensFromLabel(step.elementLabel) + tokensFromLabel(step.screenLabel)
        if (labelTokens.isEmpty()) return 0
        val methodTokens = camelTokens(methodName)
        return labelTokens.intersect(methodTokens).size * 3
    }

    private fun tokensFromLabel(label: String): Set<String> =
        label.lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length > 1 }
            .toSet()

    private fun camelTokens(name: String): Set<String> =
        name
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length > 1 }
            .toSet()

    private fun utilityLine(step: RecordedStep, index: ProjectKotlinIndex): StepReusePlan? {
        when (step.action) {
            RecordedActionType.SCROLL_DOWN, RecordedActionType.SCROLL_UP -> {
                if (index.utilities.any { it.objectName == "ScrollUtils" }) {
                    return StepReusePlan(
                        kind = StepReuseKind.PROJECT_LOCATOR,
                        comment = "Uses project ScrollUtils",
                        kotlinLine = "",
                    )
                }
            }
            else -> Unit
        }
        return null
    }

    fun normalizeLocatorExpr(expr: String, appIdPrefix: String, appPackage: String): String {
        val prefix = appIdPrefix.ifBlank { appPackage }
        val idMatch = Regex("""AppiumBy\.id\("([^"]+)"\)""").find(expr)
        if (idMatch != null) {
            val fullId = idMatch.groupValues[1]
            val short = LocatorKeyExtractor.simpleName(fullId)
            if (prefix.isNotBlank() && (fullId.startsWith("$prefix:id/") || !fullId.contains(":id/"))) {
                return """AppiumBy.id(Config.resourceId("$short"))"""
            }
        }
        return expr.trim()
    }

    private fun lineForAction(step: RecordedStep, byExpr: String): String = when (step.action) {
        RecordedActionType.CLICK -> "WaitUtils.clickable(driver, $byExpr).click()"
        RecordedActionType.SEND_KEYS -> {
            val text = step.textValue.replace("\\", "\\\\").replace("\"", "\\\"")
            "WaitUtils.visible(driver, $byExpr).sendKeys(\"$text\")"
        }
        RecordedActionType.ASSERT_DISPLAYED -> "WaitUtils.visible(driver, $byExpr)"
        else -> "WaitUtils.visible(driver, $byExpr)"
    }
}