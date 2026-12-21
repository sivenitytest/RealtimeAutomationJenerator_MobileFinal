package com.example.locatorexplorer.replay

import com.example.locatorexplorer.project.ProjectKotlinIndex
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By

data class StepReplayResult(
    val success: Boolean,
    val message: String,
    val locatorIndex: Int? = null,
    val locatorCount: Int = 0,
    val action: String = "",
)

/**
 * Runs a selected Kotlin step snippet on the live Appium session.
 */
object KotlinStepReplayer {

    internal fun stepKindForTests(
        text: String,
        projectIndex: ProjectKotlinIndex? = null,
    ): String {
        val trimmed = text.trim()
        PageMethodCallParser.parsePrimary(trimmed)?.let { call ->
            if (projectIndex != null && ReplayPageMethodExpander.canReplay(projectIndex, call)) {
                return "PAGE_METHOD"
            }
        }
        if (looksLikePageObjectCall(trimmed)) return "PAGE_METHOD_UNSUPPORTED"
        return classifyStep(trimmed).name
    }

    fun replay(
        selection: String,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
        projectIndex: ProjectKotlinIndex? = null,
    ): StepReplayResult {
        val text = selection.trim()
        require(text.isNotBlank()) { "Select Kotlin step line(s) in the editor first." }
        PageMethodCallParser.parsePrimary(text)?.let { call ->
            val index = projectIndex
                ?: error(
                    "Page object replay needs an analyzed project — set project root and click Analyze project, " +
                        "then Test on device again.",
                )
            return replayPageMethod(call, driver, appIdPrefix, appPackage, index)
        }
        if (looksLikePageObjectCall(text)) {
            error("Page object calls are not supported for Test on device — select inline WaitUtils + AppiumBy lines.")
        }

        return when (classifyStep(text)) {
            StepKind.HIDE_KEYBOARD -> {
                ReplayDriverActions.hideKeyboard(driver)
                success("hide keyboard", null, 0)
            }
            StepKind.PRESS_BACK -> {
                ReplayDriverActions.pressBack(driver)
                success("press back", null, 0)
            }
            StepKind.NAVIGATE_BACK -> {
                ReplayDriverActions.navigateBack(driver)
                success("navigate back", null, 0)
            }
            StepKind.SCROLL_TO_RESOURCE_ID -> {
                val resId = parseScrollToResourceIdArg(text, appIdPrefix, appPackage)
                ReplayScrollHelper.scrollToResourceIdIfNeeded(driver, resId)
                success("scroll to resource-id", null, 0, resId)
            }
            StepKind.SCROLL_DOWN -> replayScroll(text, driver, appIdPrefix, appPackage, down = true)
            StepKind.SCROLL_UP -> replayScroll(text, driver, appIdPrefix, appPackage, down = false)
            StepKind.TAP_IF_PRESENT -> replayTapIfPresent(text, driver, appIdPrefix, appPackage)
            StepKind.OPTIONAL_TAP_AT_CENTER ->
                replayOptionalTapAtCenter(text, driver, appIdPrefix, appPackage)
            StepKind.HELPER_CALL -> replayHelperCall(text, driver)
            StepKind.ELEMENT -> replayElementAction(text, driver, appIdPrefix, appPackage)
        }
    }

    private enum class StepKind {
        HIDE_KEYBOARD,
        PRESS_BACK,
        NAVIGATE_BACK,
        SCROLL_TO_RESOURCE_ID,
        SCROLL_DOWN,
        SCROLL_UP,
        TAP_IF_PRESENT,
        OPTIONAL_TAP_AT_CENTER,
        HELPER_CALL,
        ELEMENT,
    }

