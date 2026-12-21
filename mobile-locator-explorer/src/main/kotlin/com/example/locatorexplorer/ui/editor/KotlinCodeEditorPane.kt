package com.example.locatorexplorer.ui.editor

import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import javafx.beans.property.StringProperty
import javafx.scene.Node
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.util.Duration
import org.fxmisc.flowless.VirtualizedScrollPane
import org.fxmisc.richtext.InlineCssTextArea
import org.fxmisc.richtext.LineNumberFactory
import org.fxmisc.richtext.model.StyleSpans
import org.fxmisc.richtext.model.StyleSpansBuilder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Darcula-style Kotlin editor with syntax highlighting and lightweight diagnostics.
 * Uses [InlineCssTextArea] so token colors are applied as inline `-fx-fill` (reliable vs style-class CSS).
 */
class KotlinCodeEditorPane : VBox(2.0) {

    private val codeArea = InlineCssTextArea().apply {
        isWrapText = false
        styleClass.addAll("styled-text-area", "kotlin-code-editor")
    }

    private val scrollPane = VirtualizedScrollPane(codeArea).apply {
        styleClass.add("kotlin-code-editor-root")
    }

    /** JavaFX property for undo/listeners — RichTextFX text is not a [StringProperty]. */
    private val javafxText = SimpleStringProperty("")

    private val applyingProgrammatic = AtomicBoolean(false)
    private val highlightPause = javafx.animation.PauseTransition(Duration.millis(220.0)).apply {
        setOnFinished { runHighlightPass() }
    }

    private var lastDiagnostics: List<SyntaxDiagnostic> = emptyList()

    /** After programmatic full-buffer replace, move viewport to this offset once highlighting finishes. */
    private var followCaretAfterHighlight: Int? = null

    var onHighlightFinished: (() -> Unit)? = null

    init {
        loadEditorStylesheets()
        styleClass.add("kotlin-code-editor-root")
        codeArea.paragraphGraphicFactory = LineNumberFactory.get(codeArea)
        children.add(scrollPane)
        VBox.setVgrow(scrollPane, Priority.ALWAYS)
        minHeight = 120.0

        codeArea.textProperty().addListener { _, _, newText ->
            if (javafxText.get() != newText) {
                javafxText.set(newText)
            }
            if (!applyingProgrammatic.get()) {
                highlightPause.stop()
                highlightPause.playFromStart()
            }
        }
        disabledProperty().addListener { _, _, disabled ->
            codeArea.isDisable = disabled
            scrollPane.isDisable = disabled
        }
        sceneProperty().addListener { _, _, scene ->
            if (scene != null) {
                Platform.runLater { runHighlightPass() }
            }
        }
    }

    private fun loadEditorStylesheets() {
        val urls = listOfNotNull(
            InlineCssTextArea::class.java.getResource("styled-text-area.css")?.toExternalForm(),
            javaClass.getResource("/editor/darcula-code-editor.css")?.toExternalForm(),
        )
        for (url in urls) {
            stylesheets.add(url)
            codeArea.stylesheets.add(url)
            scrollPane.stylesheets.add(url)
        }
    }

    var text: String
        get() = codeArea.text
        set(value) = setTextInternal(value, preserveCaret = false)

    fun textProperty(): StringProperty = javafxText

    val selectedText: String
        get() = codeArea.selectedText

    val selection: TextSelectionRange
        get() = TextSelectionRange(codeArea.selection.start, codeArea.selection.end)

    var caretPosition: Int
        get() = codeArea.caretPosition
        set(value) = codeArea.moveTo(value.coerceIn(0, codeArea.length))

    fun positionCaret(pos: Int) {
        codeArea.moveTo(pos.coerceIn(0, codeArea.length))
    }

    fun selectRange(start: Int, end: Int) {
        val len = codeArea.length
        val s = start.coerceIn(0, len)
        val e = end.coerceIn(0, len)
        codeArea.selectRange(s, e)
    }

    fun requestEditorFollowCaret() {
        codeArea.requestFollowCaret()
    }

    fun replaceTextRange(start: Int, end: Int, replacement: String) {
        val len = codeArea.length
        val s = start.coerceIn(0, len)
        val e = end.coerceIn(0, len)
        applyingProgrammatic.set(true)
        try {
            codeArea.replaceText(s, e, replacement)
            if (javafxText.get() != codeArea.text) {
                javafxText.set(codeArea.text)
            }
        } finally {
            applyingProgrammatic.set(false)
        }
        Platform.runLater { runHighlightPass() }
    }

    fun replaceFullText(newText: String) {
        setTextInternal(newText, preserveCaret = false)
    }

    var isEditable: Boolean
        get() = codeArea.isEditable
        set(value) {
            codeArea.isEditable = value
        }

