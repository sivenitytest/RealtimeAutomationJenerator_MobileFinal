package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.IndexedClass
import com.example.locatorexplorer.project.IndexedTestData
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerTestPageHarnessTest {

    private val pagesPackage = "com.example.myapplication.automation.pages"
    private val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION.copy(
        testPackage = "com.example.myapplication.automation.join",
    )

    private val pageClasses = listOf("LandingPage", "SignInPage", "BiometricPromptPage", "HomePage").map { name ->
        IndexedClass(
            packageName = pagesPackage,
            simpleName = name,
            kind = ClassKind.PAGE,
            file = Path.of("/tmp/$name.kt"),
            isPublic = true,
        )
    }

    private val index = ProjectKotlinIndex(
        layout = ProjectLayout(Path.of("/tmp"), null, emptyList(), "test"),
        kotlinFileCount = 4,
        classes = pageClasses,
        locatorFields = emptyList(),
        methods = emptyList(),
        utilities = emptyList(),
        testData = listOf(
            IndexedTestData(
                packageName = "com.example.myapplication.automation.data",
                objectName = "JoinTestData",
                methodNames = listOf("signInEmail", "signInPassword"),
                file = Path.of("/tmp/JoinTestData.kt"),
            ),
        ),
        defaultTestPackage = "com.example.myapplication.automation.join",
        baseTestFqn = framework.baseTestFqn,
        analyzedAtEpochMs = 0,
    )

    private val brokenTest = """
        package com.example.myapplication.automation.join

        class ActivateAccount3 : BaseTest() {

            @Test(description = "Recorded: recording_flow")
            fun test_recording_flow() {
                landingPage.waitForSignedOutHome()
                landingPage.tapSignIn()
                signInPage.waitForSignInDialog()
                signInPage.signIn(JoinTestData.signInEmail(), JoinTestData.signInPassword())
                biometricPromptPage.enableBiometricsIfNeeded()
                WaitUtils.clickable(driver, signInPage.signInButton).click()
                biometricPromptPage.verifyFingerprintModalDisplayed()
                biometricPromptPage.imprintFingerprint(driver as AndroidDriver)
                homePage.verifySignedInHomeDisplayed()
            }
        }
    """.trimIndent()

    @Test
    fun adds_page_vals_and_imports_for_camel_case_receivers() {
        val (fixed, warnings) = OptimizerTestPageHarness.ensure(
            brokenTest,
            framework,
            index,
            proposedPages = emptyList(),
        )

        assertTrue(fixed.contains("import ${framework.baseTestFqn}"))
        assertTrue(fixed.contains("import $pagesPackage.LandingPage"))
        assertTrue(fixed.contains("import $pagesPackage.SignInPage"))
        assertTrue(fixed.contains("import $pagesPackage.BiometricPromptPage"))
        assertTrue(fixed.contains("import $pagesPackage.HomePage"))
        assertTrue(fixed.contains("import com.example.myapplication.automation.data.JoinTestData"))
        assertTrue(fixed.contains("import ${framework.waitUtilsFqn}"))
        assertTrue(fixed.contains("import io.appium.java_client.android.AndroidDriver"))
        assertTrue(fixed.contains("import org.testng.annotations.Test"))

        assertTrue(fixed.contains("val landingPage = LandingPage(driver)"))
        assertTrue(fixed.contains("val signInPage = SignInPage(driver)"))
        assertTrue(fixed.contains("val biometricPromptPage = BiometricPromptPage(driver)"))
        assertTrue(fixed.contains("val homePage = HomePage(driver)"))

        assertTrue(fixed.contains("landingPage.waitForSignedOutHome()"))
        assertTrue(warnings.any { it.contains("landingPage") })

        val openMethod = fixed.indexOf("fun test_recording_flow()")
        val landingVal = fixed.indexOf("val landingPage")
        val firstStep = fixed.indexOf("landingPage.waitForSignedOutHome")
        assertTrue(landingVal > openMethod)
        assertTrue(firstStep > landingVal)
    }
}