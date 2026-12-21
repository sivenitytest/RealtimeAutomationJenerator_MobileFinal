package com.example.locatorexplorer.ui.editor

data class SyntaxStyleSpan(
    val start: Int,
    val end: Int,
    val styleClass: String,
)

object KotlinSyntaxHighlighter {

    private val KEYWORDS = setOf(
        "package", "import", "class", "object", "interface", "fun", "val", "var",
        "if", "else", "when", "for", "while", "do", "return", "try", "catch", "finally",
        "throw", "null", "true", "false", "is", "in", "as", "this", "super", "override",
        "private", "protected", "public", "internal", "open", "abstract", "sealed",
        "data", "enum", "companion", "get", "set", "field", "it", "run", "apply", "let",
        "also", "with", "lazy", "lateinit",
    )

    private val TYPE_HINTS = setOf(
        "String", "Int", "Long", "Boolean", "Double", "Float", "Unit", "Any", "List",
        "Map", "Set", "By", "AndroidDriver", "AppiumBy", "WebElement", "WebDriver",
        "KeyEvent", "AndroidKey", "EmptyMap",
    )

    private val PARAMETER_HINTS = setOf(
        "driver", "testData", "log",
    )

    fun styleSpans(text: String): List<SyntaxStyleSpan> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<SyntaxStyleSpan>()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> i = consumeLineComment(text, i, spans)
                text.startsWith("/*", i) -> i = consumeBlockComment(text, i, spans)
                text[i] == '"' -> i = consumeString(text, i, spans)
                text[i].isLetter() || text[i] == '@' -> i = consumeIdentifier(text, i, spans)
                text[i].isDigit() -> i = consumeNumber(text, i, spans)
                else -> i++
            }
        }
        return mergeAdjacent(spans)
    }

    private fun consumeLineComment(text: String, start: Int, spans: MutableList<SyntaxStyleSpan>): Int {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        spans += SyntaxStyleSpan(start, end, DarculaStyles.COMMENT)
        return end
    }

    private fun consumeBlockComment(text: String, start: Int, spans: MutableList<SyntaxStyleSpan>): Int {
        val end = text.indexOf("*/", start + 2).let { if (it < 0) text.length else it + 2 }
        spans += SyntaxStyleSpan(start, end, DarculaStyles.COMMENT)
        return end
    }

    private fun consumeString(text: String, start: Int, spans: MutableList<SyntaxStyleSpan>): Int {
        var i = start + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> {
                    spans += SyntaxStyleSpan(start, i + 1, DarculaStyles.STRING)
                    return i + 1
                }
                else -> i++
            }
        }
        spans += SyntaxStyleSpan(start, text.length, DarculaStyles.STRING)
        return text.length
    }

    private fun consumeIdentifier(text: String, start: Int, spans: MutableList<SyntaxStyleSpan>): Int {
        val isAnnotation = text[start] == '@'
        var i = start + if (isAnnotation) 1 else 0
        while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
        val word = text.substring(if (isAnnotation) start + 1 else start, i)
        val style = when {
            isAnnotation -> DarculaStyles.ANNOTATION
            word in KEYWORDS -> DarculaStyles.KEYWORD
            isFunctionName(text, start) || isMethodCall(text, start) -> DarculaStyles.FUNCTION
            word in TYPE_HINTS || word.firstOrNull()?.isUpperCase() == true -> DarculaStyles.TYPE
            word in PARAMETER_HINTS -> DarculaStyles.PARAMETER
            else -> DarculaStyles.DEFAULT
        }
        spans += SyntaxStyleSpan(start, i, style)
        return i
    }

    private fun consumeNumber(text: String, start: Int, spans: MutableList<SyntaxStyleSpan>): Int {
        var i = start
        while (i < text.length && (text[i].isDigit() || text[i] == '.' || text[i] == '_')) i++
        spans += SyntaxStyleSpan(start, i, DarculaStyles.NUMBER)
        return i
    }

    private fun isFunctionName(text: String, start: Int): Boolean {
        val before = text.substring(0, start).trimEnd()
        return before.endsWith("fun")
    }

    private fun isMethodCall(text: String, start: Int): Boolean {
        val before = text.substring(0, start).trimEnd()
        return before.endsWith(".")
    }

    private fun mergeAdjacent(spans: List<SyntaxStyleSpan>): List<SyntaxStyleSpan> {
        if (spans.isEmpty()) return spans
        val out = mutableListOf<SyntaxStyleSpan>()
        var current = spans.first()
        for (next in spans.drop(1)) {
            if (next.styleClass == current.styleClass && next.start <= current.end) {
                current = current.copy(end = maxOf(current.end, next.end))
            } else {
                out += current
                current = next
            }
        }
        out += current
        return out
    }
}

object DarculaStyles {
    const val DEFAULT = "syntax-default"
    const val KEYWORD = "syntax-keyword"
    const val STRING = "syntax-string"
    const val COMMENT = "syntax-comment"
    const val ANNOTATION = "syntax-annotation"
    const val NUMBER = "syntax-number"
    const val TYPE = "syntax-type"
    const val FUNCTION = "syntax-function"
    const val PARAMETER = "syntax-parameter"
    const val ERROR = "syntax-error"

    val defaultFillStyle: String = "-fx-fill: #d4d4d4;"

    fun inlineCss(styleClass: String): String = when (styleClass) {
        KEYWORD -> "-fx-fill: #cf8e6d;"
        STRING -> "-fx-fill: #6aab73;"
        COMMENT -> "-fx-fill: #7a7e85;"
        ANNOTATION -> "-fx-fill: #bbb529;"
        NUMBER -> "-fx-fill: #2aacb8;"
        TYPE -> "-fx-fill: #4ec9b0;"
        FUNCTION -> "-fx-fill: #56a8f5;"
        PARAMETER -> "-fx-fill: #c77dbb;"
        ERROR -> "-fx-fill: #ff6b68; -rtfx-underline: true; -rtfx-underline-color: #bc3f3c;"
        else -> defaultFillStyle
    }
}