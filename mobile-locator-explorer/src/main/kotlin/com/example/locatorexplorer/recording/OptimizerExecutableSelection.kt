package com.example.locatorexplorer.recording

/**
 * Normalizes optimizer selection to executable Kotlin (optional block-comment strip).
 */
object OptimizerExecutableSelection {

    private val blockComment = Regex("""/\*[\s\S]*?\*/""")

    fun normalize(selection: String, stripBlockComments: Boolean = OptimizerContractFirstSettings.STRIP_BLOCK_COMMENTS): String {
        if (!stripBlockComments) return selection.trim()
        var text = selection
        var prev: String
        do {
            prev = text
            text = blockComment.replace(text, "")
        } while (text != prev)
        return text.trim()
    }

    fun splitExecutableBlocks(selection: String): List<String> {
        val normalized = normalize(selection)
        return KotlinSelectionStructure.splitBlocks(normalized).filter { block ->
            block.lineSequence().any { line ->
                val t = line.trim()
                t.isNotBlank() && !t.startsWith("//") || t.startsWith("// Step")
            }
        }
    }

    fun stepNumber(block: String): Int? =
        Regex("""//\s*Step\s+(\d+)""", RegexOption.IGNORE_CASE)
            .find(block)?.groupValues?.get(1)?.toIntOrNull()
}