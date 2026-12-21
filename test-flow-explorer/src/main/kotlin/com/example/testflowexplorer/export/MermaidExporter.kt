package com.example.testflowexplorer.export

import com.example.testflowexplorer.model.FlowNode
import com.example.testflowexplorer.model.FlowNodeKind

object MermaidExporter {

  fun flowchart(root: FlowNode): String {
    val lines = mutableListOf(
        "flowchart TD",
        "  classDef step fill:#e3f2fd,stroke:#1565c0",
        "  classDef page fill:#f3e5f5,stroke:#6a1b9a",
        "  classDef assert fill:#e8f5e9,stroke:#2e7d32",
        "  classDef action fill:#fff3e0,stroke:#ef6c00",
    )
    var id = 0
    fun nextId(prefix: String) = "${prefix}_${id++}"

    fun walk(node: FlowNode, parentId: String?) {
      val nodeId = nextId(node.kind.name.lowercase())
      val label = node.title.replace("\"", "'").replace("\n", " ")
      lines += "  $nodeId[\"${node.kind.label}: $label\"]"
      when (node.kind) {
        FlowNodeKind.MAIN_STEP, FlowNodeKind.LOG_STEP, FlowNodeKind.LIFECYCLE -> lines += "  class $nodeId step"
        FlowNodeKind.PAGE, FlowNodeKind.METHOD -> lines += "  class $nodeId page"
        FlowNodeKind.ASSERTION, FlowNodeKind.VALIDATION -> lines += "  class $nodeId assert"
        FlowNodeKind.ACTION, FlowNodeKind.WAIT -> lines += "  class $nodeId action"
        else -> {}
      }
      if (parentId != null) lines += "  $parentId --> $nodeId"
      node.children.forEach { walk(it, nodeId) }
    }
    walk(root, null)
    return lines.joinToString("\n")
  }
}
