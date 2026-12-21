package com.example.testflowexplorer.model

import java.nio.file.Path

data class FlowNode(
    val kind: FlowNodeKind,
    val title: String,
    val detail: String = "",
    val sourceFile: Path? = null,
    val sourceLine: Int? = null,
    val locators: List<String> = emptyList(),
    val children: List<FlowNode> = emptyList(),
) {
    fun childCount(): Int = children.size

    fun descendantCount(): Int =
        children.sumOf { 1 + it.descendantCount() }
}

data class TestFlowResult(
    val testClass: String,
    val testMethod: String,
    val testDescription: String,
    val sourceFile: Path,
    val root: FlowNode,
)

data class DiscoveredTest(
    val className: String,
    val methodName: String,
    val description: String,
    val sourceFile: Path,
)
