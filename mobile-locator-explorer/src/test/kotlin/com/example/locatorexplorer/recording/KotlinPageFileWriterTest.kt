package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.io.path.createTempDirectory

class KotlinPageFileWriterTest {

    @Test
    fun packageFromKotlinSourceDir_derivesFqcn() {
        val pkg = KotlinPageFileWriter.packageFromKotlinSourceDir(
            java.nio.file.Path.of(
                "/repo/app/src/test/kotlin/com/example/loyalty_andriod_automation/pages",
            ),
        )
        assertEquals("com.example.loyalty_andriod_automation.pages", pkg)
    }

    @Test
    fun savePage_writesPageFromTestBody() {
        val dir = createTempDirectory("pages")
        val editor = """
            package com.example.tests.recorded
            class Recorded_Flow : BaseTest() {
                @Test
                fun test_flow() {
                    HomePage(driver).openBookTab()
                    WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("booking"))).click()
                }
            }
        """.trimIndent()
        val result = KotlinPageFileWriter.savePage(
            directory = dir,
            pageClassName = "RoomFlow",
            editorKotlin = editor,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = null,
        )
        assertEquals("RoomFlowPage", result.className)
        assertTrue(Files.exists(result.file))
        val text = Files.readString(result.file)
        assertTrue(text.contains("class RoomFlowPage(private val driver: AndroidDriver)"))
        assertTrue(text.contains("fun applyRecordedSteps()"))
        assertTrue(text.contains("openBookTab()"))
    }
}