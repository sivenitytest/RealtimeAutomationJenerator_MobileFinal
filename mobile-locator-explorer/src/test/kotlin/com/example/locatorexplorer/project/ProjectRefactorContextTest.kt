package com.example.locatorexplorer.project

import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectRefactorContextTest {

    @Test
    fun extracts_resource_ids_from_snippet() {
        val snippet = """WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("search_location"))).click()"""
        val ids = ProjectRefactorContextBuilder.resourceIdsInSnippet(snippet)
        assertTrue(ids.contains("search_location"))
    }

    @Test
    fun build_mentions_framework_utils_without_index() {
        val ctx = ProjectRefactorContextBuilder.build(
            index = null,
            selectedSnippet = "WaitUtils.clickable(driver, By.id(\"x\")).click()",
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
        )
        assertTrue(ctx.contains("WaitUtils"))
    }
}