package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerDataDrivenRegionTest {

  private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION
  private val index = ProjectKotlinIndex(
      layout = ProjectLayout(Path.of("/tmp"), null, emptyList(), "test"),
      kotlinFileCount = 0,
      classes = emptyList(),
      locatorFields = emptyList(),
      methods = emptyList(),
      utilities = emptyList(),
      testData = emptyList(),
      defaultTestPackage = "com.example.myapplication.automation.test",
      baseTestFqn = "com.example.myapplication.automation.base.BaseTest",
      analyzedAtEpochMs = 0,
  )

  @Test
  fun inferMemberNumberMethodFromUiAutomatorBlock() {
    val block = """
        // Step 6: EditText
        run {
            val byOptions6 = listOf(AppiumBy.androidUIAutomator("resourceId(\"activate_my_account_member_number_input\")"))
            val el = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 25) }.getOrNull()
            } ?: error("x")
            el.sendKeys(validationCase.memberNumber)
        }
    """.trimIndent()
    assertTrue(
        OptimizerBlockMethodNaming.inferMethodName(block) == "enterMemberNumber",
    )
  }

  @Test
  fun parsesHybridActivateAccountSelection() {
    val selection = """
        LandingPage(driver).tapSignIn()
        // Step 3: help
        run {
            val byOptions3 = listOf(AppiumBy.id("sign_in_need_help"))
            val el3 = byOptions3.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el3.click()
        }
        data class ActivateAccountValidationCase(
            val memberNumber: String,
            val firstName: String,
            val lastName: String,
            val expectedMismatchMessage: String?,
            val expectSuccessAfterContinue: Boolean,
            val expectedSuccessUiText: String?,
        )
        val activateAccountValidationCases = listOf(
            ActivateAccountValidationCase("1", "a", "b", null, false, null),
        )
        activateAccountValidationCases.forEach { validationCase ->
            val byOptions6 = listOf(AppiumBy.androidUIAutomator("resourceId(\"activate_my_account_member_number_input\")"))
            // Step 6: EditText
            run {
                val el = byOptions6.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 25) }.getOrNull()
                } ?: error("x")
                el.sendKeys(validationCase.memberNumber)
            }
            if (validationCase.expectedMismatchMessage != null) {
                Assert.assertEquals(validationCase.expectedMismatchMessage, "x")
            } else if (validationCase.expectSuccessAfterContinue) {
                validationCase.expectedSuccessUiText?.let { /* success */ }
            }
        }
    """.trimIndent()

    val parsed = OptimizerDataDrivenRegion.tryParse(selection)
    assertNotNull(parsed)
    assertTrue(parsed!!.innerStepBlocks.size == 1)
    assertTrue(
        OptimizerBlockMethodNaming.inferMethodName(parsed.innerStepBlocks[0]) == "enterMemberNumber",
    )
    assertTrue(parsed.preLoopSelection.contains("tapSignIn"))
    assertTrue(parsed.postLoopSelection.isBlank())
    val stripped = OptimizerDataDrivenRegion.stripHoistedLocatorsFromPreamble(parsed.preambleRaw)
    assertTrue(!stripped.contains("byOptions6"))

    val result = OptimizerDataDrivenContractPipeline.optimize(
        parsed = parsed,
        selectedFlow = selection,
        framework = framework,
        projectIndex = index,
        testClassName = "ActivateMyAccountDemo",
        recordingLabel = "flow",
        progress = null,
    )
    assertTrue(result.source.contains("data-driven"))
    assertTrue(result.optimizedTest.contains("activateAccountValidationCases.forEach"))
    assertTrue(result.optimizedTest.contains("enterMemberNumber(validationCase.memberNumber)"))
    assertTrue(result.optimizedTest.contains("assertMismatchMessage"))
    assertTrue(!result.optimizedTest.contains("val byOptions6 = listOf"))
    val activatePage = result.proposedPages.firstOrNull { it.className.contains("Activate") }
    assertNotNull(activatePage)
    assertTrue(activatePage!!.source.contains("fun enterMemberNumber"))
    assertTrue(activatePage.source.contains("listOf("))
    assertTrue(!activatePage.source.contains("byOptions6.firstNotNullOfOrNull") ||
        activatePage.source.contains("val byOptions6 = listOf"))
    assertFalse(
        "broken footer if/else",
        result.optimizedTest.contains("}\n            } else if"),
    )
    assertTrue(result.optimizedTest.contains("} else if (validationCase.expectSuccessAfterContinue)"))
  }

  @Test
  fun tryParse_capturesPostLoopTailAfterForEach() {
    val selection = """
        data class ActivateAccountValidationCase(
            val memberNumber: String,
            val firstName: String,
            val lastName: String,
            val expectedMismatchMessage: String?,
            val expectSuccessAfterContinue: Boolean,
            val expectedSuccessUiText: String?,
        )
        val activateAccountValidationCases = listOf(
            ActivateAccountValidationCase("1", "a", "b", null, false, null),
        )
        activateAccountValidationCases.forEach { validationCase ->
            // Step 4: member
            run {
                val byOptions4 = listOf(AppiumBy.androidUIAutomator("resourceId(\"activate_my_account_member_number_input\")"))
                val el = byOptions4.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el.sendKeys(validationCase.memberNumber)
            }
        }
        // Step 8: pwd
        run {
            val byOptions8 = listOf(AppiumBy.androidUIAutomator("resourceId(\"password_input\")"))
            val el8 = byOptions8.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el8.sendKeys("Marriott1")
        }
    """.trimIndent()
    val parsed = OptimizerDataDrivenRegion.tryParse(selection)
    assertNotNull(parsed)
    assertTrue(parsed!!.postLoopSelection.contains("password_input"))
    assertTrue(parsed.postLoopSelection.contains("Step 8"))
  }
}