package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class PageMethodCallValidatorTest {

    @Test
    fun replaces_invented_tap_with_open_when_stem_matches() {
        val replacement = PageMethodCallValidator.findReplacement(
            page = "HomePage",
            inventedName = "tapBookTab",
            pageMethods = listOf(
                IndexedMethod(
                    packageName = "p",
                    className = "HomePage",
                    methodName = "openBookTab",
                    isPublic = true,
                    resourceIds = setOf("booking"),
                    callsClick = true,
                    callsSendKeys = false,
                    callsScroll = false,
                    callsWaitUtils = true,
                    file = Path.of("HomePage.kt"),
                ),
            ),
        )
        assertEquals("openBookTab", replacement)
    }

    @Test
    fun aligns_code_line() {
        val index = ProjectKotlinIndex(
            layout = ProjectLayout(
                projectRoot = Path.of("."),
                automationModule = null,
                kotlinSourceRoots = emptyList(),
                hint = "test",
            ),
            kotlinFileCount = 1,
            classes = emptyList(),
            locatorFields = emptyList(),
            methods = listOf(
                IndexedMethod(
                    packageName = "p",
                    className = "HomePage",
                    methodName = "openBookTab",
                    isPublic = true,
                    resourceIds = setOf("booking"),
                    callsClick = true,
                    callsSendKeys = false,
                    callsScroll = false,
                    callsWaitUtils = true,
                    file = Path.of("HomePage.kt"),
                ),
            ),
            utilities = emptyList(),
            testData = emptyList(),
            defaultTestPackage = null,
            baseTestFqn = null,
            analyzedAtEpochMs = 0,
        )
        val out = PageMethodCallValidator.alignPageMethodCalls(
            """HomePage(driver).tapBookTab()""",
            index,
        )
        assertTrue(out.contains("openBookTab"))
        assertTrue(!out.contains("tapBookTab"))
    }
}