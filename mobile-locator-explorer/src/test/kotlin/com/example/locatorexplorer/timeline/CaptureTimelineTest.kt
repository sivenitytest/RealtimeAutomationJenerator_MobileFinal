package com.example.locatorexplorer.timeline

import com.example.locatorexplorer.capture.ScreenCapture
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CaptureTimelineTest {

    @Test
    fun addAndSelectStamps() {
        val timeline = CaptureTimeline()
        val cap = ScreenCapture(pageSourceXml = "<hierarchy/>", capturedAt = Instant.now())
        timeline.addStamp(cap, emptyList())
        timeline.addStamp(cap, listOf(dummyElement()))
        assertEquals(2, timeline.size())
        assertEquals(1, timeline.selectedIndex())
        timeline.select(0)
        assertEquals(0, timeline.selectedIndex())
        assertEquals(0, timeline.selectedStamp()?.elements?.size)
        timeline.select(1)
        assertEquals(1, timeline.selectedStamp()?.elements?.size)
    }

    @Test
    fun renameAndClear() {
        val timeline = CaptureTimeline()
        val cap = ScreenCapture(pageSourceXml = "<hierarchy/>", capturedAt = Instant.now())
        timeline.addStamp(cap, emptyList(), label = "Home")
        timeline.rename(0, "Sign In")
        assertEquals("Sign In", timeline.selectedStamp()?.label)
        timeline.clear()
        assertEquals(0, timeline.size())
        assertEquals(-1, timeline.selectedIndex())
    }

    private fun dummyElement() = UiElement(
        nodePath = "0",
        depth = 1,
        index = 0,
        resourceId = "",
        text = "OK",
        contentDesc = "",
        className = "android.widget.Button",
        packageName = "com.test",
        bounds = null,
        clickable = true,
        enabled = true,
        focusable = true,
        scrollable = false,
        checked = false,
        checkable = false,
        focused = false,
        selected = false,
        password = false,
        longClickable = false,
    )
}