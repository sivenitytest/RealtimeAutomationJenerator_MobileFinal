package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerPagePreserverTest {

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

    private val simplifiedAiPage = """
        package com.example.myapplication.automation.pages

        import io.appium.java_client.android.AndroidDriver
        import org.openqa.selenium.By
        import com.example.myapplication.automation.utils.WaitUtils

        class ActivateAccountPage(private val driver: AndroidDriver) {
            private val memberNumberInput = By.id("activate_my_account_member_number_input")

            fun enterMemberNumber(memberNumber: String) {
                WaitUtils.visible(driver, memberNumberInput, timeoutSeconds = 10).sendKeys(memberNumber)
            }

            fun enterFirstName(firstName: String) {
                WaitUtils.visible(driver, By.id("first_name"), 10).sendKeys(firstName)
            }

            fun enterLastName(lastName: String) {
                WaitUtils.visible(driver, By.id("last_name"), 10).sendKeys(lastName)
            }

            fun tapContinue() {
                WaitUtils.clickable(driver, By.id("activate_my_account_continue_button"), 10).click()
            }

            fun activateAccount(memberNumber: String, firstName: String, lastName: String) {
                enterMemberNumber(memberNumber)
                enterFirstName(firstName)
                enterLastName(lastName)
                tapContinue()
            }
        }
    """.trimIndent()

    private val recordedSelection = """
        // Step 4: Enter member number
        run {
            val byOptions4 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"${'$'}{Config.resourceId}.activate_my_account_member_number_input\")"),
                By.xpath("//android.widget.EditText[@resource-id='activate_my_account_member_number_input']"),
            )
            val el4 = byOptions4.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("element not found")
            el4.sendKeys("123456789")
        }

        // Step 5: Enter first name
        run {
            val byOptions5 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"${'$'}{Config.resourceId}.first_name_input\")"),
            )
            val el5 = byOptions5.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("element not found")
            el5.sendKeys("John")
        }

        // Step 6: Enter last name
        run {
            val byOptions6 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"${'$'}{Config.resourceId}.last_name_input\")"),
            )
            val el6 = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("element not found")
            el6.sendKeys("Doe")
        }

        // Step 7: Tap Continue
        run {
            val byOptions7 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"${'$'}{Config.resourceId}.activate_my_account_continue_button\")"),
            )
            val el7 = byOptions7.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("element not found")
            el7.click()
        }
    """.trimIndent()

    @Test
    fun preservesRecordedRunBlocksInPageMethods() {
        val proposed = listOf(
            FlowOptimizerResponseParser.ProposedPage("ActivateAccountPage", simplifiedAiPage),
        )
        val result = OptimizerPagePreserver.preservePages(
            proposedPages = proposed,
            selection = recordedSelection,
            framework = framework,
            index = index,
        )
        val src = result.pages.single().source
        assertTrue(src, src.contains("byOptions4"))
        assertTrue(src, src.contains("byOptions5"))
        assertTrue(src, src.contains("firstNotNullOfOrNull"))
        assertTrue(src, src.contains("timeoutSeconds = 4"))
        assertTrue(src, src.contains("Config.resourceId"))
        assertTrue(src, src.contains(".sendKeys(memberNumber)"))
        assertTrue(src, src.contains(".sendKeys(firstName)"))
        assertTrue(src, src.contains(".sendKeys(lastName)"))
        assertFalse(src, src.contains("private val memberNumberInput"))
        assertFalse(src, src.contains("timeoutSeconds = 10"))
    }

    @Test
    fun replacesStubEnterLastNameWithLiftedStep6() {
        val aiWithStub = """
            package com.example.myapplication.automation.pages

            import io.appium.java_client.android.AndroidDriver
            import com.example.myapplication.automation.utils.WaitUtils

            class ActivateAccountPage(private val driver: AndroidDriver) {
                fun enterMemberNumber(memberNumber: String) {
                    run {
                        val byOptions4 = listOf(
                            AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\")"),
                        )
                        val el4 = byOptions4.firstNotNullOfOrNull { by ->
                            runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
                        } ?: error("x")
                        el4.sendKeys(memberNumber)
                    }
                }

                fun enterLastName(lastName: String) {
                    // same pattern as step 6 — literals from selection: "last_name_input", same listOf + 4s
                    // ...
                }
            }
        """.trimIndent()

        val selection = """
            // Step 6: EditText
            run {
                val byOptions6 = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"last_name_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
                )
                val el6 = byOptions6.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("Element not found with selected locators")
                el6.sendKeys("TEST")
            }
        """.trimIndent()

        val result = OptimizerPagePreserver.preservePages(
            proposedPages = listOf(FlowOptimizerResponseParser.ProposedPage("ActivateAccountPage", aiWithStub)),
            selection = selection,
            framework = framework,
            index = index,
        )
        val src = result.pages.single().source
        assertFalse(src, src.contains("// ..."))
        assertFalse(src, src.contains("same pattern as step"))
        assertTrue(src, src.contains("byOptions6"))
        assertTrue(src, src.contains("last_name_input"))
        assertTrue(src, src.contains("timeoutSeconds = 4"))
        assertTrue(src, src.contains(".sendKeys(lastName)"))
    }

    @Test
    fun liftsFullActivateAccountFlowFromMarriottStyleRecording() {
        val aiPage = """
            package com.example.myapplication.automation.pages
            class ActivateAccountPage(private val driver: AndroidDriver) {
                fun enterMemberNumber(memberNumber: String) { /* ai */ }
                fun enterFirstName(firstName: String) { /* ai */ }
                fun enterLastName(lastName: String) {
                    // same pattern as step 6
                    // ...
                }
                fun tapContinue() { /* ai */ }
            }
        """.trimIndent()

        val selection = """
            // Step 4: EditText
            run {
                val byOptions4 = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
                )
                val el4 = byOptions4.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("Element not found with selected locators")
                el4.sendKeys("690909272")
            }

            // Step 5: EditText
            run {
                val byOptions5 = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"first_name_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
                )
                val el5 = byOptions5.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("Element not found with selected locators")
                el5.sendKeys("TESTENROLLMENT")
            }

            // Step 6: EditText
            run {
                val byOptions6 = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"last_name_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
                )
                val el6 = byOptions6.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("Element not found with selected locators")
                el6.sendKeys("TEST")
            }

            // Step 7: Button
            run {
                val byOptions7 = listOf(
                    AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_continue_button\").childSelector(new UiSelector().className(\"android.widget.Button\"))"),
                    AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.Button\")"),
                )
                val el7 = byOptions7.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("Element not found with selected locators")
                el7.click()
            }
        """.trimIndent()

        val src = OptimizerPagePreserver.preservePages(
            proposedPages = listOf(FlowOptimizerResponseParser.ProposedPage("ActivateAccountPage", aiPage)),
            selection = selection,
            framework = framework,
            index = index,
        ).pages.single().source

        assertTrue(src.contains("byOptions4"))
        assertTrue(src.contains("byOptions5"))
        assertTrue(src.contains("byOptions6"))
        assertTrue(src.contains("byOptions7"))
        assertFalse(src.contains("// ..."))
        assertFalse(src.contains("timeoutSeconds = 10"))
        assertTrue(src.contains(".sendKeys(memberNumber)"))
        assertTrue(src.contains(".sendKeys(firstName)"))
        assertTrue(src.contains(".sendKeys(lastName)"))
    }
}