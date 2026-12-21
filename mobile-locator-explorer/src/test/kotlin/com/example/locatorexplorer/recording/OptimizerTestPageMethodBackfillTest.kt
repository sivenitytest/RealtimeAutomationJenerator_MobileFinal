package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.IndexedClass
import com.example.locatorexplorer.project.IndexedMethod
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerTestPageMethodBackfillTest {

    private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION

    private val recorded = """
        // Step 1: sign in button
        run {
            WaitUtils.clickable(driver, AppiumBy.id("signin_btn")).click()
        }

        // Step 2: @id/collapsable_header_large_text_view
        run {
            WaitUtils.visible(driver, AppiumBy.id(Config.resourceId("collapsable_header_large_text_view")))
        }

        // Step 3: Press Back
        run {
            (driver as AndroidDriver).pressKey(KeyEvent(AndroidKey.BACK))
        }
    """.trimIndent()

    private val testCode = """
        class ActivateAccount3 : BaseTest() {
            @Test
            fun test_flow() {
                val signInPage = SignInPage(driver)
                // Step 2: @id/collapsable_header_large_text_view
                signInPage.verifyCollapsibleHeaderDisplayed()
                // Step 3: Press Back
                signInPage.pressDeviceBack()
            }
        }
    """.trimIndent()

    private val index = ProjectKotlinIndex(
        layout = ProjectLayout(Path.of("/tmp"), null, emptyList(), "test"),
        kotlinFileCount = 1,
        classes = listOf(
            IndexedClass(
                packageName = "com.example.myapplication.automation.pages",
                simpleName = "SignInPage",
                kind = ClassKind.PAGE,
                file = Path.of("SignInPage.kt"),
                isPublic = true,
            ),
        ),
        locatorFields = emptyList(),
        methods = listOf(
            IndexedMethod(
                packageName = "com.example.myapplication.automation.pages",
                className = "SignInPage",
                methodName = "tapSignIn",
                isPublic = true,
                resourceIds = emptySet(),
                callsClick = true,
                callsSendKeys = false,
                callsScroll = false,
                callsWaitUtils = true,
                file = Path.of("SignInPage.kt"),
            ),
        ),
        utilities = emptyList(),
        testData = emptyList(),
        defaultTestPackage = "com.example.myapplication.automation.test",
        baseTestFqn = framework.baseTestFqn,
        analyzedAtEpochMs = 0,
    )

    @Test
    fun adds_missing_sign_in_page_methods_from_recording() {
        val result = OptimizerTestPageMethodBackfill.backfill(
            testCode = testCode,
            selection = recorded,
            proposedPages = emptyList(),
            index = index,
            framework = framework,
        )
        val signIn = result.pages.firstOrNull { it.className == "SignInPage" }
            ?: result.pages.first { it.className.contains("SignIn") }
        assertTrue(signIn.source.contains("fun verifyCollapsibleHeaderDisplayed()"))
        assertTrue(signIn.source.contains("fun pressDeviceBack()"))
        assertTrue(signIn.source.contains("WaitUtils.visible"))
        assertTrue(result.warnings.any { it.contains("verifyCollapsibleHeaderDisplayed") })
    }
}