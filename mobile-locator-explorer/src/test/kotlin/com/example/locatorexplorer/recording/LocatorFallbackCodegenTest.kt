package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorFallbackCodegenTest {

    @Test
    fun click_emits_try_each_locator() {
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            locatorSnippet = """AppiumBy.id("a")""",
            locatorFallbackSnippets = listOf("""AppiumBy.accessibilityId("Book")"""),
        )
        val code = KotlinTestExporter.stepBlock(step, "com.app", "com.app", FrameworkExportProfile.SAMPLE_MYAPPLICATION)
        assertTrue(code.contains("byOptions"))
        assertTrue(code.contains("firstNotNullOfOrNull"))
        assertTrue(code.contains("AppiumBy.id"))
        assertTrue(code.contains("accessibilityId"))
    }

    @Test
    fun findElement_and_swipe_actions_emit_expected_utils() {
        val fw = FrameworkExportProfile.SAMPLE_MYAPPLICATION
        val base = RecordedStep(
            index = 2,
            action = RecordedActionType.FIND_ELEMENT,
            locatorSnippet = """AppiumBy.id("x")""",
        )
        assertTrue(
            KotlinTestExporter.stepBlock(base, "com.app", "com.app", fw).contains("driver.findElement"),
        )
        val swipe = base.copy(action = RecordedActionType.SWIPE_UP_UNTIL_VISIBLE)
        assertTrue(
            KotlinTestExporter.stepBlock(swipe, "com.app", "com.app", fw)
                .contains("ScrollUtils.swipeUpUntilVisible"),
        )
    }
}