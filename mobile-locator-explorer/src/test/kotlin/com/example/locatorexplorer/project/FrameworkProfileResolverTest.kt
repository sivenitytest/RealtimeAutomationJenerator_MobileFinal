package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.KotlinCodegenQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Path
import kotlin.io.path.exists

class FrameworkProfileResolverTest {

    @Test
    fun resolves_digitalqe_framework_not_sample() {
        val root = Path.of("/Users/rbing815/AndroidStudioProjects/DigitalQE_Android_Demo_AutomationFramework")
        assumeTrue("DigitalQE repo not present on this machine", root.exists())
        val resolved = FrameworkProfileResolver.resolve(root, null)
        assertEquals("analyzed", resolved.source)
        assertFalse(
            "Should not use MyApplication sample packages",
            resolved.profile.baseTestFqn.contains("com.example.myapplication"),
        )
        assertEquals(
            "com.example.loyalty_andriod_automation.base.BaseTest",
            resolved.profile.baseTestFqn,
        )
    }

    @Test
    fun aligns_stale_sample_imports_to_profile() {
        val profile = FrameworkExportProfile(
            testPackage = "com.example.loyalty_andriod_automation.tests.recorded",
            baseTestFqn = "com.example.loyalty_andriod_automation.base.BaseTest",
            configFqn = "com.example.loyalty_andriod_automation.config.Config",
            waitUtilsFqn = "com.example.loyalty_andriod_automation.utils.WaitUtils",
            scrollUtilsFqn = null,
            tapUtilsFqn = null,
        )
        val input = """
            import com.example.myapplication.automation.base.BaseTest
        """.trimIndent()
        val out = KotlinCodegenQuality.polishGeneratedKotlin(input, profile).code
        assertFalse(out.contains("myapplication"))
        assertEquals(
            "import com.example.loyalty_andriod_automation.base.BaseTest",
            out.trim(),
        )
    }
}