    private fun classifyStep(text: String): StepKind {
        HelperCallParser.parsePrimary(text)?.let { call ->
            if (ReplayHelperRegistry.supports(call)) return StepKind.HELPER_CALL
        }
        return when {
            text.contains("hideKeyboard", ignoreCase = true) ||
                text.contains("mobile: hideKeyboard") -> StepKind.HIDE_KEYBOARD
            text.contains("AndroidKey.BACK") || text.contains("pressKey") && text.contains("BACK") ->
                StepKind.PRESS_BACK
            text.contains("navigate().back()") -> StepKind.NAVIGATE_BACK
            text.contains("scrollToResourceIdIfNeeded") -> StepKind.SCROLL_TO_RESOURCE_ID
            text.contains("swipeUpUntilVisible") -> StepKind.SCROLL_DOWN
            text.contains("swipeDownUntilVisible") -> StepKind.SCROLL_UP
            text.contains("scrollDownUntilVisible") -> StepKind.SCROLL_DOWN
            text.contains("scrollUpUntilVisible") -> StepKind.SCROLL_UP
            text.contains(PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER) ->
                StepKind.OPTIONAL_TAP_AT_CENTER
            text.contains("TapUtils.") -> StepKind.TAP_IF_PRESENT
            else -> StepKind.ELEMENT
        }
    }

    private fun replayPageMethod(
        call: ParsedPageMethodCall,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
        index: ProjectKotlinIndex,
    ): StepReplayResult {
        val lines = ReplayPageMethodExpander.plannedActionLines(
            index,
            call,
            appIdPrefix = appIdPrefix,
            appPackage = appPackage,
        )
        var last: StepReplayResult? = null
        for (line in lines) {
            ReplayCancellation.current()?.throwIfCancelled()
            last = replay(line, driver, appIdPrefix, appPackage, projectIndex = null)
        }
        val detail = last?.message.orEmpty()
        return StepReplayResult(
            success = true,
            message = "${call.pageClass}.${call.methodName}() — ${lines.size} step(s) — $detail",
            locatorIndex = last?.locatorIndex,
            locatorCount = last?.locatorCount ?: 0,
            action = "page method",
        )
    }

    private fun replayHelperCall(text: String, driver: AndroidDriver): StepReplayResult {
        val call = HelperCallParser.parsePrimary(text)
            ?: error("Could not parse project helper call in selection.")
        val timeout = detectFallbackTimeoutSeconds(text).coerceAtLeast(4)
        return ReplayHelperRegistry.replay(call, driver, timeoutSeconds = 15.coerceAtLeast(timeout))
    }

    private fun replayScroll(
        text: String,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
        down: Boolean,
    ): StepReplayResult {
        val bys = resolveLocators(text, appIdPrefix, appPackage)
        for ((i, by) in bys.withIndex()) {
            val el = runCatching {
                if (down) ReplayScrollHelper.scrollDownUntilVisible(driver, by)
                else ReplayScrollHelper.scrollUpUntilVisible(driver, by)
            }.getOrNull()
            if (el != null) {
                return success(
                    if (down) "scroll down until visible" else "scroll up until visible",
                    i,
                    bys.size,
                )
            }
        }
        error("Could not scroll to element with ${bys.size} locator(s) on current screen.")
    }

    private fun replayOptionalTapAtCenter(
        text: String,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
    ): StepReplayResult {
        val snippet = text.replace(PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER, "").trim()
        val bys = resolveLocators(snippet, appIdPrefix, appPackage)
        val timeout = Regex("""timeoutSeconds\s*=\s*(\d+)""").find(snippet)?.groupValues?.get(1)?.toLongOrNull() ?: 5L
        bys.forEachIndexed { i, by ->
            val el = ReplayWaitHelper.waitOptionalVisible(driver, by, timeout) ?: return@forEachIndexed
            ReplayTapHelper.tapAtCenter(driver, el)
            return success("optional tap at center", i, bys.size)
        }
        return success("optional tap at center (no match — skipped)", null, bys.size)
    }