    fun setTextProgrammatic(text: String, caret: Int? = null) {
        setTextInternal(text, preserveCaret = true)
        caret?.let { positionCaret(it) }
    }

    /**
     * Replace entire buffer, set caret/selection, then scroll so the caret is visible after syntax highlight.
     */
    fun setTextAndRevealCaret(
        text: String,
        caret: Int,
        selectionStart: Int? = null,
        selectionEnd: Int? = null,
    ) {
        applyingProgrammatic.set(true)
        try {
            if (codeArea.text != text) {
                codeArea.replaceText(0, codeArea.length, text)
            }
            val len = codeArea.length
            val c = caret.coerceIn(0, len)
            if (selectionStart != null && selectionEnd != null) {
                val s = selectionStart.coerceIn(0, len)
                val e = selectionEnd.coerceIn(0, len)
                codeArea.selectRange(s, e)
                followCaretAfterHighlight = e.coerceAtLeast(s)
            } else {
                positionCaret(c)
                followCaretAfterHighlight = c
            }
            if (javafxText.get() != text) {
                javafxText.set(text)
            }
        } finally {
            applyingProgrammatic.set(false)
        }
        Platform.runLater { runHighlightPass() }
    }

    fun syntaxStatusLine(): String {
        if (lastDiagnostics.isEmpty()) return ""
        val first = lastDiagnostics.first()
        val more = if (lastDiagnostics.size > 1) " (+${lastDiagnostics.size - 1})" else ""
        return "Syntax: line ${first.line} — ${first.message}$more"
    }

    private fun setTextInternal(value: String, preserveCaret: Boolean) {
        applyingProgrammatic.set(true)
        try {
            val caret = if (preserveCaret) codeArea.caretPosition else value.length
            if (codeArea.text != value) {
                codeArea.replaceText(0, codeArea.length, value)
            }
            positionCaret(caret.coerceIn(0, codeArea.length))
            if (javafxText.get() != value) {
                javafxText.set(value)
            }
        } finally {
            applyingProgrammatic.set(false)
        }
        Platform.runLater { runHighlightPass() }
    }

    private fun runHighlightPass() {
        val text = codeArea.text
        val length = text.length
        if (length == 0) {
            lastDiagnostics = emptyList()
            return
        }
        lastDiagnostics = KotlinSyntaxDiagnostics.analyze(text)
        val spans = buildDocumentStyleSpans(text, length)
        codeArea.setStyleSpans(0, spans)
        onHighlightFinished?.invoke()
        val revealAt = followCaretAfterHighlight
        if (revealAt != null) {
            followCaretAfterHighlight = null
            val pos = revealAt.coerceIn(0, codeArea.length)
            Platform.runLater {
                positionCaret(pos)
                requestEditorFollowCaret()
            }
        }
    }

    private fun buildDocumentStyleSpans(
        text: String,
        length: Int,
    ): StyleSpans<String> {
        val styleAt = Array(length) { DarculaStyles.inlineCss(DarculaStyles.DEFAULT) }
        for (span in KotlinSyntaxHighlighter.styleSpans(text)) {
            val css = DarculaStyles.inlineCss(span.styleClass)
            val end = span.end.coerceAtMost(length)
            for (i in span.start.coerceAtLeast(0) until end) {
                styleAt[i] = css
            }
        }
        for (d in lastDiagnostics) {
            val err = DarculaStyles.inlineCss(DarculaStyles.ERROR)
            val end = d.end.coerceAtMost(length).coerceAtLeast(d.start + 1)
            for (i in d.start.coerceAtLeast(0) until end) {
                styleAt[i] = err
            }
        }
        val builder = StyleSpansBuilder<String>()
        var index = 0
        while (index < length) {
            val css = styleAt[index]
            var runEnd = index + 1
            while (runEnd < length && styleAt[runEnd] == css) {
                runEnd++
            }
            builder.add(css, runEnd - index)
            index = runEnd
        }
        return builder.create()
    }
}

data class TextSelectionRange(val start: Int, val end: Int)

/**
 * TextArea-shaped API for existing call sites (selection, caret, disable).
 */
class CodeEditorTextFacade(
    private val editor: KotlinCodeEditorPane,
) {
    var text: String
        get() = editor.text
        set(value) {
            editor.text = value
        }

    fun textProperty(): StringProperty = editor.textProperty()

    val selectedText: String get() = editor.selectedText

    val selection: TextSelectionRange get() = editor.selection

    val caretPosition: Int get() = editor.caretPosition

    fun positionCaret(pos: Int) = editor.positionCaret(pos)

    fun selectRange(start: Int, end: Int) = editor.selectRange(start, end)

    var isDisable: Boolean
        get() = editor.isDisabled
        set(value) {
            editor.isDisable = value
        }

    var isEditable: Boolean
        get() = editor.isEditable
        set(value) {
            editor.isEditable = value
        }

    val node: Node get() = editor
}