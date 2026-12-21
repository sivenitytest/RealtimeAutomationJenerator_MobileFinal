package com.example.locatorexplorer.project

import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class ProjectRefactorContextTestStepsTest {

    @Test
    fun allowlist_mentions_sign_in_page_methods() {
        val index = ProjectKotlinIndex(
            layout = ProjectLayout(
                projectRoot = Path.of("."),
                automationModule = null,
                kotlinSourceRoots = emptyList(),
                hint = "test",
            ),
            kotlinFileCount = 1,
            classes = listOf(
                IndexedClass("p", "SignInPage", ClassKind.PAGE, Path.of("SignInPage.kt"), isPublic = true),
            ),
            locatorFields = listOf(
                IndexedLocatorField(
                    packageName = "p",
                    className = "SignInPage",
                    fieldName = "emailField",
                    locatorExpression = """AppiumBy.id(Config.resourceId("sign_in_email_edit_text"))""",
                    resourceIds = setOf("com.app:id/sign_in_email_edit_text"),
                    isPrivate = false,
                    file = Path.of("SignInPage.kt"),
                ),
            ),
            methods = listOf(
                IndexedMethod(
                    packageName = "p",
                    className = "SignInPage",
                    methodName = "enterEmail",
                    isPublic = true,
                    parameterNames = listOf("email"),
                    resourceIds = setOf("sign_in_email_edit_text"),
                    callsClick = false,
                    callsSendKeys = true,
                    callsScroll = false,
                    callsWaitUtils = true,
                    file = Path.of("SignInPage.kt"),
                ),
            ),
            utilities = emptyList(),
            testData = emptyList(),
            defaultTestPackage = "p.tests",
            baseTestFqn = null,
            analyzedAtEpochMs = 0,
        )
        val framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION
        val steps = "3. Enter test@example.com in sign_in_email_edit_text field"
        val ctx = ProjectRefactorContextBuilder.buildForTestSteps(index, steps, framework)
        assertTrue(ctx.contains("PAGE API ALLOWLIST"))
        assertTrue(ctx.contains("enterEmail"))
        assertTrue(ctx.contains("SignInPage"))
    }
}