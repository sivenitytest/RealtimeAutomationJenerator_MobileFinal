package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerPageRegionContractPipelineTest {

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
    fun dualMarkedDataDrivenRegionsProduceTwoPageClasses() {
        val selection = """
            LandingPage(driver).tapSignIn()
            // Pagestart : Activate My Account
            data class ActivateAccountValidationCase(
                val memberNumber: String,
                val firstName: String,
                val lastName: String,
                val expectedMismatchMessage: String?,
                val expectSuccessAfterContinue: Boolean,
                val expectedSuccessUiText: String?,
            )
            val activateAccountValidationCases = listOf(
                ActivateAccountValidationCase("1", "a", "b", "err", false, null),
                ActivateAccountValidationCase("1", "a", "c", null, true, null),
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
                if (validationCase.expectedMismatchMessage != null) {
                    Assert.assertEquals(validationCase.expectedMismatchMessage, "x")
                } else if (validationCase.expectSuccessAfterContinue) {
                    validationCase.expectedSuccessUiText?.let { }
                }
            }
            // Pageend
            // Pagestart : Password Setting
            data class PasswordValidationCase(
                val passwordInput: String,
                val confirmPasswordInput: String,
                val expectedMismatchMessage: String?,
                val expectSuccessAfterContinue: Boolean,
                val expectedSuccessUiText: String?,
            )
            val passwordValidationCases = listOf(
                PasswordValidationCase("p", "c", "bad", false, null),
                PasswordValidationCase("p", "p", null, true, null),
            )
            passwordValidationCases.forEach { validationCase ->
                // Step 8: password
                run {
                    val byOptions8 = listOf(AppiumBy.androidUIAutomator("resourceId(\"password_input\")"))
                    val el = byOptions8.firstNotNullOfOrNull { by ->
                        runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                    } ?: error("x")
                    el.sendKeys(validationCase.passwordInput)
                }
                if (validationCase.expectedMismatchMessage != null) {
                    Assert.assertEquals(validationCase.expectedMismatchMessage, "t")
                }
            }
            // Pageend
        """.trimIndent()

        val result = OptimizerPageRegionContractPipeline.optimizePageRegions(
            selectedFlow = selection,
            framework = framework,
            projectIndex = index,
            testClassName = "ActivateMyAccountDemo",
            recordingLabel = "flow",
            progress = null,
        )
        assertNotNull(result)
        assertTrue(result!!.source.contains("page-regions"))
        assertTrue(result.optimizedTest.contains("activateAccountValidationCases.forEach"))
        assertTrue(result.optimizedTest.contains("passwordValidationCases.forEach"))
        assertTrue(result.optimizedTest.contains("activateAccountPage.enterMemberNumber"))
        assertTrue(result.optimizedTest.contains("passwordSettingPage.enterPassword"))
        assertTrue(!result.optimizedTest.contains("// Pagestart"))
        val activatePage = result.proposedPages.any { it.className == "ActivateAccountPage" }
        val passwordPage = result.proposedPages.any { it.className == "PasswordSettingPage" }
        assertTrue(activatePage)
        assertTrue(passwordPage)
    }

    @Test
    fun markedActivateRegion_keepsPostLoopStepsBeforeNextPageRegion() {
        val selection = """
            // Pagestart : ActivateMyAccountPage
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
            // Step 8: password
            run {
                val byOptions8 = listOf(AppiumBy.androidUIAutomator("resourceId(\"password_input\")"))
                val el8 = byOptions8.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el8.sendKeys("Marriott1")
            }
            // Step 10: submit
            run {
                val byOptions10 = listOf(AppiumBy.androidUIAutomator("resourceId(\"activate_my_account_step_two_submit_button\")"))
                val el10 = byOptions10.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el10.click()
            }
            // Pageend
            // Pagestart : ProfilePage
            // Step 11: account tab
            run {
                val byOptions11 = listOf(AppiumBy.id(Config.resourceId("account")))
                val el11 = byOptions11.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el11.click()
            }
            // Pageend
        """.trimIndent()

        val result = OptimizerPageRegionContractPipeline.optimizePageRegions(
            selectedFlow = selection,
            framework = framework,
            projectIndex = index,
            testClassName = "ActivateFlow",
            recordingLabel = "flow",
            progress = null,
        )
        assertNotNull(result)
        val test = result!!.optimizedTest
        val afterLoop = test.substringAfter("activateAccountValidationCases.forEach")
        assertTrue(afterLoop.contains("activateAccountPage.enterPassword"))
        val passwordIdx = test.indexOf("enterPassword")
        val profileIdx = test.indexOf("profilePage")
        assertTrue(passwordIdx > 0)
        assertTrue(profileIdx > passwordIdx)
    }

    @Test
    fun activatePageFile_singlePackageAndClassWhenLoopPlusPostLoop() {
        val selection = """
            // Pagestart : ActivateMyAccountPage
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
            // Step 8: password
            run {
                val byOptions8 = listOf(AppiumBy.androidUIAutomator("resourceId(\"password_input\")"))
                val el8 = byOptions8.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el8.sendKeys("Marriott1")
            }
            // Pageend
        """.trimIndent()

        val result = OptimizerPageRegionContractPipeline.optimizePageRegions(
            selectedFlow = selection,
            framework = framework,
            projectIndex = index,
            testClassName = "ActivateFlow",
            recordingLabel = "flow",
            progress = null,
        )
        assertNotNull(result)
        val activate = result!!.proposedPages.single { it.className == "ActivateAccountPage" }
        assertEquals(1, activate.source.split("package ").size - 1)
        assertEquals(1, Regex("""class ActivateAccountPage\b""").findAll(activate.source).count())
        assertTrue(activate.source.contains("fun enterMemberNumber"))
        assertTrue(activate.source.contains("fun enterPassword"))
    }
}