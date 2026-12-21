package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.io.path.createTempDirectory

class KotlinSourceBodyExtractorTest {

    @Test
    fun extractTestMethodBody_includesNestedTryCatch() {
        val source = """
            class yopmailPage : BaseTest() {
                @Test(description = "Generated")
                fun test_yopmailPage() {
                    val chromePackage = "com.android.chrome"
                    try {
                        WaitUtils.clickable(androidDriver, termsAccept, timeoutSeconds = 5).click()
                    } catch (_: Exception) {
                        // First-run dialog not shown
                    }
                    try {
                        WaitUtils.clickable(androidDriver, negativeButton, timeoutSeconds = 3).click()
                    } catch (_: Exception) {
                        // Sync prompt not shown
                    }
                    Assert.assertTrue(pageLoaded.isDisplayed, "yopmail.com should load")
                }
            }
        """.trimIndent()
        val body = KotlinSourceBodyExtractor.extractTestMethodBody(source)
        requireNotNull(body)
        assertTrue(body.contains("First-run dialog not shown"))
        assertTrue(body.contains("Sync prompt not shown"))
        assertTrue(body.contains("Assert.assertTrue"))
    }

    @Test
    fun savePage_fromGeneratorTest_includesFullSteps() {
        val dir = createTempDirectory("pages")
        val editor = """
            package com.example.myapplication.automation.smoke
            import com.example.myapplication.automation.base.BaseTest
            class yopmailPage : BaseTest() {
                @Test
                fun test_yopmailPage() {
                    val chromePackage = "com.android.chrome"
                    try {
                        println("a")
                    } catch (_: Exception) { }
                    try {
                        println("b")
                    } catch (_: Exception) { }
                    Assert.assertTrue(true)
                }
            }
        """.trimIndent()
        val result = KotlinPageFileWriter.savePage(
            directory = dir,
            pageClassName = "yopmail",
            editorKotlin = editor,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = null,
        )
        val text = Files.readString(result.file)
        assertTrue(text.contains("println(\"a\")"))
        assertTrue(text.contains("println(\"b\")"))
        assertTrue(text.contains("Assert.assertTrue(true)"))
    }
}