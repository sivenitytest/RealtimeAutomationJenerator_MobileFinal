package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerTestPageSyncTest {

    private val index = ProjectKotlinIndex(
        layout = ProjectLayout(Path.of("/tmp"), null, emptyList(), "test"),
        kotlinFileCount = 0,
        classes = emptyList(),
        locatorFields = emptyList(),
        methods = emptyList(),
        utilities = emptyList(),
        testData = emptyList(),
        defaultTestPackage = "com.example.myapplication.automation.smoke",
        baseTestFqn = "com.example.myapplication.automation.base.BaseTest",
        analyzedAtEpochMs = 0,
    )

    private val activatePageSource = """
        package com.example.myapplication.automation.pages

        class ActivateAccountPage(private val driver: AndroidDriver) {
            fun enterMemberNumber(memberNumber: String) {}
            fun enterFirstName(firstName: String) {}
            fun enterLastName(lastName: String) {}
            fun tapContinue() {}
        }
    """.trimIndent()

  private val brokenTest = """
        package com.example.myapplication.automation.smoke

        import com.example.myapplication.automation.base.BaseTest
        import com.example.myapplication.automation.pages.LandingPage
        import com.example.myapplication.automation.pages.SignInHelpPage
        import com.example.myapplication.automation.pages.SignInPage
        import org.testng.annotations.Test

        class ActivateAccount2 : BaseTest() {
            @Test
            fun test_activateaccount() {
                LandingPage(driver).tapSignIn()
                val signInHelpPage = SignInHelpPage(driver)
                signInHelpPage.tapNeedToActivateAccount()
                val activateAccountPage = SignInPage(driver)
                activateAccountPage.fillAccountDetails(
                    memberNumber = "690909272",
                    firstName = "TESTENROLLMENT",
                    lastName = "TEST"
                )
                activateAccountPage.tapContinue()
            }
        }
    """.trimIndent()

    @Test
    fun addsImportFixesConstructorAndExpandsCompositeCall() {
        val pages = listOf(
            FlowOptimizerResponseParser.ProposedPage("ActivateAccountPage", activatePageSource),
        )
        val (fixed, warnings) = OptimizerTestPageSync.sync(brokenTest, pages, index)

        assertTrue(fixed.contains("import com.example.myapplication.automation.pages.ActivateAccountPage"))
        assertTrue(fixed.contains("val activateAccountPage = ActivateAccountPage(driver)"))
        assertFalse(fixed.contains("SignInPage(driver)"))
        assertFalse(fixed.contains("fillAccountDetails"))
        assertTrue(fixed.contains("enterMemberNumber(\"690909272\")"))
        assertTrue(fixed.contains("enterFirstName(\"TESTENROLLMENT\")"))
        assertTrue(fixed.contains("enterLastName(\"TEST\")"))
        assertTrue(fixed.contains("activateAccountPage.tapContinue()"))
        assertTrue(warnings.any { it.contains("Expanded") })
    }
}