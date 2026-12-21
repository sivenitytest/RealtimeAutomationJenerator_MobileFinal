package com.example.locatorexplorer.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class KotlinEditorCaretMapperTest {

    @Test
    fun unchangedTextKeepsCaret() {
        val s = "abc// Step 1:\nrun { }\n"
        assertEquals(12, KotlinEditorCaretMapper.mapCaret(s, s, 12))
    }

    @Test
    fun mapsEofCaretToEofAfterPolish() {
        val before = "package com.example.myapplication.automation\nfun test() {}"
        val after = "package com.acme.automation\nfun test() {}"
        assertEquals(after.length, KotlinEditorCaretMapper.mapCaret(before, after, before.length))
    }

    @Test
    fun mapsCaretInsideInsertedBlockViaPrefixAndTail() {
        val before = "head\n// Step 1:\nold\n"
        val after = "head\n// Step 1:\nnew line\n"
        val caret = before.length
        assertEquals(after.length, KotlinEditorCaretMapper.mapCaret(before, after, caret))
    }
}