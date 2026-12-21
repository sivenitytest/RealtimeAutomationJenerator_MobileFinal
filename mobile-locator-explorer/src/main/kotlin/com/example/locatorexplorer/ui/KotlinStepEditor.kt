package com.example.locatorexplorer.ui

/** How a new recorded step should update the session list and Kotlin editor. */
sealed class StepMutationPlan {
    data object Append : StepMutationPlan()
    data class InsertAfter(val stepIndex: Int) : StepMutationPlan()
    data class Replace(val stepIndex: Int) : StepMutationPlan()
}

data class StepEditorApplyResult(
    val plan: StepMutationPlan,
    val caretAfter: Int,
)

object KotlinStepEditor {

    private val stepMarker = Regex("""// Step (\d+):""")

    fun stepIndexBefore(text: String, offset: Int): Int? {
        if (offset <= 0) return null
        val head = text.substring(0, offset.coerceAtMost(text.length))
        return stepMarker.findAll(head).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
    }

    fun planMutation(text: String, selectionStart: Int, selectionEnd: Int): StepMutationPlan {
        if (text.isBlank()) return StepMutationPlan.Append
        if (selectionEnd > selectionStart) {
            stepIndexBefore(text, selectionStart)?.let { return StepMutationPlan.Replace(it) }
        }
        val stepAtCaret = stepIndexBefore(text, selectionStart)
        if (stepAtCaret != null && selectionStart > stepMarkerLineStart(text, stepAtCaret)) {
            return StepMutationPlan.InsertAfter(stepAtCaret)
        }
        return StepMutationPlan.Append
    }

    fun caretAfterLastStep(text: String): Int = offsetAfterLastStep(text)

    fun applyStepBlock(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        stepComment: String,
        block: String,
    ): Pair<String, StepEditorApplyResult> {
        val plan = planMutation(text, selectionStart, selectionEnd)
        val chunk = buildStepChunk(stepComment, block)

        val insertAt = when {
            selectionEnd > selectionStart -> selectionStart
            plan is StepMutationPlan.InsertAfter -> offsetAfterStepIndex(text, plan.stepIndex)
            plan is StepMutationPlan.Replace -> selectionStart
            else -> offsetAfterLastStep(text)
        }

        val (newText, caret) = when {
            selectionEnd > selectionStart -> {
                val merged = text.substring(0, selectionStart) + chunk + text.substring(selectionEnd)
                merged to (selectionStart + chunk.length)
            }
            else -> {
                val before = text.substring(0, insertAt)
                val after = text.substring(insertAt)
                val prefix = if (before.isNotEmpty() && !before.endsWith("\n")) "\n" else ""
                val insert = prefix + chunk
                (before + insert + after) to (insertAt + insert.length)
            }
        }
        return newText to StepEditorApplyResult(plan, caret)
    }

    private fun buildStepChunk(stepComment: String, block: String): String = buildString {
        if (stepComment.isNotBlank()) {
            appendLine(stepComment)
        }
        append(block.trimEnd())
        if (!block.endsWith("\n")) appendLine()
    }

    private fun stepMarkerPattern(stepIndex: Int) =
        Regex("""// Step $stepIndex:(?!\d)""")

    private fun stepMarkerLineStart(text: String, stepIndex: Int): Int =
        stepMarkerPattern(stepIndex).find(text)?.range?.first ?: 0

    /** Insert position after the last recorded step block, or before test method closing brace. */
    fun offsetAfterLastStep(text: String): Int {
        val markers = stepMarker.findAll(text).toList()
        if (markers.isEmpty()) return insertPointInEmptyTestBody(text)
        val lastIndex = markers.last().groupValues[1].toInt()
        return offsetAfterStepIndex(text, lastIndex)
    }

    fun offsetAfterStepIndex(text: String, stepIndex: Int): Int {
        val marker = stepMarkerPattern(stepIndex).findAll(text).lastOrNull() ?: return text.length
        val afterMarker = marker.range.last + 1
        val nextMarker = Regex("""// Step (\d+):""").find(text, afterMarker)
        val closeBrace = text.indexOf("\n    }", afterMarker)
        return when {
            nextMarker != null -> nextMarker.range.first
            closeBrace > 0 -> closeBrace
            else -> text.length
        }.coerceIn(0, text.length)
    }

    private fun insertPointInEmptyTestBody(text: String): Int {
        val close = text.indexOf("\n    }")
        return if (close > 0) close else text.length
    }
}