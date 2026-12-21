package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.UiElement
import javafx.scene.Node
import javafx.scene.control.TableRow
import javafx.scene.control.TableView
import javafx.scene.input.MouseEvent
import kotlin.math.max
import kotlin.math.min

/**
 * Table selection: single-select by default; Shift+click extends a range.
 * Double-click clears multi-select and picks one row only.
 */
class ElementTableSelectionBehavior(
    private val table: TableView<UiElement>,
) {
    private var anchorIndex: Int = -1
    fun install() {
        table.addEventFilter(MouseEvent.MOUSE_PRESSED, ::onMousePressed)
    }

    fun collapseToFocusedRow() {
        val sm = table.selectionModel
        val keep = sm.selectedItem ?: return
        val idx = table.items.indexOf(keep)
        if (idx < 0) {
            sm.clearSelection()
            anchorIndex = -1
            return
        }
        sm.clearSelection()
        sm.select(idx)
        anchorIndex = idx
    }

    fun selectSingle(element: UiElement) {
        val idx = table.items.indexOfFirst { it.nodePath == element.nodePath }
        val sm = table.selectionModel
        sm.clearSelection()
        if (idx >= 0) {
            sm.select(idx)
            anchorIndex = idx
        } else {
            anchorIndex = -1
        }
    }

    private fun onMousePressed(event: MouseEvent) {
        if (event.isPrimaryButtonDown.not()) return
        val row = rowAt(event) ?: return
        val idx = table.items.indexOf(row)
        if (idx < 0) return

        val sm = table.selectionModel

        if (event.clickCount >= 2) {
            sm.clearSelection()
            sm.select(idx)
            anchorIndex = idx
            event.consume()
            return
        }

        if (event.isShiftDown) {
            if (anchorIndex < 0) {
                anchorIndex = sm.selectedIndex.takeIf { it >= 0 } ?: idx
            }
            val from = min(anchorIndex, idx)
            val to = max(anchorIndex, idx)
            sm.clearSelection()
            for (i in from..to) {
                if (i in 0 until table.items.size) sm.select(i)
            }
            event.consume()
            return
        }

        sm.clearSelection()
        sm.select(idx)
        anchorIndex = idx
        event.consume()
    }

    private fun rowAt(event: MouseEvent): UiElement? {
        var node: Node? = event.pickResult?.intersectedNode
        while (node != null) {
            if (node is TableRow<*>) {
                @Suppress("UNCHECKED_CAST")
                val row = node as TableRow<UiElement>
                return row.item
            }
            node = node.parent
        }
        return null
    }
}