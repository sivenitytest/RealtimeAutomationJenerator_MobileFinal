package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.LocatorStrategy
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.ui.LocatorSelectionMemory

object LocatorSelectionResolver {

    data class Resolved(
        val primarySnippet: String,
        val fallbackSnippets: List<String>,
        val unique: Boolean,
    )

    /**
     * @param userPicked empty = use [UiElement.bestLocator]; non-empty = user order (first primary, rest fallbacks).
     */
    fun resolve(element: UiElement, userPicked: List<LocatorCandidate>): Resolved? {
        val cleaned = userPicked.map { LocatorSelectionMemory.snippetKey(it) to it }.distinctBy { it.first }
        if (cleaned.isEmpty()) {
            val best = element.bestLocator() ?: return null
            val snippet = LocatorSelectionMemory.snippetKey(best)
            return Resolved(
                primarySnippet = snippet,
                fallbackSnippets = emptyList(),
                unique = best.unique && best.strategy != LocatorStrategy.XPATH,
            )
        }
        val primary = cleaned.first().second
        val fallbacks = cleaned.drop(1).map { LocatorSelectionMemory.snippetKey(it.second) }
        return Resolved(
            primarySnippet = LocatorSelectionMemory.snippetKey(primary),
            fallbackSnippets = fallbacks,
            unique = primary.unique && fallbacks.isEmpty() && primary.strategy != LocatorStrategy.XPATH,
        )
    }
}