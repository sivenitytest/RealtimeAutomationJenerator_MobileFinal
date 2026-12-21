package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile

object KotlinTestExporter {

    internal fun resolveClassName(session: RecordingSession, className: String? = null): String =
        className?.trim()?.takeIf { it.isNotBlank() }
            ?: session.name.replace(Regex("""[^\w]+"""), "_").let { sanitized ->
                if (sanitized.isBlank()) "Recording" else sanitized
            }

    fun stepBlock(
        step: RecordedStep,
        appIdPrefix: String,
        appPackage: String,
        framework: FrameworkExportProfile = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
        includeStepComment: Boolean = true,
    ): String = buildString {
        if (includeStepComment) {
            appendLine(StepCommentFormatter.commentLine(step))
        }
        appendStepBody(step, appIdPrefix, appPackage, framework)
    }.trimEnd()

    fun export(
        session: RecordingSession,
        className: String? = null,
        userKotlinContext: String = "",
        framework: FrameworkExportProfile = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
    ): String {
        val safeClass = resolveClassName(session, className)
        val methodName = "test_${session.name.replace(Regex("""[^\w]+"""), "_").lowercase()}"
        val steps = session.steps
        val usesScroll = steps.any {
            it.action in listOf(
                RecordedActionType.SCROLL_DOWN,
                RecordedActionType.SCROLL_UP,
                RecordedActionType.SCROLL_TO_RESOURCE_ID,
                RecordedActionType.SWIPE_UP_UNTIL_VISIBLE,
                RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE,
            )
        }
        val usesAndroidDriver = usesScroll ||
            steps.any { it.action == RecordedActionType.TAP_IF_PRESENT }
        val usesTap = steps.any { it.action == RecordedActionType.TAP_IF_PRESENT }
        val usesBack = steps.any { it.action == RecordedActionType.PRESS_BACK }

        return buildString {
            appendLine("package ${framework.testPackage}")
            appendLine()
            appendLine("import ${framework.baseTestFqn}")
            framework.configFqn?.let { appendLine("import $it") }
            appendLine("import ${framework.waitUtilsFqn}")
            if (usesScroll) {
                framework.scrollUtilsFqn?.let { appendLine("import $it") }
            }
            if (usesTap) {
                framework.tapUtilsFqn?.let { appendLine("import $it") }
            }
            if (usesAndroidDriver) {
                appendLine("import io.appium.java_client.android.AndroidDriver")
            }
            if (usesBack) {
                appendLine("import io.appium.java_client.android.nativekey.AndroidKey")
                appendLine("import io.appium.java_client.android.nativekey.KeyEvent")
            }
            appendLine("import io.appium.java_client.AppiumBy")
            appendLine("import org.openqa.selenium.By")
            appendLine("import org.testng.Assert")
            appendLine("import org.testng.annotations.Test")
            appendLine()
            appendLine("class $safeClass : ${framework.baseTestSimpleName}() {")
            appendLine()
            appendLine("    @Test(description = \"Recorded: ${session.name}\")")
            appendLine("    fun $methodName() {")
            if (session.steps.isEmpty()) {
                appendLine("        // No steps recorded")
            }
            for (step in session.steps) {
                appendLine(StepCommentFormatter.commentLine(step))
                appendStepBody(step, session.appIdPrefix, session.appPackage, framework)
            }
            appendLine("    }")
            appendLine("}")
        }
    }

    private fun StringBuilder.appendStepBody(
        step: RecordedStep,
        appIdPrefix: String,
        appPackage: String,
        framework: FrameworkExportProfile,
    ) {
        val byExprs = LocatorFallbackCodegen.normalizedExprs(step, appIdPrefix, appPackage, framework)
        val byExpr = byExprs.firstOrNull().orEmpty()

        when (step.action) {
            RecordedActionType.CLICK -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: add locator for click on ${step.elementLabel}")
                } else if (byExprs.size == 1) {
                    appendLine("        WaitUtils.clickable(driver, ${byExprs[0]}).click()")
                } else {
                    appendLine(LocatorFallbackCodegen.emitClick("driver", byExprs, stepIndex = step.index))
                }
            }
            RecordedActionType.SEND_KEYS -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: add locator for sendKeys on ${step.elementLabel}")
                } else {
                    val text = escapeKotlinString(step.textValue)
                    appendLine(LocatorFallbackCodegen.emitSendKeys("driver", byExprs, text, stepIndex = step.index))
                }
            }
            RecordedActionType.WAIT_ACTIVITY -> {
                val act = escapeKotlinString(step.activity)
                val pkg = escapeKotlinString(step.packageName.ifBlank { appPackage })
                appendLine("        Assert.assertEquals(\"$pkg\", driver.currentPackage, \"Expected package\")")
                appendLine("        Assert.assertEquals(\"$act\", driver.currentActivity(), \"Expected activity\")")
            }
            RecordedActionType.ASSERT_DISPLAYED -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: assert displayed — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        WaitUtils.visible(driver, $byExpr)")
                } else {
                    appendLine(LocatorFallbackCodegen.emitVisible("driver", byExprs, stepIndex = step.index))
                }
            }
            RecordedActionType.ASSERT_ENABLED -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: assert enabled — missing locator")
                } else {
                    appendLine(
                        "        Assert.assertTrue(WaitUtils.visible(driver, $byExpr).isEnabled, \"Element should be enabled\")",
                    )
                }
            }
            RecordedActionType.ASSERT_TEXT_CONTAINS -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: assert text — missing locator")
                } else {
                    val expected = escapeKotlinString(step.expectedValue)
                    appendLine("        Assert.assertTrue(")
                    appendLine("            WaitUtils.visible(driver, $byExpr).text.orEmpty().contains(\"$expected\"),")
                    appendLine("            \"Expected text to contain '$expected'\",")
                    appendLine("        )")
                }
            }
            RecordedActionType.ASSERT_TEXT_EQUALS -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: assert text equals — missing locator")
                } else {
                    val expected = escapeKotlinString(step.expectedValue)
                    appendLine(
                        "        Assert.assertEquals(\"$expected\", WaitUtils.visible(driver, $byExpr).text.orEmpty().trim())",
                    )
                }
            }
            RecordedActionType.ASSERT_NOT_VISIBLE -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: assert not visible — missing locator")
                } else {
                    appendLine("        Assert.assertTrue(WaitUtils.invisible(driver, $byExpr))")
                }
            }
            RecordedActionType.ASSERT_COUNT -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: assert count — missing locator")
                } else {
                    val count = step.expectedValue.ifBlank { "1" }
                    appendLine("        Assert.assertEquals(")
                    appendLine("            $count,")
                    appendLine("            driver.findElements($byExpr).count { it.isDisplayed },")
                    appendLine("            \"Expected $count visible element(s)\",")
                    appendLine("        )")
                }
            }
            RecordedActionType.SCROLL_DOWN -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: scroll down until visible — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        ScrollUtils.scrollDownUntilVisible(driver as AndroidDriver, $byExpr)")
                } else {
                    appendLine(
                        LocatorFallbackCodegen.emitScrollDownUntilVisible(
                            "driver",
                            byExprs,
                            stepIndex = step.index,
                        ),
                    )
                }
            }
            RecordedActionType.SCROLL_UP -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: scroll up until visible — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        ScrollUtils.scrollUpUntilVisible(driver as AndroidDriver, $byExpr)")
                } else {
                    appendLine(
                        LocatorFallbackCodegen.emitScrollUpUntilVisible(
                            "driver",
                            byExprs,
                            stepIndex = step.index,
                        ),
                    )
                }
            }
            RecordedActionType.SWIPE_UP_UNTIL_VISIBLE -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: swipe up until visible — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        ScrollUtils.swipeUpUntilVisible(driver as AndroidDriver, $byExpr)")
                } else {
                    appendLine(
                        LocatorFallbackCodegen.emitSwipeUpUntilVisible(
                            "driver",
                            byExprs,
                            stepIndex = step.index,
                        ),
                    )
                }
            }
            RecordedActionType.SWIPE_DOWN_UNTIL_VISIBLE -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: swipe down until visible — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        ScrollUtils.swipeDownUntilVisible(driver as AndroidDriver, $byExpr)")
                } else {
                    appendLine(
                        LocatorFallbackCodegen.emitSwipeDownUntilVisible(
                            "driver",
                            byExprs,
                            stepIndex = step.index,
                        ),
                    )
                }
            }
            RecordedActionType.FIND_ELEMENT -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: find element — missing locator")
                } else {
                    appendLine(
                        LocatorFallbackCodegen.emitDriverFindElement(
                            "driver",
                            byExprs,
                            stepIndex = step.index,
                        ),
                    )
                }
            }
            RecordedActionType.SCROLL_TO_RESOURCE_ID -> {
                val resId = step.textValue.trim()
                when {
                    resId.isNotBlank() -> {
                        val escaped = escapeKotlinString(resId)
                        appendLine(
                            "        ScrollUtils.scrollToResourceIdIfNeeded(driver as AndroidDriver, \"$escaped\")",
                        )
                    }
                    byExprs.isEmpty() -> {
                        appendLine("        // TODO: scroll to resource-id — missing locator")
                    }
                    byExprs.size == 1 -> {
                        appendLine(
                            "        ScrollUtils.scrollDownUntilVisible(driver as AndroidDriver, $byExpr)",
                        )
                    }
                    else -> {
                        appendLine(
                            LocatorFallbackCodegen.emitScrollDownUntilVisible(
                                "driver",
                                byExprs,
                                stepIndex = step.index,
                            ),
                        )
                    }
                }
            }
            RecordedActionType.LONG_PRESS -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: long press — missing locator")
                } else {
                    appendLine("        val longPressTarget = WaitUtils.visible(driver, $byExpr)")
                    appendLine("        val longPressRect = longPressTarget.rect")
                    appendLine("        driver.executeScript(")
                    appendLine("            \"mobile: longClickGesture\",")
                    appendLine("            mapOf(")
                    appendLine("                \"x\" to longPressRect.x + longPressRect.width / 2,")
                    appendLine("                \"y\" to longPressRect.y + longPressRect.height / 2,")
                    appendLine("            ),")
                    appendLine("        )")
                }
            }
            RecordedActionType.CLEAR -> {
                if (byExpr.isBlank()) {
                    appendLine("        // TODO: clear — missing locator")
                } else {
                    appendLine("        WaitUtils.visible(driver, $byExpr).clear()")
                }
            }
            RecordedActionType.WAIT_CLICKABLE -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: wait clickable — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        WaitUtils.clickable(driver, $byExpr)")
                } else {
                    appendLine(LocatorFallbackCodegen.emitClickable("driver", byExprs, stepIndex = step.index))
                }
            }
            RecordedActionType.TAP_IF_PRESENT -> {
                if (byExprs.isEmpty()) {
                    appendLine("        // TODO: tap if present — missing locator")
                } else if (byExprs.size == 1) {
                    appendLine("        WaitUtils.optionalVisible(driver, $byExpr, timeoutSeconds = 5)?.let { el ->")
                    appendLine("            TapUtils.tapAtCenter(driver as AndroidDriver, el)")
                    appendLine("        }")
                } else {
                    val byVar = "byOptions${step.index}"
                    val elVar = "el${step.index}"
                    appendLine("        run {")
                    appendLine("            val $byVar = listOf(")
                    byExprs.forEach { appendLine("                $it,") }
                    appendLine("            )")
                    appendLine("            val $elVar = $byVar.firstNotNullOfOrNull { by ->")
                    appendLine("                WaitUtils.optionalVisible(driver, by, timeoutSeconds = 3)")
                    appendLine("            }")
                    appendLine("            $elVar?.let { TapUtils.tapAtCenter(driver as AndroidDriver, it) }")
                    appendLine("        }")
                }
            }
            RecordedActionType.PRESS_BACK -> {
                appendLine("        (driver as AndroidDriver).pressKey(KeyEvent(AndroidKey.BACK))")
            }
            RecordedActionType.HIDE_KEYBOARD -> {
                appendLine("        runCatching {")
                appendLine("            if ((driver as AndroidDriver).isKeyboardShown) driver.hideKeyboard()")
                appendLine("        }")
                appendLine("        runCatching { driver.executeScript(\"mobile: hideKeyboard\", emptyMap<String, Any>()) }")
            }
        }
        appendLine()
    }

    fun normalizeLocatorExpr(
        snippet: String,
        appIdPrefix: String,
        appPackage: String,
        framework: FrameworkExportProfile,
    ): String = normalizeLocatorForFramework(snippet, appIdPrefix, appPackage, framework)

    private fun normalizeLocatorForFramework(
        snippet: String,
        appIdPrefix: String,
        appPackage: String,
        framework: FrameworkExportProfile,
    ): String {
        if (snippet.isBlank()) return ""
        val prefix = appIdPrefix.ifBlank { appPackage }
        val idMatch = Regex("""AppiumBy\.id\("([^"]+)"\)""").find(snippet)
        if (idMatch != null) {
            val fullId = idMatch.groupValues[1]
            val short = fullId.substringAfter(":id/", fullId)
            if (prefix.isNotBlank() && fullId.startsWith("$prefix:id/")) {
                return if (framework.usesConfigShorthand) {
                    """AppiumBy.id(Config.resourceId("$short"))"""
                } else {
                    """AppiumBy.id("$fullId")"""
                }
            }
        }
        return snippet
    }

    internal fun escapeKotlinString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
}
