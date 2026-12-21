package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.UiElement

/**
 * Picks the innermost element at a hierarchy point (Inspector-style):
 * deepest node, then smallest bounds, then mild preference for clickable / id.
 */
object ScreenshotHitTest {

    fun pickAt(hierarchyX: Int, hierarchyY: Int, hitTargets: List<UiElement>): UiElement? {
        val atPoint = hitTargets.filter { it.bounds?.contains(hierarchyX, hierarchyY) == true }
        if (atPoint.isEmpty()) return null
        val deepest = atPoint.maxOf { it.depth }
        return atPoint
            .filter { it.depth == deepest }
            .minWithOrNull(
                compareBy<UiElement> { it.bounds!!.width * it.bounds!!.height }
                    .thenByDescending { minorInteractionBoost(it) },
            )
    }

    private fun minorInteractionBoost(el: UiElement): Int {
        var score = 0
        if (el.clickable) score += 2
        if (el.isEditable) score += 2
        if (el.resourceId.isNotBlank()) score += 1
        return score
    }
}