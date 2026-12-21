package com.example.locatorexplorer.ui

import javafx.scene.input.KeyCombination
import javafx.scene.input.KeyEvent

/**
 * Snapshot undo/redo for code editors (JavaFX [TextArea] or [KotlinCodeEditorPane] facade).
 */
class TextAreaUndoSupport(
    private val host: TextUndoHost,
    private val isProgrammatic: () -> Boolean,
    private val maxDepth: Int = 80,
) {
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var applyingHistory = false

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun bind() {
        host.textProperty.addListener { _, oldValue, newValue ->
            if (isProgrammatic() || applyingHistory) return@addListener
            if (oldValue == newValue) return@addListener
            if (undoStack.isEmpty() || undoStack.last() != oldValue) {
                pushUndo(oldValue)
            }
            redoStack.clear()
        }
        val undoCombo = KeyCombination.keyCombination("Shortcut+Z")
        val redoCombo = KeyCombination.keyCombination("Shortcut+Shift+Z")
        val redoAlt = KeyCombination.keyCombination("Shortcut+Y")
        val macUndo = KeyCombination.keyCombination("Meta+Z")
        val macRedo = KeyCombination.keyCombination("Meta+Shift+Z")
        host.addUndoKeyFilter { event ->
            when {
                redoCombo.match(event) || macRedo.match(event) -> {
                    redo()
                    event.consume()
                }
                redoAlt.match(event) -> {
                    redo()
                    event.consume()
                }
                undoCombo.match(event) || macUndo.match(event) -> {
                    undo()
                    event.consume()
                }
            }
        }
    }

    /** Call before programmatic edits so the user can undo them. */
    fun captureForUndo(snapshot: String = host.text) {
        if (isProgrammatic()) return
        pushUndo(snapshot)
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.addLast(host.text)
        applyText(undoStack.removeLast())
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        pushUndo(host.text)
        applyText(redoStack.removeLast())
    }

    fun resetHistory(initialText: String) {
        undoStack.clear()
        redoStack.clear()
        pushUndo(initialText)
    }

    private fun pushUndo(snapshot: String) {
        if (undoStack.isNotEmpty() && undoStack.last() == snapshot) return
        undoStack.addLast(snapshot)
        while (undoStack.size > maxDepth) undoStack.removeFirst()
    }

    private fun applyText(text: String) {
        applyingHistory = true
        try {
            val caret = host.caretPosition.coerceIn(0, host.text.length)
            host.text = text
            host.caretPosition = caret.coerceAtMost(text.length)
        } finally {
            applyingHistory = false
        }
    }
}