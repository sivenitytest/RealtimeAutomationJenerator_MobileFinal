package com.example.locatorexplorer.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageSourceParserTest {

    private val parser = PageSourceParser()

    @Test
    fun parse_legacyNodeFormat() {
        val xml = """
            <hierarchy rotation="0">
              <node index="0" class="android.widget.Button" text="OK" resource-id="com.foo:id/btn"
                bounds="[0,0][10,10]" clickable="true" enabled="true"/>
            </hierarchy>
        """.trimIndent()
        assertTrue(parser.parse(xml).isNotEmpty())
    }

    @Test
    fun parse_appium3WidgetTagFormat() {
        val xml = """
            <hierarchy class="hierarchy" rotation="0">
              <android.widget.FrameLayout index="0" class="android.widget.FrameLayout"
                package="com.foo" bounds="[0,0][100,100]" clickable="false" enabled="true">
                <android.widget.TextView index="0" class="android.widget.TextView" text="Hello"
                  bounds="[1,1][50,20]" clickable="true" enabled="true"/>
              </android.widget.FrameLayout>
            </hierarchy>
        """.trimIndent()
        val nodes = parser.parse(xml)
        assertTrue("expected widget tags to parse", nodes.size >= 2)
    }

    @Test
    fun parse_contentDescriptionAlias() {
        val xml = """
            <hierarchy>
              <node class="android.widget.ImageButton" contentDescription="Back"
                bounds="[0,0][10,10]" clickable="true"/>
            </hierarchy>
        """.trimIndent()
        val node = parser.parse(xml).single()
        assertEquals("Back", node.contentDesc)
    }
}
