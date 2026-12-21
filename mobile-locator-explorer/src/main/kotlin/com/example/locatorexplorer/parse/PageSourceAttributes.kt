package com.example.locatorexplorer.parse

import org.w3c.dom.Element

/** Normalizes Appium / UiAutomator2 XML attribute naming across dumps and Appium versions. */
internal object PageSourceAttributes {

    fun resourceId(el: Element): String = firstNonBlank(el, "resource-id", "resourceId")

    fun contentDesc(el: Element): String = firstNonBlank(
        el,
        "content-desc",
        "contentDescription",
        "content-description",
    )

    fun hint(el: Element): String = firstNonBlank(el, "hint", "hintText", "text-hint")

    fun text(el: Element): String = firstNonBlank(el, "text", "name")

    fun className(el: Element): String = firstNonBlank(el, "class")

    fun bool(el: Element, vararg names: String): Boolean =
        names.any { attr(el, it).equals("true", ignoreCase = true) }

    private fun firstNonBlank(el: Element, vararg names: String): String {
        for (name in names) {
            val v = attr(el, name)
            if (v.isNotBlank()) return v
        }
        return ""
    }

    private fun attr(el: Element, name: String): String =
        el.getAttribute(name)?.trim().orEmpty()
}