package com.example.locatorexplorer.ui

import com.example.locatorexplorer.ui.editor.CodeEditorTextFacade
import javafx.beans.property.StringProperty
import javafx.event.EventHandler
import javafx.scene.control.TextArea
import javafx.scene.input.KeyEvent

interface TextUndoHost {
    var text: String
    var caretPosition: Int
    val textProperty: StringProperty

    fun addUndoKeyFilter(handler: EventHandler<KeyEvent>)
}

fun TextArea.asTextUndoHost(): TextUndoHost = object : TextUndoHost {
    override var text: String
        get() = this@asTextUndoHost.text
        set(value) {
            this@asTextUndoHost.text = value
        }

    override var caretPosition: Int
        get() = this@asTextUndoHost.caretPosition
        set(value) {
            this@asTextUndoHost.positionCaret(value)
        }

    override val textProperty: StringProperty
        get() = this@asTextUndoHost.textProperty()

    override fun addUndoKeyFilter(handler: EventHandler<KeyEvent>) {
        addEventFilter(KeyEvent.KEY_PRESSED, handler)
    }
}

fun CodeEditorTextFacade.asTextUndoHost(): TextUndoHost = object : TextUndoHost {
    override var text: String
        get() = this@asTextUndoHost.text
        set(value) {
            this@asTextUndoHost.text = value
        }

    override var caretPosition: Int
        get() = this@asTextUndoHost.caretPosition
        set(value) {
            this@asTextUndoHost.positionCaret(value)
        }

    override val textProperty: StringProperty
        get() = this@asTextUndoHost.textProperty()

    override fun addUndoKeyFilter(handler: EventHandler<KeyEvent>) {
        node.addEventFilter(KeyEvent.KEY_PRESSED, handler)
    }
}