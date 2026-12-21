package com.example.locatorexplorer.parse

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import org.w3c.dom.Element
import org.w3c.dom.Node
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parses UiAutomator page source XML. Supports:
 * - Legacy Appium / `uiautomator dump`: `<hierarchy><node class="..." /></hierarchy>`
 * - Appium 3+ native source: `<hierarchy><android.widget.FrameLayout class="..." /></hierarchy>`
 */
class PageSourceParser {

    fun parse(xml: String): List<UiElement> {
        val trimmed = xml.trim()
        if (trimmed.isEmpty()) return emptyList()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val document = factory.newDocumentBuilder().parse(trimmed.byteInputStream())
        val root = document.documentElement ?: return emptyList()
        val elements = mutableListOf<UiElement>()
        walkNodes(
            root,
            depth = 0,
            parentPath = "",
            siblingCounters = mutableMapOf(),
            ancestorResourceId = "",
            out = elements,
        )
        return elements
    }

    private fun walkNodes(
        node: Node,
        depth: Int,
        parentPath: String,
        siblingCounters: MutableMap<String, Int>,
        ancestorResourceId: String,
        out: MutableList<UiElement>,
    ) {
        if (node.nodeType != Node.ELEMENT_NODE) return
        val el = node as Element
        val localTag = el.localTagName()

        if (localTag == "hierarchy") {
            for (i in 0 until el.childNodes.length) {
                walkNodes(el.childNodes.item(i), depth, parentPath, siblingCounters, ancestorResourceId, out)
            }
            return
        }

        if (isUiElement(el, localTag)) {
            val className = elementClassName(el, localTag)
            val siblingKey = "$parentPath/$className"
            val indexAmongSiblings = siblingCounters.merge(siblingKey, 1) { a, b -> a + b }!! - 1
            val nodeIndex = attr(el, "index").toIntOrNull() ?: indexAmongSiblings
            val shortClass = className.substringAfterLast('.').ifBlank { localTag.ifBlank { "node" } }
            val nodePath = if (parentPath.isEmpty()) {
                "/$shortClass[$nodeIndex]"
            } else {
                "$parentPath/$shortClass[$nodeIndex]"
            }

            val selfResourceId = PageSourceAttributes.resourceId(el)
            val passDownResourceId = selfResourceId.ifBlank { ancestorResourceId }
            val ui = UiElement(
                nodePath = nodePath,
                depth = depth,
                index = nodeIndex,
                resourceId = selfResourceId,
                text = PageSourceAttributes.text(el),
                contentDesc = PageSourceAttributes.contentDesc(el),
                hint = PageSourceAttributes.hint(el),
                nearestResourceId = if (selfResourceId.isBlank()) ancestorResourceId else "",
                className = className,
                packageName = attr(el, "package"),
                bounds = Bounds.parse(attr(el, "bounds")),
                clickable = attrBool(el, "clickable"),
                enabled = attrBool(el, "enabled"),
                focusable = attrBool(el, "focusable"),
                scrollable = attrBool(el, "scrollable"),
                checked = attrBool(el, "checked"),
                checkable = attrBool(el, "checkable"),
                focused = attrBool(el, "focused"),
                selected = attrBool(el, "selected"),
                password = attrBool(el, "password"),
                longClickable = attrBool(el, "long-clickable"),
            )
            out.add(ui)

            for (i in 0 until el.childNodes.length) {
                walkNodes(el.childNodes.item(i), depth + 1, nodePath, siblingCounters, passDownResourceId, out)
            }
            return
        }

        for (i in 0 until el.childNodes.length) {
            walkNodes(el.childNodes.item(i), depth, parentPath, siblingCounters, ancestorResourceId, out)
        }
    }

    private fun isUiElement(el: Element, localTag: String): Boolean =
        localTag == "node" ||
            el.hasAttribute("bounds") ||
            el.hasAttribute("class") ||
            el.hasAttribute("resource-id") ||
            localTag.contains('.')

    private fun elementClassName(el: Element, localTag: String): String {
        val fromAttr = PageSourceAttributes.className(el)
        if (fromAttr.isNotBlank()) return fromAttr
        return if (localTag.contains('.')) localTag else "android.$localTag"
    }

    private fun Element.localTagName(): String {
        val raw = tagName
        return raw.substringAfter(':', raw).lowercase()
    }

    private fun attr(el: Element, name: String): String =
        el.getAttribute(name)?.trim().orEmpty()

    private fun attrBool(el: Element, name: String): Boolean =
        attr(el, name).equals("true", ignoreCase = true)
}
