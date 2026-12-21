package com.example.locatorexplorer.ui.editor

data class EditorSearchResult(
    val found: Boolean,
    val matchCount: Int = 0,
    val message: String = "",
)

object KotlinEditorSearch {

    fun findNext(editor: KotlinCodeEditorPane, query: String, ignoreCase: Boolean = true): EditorSearchResult {
        if (query.isEmpty()) {
            return EditorSearchResult(false, message = "Enter text to find")
        }
        val text = editor.text
        val anchor = editor.selection.end.coerceIn(0, text.length)
        var index = text.indexOf(query, anchor, ignoreCase = ignoreCase)
        if (index < 0) {
            index = text.indexOf(query, 0, ignoreCase = ignoreCase)
        }
        if (index < 0) {
            return EditorSearchResult(false, message = "No match for “$query”")
        }
        editor.selectRange(index, index + query.length)
        editor.requestEditorFollowCaret()
        return EditorSearchResult(true, message = "Match at ${index + 1}")
    }

    fun replaceSelection(editor: KotlinCodeEditorPane, find: String, replacement: String, ignoreCase: Boolean = true): EditorSearchResult {
        if (find.isEmpty()) {
            return EditorSearchResult(false, message = "Enter text to find")
        }
        val selected = editor.selectedText
        val matches = selected.equals(find, ignoreCase = ignoreCase)
        if (!matches) {
            val next = findNext(editor, find, ignoreCase)
            return if (next.found) {
                EditorSearchResult(false, message = "Select a match first — jumped to next")
            } else {
                next
            }
        }
        val start = editor.selection.start
        editor.replaceTextRange(start, editor.selection.end, replacement)
        findNext(editor, find, ignoreCase)
        return EditorSearchResult(true, message = "Replaced — ${editor.selection.start + 1}")
    }

    fun replaceAll(
        editor: KotlinCodeEditorPane,
        find: String,
        replacement: String,
        ignoreCase: Boolean = true,
    ): EditorSearchResult {
        if (find.isEmpty()) {
            return EditorSearchResult(false, message = "Enter text to find")
        }
        val text = editor.text
        var count = 0
        var index = 0
        val lowerText = if (ignoreCase) text.lowercase() else text
        val lowerFind = if (ignoreCase) find.lowercase() else find
        while (index <= text.length - find.length) {
            val at = lowerText.indexOf(lowerFind, index)
            if (at < 0) break
            count++
            index = at + find.length
        }
        if (count == 0) {
            return EditorSearchResult(false, message = "No match for “$find”")
        }
        val newText = if (ignoreCase) {
            Regex(Regex.escape(find), RegexOption.IGNORE_CASE).replace(text, replacement)
        } else {
            text.replace(find, replacement)
        }
        editor.replaceFullText(newText)
        return EditorSearchResult(true, count, "Replaced $count occurrence(s)")
    }
}