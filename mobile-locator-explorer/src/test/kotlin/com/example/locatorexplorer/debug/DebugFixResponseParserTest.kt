package com.example.locatorexplorer.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugFixResponseParserTest {

    @Test
    fun parse_proposedFileMarkers() {
        val raw = """
            Here is the fix plan in prose.
            ---DEBUG_SUMMARY---
            Wrong locator on search field.
            ---PROPOSED_FILE: app/src/test/kotlin/com/example/FooTest.kt---
            KIND: TEST
            SUMMARY: Use page object
            ```kotlin
            package com.example
            class FooTest : BaseTest() {
                @Test fun t() {}
            }
            ```
            ---PROPOSED_FILE: app/src/main/kotlin/com/example/pages/FooPage.kt---
            KIND: PAGE
            SUMMARY: Fix id
            ```kotlin
            package com.example.pages
            class FooPage
            ```
        """.trimIndent()
        val parsed = DebugFixResponseParser.parse(raw)
        assertEquals("Wrong locator on search field.", parsed.summary)
        assertEquals(2, parsed.files.size)
        assertEquals("app/src/test/kotlin/com/example/FooTest.kt", parsed.files[0].relativePath)
        assertTrue(parsed.files[0].source.contains("class FooTest"))
        assertEquals(DebugFixResponseParser.FileKind.PAGE, parsed.files[1].kind)
    }
}