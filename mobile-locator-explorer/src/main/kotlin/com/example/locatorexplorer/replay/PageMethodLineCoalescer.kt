package com.example.locatorexplorer.replay

/**
 * Merges multi-line page-method patterns into single lines the step replayer understands.
 */
internal object PageMethodLineCoalescer {

    /** Suffix on a synthetic [WaitUtils.optionalVisible] line meaning “tap center if found”. */
    const val OPTIONAL_TAP_AT_CENTER_MARKER = "__replay_tap_at_center__"

    private val optionalVisibleTapAtCenter = Regex(
        """WaitUtils\.optionalVisible\(\s*driver\s*,\s*(.+?)\s*\)\s*\?\.\s*let\s*\{\s*(\w+)\s*->\s*TapUtils\.tapAtCenter\(\s*driver\s*,\s*\2\s*\)\s*\}""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.MULTILINE),
    )

    fun coalesce(expandedBody: String): String =
        optionalVisibleTapAtCenter.replace(expandedBody) { match ->
            val args = match.groupValues[1].trim()
            "WaitUtils.optionalVisible(driver, $args) $OPTIONAL_TAP_AT_CENTER_MARKER"
        }
}