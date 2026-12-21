package com.example.locatorexplorer.recording

/**
 * Describes a multi-line / multi-step Kotlin editor selection for refactor.
 */
object KotlinSelectionStructure {

    data class Analysis(
        val lineCount: Int,
        val stepCommentCount: Int,
        val actionStatementCount: Int,
        val blocks: List<String>,
    ) {
        val isMultiBlock: Boolean get() = blocks.size > 1 || stepCommentCount > 1
    }

    fun analyze(selection: String): Analysis {
        val lines = selection.lines()
        val blocks = splitBlocks(selection)
        val steps = Regex("""//\s*Step\s+\d+""", RegexOption.IGNORE_CASE).findAll(selection).count()
        val actions = Regex(
            """(WaitUtils\.|HomePage\(|BookingSearchPage\(|\w+Page\(driver\)|TapUtils\.|Assert\.)""",
        ).findAll(selection).count()
        return Analysis(
            lineCount = lines.size,
            stepCommentCount = steps.toInt(),
            actionStatementCount = actions,
            blocks = blocks,
        )
    }

    /**
     * Split on step markers, or on blank-line gaps between action groups when no markers.
     */
    fun splitBlocks(selection: String): List<String> {
        val trimmed = selection.trimEnd()
        if (trimmed.isBlank()) return emptyList()

        val stepPattern = Regex("""(?m)^(\s*//\s*Step\s+\d+.*)$""")
        val markers = stepPattern.findAll(trimmed).map { it.range.first }.toList()
        if (markers.size > 1) {
            val chunks = mutableListOf<String>()
            for (i in markers.indices) {
                val start = markers[i]
                val end = if (i + 1 < markers.size) markers[i + 1] else trimmed.length
                chunks += trimmed.substring(start, end).trimEnd()
            }
            return chunks.filter { it.isNotBlank() }
        }

        val byParagraph = trimmed.split(Regex("""\n\s*\n+""")).map { it.trim() }.filter { it.isNotBlank() }
        if (byParagraph.size > 1) return byParagraph

        return listOf(trimmed)
    }
}