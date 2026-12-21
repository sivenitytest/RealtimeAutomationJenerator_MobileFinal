package com.example.locatorexplorer.ui.editor

/** Maps buffer offsets across codegen polish passes that mostly preserve structure. */
object KotlinEditorCaretMapper {

    fun mapCaret(before: String, after: String, caret: Int): Int {
        if (before == after) return caret.coerceIn(0, after.length)
        val c = caret.coerceIn(0, before.length)
        var prefix = 0
        val prefixLimit = minOf(c, before.length, after.length)
        while (prefix < prefixLimit && before[prefix] == after[prefix]) {
            prefix++
        }
        if (c <= prefix) return c

        val beforeTail = before.substring(c)
        if (beforeTail.isEmpty()) return after.length

        val tailStartInAfter = after.indexOf(beforeTail, prefix)
        if (tailStartInAfter >= 0) {
            return tailStartInAfter.coerceIn(0, after.length)
        }

        val anchor = before.substring(prefix, c)
        val anchorInAfter = after.indexOf(anchor, prefix)
        if (anchorInAfter >= 0) {
            return (anchorInAfter + anchor.length).coerceIn(0, after.length)
        }

        if (before.isNotEmpty()) {
            return (c.toLong() * after.length / before.length).toInt().coerceIn(0, after.length)
        }
        return after.length
    }
}