package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerPageStructureRepairTest {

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
    fun detectsNestedDuplicateMethods() {
        val corrupt = """
            class ActivateAccountPage(private val driver: AndroidDriver) {
                fun enterMemberNumber(memberNumber: String) {
                    private val testData: FnaTestData.FnaData
                        get() = FnaTestData.load
                    fun enterMemberNumber(memberNumber: String) {
                        run {
                            WaitUtils.visible(driver, AppiumBy.id("activate_my_account_member_number_input"), 15).sendKeys(testData.membernumber)
                        }
                    }
                }
            }
        """.trimIndent()
        assertTrue(OptimizerPageStructureRepair.hasStructuralIssues(corrupt))
    }

    @Test
    fun rebuildsCleanPageFromCorruptSource() {
        val corrupt = """
            package com.example.myapplication.automation.pages
            import com.example.myapplication.automation.utils.WaitUtils
            import io.appium.java_client.AppiumBy
            import io.appium.java_client.android.AndroidDriver
            class ActivateAccountPage(private val driver: AndroidDriver) {
                private val testData: FnaTestData.FnaData
                    get() = FnaTestData.load
                fun performAction() {
                    class ActivateAccountPage(private val driver: AndroidDriver) { }
                }
                fun enterMemberNumber(memberNumber: String) {
                    fun enterMemberNumber(memberNumber: String) {
                        run {
                            val el = WaitUtils.visible(driver, AppiumBy.androidUIAutomator("activate_my_account_member_number_input"), 15)
                            el.sendKeys(testData.membernumber)
                        }
                    }
                }
                fun enterConfirmPassword(confirmPassword: String) {
                    fun enterPasswordStep2(passwordStep2: String) {
                        run {
                            WaitUtils.visible(driver, AppiumBy.androidUIAutomator("confirm_password_input"), 10).sendKeys(passwordStep2)
                        }
                    }
                }
            }
        """.trimIndent()

        assertTrue(
            "corrupt fixture should be detected",
            OptimizerPageStructureRepair.hasStructuralIssues(corrupt),
        )
        val (fixed, warnings) = OptimizerPageStructureRepair.repairIfNeeded(
            corrupt,
            framework,
            index,
            preferredNames = mapOf("enterConfirmPassword" to "enterConfirmPassword"),
        )
        assertTrue(warnings.any { it.contains("rebuilt") })
        assertFalse(
            "repaired source still invalid:\n$fixed",
            OptimizerPageStructureRepair.hasStructuralIssues(fixed),
        )
        assertTrue(fixed.contains("fun enterMemberNumber(memberNumber: String) {"))
        assertFalse(Regex("""fun\s+enterMemberNumber[\s\S]*fun\s+enterMemberNumber""").containsMatchIn(fixed))
        assertTrue(fixed.contains("enterConfirmPassword"))
        assertTrue(fixed.contains("confirm_password_input"))
        assertFalse(fixed.contains("performAction"))
    }
}