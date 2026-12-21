package com.example.locatorexplorer.recording

/**
 * Splits optimizer selection on `// Pagestart: …` / `// Pageend` markers.
 */
object OptimizerPageRegionParser {

    sealed interface Segment {
        data class Plain(val text: String) : Segment
        data class Marked(val label: String, val text: String) : Segment
    }

    private val pageStart = Regex("""(?im)^\s*//\s*Page\s*start\s*:\s*(.+?)\s*$""")
    private val pageEnd = Regex("""(?im)^\s*//\s*Page\s*end\s*$""")

    /** Returns `null` when no page markers → caller uses legacy optimizer. */
    fun parse(selection: String): List<Segment>? {
        val normalized = selection.replace("\r\n", "\n")
        if (!pageStart.containsMatchIn(normalized)) return null

        val segments = mutableListOf<Segment>()
        var cursor = 0
        val starts = pageStart.findAll(normalized).toList()
        for (startMatch in starts) {
            val startLineBegin = normalized.lastIndexOf('\n', startMatch.range.first).let {
                if (it < 0) 0 else it + 1
            }
            if (startLineBegin > cursor) {
                val plain = normalized.substring(cursor, startLineBegin).trim()
                if (plain.isNotBlank()) segments += Segment.Plain(plain)
            }
            val label = startMatch.groupValues[1].trim()
            val contentStart = startMatch.range.last + 1
            val endMatch = pageEnd.find(normalized, contentStart)
            if (endMatch == null) {
                val tail = normalized.substring(contentStart).trim()
                if (tail.isNotBlank()) segments += Segment.Marked(label, tail)
                cursor = normalized.length
                break
            }
            val content = normalized.substring(contentStart, endMatch.range.first).trim()
            if (content.isNotBlank()) segments += Segment.Marked(label, content)
            cursor = endMatch.range.last + 1
        }
        if (cursor < normalized.length) {
            val tail = normalized.substring(cursor).trim()
            if (tail.isNotBlank()) segments += Segment.Plain(tail)
        }
        return segments.takeIf { it.any { s -> s is Segment.Marked } }
    }
}