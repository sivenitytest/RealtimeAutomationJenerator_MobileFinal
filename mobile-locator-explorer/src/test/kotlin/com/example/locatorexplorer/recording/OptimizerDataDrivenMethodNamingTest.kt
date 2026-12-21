package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerDataDrivenMethodNamingTest {

  @Test
  fun namesFromValidationCaseAndHoists() {
    val member = """
        val byOptions6 = listOf(AppiumBy.id("activate_my_account_member_number_input"))
        run {
            el.sendKeys(validationCase.memberNumber)
        }
    """.trimIndent()
    assertEquals("enterMemberNumber", OptimizerDataDrivenContractPipeline.inferDataDrivenStepMethodName(member))

    val first = """
        val byOptions7 = listOf(AppiumBy.androidUIAutomator("resourceId(\"first_name_input\")"))
        run { el.sendKeys(validationCase.firstName) }
    """.trimIndent()
    assertEquals("enterFirstName", OptimizerDataDrivenContractPipeline.inferDataDrivenStepMethodName(first))

    val cont = """
        val byOptions9 = listOf(AppiumBy.id("activate_my_account_continue_button"))
        run { el.click() }
    """.trimIndent()
    assertEquals("tapContinue", OptimizerDataDrivenContractPipeline.inferDataDrivenStepMethodName(cont))
  }

  @Test
  fun prepareBodyKeepsHoistVal() {
    val block = """
        val byOptions6 = listOf(AppiumBy.id("member_number_input"))
        run {
            val el = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by) }.getOrNull()
            } ?: error("x")
            el.sendKeys(validationCase.memberNumber)
        }
    """.trimIndent()
    val body = RecordedBlockLift.preparePageMethodBody(block, "enterMemberNumber")
    assertTrue(body.contains("val byOptions6 = listOf"))
    assertTrue(body.contains("byOptions6.firstNotNullOfOrNull"))
    assertTrue(!body.contains("run {"))
  }

  @Test
  fun extractMultilineUiAutomatorListOf() {
    val hoist = """
        val byOptions6 = listOf(
            AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
            AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
        )
    """.trimIndent()
    val block = hoist + """

        run {
            val el = byOptions6.firstNotNullOfOrNull { by -> runCatching { WaitUtils.visible(driver, by) }.getOrNull() }
                ?: error("x")
            el.sendKeys(validationCase.memberNumber)
        }
    """.trimIndent()
    val extracted = RecordedBlockLift.extractHoistDeclarations(block)
    assertTrue(extracted.containsKey("byOptions6"))
    assertTrue(extracted.getValue("byOptions6").contains("childSelector"))
    assertTrue(extracted.getValue("byOptions6").contains("AppiumBy.androidUIAutomator"))

    val catalog = RecordedBlockLift.extractHoistDeclarations(hoist)
    val runOnly = "run { val el = byOptions6.firstNotNullOfOrNull { by -> el } ?: error(\"x\") }"
    val body = RecordedBlockLift.preparePageMethodBody(runOnly, "enterMemberNumber", catalog)
    assertTrue(body.contains("val byOptions6 = listOf"))
    assertTrue(body.contains("childSelector"))
  }
}