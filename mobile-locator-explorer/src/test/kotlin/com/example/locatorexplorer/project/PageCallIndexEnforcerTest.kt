package com.example.locatorexplorer.project

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class PageCallIndexEnforcerTest {

    private fun indexWithSignIn(): ProjectKotlinIndex {
        return ProjectKotlinIndex(
            layout = ProjectLayout(
                projectRoot = Path.of("."),
                automationModule = null,
                kotlinSourceRoots = emptyList(),
                hint = "test",
            ),
            kotlinFileCount = 2,
            classes = listOf(
                IndexedClass("p", "SignInPage", ClassKind.PAGE, Path.of("SignInPage.kt"), true),
                IndexedClass("p", "HomePage", ClassKind.PAGE, Path.of("HomePage.kt"), true),
            ),
            locatorFields = emptyList(),
            methods = listOf(
                IndexedMethod(
                    packageName = "p",
                    className = "SignInPage",
                    methodName = "enterEmail",
                    isPublic = true,
                    resourceIds = emptySet(),
                    callsClick = false,
                    callsSendKeys = true,
                    callsScroll = false,
                    callsWaitUtils = false,
                    file = Path.of("SignInPage.kt"),
                ),
                IndexedMethod(
                    packageName = "p",
                    className = "HomePage",
                    methodName = "waitForHomeLoaded",
                    isPublic = true,
                    resourceIds = emptySet(),
                    callsClick = false,
                    callsSendKeys = false,
                    callsScroll = false,
                    callsWaitUtils = true,
                    file = Path.of("HomePage.kt"),
                ),
            ),
            utilities = emptyList(),
            testData = emptyList(),
            defaultTestPackage = "p",
            baseTestFqn = "p.BaseTest",
            analyzedAtEpochMs = 0,
        )
    }

    @Test
    fun rewrites_inventedAccountNavigationToSignInPage() {
        val code = """
            val homePage = HomePage(driver)
            homePage.waitForHomeLoaded()
            val signInPage = accountPage.tapSignIn()
            signInPage.enterEmail("a@b.com")
        """.trimIndent()
        val (fixed, warnings) = PageCallIndexEnforcer.enforce(code, indexWithSignIn(), "sign in email password")
        assertTrue(warnings.any { it.contains("SignInPage", ignoreCase = true) })
        assertTrue(fixed.contains("SignInPage(driver)"))
        assertFalse(fixed.contains("accountPage"))
    }
}