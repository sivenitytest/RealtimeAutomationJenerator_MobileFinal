package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerContractPipelineTest {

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
    fun profileStepsProduceMatchingTestAndPageMethods() {
        val selection = """
            // Step 19: profile image
            run {
                val byOptions = listOf(
                    AppiumBy.id(Config.resourceId("profile_image_view")),
                )
                val el = byOptions.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 20) }.getOrNull()
                } ?: error("missing")
                el.click()
            }

            // Step 20: elite status
            run {
                val byOptions20 = listOf(
                    AppiumBy.id(Config.resourceId("elite_status_background")),
                )
                byOptions20.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 15) }.getOrNull()
                } ?: error("missing")
            }

            // Step 26: reuse
            JoinFormPage(driver).hideJoinFormKeyboard()
        """.trimIndent()

        val result = OptimizerContractPipeline.optimize(
            selectedFlow = selection,
            framework = framework,
            projectIndex = index,
            testClassName = "ActivateAccount2",
            recordingLabel = "profile",
        )

        val profilePage = result.proposedPages.firstOrNull { it.className.contains("Profile") }
        assertTrue(profilePage != null)
        assertTrue(profilePage!!.source.contains("fun tapProfileImage()"))
        assertTrue(profilePage.source.contains("fun verifyEliteStatusDisplayed()"))
        assertTrue(result.optimizedTest.contains("profilePage.tapProfileImage()"))
        assertTrue(result.optimizedTest.contains("profilePage.verifyEliteStatusDisplayed()"))
        assertTrue(result.optimizedTest.contains("joinFormPage.hideJoinFormKeyboard()"))
        assertFalse(result.optimizedTest.contains("verifyEliteStatusVisible"))
        assertFalse(
            profilePage.source.contains("hideKeyboard") &&
                profilePage.source.indexOf("hideKeyboard") != profilePage.source.lastIndexOf("hideKeyboard"),
        )
    }

    @Test
    fun stripsBlockCommentedSteps() {
        val selection = """
            /*
            // Step 1: old
            run { WaitUtils.clickable(driver, AppiumBy.id("home_signed_out_state_signin_or_join_button"), 10).click() }
            */
            // Step 19: profile
            run {
                AppiumBy.id(Config.resourceId("profile_image_view"))
                WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("profile_image_view")), 5).click()
            }
        """.trimIndent()

        val blocks = OptimizerExecutableSelection.splitExecutableBlocks(selection)
        assertTrue(blocks.size == 1)
    }
}