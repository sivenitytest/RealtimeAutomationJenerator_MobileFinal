package com.example.locatorexplorer.model

data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun contains(x: Int, y: Int): Boolean =
        x in left until right && y in top until bottom

    companion object {
        private val PATTERN = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")

        fun parse(raw: String?): Bounds? {
            if (raw.isNullOrBlank()) return null
            val match = PATTERN.matchEntire(raw.trim()) ?: return null
            val (l, t, r, b) = match.destructured
            return Bounds(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
    }
}

data class LocatorCandidate(
    val strategy: LocatorStrategy,
    val snippet: String,
    val unique: Boolean,
    val rank: Int,
)

enum class LocatorStrategy {
    ID,
    ACCESSIBILITY_ID,
    UI_AUTOMATOR,
    XPATH,
}

data class UiElement(
    val nodePath: String,
    val depth: Int,
    val index: Int,
    val resourceId: String,
    val text: String,
    val contentDesc: String,
    /** Placeholder on EditText and similar when [text] is empty. */
    val hint: String = "",
    /**
     * Closest ancestor's resource-id when this node has no [resourceId]
     * (for child TextView inside id'd Button, etc.).
     */
    val nearestResourceId: String = "",
    val className: String,
    val packageName: String,
    val bounds: Bounds?,
    val clickable: Boolean,
    val enabled: Boolean,
    val focusable: Boolean,
    val scrollable: Boolean,
    val checked: Boolean,
    val checkable: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    val password: Boolean,
    val longClickable: Boolean,
    val suggestedLocators: List<LocatorCandidate> = emptyList(),
) {
    val simpleResourceName: String?
        get() {
            if (resourceId.isBlank()) return null
            val idPart = resourceId.substringAfter(":id/", resourceId)
            return idPart.ifBlank { null }
        }

    val isEditable: Boolean
        get() = className.contains("EditText", ignoreCase = true) ||
            className.contains("AutoCompleteTextView", ignoreCase = true)

    fun displayLabel(): String =
        listOfNotNull(
            simpleResourceName?.let { "@id/$it" },
            text.takeIf { it.isNotBlank() }?.let { "\"$it\"" },
            hint.takeIf { it.isNotBlank() }?.let { "hint:$it" },
            contentDesc.takeIf { it.isNotBlank() }?.let { "desc:$it" },
            className.substringAfterLast('.').takeIf { it.isNotBlank() },
        ).firstOrNull() ?: nodePath

    /** Lowest [LocatorCandidate.rank], preferring unique strategies Appium Inspector would surface first. */
    fun bestLocator(): LocatorCandidate? =
        suggestedLocators.minWithOrNull(
            compareBy<LocatorCandidate> { it.rank }
                .thenByDescending { it.unique }
                .thenBy { it.strategy.precedence },
        )

    private val LocatorStrategy.precedence: Int
        get() = when (this) {
            LocatorStrategy.ID -> 0
            LocatorStrategy.UI_AUTOMATOR -> 1
            LocatorStrategy.ACCESSIBILITY_ID -> 2
            LocatorStrategy.XPATH -> 3
        }
}
