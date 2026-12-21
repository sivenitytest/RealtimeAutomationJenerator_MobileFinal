package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HierarchyElementResolverTest {

  @Test
  fun finds_clickable_button_by_exact_text() {
    val searchBtn = button("Search", text = "Search")
    val map = node("Google Map", contentDesc = "Google Map")
    val hit = HierarchyElementResolver.findByTextQuery(listOf(map, searchBtn), "Search")
    assertNotNull(hit)
    assertEquals("Search", hit!!.element.text)
  }

  private fun button(label: String, text: String) = UiElement(
    nodePath = "/Button[0]",
    depth = 2,
    index = 0,
    resourceId = "com.foo:id/btn",
    text = text,
    contentDesc = "",
    className = "android.widget.Button",
    packageName = "com.foo",
    bounds = Bounds(0, 0, 20, 20),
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

  private fun node(label: String, contentDesc: String) = UiElement(
    nodePath = "/View[0]",
    depth = 1,
    index = 0,
    resourceId = "",
    text = "",
    contentDesc = contentDesc,
    className = "android.view.View",
    packageName = "com.foo",
    bounds = Bounds(0, 0, 100, 100),
    clickable = false,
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