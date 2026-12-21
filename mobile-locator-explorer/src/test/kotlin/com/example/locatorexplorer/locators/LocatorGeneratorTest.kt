package com.example.locatorexplorer.locators

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.LocatorStrategy
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.parse.PageSourceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorGeneratorTest {

    private val generator = LocatorGenerator()
    private val parser = PageSourceParser()

    @Test
    fun duplicateResourceId_prefersTextComposite() {
        val xml = """
            <hierarchy>
              <node class="android.widget.Button" text="One" resource-id="com.foo:id/btn"
                bounds="[0,0][10,10]" clickable="true"/>
              <node class="android.widget.Button" text="Two" resource-id="com.foo:id/btn"
                bounds="[0,20][10,30]" clickable="true"/>
            </hierarchy>
        """.trimIndent()
        val elements = generator.enrich(parser.parse(xml))
        val second = elements.find { it.text == "Two" }!!
        val best = second.bestLocator()!!
        assertEquals(LocatorStrategy.UI_AUTOMATOR, best.strategy)
        assertTrue(best.snippet.contains("resourceId"))
        assertTrue(best.snippet.contains("text(\"Two\")"))
    }

    @Test
    fun childTextView_getsParentChildUiAutomator() {
        val xml = """
            <hierarchy>
              <node class="android.widget.Button" resource-id="com.foo:id/sign_in"
                bounds="[0,0][100,40]" clickable="true">
                <node class="android.widget.TextView" text="Sign In"
                  bounds="[10,10][90,30]" clickable="false"/>
              </node>
            </hierarchy>
        """.trimIndent()
        val elements = generator.enrich(parser.parse(xml))
        val label = elements.find { it.text == "Sign In" }!!
        assertEquals("com.foo:id/sign_in", label.nearestResourceId)
        assertTrue(
            label.suggestedLocators.any {
                it.snippet.contains("childSelector") && it.snippet.contains("sign_in")
            },
        )
    }

    @Test
    fun hint_usedWhenTextEmpty() {
        val element = baseElement().copy(
            resourceId = "",
            text = "",
            hint = "Email address",
            className = "android.widget.EditText",
        )
        val enriched = generator.enrich(listOf(element)).single()
        val best = enriched.bestLocator()
        assertEquals(LocatorStrategy.UI_AUTOMATOR, best?.strategy)
        assertTrue(best!!.snippet.contains("Email address"))
    }

    private fun baseElement() = UiElement(
        nodePath = "/EditText[0]",
        depth = 1,
        index = 0,
        resourceId = "com.foo:id/email",
        text = "x",
        contentDesc = "",
        className = "android.widget.EditText",
        packageName = "com.foo",
        bounds = Bounds(0, 0, 10, 10),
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