package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.RecordedStep
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Path
import kotlin.io.path.exists

class OpenBookTabReuseTest {

    @Test
    fun indexes_openBookTab_with_booking_resource() {
        val root = Path.of("/Users/rbing815/AndroidStudioProjects/DigitalQE_Android_Demo_AutomationFramework")
        assumeTrue(root.exists())
        val index = ProjectIndexAnalyzer.analyze(root)
        val open = index.methods.firstOrNull { it.className == "HomePage" && it.methodName == "openBookTab" }
        requireNotNull(open) { "HomePage.openBookTab not indexed" }
        assertTrue(
            open.resourceIds.any { LocatorKeyExtractor.simpleName(it) == "booking" },
            "expected booking resource on openBookTab, got ${open.resourceIds}",
        )
    }

    @Test
    fun click_book_tab_reuses_openBookTab() {
        val root = Path.of("/Users/rbing815/AndroidStudioProjects/DigitalQE_Android_Demo_AutomationFramework")
        assumeTrue(root.exists())
        val index = ProjectIndexAnalyzer.analyze(root)
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            elementLabel = "Book",
            locatorSnippet = """AppiumBy.id(Config.resourceId("booking"))""",
        )
        val plan = StepReuseResolver.resolve(step, index, "", "")
        assertEquals(StepReuseKind.PAGE_METHOD, plan.kind)
        assertEquals("HomePage(driver).openBookTab()", plan.kotlinLine)
    }

    private fun assertTrue(condition: Boolean, message: String) {
        org.junit.Assert.assertTrue(message, condition)
    }
}