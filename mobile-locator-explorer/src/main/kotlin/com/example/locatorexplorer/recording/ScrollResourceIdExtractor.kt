package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.project.LocatorKeyExtractor

/** Resolves Config.resourceId suffix / short id for ScrollUtils.scrollToResourceIdIfNeeded. */
object ScrollResourceIdExtractor {

    fun shortIdFromElement(element: UiElement, locatorSnippets: List<String>): String {
        for (snippet in locatorSnippets) {
            shortIdFromSnippet(snippet)?.let { return it }
        }
        return shortIdFromFullId(element.resourceId)
            ?: shortIdFromFullId(element.nearestResourceId)
            .orEmpty()
    }

    fun shortIdFromSnippet(snippet: String): String? {
        val ids = LocatorKeyExtractor.resourceIdsFromSnippet(snippet)
        val first = ids.firstOrNull() ?: return null
        return LocatorKeyExtractor.simpleName(first).ifBlank { null }
    }

    private fun shortIdFromFullId(full: String): String? {
        if (full.isBlank()) return null
        val short = full.substringAfter(":id/", full).trim()
        if (short.isBlank() || short == full && !full.contains(":id/")) {
            return LocatorKeyExtractor.simpleName(full).ifBlank { null }
        }
        return short
    }
}