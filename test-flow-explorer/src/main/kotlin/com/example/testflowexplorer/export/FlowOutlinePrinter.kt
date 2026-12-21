package com.example.testflowexplorer.export

import com.example.testflowexplorer.model.FlowNode

object FlowOutlinePrinter {

  fun print(root: FlowNode, indent: String = ""): String = buildString {
    appendLine("$indent[${root.kind.label}] ${root.title}")
    if (root.detail.isNotBlank()) {
      root.detail.lineSequence().forEach { line ->
        appendLine("$indent  ↳ $line")
      }
    }
    if (root.locators.isNotEmpty()) {
      appendLine("$indent  locators: ${root.locators.joinToString()}")
    }
    root.children.forEach { child ->
      append(print(child, "$indent  "))
    }
  }
}
