package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowOptimizerResponseParserTest {

    @Test
    fun parseStructuredSections() {
        val raw = """
            ---PLAN---
            - REUSE LandingPage
            - CREATE FindReservationPage
            ---OPTIMIZED_TEST---
            ```kotlin
            package test
            class TripsOCJ {
              @Test fun go() { FindReservationPage(driver).clickTrips() }
            }
            ```
            ---PAGE_FILE: FindReservationPage---
            ```kotlin
            class FindReservationPage(private val driver: AndroidDriver) {
              fun clickTrips() {}
            }
            ```
        """.trimIndent()

        val parsed = FlowOptimizerResponseParser.parse(raw)
        assertTrue(parsed.plan.contains("LandingPage"))
        assertTrue(parsed.optimizedTest.contains("class TripsOCJ"))
        assertEquals(1, parsed.pages.size)
        assertEquals("FindReservationPage", parsed.pages[0].className)
        assertTrue(parsed.pages[0].source.contains("clickTrips"))
    }

    @Test
    fun splits_comment_style_page_headers() {
        val combined = """
            // --- SignInHelpPage.kt ---
            package com.example.pages
            class SignInHelpPage {
              fun tapNeedHelp() {}
            }

            // ─────────────────

            // --- ActivateAccountPage.kt ---
            package com.example.pages
            class ActivateAccountPage {
              fun tapNeedToActivateAccount() {}
            }
        """.trimIndent()
        val split = FlowOptimizerResponseParser.splitPagesFromCommentHeaders(
            pages = listOf(
                FlowOptimizerResponseParser.ProposedPage("Combined", combined),
            ),
            raw = combined,
        )
        assertEquals(2, split.size)
        assertEquals("SignInHelpPage", split[0].className)
        assertEquals("ActivateAccountPage", split[1].className)
        assertTrue(split[0].source.contains("tapNeedHelp"))
        assertTrue(split[1].source.contains("tapNeedToActivateAccount"))
    }
}