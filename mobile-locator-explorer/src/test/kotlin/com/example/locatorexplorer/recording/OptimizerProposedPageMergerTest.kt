package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerProposedPageMergerTest {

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
    fun buildPagesFromMethods_mergesMethodsIntoOneFile() {
        fun block(step: Int, resId: String, keys: String) = """
            // Step $step: x
            run {
                val byOptions$step = listOf(AppiumBy.androidUIAutomator("resourceId(\"$resId\")"))
                val el = byOptions$step.firstNotNullOfOrNull { by ->
                    runCatching { WaitUtils.visible(driver, by, timeoutSeconds = 4) }.getOrNull()
                } ?: error("x")
                el.sendKeys($keys)
            }
        """.trimIndent()

        val methods = listOf(
            pageMethod(4, "enterMemberNumber", block(4, "activate_my_account_member_number_input", "memberNumber"), "memberNumber"),
            pageMethod(8, "enterPassword", block(8, "password_input", "password"), "password"),
        )
        val pages = OptimizerProposedPageMerger.buildPagesFromMethods(methods, framework, index)
        val page = pages.single()
        assertEquals("ActivateAccountPage", page.className)
        assertEquals(1, page.source.split("\n").count { it.startsWith("package ") })
        assertTrue(page.source.contains("fun enterMemberNumber"))
        assertTrue(page.source.contains("fun enterPassword"))
    }

    private fun pageMethod(
        step: Int,
        name: String,
        block: String,
        args: String?,
    ) = OptimizerBlockClassifier.Outcome.PageMethod(
        stepNum = step,
        pageClass = "ActivateAccountPage",
        methodName = name,
        block = block,
        testCallArgs = args,
    )
}