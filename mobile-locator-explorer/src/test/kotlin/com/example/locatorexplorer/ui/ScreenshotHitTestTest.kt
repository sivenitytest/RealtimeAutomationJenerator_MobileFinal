package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenshotHitTestTest {

    @Test
    fun pick_prefersDeepestSmallest_notFullScreenRoot() {
        val root = element(
            depth = 0,
            bounds = Bounds(0, 0, 1080, 2400),
            resourceId = "android:id/content",
            clickable = false,
        )
        val button = element(
            depth = 8,
            bounds = Bounds(100, 200, 400, 280),
            resourceId = "com.foo:id/btn",
            clickable = true,
            text = "OK",
        )
        val picked = ScreenshotHitTest.pickAt(200, 240, listOf(root, button))
        assertEquals(button.nodePath, picked?.nodePath)
    }

    @Test
    fun pick_nestedLabel_beatsRootAtSamePoint() {
        val root = element(depth = 0, bounds = Bounds(0, 0, 100, 100))
        val label = element(
            depth = 12,
            bounds = Bounds(10, 10, 90, 30),
            text = "Hello",
        )
        val picked = ScreenshotHitTest.pickAt(50, 20, listOf(root, label))
        assertEquals(label.nodePath, picked?.nodePath)
    }

    private fun element(
        depth: Int,
        bounds: Bounds,
        resourceId: String = "",
        clickable: Boolean = false,
        text: String = "",
    ) = UiElement(
        nodePath = "/X[$depth]",
        depth = depth,
        index = 0,
        resourceId = resourceId,
        text = text,
        contentDesc = "",
        className = "android.widget.View",
        packageName = "com.foo",
        bounds = bounds,
        clickable = clickable,
        enabled = true,
        focusable = false,
        scrollable = false,
        checked = false,
        checkable = false,
        focused = false,
        selected = false,
        password = false,
        longClickable = false,
    )
}