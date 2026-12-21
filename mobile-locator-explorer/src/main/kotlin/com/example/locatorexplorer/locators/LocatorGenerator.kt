package com.example.locatorexplorer.locators

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.LocatorStrategy
import com.example.locatorexplorer.model.UiElement

class LocatorGenerator {

    fun enrich(elements: List<UiElement>): List<UiElement> {
        val idCounts = elements.map { it.resourceId }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        val descCounts = elements.map { it.contentDesc }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        val textCounts = elements.map { it.text }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        val hintCounts = elements.map { it.hint }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        val idTextCounts = elements
            .filter { it.resourceId.isNotBlank() && it.text.isNotBlank() }
            .groupingBy { it.resourceId to it.text }
            .eachCount()
        val idDescCounts = elements
            .filter { it.resourceId.isNotBlank() && it.contentDesc.isNotBlank() }
            .groupingBy { it.resourceId to it.contentDesc }
            .eachCount()

        return elements.map { el ->
            el.copy(
                suggestedLocators = buildCandidates(
                    el,
                    idCounts,
                    descCounts,
                    textCounts,
                    hintCounts,
                    idTextCounts,
                    idDescCounts,
                ),
            )
        }
    }

    private fun buildCandidates(
        el: UiElement,
        idCounts: Map<String, Int>,
        descCounts: Map<String, Int>,
        textCounts: Map<String, Int>,
        hintCounts: Map<String, Int>,
        idTextCounts: Map<Pair<String, String>, Int>,
        idDescCounts: Map<Pair<String, String>, Int>,
    ): List<LocatorCandidate> {
        val candidates = mutableListOf<LocatorCandidate>()

        if (el.nearestResourceId.isNotBlank() &&
            el.resourceId.isBlank() &&
            el.className.contains("TextView", ignoreCase = true) &&
            (el.text.isNotBlank() || el.hint.isNotBlank()) &&
            el.nearestResourceId.contains("search", ignoreCase = true)
        ) {
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.ID,
                    snippet = """AppiumBy.id("${escape(el.nearestResourceId)}") // search container; prefer over placeholder text""",
                    unique = idCounts[el.nearestResourceId] == 1,
                    rank = 1,
                ),
            )
        }

        if (el.resourceId.isNotBlank()) {
            val unique = idCounts[el.resourceId] == 1
            val note = if (unique) "" else " // not unique on screen"
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.ID,
                    snippet = """AppiumBy.id("${escape(el.resourceId)}")$note""",
                    unique = unique,
                    rank = if (unique) 1 else 5,
                ),
            )
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.XPATH,
                    snippet = """By.xpath("//*[@resource-id=\"${escape(el.resourceId)}\"]")$note""",
                    unique = unique,
                    rank = if (unique) 1 else 5,
                ),
            )
        }

        if (el.contentDesc.isNotBlank()) {
            val unique = descCounts[el.contentDesc] == 1
            val note = if (unique) "" else " // not unique on screen"
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.ACCESSIBILITY_ID,
                    snippet = """AppiumBy.accessibilityId("${escape(el.contentDesc)}")$note""",
                    unique = unique,
                    rank = if (unique) 2 else 6,
                ),
            )
        }

        addCompositeUiAutomator(el, idTextCounts, idDescCounts, candidates)

        if (el.resourceId.isBlank() && el.nearestResourceId.isNotBlank()) {
            addParentChildUiAutomator(el, candidates)
        }

        if (el.hint.isNotBlank() && el.text.isBlank() && el.contentDesc.isBlank()) {
            val uniqueHint = hintCounts[el.hint] == 1
            val note = if (uniqueHint) "" else " // not unique on screen"
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.UI_AUTOMATOR,
                    snippet = """AppiumBy.androidUIAutomator("new UiSelector().textContains("${escape(el.hint.take(48))}")")$note""",
                    unique = uniqueHint,
                    rank = if (uniqueHint) 3 else 6,
                ),
            )
        }

        val uiAutomator = buildUiAutomator(el, textCounts, descCounts, hintCounts, idCounts)
        if (uiAutomator != null) {
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.UI_AUTOMATOR,
                    snippet = """AppiumBy.androidUIAutomator("$uiAutomator")""",
                    unique = true,
                    rank = 3,
                ),
            )
        }

        val xpath = toXPath(el)
        candidates.add(
            LocatorCandidate(
                strategy = LocatorStrategy.XPATH,
                snippet = """By.xpath("$xpath")""",
                unique = true,
                rank = 7,
            ),
        )

        return candidates
            .distinctBy { it.snippet }
            .sortedBy { it.rank }
    }

    private fun addCompositeUiAutomator(
        el: UiElement,
        idTextCounts: Map<Pair<String, String>, Int>,
        idDescCounts: Map<Pair<String, String>, Int>,
        candidates: MutableList<LocatorCandidate>,
    ) {
        if (el.resourceId.isBlank()) return
        if (el.text.isNotBlank() && idTextCounts[el.resourceId to el.text] == 1) {
            val selector =
                """new UiSelector().resourceId("${escape(el.resourceId)}").text("${escape(el.text)}")"""
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.UI_AUTOMATOR,
                    snippet = """AppiumBy.androidUIAutomator("$selector")""",
                    unique = true,
                    rank = 2,
                ),
            )
        }
        if (el.contentDesc.isNotBlank() && idDescCounts[el.resourceId to el.contentDesc] == 1) {
            val selector =
                """new UiSelector().resourceId("${escape(el.resourceId)}").description("${escape(el.contentDesc)}")"""
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.UI_AUTOMATOR,
                    snippet = """AppiumBy.androidUIAutomator("$selector")""",
                    unique = true,
                    rank = 2,
                ),
            )
        }
        if (el.text.isNotBlank()) {
            val selector =
                """new UiSelector().resourceId("${escape(el.resourceId)}").textContains("${escape(el.text.take(48))}")"""
            candidates.add(
                LocatorCandidate(
                    strategy = LocatorStrategy.UI_AUTOMATOR,
                    snippet = """AppiumBy.androidUIAutomator("$selector")""",
                    unique = false,
                    rank = 4,
                ),
            )
        }
    }

    private fun addParentChildUiAutomator(el: UiElement, candidates: MutableList<LocatorCandidate>) {
        val parentId = el.nearestResourceId
        val child = when {
            el.text.isNotBlank() -> """text("${escape(el.text)}")"""
            el.contentDesc.isNotBlank() -> """description("${escape(el.contentDesc)}")"""
            el.hint.isNotBlank() -> """textContains("${escape(el.hint.take(48))}")"""
            el.className.isNotBlank() -> """className("${escape(el.className)}")"""
            else -> null
        } ?: return
        val selector =
            """new UiSelector().resourceId("${escape(parentId)}").childSelector(new UiSelector().$child)"""
        candidates.add(
            LocatorCandidate(
                strategy = LocatorStrategy.UI_AUTOMATOR,
                snippet = """AppiumBy.androidUIAutomator("$selector")""",
                unique = true,
                rank = 2,
            ),
        )
    }

    private fun buildUiAutomator(
        el: UiElement,
        textCounts: Map<String, Int>,
        descCounts: Map<String, Int>,
        hintCounts: Map<String, Int>,
        idCounts: Map<String, Int>,
    ): String? {
        val parts = mutableListOf<String>()
        when {
            el.resourceId.isNotBlank() ->
                parts += """resourceId("${escape(el.resourceId)}")"""
            el.className.isNotBlank() ->
                parts += """className("${escape(el.className)}")"""
        }
        when {
            el.contentDesc.isNotBlank() && descCounts[el.contentDesc] == 1 ->
                parts += """description("${escape(el.contentDesc)}")"""
            el.text.isNotBlank() && textCounts[el.text] == 1 ->
                parts += """text("${escape(el.text)}")"""
            el.text.isNotBlank() && parts.isNotEmpty() ->
                parts += """textContains("${escape(el.text.take(48))}")"""
            el.hint.isNotBlank() && hintCounts[el.hint] == 1 && el.text.isBlank() ->
                parts += """textContains("${escape(el.hint.take(48))}")"""
        }
        if (parts.isEmpty()) return null
        val selector = "new UiSelector().${parts.joinToString(".")}"
        if (el.resourceId.isNotBlank() && idCounts[el.resourceId] != 1) {
            return selector
        }
        return selector
    }

    private fun toXPath(el: UiElement): String {
        val cls = el.className.substringAfterLast('.').ifBlank { "*" }
        val fullCls = el.className.ifBlank { "*" }
        return when {
            el.resourceId.isNotBlank() && el.text.isNotBlank() ->
                """//$fullCls[@resource-id="${escape(el.resourceId)}" and @text="${escape(el.text)}"]"""
            el.resourceId.isNotBlank() ->
                """//$fullCls[@resource-id="${escape(el.resourceId)}"]"""
            el.contentDesc.isNotBlank() ->
                """//$fullCls[@content-desc="${escape(el.contentDesc)}"]"""
            el.hint.isNotBlank() ->
                """//$fullCls[@hint="${escape(el.hint)}"]"""
            el.text.isNotBlank() ->
                """//$fullCls[@text="${escape(el.text)}"]"""
            el.className.isNotBlank() ->
                """//$fullCls[@index="${el.index}"]"""
            else ->
                """//*[@bounds='${el.bounds?.let { "[${it.left},${it.top}][${it.right},${it.bottom}]" } ?: ""}']"""
        }
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
}