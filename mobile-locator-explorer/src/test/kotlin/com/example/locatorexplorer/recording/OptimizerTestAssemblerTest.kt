package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerTestAssemblerTest {

    private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION

    private val index = ProjectKotlinIndex(
        layout = ProjectLayout(Path.of("/tmp"), null, emptyList(), "test"),
        kotlinFileCount = 0,
        classes = emptyList(),
        locatorFields = emptyList(),
        methods = emptyList(),
        utilities = emptyList(),
        testData = emptyList(),
        defaultTestPackage = "com.example.myapplication.automation.join",
        baseTestFqn = "com.example.myapplication.automation.base.BaseTest",
        analyzedAtEpochMs = 0,
    )

    @Test
    fun wrapsBodyOnlyOptimizerOutput() {
        val body = """
            // Step 1: Tap Sign In
            LandingPage(driver).tapSignIn()

            val activatePage = ActivateAccountPage(driver)
            activatePage.enterLastName("TEST")
            activatePage.tapContinue()
        """.trimIndent()
        val pages = listOf(
            FlowOptimizerResponseParser.ProposedPage(
                "ActivateAccountPage",
                """
                package com.example.myapplication.automation.pages

                class ActivateAccountPage(private val driver: AndroidDriver) {
                    fun tapContinue() {}
                }
                """.trimIndent(),
            ),
        )
        val full = OptimizerTestAssembler.ensureCompleteTestFile(
            rawTest = body,
            testClassName = "SignInActivateTest",
            framework = framework,
            index = index,
            proposedPages = pages,
            recordingLabel = "sign_in_flow",
        )
        assertTrue(full.contains("package com.example.myapplication.automation.join"))
        assertTrue(full.contains("class SignInActivateTest"))
        assertTrue(full.contains(": BaseTest"))
        assertTrue(full.contains("@Test"))
        assertTrue(full.contains("fun test_sign_in_flow"))
        assertTrue(full.contains("import com.example.myapplication.automation.pages.ActivateAccountPage"))
        assertTrue(full.contains("activatePage.enterLastName"))
    }
}