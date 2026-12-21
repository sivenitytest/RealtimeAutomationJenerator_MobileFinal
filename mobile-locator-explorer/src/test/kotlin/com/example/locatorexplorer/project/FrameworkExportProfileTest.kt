package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordingSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.nio.file.Path

class FrameworkExportProfileTest {

    @Test
    fun profile_derives_packages_from_base_test_and_indexed_utils() {
        val index = minimalIndexForTests(
            baseTestFqn = "com.example.loyalty_android_automation.base.BaseTest",
            defaultTestPackage = "com.example.loyalty_android_automation.tests.login",
            utilities = listOf(
                IndexedUtility(
                    packageName = "com.example.loyalty_android_automation.utils",
                    objectName = "WaitUtils",
                    methodNames = emptyList(),
                    file = Path.of("WaitUtils.kt"),
                ),
            ),
        )
        val profile = index.toFrameworkExportProfile()
        assertEquals("com.example.loyalty_android_automation.tests.recorded", profile.testPackage)
        assertEquals("com.example.loyalty_android_automation.base.BaseTest", profile.baseTestFqn)
        assertEquals("com.example.loyalty_android_automation.utils.WaitUtils", profile.waitUtilsFqn)
    }

    @Test
    fun kotlin_export_uses_analyzed_framework_not_sample_project() {
        val index = minimalIndexForTests(
            baseTestFqn = "com.example.loyalty_android_automation.base.BaseTest",
            defaultTestPackage = "com.example.loyalty_android_automation.tests.login",
        )
        val framework = index.toFrameworkExportProfile()
        val session = RecordingSession(name = "RoomReserve", appPackage = "com.test.app")
        val source = com.example.locatorexplorer.recording.KotlinTestExporter.export(
            session,
            framework = framework,
        )
        assertFalse(source.contains("com.example.myapplication.automation"))
        assertEquals(
            "package com.example.loyalty_android_automation.tests.recorded",
            source.lineSequence().first { it.startsWith("package ") },
        )
    }
}