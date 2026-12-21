package com.example.locatorexplorer.recording

import org.junit.Assert.assertTrue
import org.junit.Test

class AddStepMultiLocatorEnforcerTest {

    @Test
    fun enforces_listOf_when_ai_used_single_primary() {
        val exprs = listOf("AppiumBy.id(\"a\")", "AppiumBy.id(\"b\")")
        val ai = "        WaitUtils.clickable(driver, AppiumBy.id(\"a\")).click()"
        val out = AddStepMultiLocatorEnforcer.apply(
            block = ai,
            instruction = "tap this",
            element = null,
            locatorExprs = exprs,
            userLocatorsPinned = true,
            stepIndex = 3,
        )
        assertTrue(AddStepMultiLocatorEnforcer.usesMultiLocatorPattern(out))
        assertTrue(out.contains("AppiumBy.id(\"b\")"))
    }

    @Test
    fun compound_prompt_replaces_click_only_ai_with_full_sequence() {
        val exprs = listOf("AppiumBy.id(\"a\")", "AppiumBy.id(\"b\")")
        val ai = "        WaitUtils.clickable(driver, AppiumBy.id(\"a\")).click()"
        val instruction =
            "apply Click, Clear and sendKeys ( testData.confirmationnumber ) actions"
        val out = AddStepMultiLocatorEnforcer.apply(
            block = ai,
            instruction = instruction,
            element = null,
            locatorExprs = exprs,
            userLocatorsPinned = true,
            stepIndex = 0,
        )
        assertTrue(AddStepMultiLocatorEnforcer.usesMultiLocatorPattern(out))
        assertTrue(out.contains(".clear()"))
        assertTrue(out.contains("sendKeys(testData.confirmationnumber)"))
    }
}