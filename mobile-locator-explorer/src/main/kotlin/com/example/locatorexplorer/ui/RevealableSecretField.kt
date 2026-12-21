package com.example.locatorexplorer.ui

import javafx.beans.property.SimpleStringProperty
import javafx.beans.property.StringProperty
import javafx.geometry.Pos
import javafx.scene.control.PasswordField
import javafx.scene.control.TextField
import javafx.scene.control.ToggleButton
import javafx.scene.control.Tooltip
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.StackPane

/**
 * Text input that defaults to masked ([PasswordField]) with a control to reveal the value.
 */
class RevealableSecretField(initialText: String = "") : HBox(4.0) {

    private val backing = SimpleStringProperty(initialText)
    private val maskedField = PasswordField()
    private val plainField = TextField()
    private val inputStack = StackPane(maskedField).apply {
        StackPane.setAlignment(maskedField, Pos.CENTER_LEFT)
    }

    val revealToggle = ToggleButton("👁").apply {
        tooltip = Tooltip("Show key")
        minWidth = 32.0
        maxWidth = 32.0
    }

    init {
        alignment = Pos.CENTER_LEFT
        maskedField.prefWidth = 400.0
        plainField.prefWidth = 400.0
        maskedField.maxWidth = Double.MAX_VALUE
        plainField.maxWidth = Double.MAX_VALUE
        HBox.setHgrow(inputStack, Priority.ALWAYS)
        inputStack.maxWidth = Double.MAX_VALUE

        maskedField.text = initialText
        plainField.text = initialText

        maskedField.textProperty().addListener { _, _, v -> if (!revealToggle.isSelected) backing.set(v) }
        plainField.textProperty().addListener { _, _, v -> if (revealToggle.isSelected) backing.set(v) }

        revealToggle.selectedProperty().addListener { _, _, revealed ->
            if (revealed) {
                plainField.text = maskedField.text
                backing.set(plainField.text)
                inputStack.children.setAll(plainField)
                revealToggle.tooltip = Tooltip("Hide key")
                plainField.requestFocus()
                plainField.end()
            } else {
                maskedField.text = plainField.text
                backing.set(maskedField.text)
                inputStack.children.setAll(maskedField)
                revealToggle.tooltip = Tooltip("Show key")
            }
        }

        children.addAll(inputStack, revealToggle)
    }

    var text: String
        get() = if (revealToggle.isSelected) plainField.text else maskedField.text
        set(value) {
            maskedField.text = value
            plainField.text = value
            backing.set(value)
        }

    fun textProperty(): StringProperty = backing

    var promptText: String
        get() = maskedField.promptText
        set(value) {
            maskedField.promptText = value
            plainField.promptText = value
        }
}