package com.example.locatorexplorer.parse

import com.example.locatorexplorer.model.UiElement
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Logical screen size reported by UiAutomator page source (bounds coordinate space). */
data class HierarchyMetrics(
    val width: Int,
    val height: Int,
) {
    companion object {
        fun fromPageSource(xml: String): HierarchyMetrics? {
            if (xml.isBlank()) return null
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            val document = factory.newDocumentBuilder().parse(xml.byteInputStream())
            val root = document.documentElement ?: return null
            val w = root.getAttribute("width").toIntOrNull()
            val h = root.getAttribute("height").toIntOrNull()
            if (w != null && h != null && w > 0 && h > 0) {
                return HierarchyMetrics(w, h)
            }
            if (root.tagName.endsWith("hierarchy", ignoreCase = true)) {
                return inferFromDom(root)
            }
            return null
        }

        fun inferFromElements(elements: List<UiElement>): HierarchyMetrics {
            val right = elements.mapNotNull { it.bounds?.right }.maxOrNull() ?: 1080
            val bottom = elements.mapNotNull { it.bounds?.bottom }.maxOrNull() ?: 2400
            return HierarchyMetrics(right.coerceAtLeast(1), bottom.coerceAtLeast(1))
        }

        private fun inferFromDom(root: Element): HierarchyMetrics {
            var maxR = 0
            var maxB = 0
            fun walk(node: org.w3c.dom.Node) {
                if (node.nodeType != org.w3c.dom.Node.ELEMENT_NODE) return
                val el = node as Element
                val b = el.getAttribute("bounds")
                val match = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""").matchEntire(b.trim())
                if (match != null) {
                    maxR = maxOf(maxR, match.groupValues[3].toInt())
                    maxB = maxOf(maxB, match.groupValues[4].toInt())
                }
                for (i in 0 until el.childNodes.length) {
                    walk(el.childNodes.item(i))
                }
            }
            walk(root)
            if (maxR > 0 && maxB > 0) return HierarchyMetrics(maxR, maxB)
            return HierarchyMetrics(1080, 2400)
        }
    }
}
