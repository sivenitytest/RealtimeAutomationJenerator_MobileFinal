package com.example.testflowexplorer.ui

import com.example.testflowexplorer.model.FlowNode
import com.example.testflowexplorer.model.FlowNodeKind
import javafx.scene.control.TreeItem
import javafx.scene.control.TreeView
import javafx.scene.paint.Color

class FlowTreePane : TreeView<FlowNode>() {

  var onNodeSelected: ((FlowNode) -> Unit)? = null

  init {
    isShowRoot = true
    setCellFactory {
      object : javafx.scene.control.TreeCell<FlowNode>() {
        override fun updateItem(item: FlowNode?, empty: Boolean) {
          super.updateItem(item, empty)
          if (empty || item == null) {
            text = null
            graphic = null
            return
          }
          val count = if (item.children.isNotEmpty()) " (${item.children.size})" else ""
          text = "${item.kind.label}: ${item.title}$count"
          textFill = colorFor(item.kind)
        }
      }
    }
    selectionModel.selectedItemProperty().addListener { _, _, selected ->
      selected?.value?.let { onNodeSelected?.invoke(it) }
    }
  }

  fun setFlowRoot(flowRoot: FlowNode) {
    val treeRoot = toTreeItem(flowRoot)
    setRoot(treeRoot)
    expandToDepth(treeRoot, 2)
    selectionModel.select(treeRoot)
  }

  private fun toTreeItem(node: FlowNode): TreeItem<FlowNode> {
    val item = TreeItem(node)
    node.children.forEach { item.children += toTreeItem(it) }
    item.isExpanded = node.kind == FlowNodeKind.TEST || node.kind == FlowNodeKind.MAIN_STEP
    return item
  }

  private fun expandToDepth(item: TreeItem<FlowNode>, depth: Int) {
    if (depth <= 0) return
    item.isExpanded = true
    item.children.forEach { expandToDepth(it, depth - 1) }
  }

  private fun colorFor(kind: FlowNodeKind): Color = when (kind) {
    FlowNodeKind.TEST -> Color.web("#0d47a1")
    FlowNodeKind.LIFECYCLE -> Color.web("#455a64")
    FlowNodeKind.MAIN_STEP -> Color.web("#1565c0")
    FlowNodeKind.PAGE -> Color.web("#6a1b9a")
    FlowNodeKind.METHOD -> Color.web("#4a148c")
    FlowNodeKind.LOG_STEP -> Color.web("#0277bd")
    FlowNodeKind.WAIT -> Color.web("#e65100")
    FlowNodeKind.ACTION -> Color.web("#ef6c00")
    FlowNodeKind.ASSERTION, FlowNodeKind.VALIDATION -> Color.web("#2e7d32")
    FlowNodeKind.DATA -> Color.web("#5d4037")
    FlowNodeKind.NESTED -> Color.web("#546e7a")
    FlowNodeKind.NOTE -> Color.web("#757575")
  }
}
