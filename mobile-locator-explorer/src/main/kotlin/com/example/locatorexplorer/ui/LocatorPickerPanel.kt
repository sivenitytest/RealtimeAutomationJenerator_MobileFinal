package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.UiElement
import javafx.geometry.Insets
import javafx.scene.control.CheckBox
import javafx.scene.control.Label
import javafx.scene.control.ScrollPane
import javafx.scene.control.TitledPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox

/**
 * Per-element locator checkboxes. None selected → caller uses [UiElement.bestLocator].
 * One or more selected → ordered list for primary + fallbacks.
 */
class LocatorPickerPanel : VBox(0.0) {

    private val hintLabel = Label("Check locators to use for actions (none = best auto-selected)").apply {
        style = "-fx-text-fill: #555; -fx-font-size: 10px;"
        isWrapText = true
    }

    private val optionsBox = VBox(4.0)

    private val scroll = ScrollPane(optionsBox).apply {
        isFitToWidth = true
        prefViewportHeight = 88.0
        maxHeight = 120.0
        style = "-fx-background-color: transparent;"
    }

    private val titled = TitledPane("Locators", VBox(4.0, hintLabel, scroll)).apply {
        isExpanded = true
        isCollapsible = true
    }

    private val bindings = mutableListOf<LocatorCheckBinding>()
    private var boundNodePath: String? = null

    init {
        padding = Insets(0.0)
        children.add(titled)
        VBox.setVgrow(titled, Priority.NEVER)
        isManaged = false
        isVisible = false
    }

    fun bindElement(element: UiElement?) {
        bindings.clear()
        optionsBox.children.clear()
        boundNodePath = element?.nodePath

        if (element == null || element.suggestedLocators.isEmpty()) {
            isVisible = false
            isManaged = false
            return
        }

        isVisible = true
        isManaged = true

        val sorted = element.suggestedLocators.sortedWith(
            compareBy<LocatorCandidate> { it.rank }.thenByDescending { it.unique },
        )
        val remembered = LocatorSelectionMemory.selectedKeys(element.nodePath)

        sorted.forEach { candidate ->
            val snippet = LocatorSelectionMemory.snippetKey(candidate)
            val strategyLine = buildString {
                append(candidate.strategy.name)
                if (!candidate.unique) append(" · not unique")
            }
            val cb = CheckBox().apply {
                isSelected = snippet in remembered
                setOnAction { persistSelection(element.nodePath) }
            }
            val strategyLabel = Label(strategyLine).apply {
                style = "-fx-text-fill: #555; -fx-font-size: 10px; -fx-font-family: sans-serif;"
            }
            val snippetLabel = Label(snippet).apply {
                isWrapText = true
                style =
                    "-fx-text-fill: navy; -fx-font-size: 10px; -fx-font-family: monospace; -fx-font-weight: normal;"
            }
            val textColumn = VBox(2.0, strategyLabel, snippetLabel)
            HBox.setHgrow(textColumn, Priority.ALWAYS)
            val row = HBox(6.0, cb, textColumn)
            bindings += LocatorCheckBinding(cb, candidate)
            optionsBox.children.add(row)
        }
    }

    /** Checked locators in UI order; empty if none checked (use auto best). */
    fun selectedCandidates(): List<LocatorCandidate> =
        bindings.filter { it.checkBox.isSelected }.map { it.candidate }

    private fun persistSelection(nodePath: String) {
        val keys = bindings
            .filter { it.checkBox.isSelected }
            .map { LocatorSelectionMemory.snippetKey(it.candidate) }
            .toCollection(LinkedHashSet())
        LocatorSelectionMemory.update(nodePath, keys)
    }

    private data class LocatorCheckBinding(
        val checkBox: CheckBox,
        val candidate: LocatorCandidate,
    )
}

/** Remembers checkbox state per element across Capture and Actions tabs. */
object LocatorSelectionMemory {
    private val selectedSnippetsByNode = mutableMapOf<String, LinkedHashSet<String>>()

    fun selectedKeys(nodePath: String): Set<String> =
        selectedSnippetsByNode[nodePath].orEmpty()

    fun update(nodePath: String, snippetKeys: Set<String>) {
        if (snippetKeys.isEmpty()) {
            selectedSnippetsByNode.remove(nodePath)
        } else {
            selectedSnippetsByNode[nodePath] = LinkedHashSet(snippetKeys)
        }
    }

    fun snippetKey(candidate: LocatorCandidate): String =
        candidate.snippet.substringBefore(" //").trim()
}