package com.example.testflowexplorer.parse

import com.example.testflowexplorer.model.DiscoveredTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Path

class ResolveTestQueryTest {

    @Test
    fun normalizeStripsDropdownDescriptionSuffix() {
        val raw = "APP_12345_NightStay_with_FNA — APP_12345: sign-in, search property"
        assertEquals("APP_12345_NightStay_with_FNA", TestFlowBuilder.normalizeTestQuery(raw))
    }

    @Test
    fun displayLabelMatchesComboFormat() {
        val test = DiscoveredTest(
            className = "APP_12345_FreeNightStay_with_FNA",
            methodName = "APP_12345_NightStay_with_FNA",
            description = "APP_12345: sign-in, search property with points/FNA path, book with FNA",
            sourceFile = Path.of("APP_12345_FreeNightStay_with_FNA.kt"),
        )
        assertEquals(
            "APP_12345_NightStay_with_FNA — APP_12345: sign-in, search property with points/FNA path, book with FNA",
            TestFlowBuilder.displayLabel(test),
        )
    }
}
