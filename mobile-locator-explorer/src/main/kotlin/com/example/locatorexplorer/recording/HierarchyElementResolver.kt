package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.UiElement

data class ResolvedElementTarget(
    val element: UiElement,
    val matchSummary: String,
)

object HierarchyElementResolver {

    fun findByTextQuery(elements: List<UiElement>, query: String): ResolvedElementTarget? {
        val q = query.trim()
        if (q.isBlank() || elements.isEmpty()) return null

        val exact = elements.filter {
            it.text.equals(q, ignoreCase = true) || it.contentDesc.equals(q, ignoreCase = true)
        }
        val partial = if (exact.isEmpty()) {
            elements.filter {
                it.text.contains(q, ignoreCase = true) ||
                    it.contentDesc.contains(q, ignoreCase = true) ||
                    it.hint.contains(q, ignoreCase = true)
            }
        } else {
            emptyList()
        }

        val pool = when {
            exact.isNotEmpty() -> exact
            partial.isNotEmpty() -> partial
            else -> return null
        }

        val best = pool.minWithOrNull(
            compareBy<UiElement> { scoreForPrompt(it, q, preferExact = exact.isNotEmpty()) }
                .thenBy { it.depth }
                .thenBy { -(it.bounds?.width ?: 0) * (it.bounds?.height ?: 0) },
        ) ?: return null

        return ResolvedElementTarget(
            element = best,
            matchSummary = "Matched \"${best.text.ifBlank { best.contentDesc }}\" for query \"$q\"",
        )
    }

    private fun scoreForPrompt(element: UiElement, query: String, preferExact: Boolean): Int {
        var score = 0
        val exactText = element.text.equals(query, ignoreCase = true)
        val exactDesc = element.contentDesc.equals(query, ignoreCase = true)
        if (preferExact && (exactText || exactDesc)) score -= 40
        if (element.clickable) score -= 20
        if (element.className.contains("Button", ignoreCase = true)) score -= 15
        if (element.text.contains(query, ignoreCase = true)) score -= 5
        if (element.contentDesc.contains(query, ignoreCase = true)) score -= 5
        if (!element.enabled) score += 30
        return score
    }
}