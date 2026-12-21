package com.example.locatorexplorer.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Path
import kotlin.io.path.exists

class PageMethodArgumentResolverTest {

    @Test
    fun fills_startNewHotelSearch_args_from_testData() {
        val index = ProjectIndexAnalyzer.analyze(
            Path.of("/Users/rbing815/AndroidStudioProjects/DigitalQE_Android_Demo_AutomationFramework"),
        )
        assumeTrue(index.methods.any { it.methodName == "startNewHotelSearch" })
        val method = index.methods.first { it.className == "BookingSearchPage" && it.methodName == "startNewHotelSearch" }
        assertEquals(listOf("propertyName", "startDate", "endDate"), method.parameterNames)
        val file = """
            class Roomreservation : BaseTest() {
                private val testData: TestData.TestData
                    get() = TestData.load
            }
        """.trimIndent()
        val call = PageMethodArgumentResolver.formatCall(method, kotlinFile = file)
        assertTrue(call.contains("startNewHotelSearch("))
        assertTrue(call.contains("testData.propertyName"))
        assertTrue(call.contains("testData.searchStartDate"))
        assertTrue(call.contains("testData.searchEndDate"))
    }

    @Test
    fun validator_fixes_empty_parens() {
        val root = Path.of("/Users/rbing815/AndroidStudioProjects/DigitalQE_Android_Demo_AutomationFramework")
        assumeTrue(root.exists())
        val index = ProjectIndexAnalyzer.analyze(root)
        val file = "private val testData get() = TestData.load"
        val broken = """BookingSearchPage(driver).startNewHotelSearch()"""
        val fixed = PageMethodCallValidator.alignPageMethodCalls(broken, index, file)
        assertTrue(!fixed.contains("startNewHotelSearch()"))
        assertTrue(fixed.contains("propertyName"))
    }
}