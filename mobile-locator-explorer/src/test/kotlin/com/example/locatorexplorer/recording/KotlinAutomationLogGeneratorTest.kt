package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.IndexedUtility
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinAutomationLogGeneratorTest {

    private val index = ProjectKotlinIndex(
        layout = ProjectLayout(java.nio.file.Path.of("/tmp"), null, emptyList(), "test"),
        kotlinFileCount = 1,
        classes = emptyList(),
        locatorFields = emptyList(),
        methods = emptyList(),
        utilities = listOf(
            IndexedUtility(
                packageName = "p.utils",
                objectName = "AutomationLog",
                methodNames = listOf("step"),
                file = java.nio.file.Path.of("/tmp/AutomationLog.kt"),
            ),
        ),
        testData = emptyList(),
        defaultTestPackage = "p.tests",
        baseTestFqn = null,
        analyzedAtEpochMs = 0,
    )

    @Test
    fun `adds milestone log before test actions`() {
        val source = """
            class FlowTest {
                @Test
                fun flow() {
                    // Step 1: Open screen
                    HomePage(driver).open()
                }
            }
        """.trimIndent()
        val result = KotlinAutomationLogGenerator.generate(source, index)
        assertTrue(result.stepsAdded >= 1)
        assertTrue(result.code.contains("AutomationLog.step("))
        assertTrue(result.code.contains("Open screen"))
        assertTrue(result.code.contains("import p.utils.AutomationLog"))
    }

    @Test
    fun `does not inject inside AppiumBy argument lists`() {
        val uiAutomator =
            "\"\"\"new UiSelector().resourceId(\\\"foo\\\").childSelector(new UiSelector().className(\\\"android.widget.EditText\\\"))\"\"\""
        val source = """
            class ActivateMyAccount : BaseTest() {
                @Test
                fun test_flow() {
                    val candidates = listOf(
                        AppiumBy.androidUIAutomator(
                            $uiAutomator,
                        ),
                    )
                    val field = WaitUtils.visible(driver, candidates[0], 10)
                    field.clear()
                    field.sendKeys("123")
                }
            }
        """.trimIndent()
        val result = KotlinAutomationLogGenerator.generate(source, index)
        assertTrue(result.stepsAdded >= 1)
        assertTrue(
            "log must not sit inside androidUIAutomator call",
            !Regex("""AppiumBy\.androidUIAutomator\(\s*\n\s*AutomationLog""").containsMatchIn(result.code),
        )
        assertTrue(result.code.contains("field.sendKeys"))
        assertTrue(result.code.contains("AutomationLog.step"))
    }

    @Test
    fun `adds logs for page variable method calls in optimized test`() {
        val source = """
            class ActivateMyAccountDemoOptimized : BaseTest() {
                @Test
                fun test_flow() {
                    // Step 1
                    val landingPage = LandingPage(driver)
                    landingPage.tapSignIn()
                    // Step 2
                    activateAccountPage.enterMemberNumber("123")
                }
            }
        """.trimIndent()
        val result = KotlinAutomationLogGenerator.generate(source, index)
        assertTrue(result.stepsAdded >= 2)
        assertTrue(result.code.contains("AutomationLog.step"))
        assertTrue(result.code.contains("tap Sign in", ignoreCase = true) || result.code.contains("tap sign in", ignoreCase = true))
        assertFalse(
            "skip duplicate log on val when next line calls same page var",
            Regex("""AutomationLog\.step[^\n]+\n\s*val landingPage""").containsMatchIn(result.code),
        )
        assertTrue(result.code.contains("landingPage.tapSignIn()"))
        assertTrue(result.code.contains("enter member number", ignoreCase = true) || result.code.contains("enter Member", ignoreCase = true))
    }

    @Test
    fun `adds page method log without duplicating`() {
        val source = """
            class FooPage(private val driver: AndroidDriver) {
                fun tapSubmit() {
                    WaitUtils.clickable(driver, by).click()
                }
            }
        """.trimIndent()
        val result = KotlinAutomationLogGenerator.generate(source, index)
        assertEquals(1, result.stepsAdded)
        assertTrue(result.code.contains("AutomationLog.step(\"Foo: tap Submit\")", ignoreCase = true))
        val second = KotlinAutomationLogGenerator.generate(result.code, index)
        assertEquals(0, second.stepsAdded)
    }
}