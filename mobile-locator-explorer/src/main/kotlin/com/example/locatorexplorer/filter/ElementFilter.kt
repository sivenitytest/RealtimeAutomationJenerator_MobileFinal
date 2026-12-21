package com.example.locatorexplorer.filter

import com.example.locatorexplorer.model.UiElement

data class FilterCriteria(
    val query: String = "",
    val clickableOnly: Boolean = false,
    val editableOnly: Boolean = false,
)

object ElementFilter {
    fun apply(elements: List<UiElement>, criteria: FilterCriteria): List<UiElement> {
        val q = criteria.query.trim().lowercase()
        return elements.filter { el ->
            if (criteria.clickableOnly && !el.clickable) return@filter false
            if (criteria.editableOnly && !el.isEditable) return@filter false
            if (q.isEmpty()) return@filter true
            el.resourceId.lowercase().contains(q) ||
                el.text.lowercase().contains(q) ||
                el.hint.lowercase().contains(q) ||
                el.contentDesc.lowercase().contains(q) ||
                el.className.lowercase().contains(q) ||
                el.simpleResourceName?.lowercase()?.contains(q) == true ||
                el.nearestResourceId.lowercase().contains(q)
        }
    }
}
