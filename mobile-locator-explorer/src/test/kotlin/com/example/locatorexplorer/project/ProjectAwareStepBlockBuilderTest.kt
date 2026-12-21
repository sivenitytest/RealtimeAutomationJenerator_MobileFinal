package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.RecordedStep
import com.example.locatorexplorer.recording.RecordingSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class ProjectAwareStepBlockBuilderTest {

    @Test
    fun build_without_index_returns_baseline() {
        val session = RecordingSession(name = "t", appPackage = "com.foo")
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            elementLabel = "btn",
            locatorSnippet = """AppiumBy.id("com.foo:id/btn")""",
        )
        val result = ProjectAwareStepBlockBuilder.build(
            step = step,
            session = session,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = null,
            geminiApiKey = "",
        )
        assertTrue(result.source == "baseline")
        assertTrue(result.block.contains("WaitUtils"))
    }

    @Test
    fun pinned_locators_skip_project_locator_reuse() {
        val index = ProjectKotlinIndex(
            layout = ProjectLayout(
                projectRoot = Path.of("."),
                automationModule = null,
                kotlinSourceRoots = emptyList(),
                hint = "test",
            ),
            kotlinFileCount = 1,
            classes = emptyList(),
            locatorFields = listOf(
                IndexedLocatorField(
                    packageName = "p",
                    className = "ProfilePage",
                    fieldName = "menuName",
                    locatorExpression = """AppiumBy.id(Config.resourceId("profile_hub_menu_name_text_view"))""",
                    resourceIds = setOf("com.marriott.mrtstg1:id/profile_hub_menu_name_text_view"),
                    isPrivate = false,
                    file = Path.of("ProfilePage.kt"),
                ),
            ),
            methods = emptyList(),
            utilities = emptyList(),
            testData = emptyList(),
            defaultTestPackage = null,
            baseTestFqn = null,
            analyzedAtEpochMs = 0,
        )
        val session = RecordingSession(name = "t", appPackage = "com.marriott.mrtstg1", appIdPrefix = "com.marriott.mrtstg1")
        val xpath = """By.xpath("//*[@resource-id=\"com.marriott.mrtstg1:id/profile_hub_menu_name_text_view\"]")"""
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            elementLabel = "name",
            locatorSnippet = xpath,
            userLocatorsPinned = true,
        )
        val unpinned = step.copy(userLocatorsPinned = false)
        val pinned = ProjectAwareStepBlockBuilder.build(
            step = step,
            session = session,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = index,
            geminiApiKey = "",
        )
        val reused = ProjectAwareStepBlockBuilder.build(
            step = unpinned,
            session = session,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = index,
            geminiApiKey = "",
        )
        assertEquals("user-locators", pinned.source)
        assertTrue(pinned.block.contains("By.xpath"))
        assertFalse(pinned.block.contains("Config.resourceId"))
        assertTrue(reused.block.contains("Config.resourceId"))
    }
}