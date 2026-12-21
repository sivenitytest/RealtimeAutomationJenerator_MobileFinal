package com.example.locatorexplorer.replay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinStepReplayerParserTest {

    @Test
    fun normalizeConfigResourceId() {
        val raw = """AppiumBy.id(Config.resourceId("need_help_create_password_item"))"""
        val norm = GeneratedKotlinLocatorParser.normalizeExpression(raw, "com.app.tst", "com.app.tst")
        assertEquals("""AppiumBy.id("com.app.tst:id/need_help_create_password_item")""", norm)
    }

    @Test
    fun extractListOf_threeLocators() {
        val block = """
            run {
                val byOptions = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"a\")"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
                    By.xpath("//android.widget.EditText[@index=\"0\"]"),
                )
            }
        """.trimIndent()
        val list = GeneratedKotlinLocatorParser.extractListOfLocatorExpressions(block)
        requireNotNull(list)
        assertEquals(3, list.size)
    }

    @Test
    fun extractInline_singleClickLine() {
        val line =
            """WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("foo"))).click()"""
        val inline = GeneratedKotlinLocatorParser.extractInlineLocatorExpressions(line)
        assertEquals(1, inline.size)
        assertTrue(inline[0].contains("Config.resourceId"))
    }

    @Test
    fun toBy_parsesAfterNormalize() {
        val by = GeneratedKotlinLocatorParser.toBy(
            """AppiumBy.id(Config.resourceId("home_button"))""",
            "com.marriott.mrt",
            "com.marriott.mrt",
        )
        assertTrue(by.toString().contains("home_button"))
    }

    @Test
    fun classify_hideKeyboard_and_scroll() {
        val hide = """
            runCatching {
                if ((driver as AndroidDriver).isKeyboardShown) driver.hideKeyboard()
            }
        """.trimIndent()
        assertEquals("HIDE_KEYBOARD", KotlinStepReplayer.stepKindForTests(hide))
        assertEquals(
            "SCROLL_DOWN",
            KotlinStepReplayer.stepKindForTests(
                "ScrollUtils.scrollDownUntilVisible(driver as AndroidDriver, AppiumBy.id(\"a\"))",
            ),
        )
        assertEquals(
            "SCROLL_DOWN",
            KotlinStepReplayer.stepKindForTests(
                "ScrollUtils.swipeUpUntilVisible(driver as AndroidDriver, AppiumBy.id(\"a\"))",
            ),
        )
        assertEquals(
            "ELEMENT",
            KotlinStepReplayer.stepKindForTests(
                """driver.findElement(AppiumBy.id("com.app:id/foo"))""",
            ),
        )
        assertEquals(
            "PRESS_BACK",
            KotlinStepReplayer.stepKindForTests(
                """(driver as AndroidDriver).pressKey(KeyEvent(AndroidKey.BACK))""",
            ),
        )
        assertEquals(
            "NAVIGATE_BACK",
            KotlinStepReplayer.stepKindForTests(
                """
                    run {
                        driver.navigate().back()
                    }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun classify_calendarHelper_tapDay() {
        val sel = """CalendarHelper.tapCalendarDay("December 30, 2026")"""
        assertEquals("HELPER_CALL", KotlinStepReplayer.stepKindForTests(sel))
    }

    @Test
    fun classify_optionalTapMarker() {
        val line =
            """WaitUtils.optionalVisible(driver, AppiumBy.id("com.app:id/title"), timeoutSeconds = 10) ${PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER}"""
        assertEquals("OPTIONAL_TAP_AT_CENTER", KotlinStepReplayer.stepKindForTests(line))
    }

    @Test
    fun classify_tapUtils_variants_asTapIfPresent() {
        assertEquals(
            "TAP_IF_PRESENT",
            KotlinStepReplayer.stepKindForTests(
                """TapUtils.tapIfPresent(driver, AppiumBy.id("com.app:id/dismiss"))""",
            ),
        )
        assertEquals(
            "TAP_IF_PRESENT",
            KotlinStepReplayer.stepKindForTests(
                """TapUtils.tapAtCenter(driver, WaitUtils.visible(driver, AppiumBy.id("com.app:id/x"))))""",
            ),
        )
    }
}