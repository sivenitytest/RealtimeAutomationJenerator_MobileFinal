package com.example.locatorexplorer.ui.editor

import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinSyntaxHighlighterTest {

    @Test
    fun highlightsKeywordAndString() {
        val spans = KotlinSyntaxHighlighter.styleSpans("""fun tap() { val x = "hi" }""")
        assertTrue(spans.any { it.styleClass == DarculaStyles.KEYWORD })
        assertTrue(spans.any { it.styleClass == DarculaStyles.STRING })
    }

    @Test
    fun detectsUnclosedParen() {
        val issues = KotlinSyntaxDiagnostics.analyze("WaitUtils.clickable(driver, foo.click()")
        assertTrue(issues.isNotEmpty())
    }
}