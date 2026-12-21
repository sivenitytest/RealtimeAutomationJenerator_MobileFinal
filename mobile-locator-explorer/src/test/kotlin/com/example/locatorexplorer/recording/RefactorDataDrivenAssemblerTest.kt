package com.example.locatorexplorer.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefactorDataDrivenAssemblerTest {

    @Test
    fun assemblesActivateAccountLoopFromStepsAndHint() {
        val selection = """
        // Step 6: EditText
        run {
            val byOptions6 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
                AppiumBy.androidUIAutomator("new UiSelector().className(\"android.widget.EditText\")"),
            )
            val el6 = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 25) }.getOrNull()
            } ?: error("Element not found with selected locators")
            el6.sendKeys(testData.membernumber)
        }

        // Step 9: "Continue"
        run {
            val byOptions9 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_continue_button\").childSelector(new UiSelector().text(\"Continue\"))"),
            )
            val el9 = byOptions9.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("Element not found with selected locators")
            el9.click()
        }
        """.trimIndent()

        val hint = """
            Need to run these steps for different business rules:
            1) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="te"
            When clicked on continue
            Expected to display message "Please ensure the information you provided matches your Rewards account information. Otherwise please contact Rewards Guest Services."
            2) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="test"
            3)When clicked on "continue" button
            Expected: it is successful
        """.trimIndent()

        val scenarios = RefactorScenarioPromptParser.parse(hint)
        assertTrue(scenarios.size >= 2)

        val result = RefactorDataDrivenAssembler.tryAssemble(selection, hint)
        assertNotNull(result)
        val code = result!!.code
        assertTrue(code.contains("data class ActivateAccountValidationCase"))
        assertTrue(code.contains("activateAccountValidationCases.forEach"))
        val forEachAt = code.indexOf("activateAccountValidationCases.forEach")
        val byOptionsAt = code.indexOf("val byOptions6 = listOf(")
        assertTrue("byOptions should be inside forEach", byOptionsAt > forEachAt)
        assertFalse(
            "byOptions should not be hoisted before forEach",
            code.substring(0, forEachAt).contains("val byOptions6 = listOf("),
        )
        assertTrue(code.contains("activate_my_account_member_number_input"))
        assertTrue(code.contains("validationCase.memberNumber"))
        assertTrue(code.contains("expectSuccessAfterContinue"))
        assertFalse(code.contains("Step 2 of 2"))
        assertTrue(code.contains("Assert.assertEquals"))
        assertTrue(code.contains("mismatchEl.text.trim()"))

        val issues = RefactorDataDrivenValidator.validateIssues(selection, code, hint)
        assertTrue(issues.isEmpty())

        val afterValidator = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = selection,
            generated = code,
            framework = com.example.locatorexplorer.project.FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = null,
            userHint = hint,
            preserveWholeGeneratedSnippet = true,
        ).code
        assertTrue(afterValidator.contains("data class ActivateAccountValidationCase"))
        assertTrue(afterValidator.contains("val byOptions6 = listOf("))
        assertTrue(afterValidator.contains("activateAccountValidationCases.forEach"))
    }

    @Test
    fun validatesFullActivateAccountFourStepFlow() {
        val selection = """
        // Step 6: EditText
        run {
            val byOptions6 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\").childSelector(new UiSelector().className(\"android.widget.EditText\"))"),
            )
            val el6 = byOptions6.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 25) }.getOrNull()
            } ?: error("x")
            el6.clear()
            el6.sendKeys(testData.membernumber)
        }
        // Step 7: EditText
        run {
            val byOptions7 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"first_name_input\")"),
            )
            val el7 = byOptions7.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el7.sendKeys(testData.firstname)
        }
        // Step 8: EditText
        run {
            val byOptions8 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"last_name_input\")"),
            )
            val el8 = byOptions8.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el8.sendKeys(testData.lastname)
        }
        // Step 9: Continue
        run {
            val byOptions9 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_continue_button\")"),
            )
            val el9 = byOptions9.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el9.click()
        }
        """.trimIndent()
        val hint = """
            1) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="te"
            Expected to display message "Please ensure the information you provided matches your Rewards account information. Otherwise please contact Rewards Guest Services."
            2) Membernumber = "690153038" and Firstname = "Testtooldemo" and lastname="test"
            3) Expected: it is successful
        """.trimIndent()
        val assembled = RefactorDataDrivenAssembler.tryAssemble(selection, hint)!!
        val polished = KotlinSnippetRewriter.sanitizeModelOutput(
            assembled.code,
            com.example.locatorexplorer.project.FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            preserveDataDrivenWholeBlock = true,
        )
        val issues = RefactorDataDrivenValidator.validateIssues(selection, polished, hint)
        assertTrue("issues=$issues", issues.isEmpty())
        assertTrue(polished.contains("activate_my_account_member_number_input"))
    }

    @Test
    fun assemblesPasswordValidationLoopFromGenericPromptFields() {
        val selection = """
        // Step 1: Password
        run {
            val byOptions1 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"password_input\")"),
            )
            val el1 = byOptions1.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el1.sendKeys(testData.password_input)
        }
        // Step 2: Confirm
        run {
            val byOptions2 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"confirm_password_input\")"),
            )
            val el2 = byOptions2.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el2.sendKeys(testData.confirm_password_input)
        }
        // Step 3: Submit
        run {
            val byOptions3 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"submit_btn\")"),
            )
            val el3 = byOptions3.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 10) }.getOrNull()
            } ?: error("x")
            el3.click()
        }
        """.trimIndent()

        val hint = """
            Need to run these steps for different business rules/conditions of test data :
            1) password_input = "Marriott0" and confirm_password_input = "Marriott0"
            When clicked on "Submit" button
            Expected to display message: "Password dont match."
            2) password_input = "Marriott0" and confirm_password_input = "Marriott0"
            3)When clicked on "Submit" button
            Expected: it is successful
        """.trimIndent()

        val scenarios = RefactorScenarioPromptParser.parse(hint)
        assertTrue(scenarios.size >= 2)

        val result = RefactorDataDrivenAssembler.tryAssemble(selection, hint)
        assertNotNull(result)
        val code = result!!.code
        assertTrue(code.contains("data class PasswordValidationCase"))
        assertTrue(code.contains("passwordValidationCases.forEach"))
        assertTrue(code.contains("passwordInput"))
        assertTrue(code.contains("confirmPasswordInput"))
        assertTrue(code.contains("Password dont match."))
        assertTrue(code.contains("validationCase.passwordInput"))
        assertTrue(code.contains("expectSuccessAfterContinue = true"))
        val issues = RefactorDataDrivenValidator.validateIssues(selection, code, hint)
        assertTrue(issues.isEmpty())
    }

    @Test
    fun literalSendKeysMapsFromResourceIdInsideLoop() {
        val selection = """
        // Step 4: EditText
        run {
            val byOptions4 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_member_number_input\")"),
            )
            val el = byOptions4.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el.sendKeys("690823234")
        }
        // Step 5: Continue
        run {
            val byOptions5 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"activate_my_account_continue_button\")"),
            )
            val el = byOptions5.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.clickable(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el.click()
        }
        """.trimIndent()
        val hint = """
            1) Membernumber = "1" and Firstname = "A" and lastname="te"
            Expected to display message "Mismatch error text here please"
            2) Membernumber = "1" and Firstname = "A" and lastname="ok"
            3) Expected: it is successful
        """.trimIndent()
        val code = RefactorDataDrivenAssembler.tryAssemble(selection, hint)!!.code
        assertTrue(code.contains("el.sendKeys(validationCase.memberNumber)"))
        assertTrue(code.indexOf("val byOptions4 = listOf(") > code.indexOf("forEach"))
    }

    @Test
    fun secondFlowUsesUniqueNamesWhenFirstBlockAlreadyInContext() {
        val selection = """
        run {
            val byOptions8 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"password_input\")"),
            )
            val el = byOptions8.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el.sendKeys("x")
        }
        run {
            val byOptions9 = listOf(
                AppiumBy.androidUIAutomator("new UiSelector().resourceId(\"confirm_password_input\")"),
            )
            val el = byOptions9.firstNotNullOfOrNull { by ->
                runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
            } ?: error("x")
            el.sendKeys("y")
        }
        """.trimIndent()
        val hint = """
            1) password_input = "a" and confirm_password_input = "b"
            Expected to display message "Password dont match."
            2) password_input = "a" and confirm_password_input = "a"
            3) Expected: it is successful
        """.trimIndent()
        val existing = """
            data class DataDrivenValidationCase(val memberNumber: String)
            val dataDrivenValidationCases = listOf<DataDrivenValidationCase>()
        """.trimIndent()
        val code = RefactorDataDrivenAssembler.tryAssemble(selection, hint, existing)!!.code
        assertTrue(code.contains("PasswordValidationCase"))
        assertTrue(code.contains("passwordValidationCases"))
        assertFalse(code.contains("data class DataDrivenValidationCase("))
    }
}