    private fun replayTapIfPresent(
        text: String,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
    ): StepReplayResult {
        val bys = resolveLocators(text, appIdPrefix, appPackage)
        val timeout = Regex("""timeoutSeconds\s*=\s*(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 5L
        bys.forEachIndexed { i, by ->
            val el = ReplayWaitHelper.waitOptionalVisible(driver, by, timeout) ?: return@forEachIndexed
            ReplayTapHelper.tapAtCenter(driver, el)
            return success("tap if present", i, bys.size)
        }
        return success("tap if present (no match — skipped)", null, bys.size)
    }

    private fun replayElementAction(
        text: String,
        driver: AndroidDriver,
        appIdPrefix: String,
        appPackage: String,
    ): StepReplayResult {
        val action = detectElementAction(text)
        val fallbackTimeout = detectFallbackTimeoutSeconds(text)
        val primaryTimeout = detectPrimaryTimeoutSeconds(text, fallbackTimeout)
        val bys = resolveLocators(text, appIdPrefix, appPackage)

        if (action == ElementAction.FIND_ONLY) {
            for ((i, by) in bys.withIndex()) {
                val el = runCatching { driver.findElement(by) }.getOrNull()?.takeIf { it.isDisplayed }
                if (el != null) {
                    return success("find element", i, bys.size)
                }
            }
            error("Element not found with ${bys.size} locator(s) on current screen.")
        }

        val needClickable = when (action) {
            ElementAction.FIND_ONLY -> error("unreachable")
            ElementAction.CLICK -> true
            ElementAction.VISIBLE_ONLY -> text.contains("WaitUtils.clickable")
            ElementAction.CLEAR, ElementAction.SEND_KEYS ->
                text.contains("WaitUtils.clickable") ||
                    (text.contains("firstNotNullOfOrNull") && text.contains("clickable"))
        }

        val (element, index) = findWithFallback(driver, bys, fallbackTimeout, needClickable)

        when (action) {
            ElementAction.FIND_ONLY -> error("unreachable")
            ElementAction.CLICK -> element.click()
            ElementAction.CLEAR -> {
                ReplayWaitHelper.waitVisible(driver, bys[index], primaryTimeout)
                element.clear()
            }
            ElementAction.SEND_KEYS -> {
                val keys = parseSendKeysArgument(text)
                ReplayWaitHelper.waitVisible(driver, bys[index], primaryTimeout)
                element.clear()
                element.sendKeys(keys)
            }
            ElementAction.VISIBLE_ONLY -> Unit
        }

        return success(
            action.name.lowercase().replace('_', ' '),
            index,
            bys.size,
        )
    }

    private fun resolveLocators(text: String, appIdPrefix: String, appPackage: String): List<By> {
        val exprs = GeneratedKotlinLocatorParser.extractListOfLocatorExpressions(text)
            ?: GeneratedKotlinLocatorParser.extractInlineLocatorExpressions(text).ifEmpty {
                parseSingleLocatorArgAfterScrollOrWait(text)
            }
        if (exprs.isEmpty()) {
            error("No AppiumBy / By.xpath locator found in selection.")
        }
        return exprs.mapIndexed { index, expr ->
            GeneratedKotlinLocatorParser.toBy(expr, appIdPrefix, appPackage)
                ?: error("Could not parse locator #${index + 1}: ${expr.take(120)}")
        }
    }

    private fun parseSingleLocatorArgAfterScrollOrWait(text: String): List<String> {
        val patterns = listOf(
            Regex("""ScrollUtils\.(?:scroll|swipe)(?:Down|Up)UntilVisible\([^,]+,\s*(.+)\)\s*"""),
            Regex("""driver\.findElement\(\s*(.+)\)\s*"""),
            Regex("""WaitUtils\.(?:clickable|visible)\(\s*driver\s*,\s*(.+)\)"""),
            Regex(
                """TapUtils\.\w+\(\s*driver[^,]*,\s*WaitUtils\.(?:clickable|visible)\(\s*driver\s*,\s*(.+)\)""",
            ),
            Regex("""WaitUtils\.optionalVisible\(\s*driver\s*,\s*(.+)\)"""),
        )
        for (pattern in patterns) {
            val m = pattern.find(text.trim()) ?: continue
            val expr = m.groupValues[1].trim().trimEnd(')')
            if (expr.contains("AppiumBy") || expr.contains("By.xpath")) return listOf(expr)
        }
        return emptyList()
    }

    private fun parseScrollToResourceIdArg(text: String, appIdPrefix: String, appPackage: String): String {
        val m = Regex("""scrollToResourceIdIfNeeded\([^,]+,\s*([^)]+)\)""").find(text)
            ?: error("Could not parse scrollToResourceIdIfNeeded argument.")
        val raw = m.groupValues[1].trim().removeSurrounding("\"").trim()
        val simple = Regex("""Config\.resourceId\("([^"]+)"\)""").find(raw)?.groupValues?.get(1) ?: raw
        return GeneratedKotlinLocatorParser.fullResourceId(simple, appIdPrefix.ifBlank { appPackage })
    }

    private enum class ElementAction {
        CLICK,
        SEND_KEYS,
        CLEAR,
        VISIBLE_ONLY,
        FIND_ONLY,
    }

    private fun detectElementAction(text: String): ElementAction = when {
        text.contains(".sendKeys(") -> ElementAction.SEND_KEYS
        text.contains(".clear()") && !text.contains(".click()") -> ElementAction.CLEAR
        text.contains(".click()") -> ElementAction.CLICK
        text.contains("WaitUtils.visible") || text.contains("WaitUtils.clickable") -> ElementAction.VISIBLE_ONLY
        text.contains(".findElement(") -> ElementAction.FIND_ONLY
        else -> error("Unsupported action — select a supported WaitUtils / ScrollUtils / driver step.")
    }

    private fun success(
        label: String,
        locatorIndex: Int?,
        locatorCount: Int,
        extra: String? = null,
    ): StepReplayResult {
        val locatorHint = when {
            locatorCount > 1 && locatorIndex != null ->
                "Locator ${locatorIndex + 1}/$locatorCount succeeded."
            locatorCount > 1 -> "Tried $locatorCount locator(s)."
            extra != null -> extra
            locatorCount == 1 -> "Locator matched."
            else -> "OK."
        }
        return StepReplayResult(
            success = true,
            message = "$label OK — $locatorHint",
            locatorIndex = locatorIndex,
            locatorCount = locatorCount,
            action = label,
        )
    }

    private fun detectFallbackTimeoutSeconds(text: String): Long {
        val m = Regex("""timeoutSeconds\s*=\s*(\d+)""").find(text)
        return m?.groupValues?.get(1)?.toLongOrNull() ?: 4L
    }

    private fun detectPrimaryTimeoutSeconds(text: String, fallback: Long): Long {
        if (text.contains("firstNotNullOfOrNull")) return fallback
        val m = Regex("""WaitUtils\.(?:clickable|visible)\([^)]*timeoutSeconds\s*=\s*(\d+)""").find(text)
        return m?.groupValues?.get(1)?.toLongOrNull() ?: 15L
    }

    private fun parseSendKeysArgument(text: String): String {
        val m = Regex("""\.sendKeys\(([^)]+)\)""").find(text)
        val raw = m?.groupValues?.get(1)?.trim().orEmpty()
        if (raw.startsWith("\"") && raw.endsWith("\"")) {
            return raw.removeSurrounding("\"").replace("\\\"", "\"")
        }
        error("Only string literal sendKeys is supported for Test (got: $raw)")
    }

    private fun findWithFallback(
        driver: AndroidDriver,
        bys: List<By>,
        timeoutSeconds: Long,
        needClickable: Boolean,
    ): Pair<org.openqa.selenium.WebElement, Int> {
        bys.forEachIndexed { index, by ->
            ReplayCancellation.current()?.throwIfCancelled()
            val el = runCatching {
                if (needClickable) {
                    ReplayWaitHelper.waitClickable(driver, by, timeoutSeconds)
                } else {
                    ReplayWaitHelper.waitVisible(driver, by, timeoutSeconds)
                }
            }.getOrNull()
            if (el != null) return el to index
        }
        error("Element not found — tried ${bys.size} locator(s) on current screen (${timeoutSeconds}s each).")
    }

    private fun looksLikePageObjectCall(text: String): Boolean {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("//") }
        return lines.any { line ->
            Regex("""\w+Page\s*\(\s*driver\s*\)""").containsMatchIn(line) ||
                (line.contains("Page(driver)") && line.contains("."))
        }
    }
}