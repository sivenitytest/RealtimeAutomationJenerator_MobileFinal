package com.example.locatorexplorer.ui

import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Maps optimizer/Gemini/Cursor progress callbacks to % and ETA (no raw "trying model" text in UI).
 */
class OptimizerRunProgress(
    private val expectedMsPerModel: Long = 90_000L,
    private val defaultModelAttempts: Int = 5,
) {
    private val startedNanos = System.nanoTime()
    private var modelIndex: Int = 0
    private var modelTotal: Int = defaultModelAttempts
    private var modelPhaseStartNanos: Long = System.nanoTime()
    private var aiPhaseStarted = false
    private var postProcessing = false
    private var postPhaseStartNanos: Long = System.nanoTime()
    private var finished = false
    /** Elapsed-time budget for the main LLM call (Cursor cloud can run many minutes). */
    private var llmBudgetMs: Long = expectedMsPerModel * defaultModelAttempts

    fun reset() {
        finished = false
        aiPhaseStarted = false
        postProcessing = false
        modelIndex = 0
        modelTotal = defaultModelAttempts
        llmBudgetMs = expectedMsPerModel * defaultModelAttempts
        modelPhaseStartNanos = System.nanoTime()
        postPhaseStartNanos = System.nanoTime()
    }

    fun onBackendMessage(raw: String) {
        if (finished) return
        val trimmed = raw.trim()
        if (trimmed.contains("Gemini (standard)", ignoreCase = true)) {
            beginAiPhase(modelTotal = defaultModelAttempts, modelIndex = 1)
        }
        MODEL_ATTEMPT.matcher(trimmed).let { m ->
            if (m.find()) {
                val idx = m.group(1).toIntOrNull()?.coerceAtLeast(1) ?: modelIndex
                val total = m.group(2).toIntOrNull()?.coerceAtLeast(1) ?: modelTotal
                beginAiPhase(modelTotal = total, modelIndex = idx)
            }
        }
        if (trimmed.contains("Gemini (fast)", ignoreCase = true)) {
            beginAiPhase(modelTotal = 3, modelIndex = 1)
        }
        if (trimmed.contains("Contract optimizer:", ignoreCase = true)) {
            beginAiPhase(modelTotal = 3, modelIndex = when {
                trimmed.contains("lifting", ignoreCase = true) -> 3
                trimmed.contains("data-driven", ignoreCase = true) -> 2
                else -> 1
            })
        }
        if (trimmed.contains("Cursor Optimizer", ignoreCase = true) ||
            trimmed.contains("Cloud agent", ignoreCase = true) ||
            trimmed.contains("Local Cursor", ignoreCase = true)
        ) {
            // Cloud agents may run up to ~15 minutes — advance progress slowly over that window.
            beginAiPhase(modelTotal = 1, modelIndex = 1, budgetMs = TimeUnit.MINUTES.toMillis(12))
        }
        if (trimmed.contains("Optimizer pages", ignoreCase = true)) {
            CHUNK.matcher(trimmed).let { m ->
                if (m.find()) {
                    val i = m.group(1).toIntOrNull() ?: 1
                    val n = m.group(2).toIntOrNull() ?: 1
                    beginAiPhase(modelTotal = n.coerceAtLeast(1), modelIndex = i.coerceAtLeast(1))
                }
            }
        }
        if (trimmed.contains("LLM optimizer:", ignoreCase = true)) {
            if (trimmed.contains("post-processing", ignoreCase = true) ||
                trimmed.contains("assembling", ignoreCase = true) ||
                trimmed.contains("syncing", ignoreCase = true)
            ) {
                markPostProcessing()
            } else if (!postProcessing) {
                beginAiPhase(modelTotal = modelTotal.coerceAtLeast(1), modelIndex = modelIndex.coerceAtLeast(1))
            }
        }
    }

    private fun beginAiPhase(modelTotal: Int, modelIndex: Int, budgetMs: Long? = null) {
        aiPhaseStarted = true
        postProcessing = false
        this.modelTotal = modelTotal.coerceAtLeast(1)
        this.modelIndex = modelIndex.coerceIn(1, this.modelTotal)
        llmBudgetMs = budgetMs ?: (expectedMsPerModel * this.modelTotal)
        modelPhaseStartNanos = System.nanoTime()
    }

    fun markPostProcessing() {
        if (!finished) {
            aiPhaseStarted = true
            postProcessing = true
            postPhaseStartNanos = System.nanoTime()
            modelIndex = modelTotal
        }
    }

    fun markComplete() {
        finished = true
    }

    fun fraction(): Double {
        if (finished) return 1.0
        if (!aiPhaseStarted) return 0.06
        if (postProcessing) {
            val postElapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - postPhaseStartNanos)
            val postFrac = (postElapsed.toDouble() / 45_000.0).coerceIn(0.0, 1.0)
            return (0.82 + postFrac * 0.16).coerceIn(0.06, 0.98)
        }
        val n = modelTotal.coerceAtLeast(1)
        val i = modelIndex.coerceIn(1, n)
        val slice = 0.74 / n
        val base = 0.08 + (i - 1) * slice
        val elapsedInModel = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - modelPhaseStartNanos)
        val budget = llmBudgetMs.coerceAtLeast(expectedMsPerModel)
        val within = (elapsedInModel.toDouble() / budget).coerceIn(0.0, 1.0) * slice
        return (base + within).coerceIn(0.06, 0.80)
    }

    fun percentText(): String = "${(fraction() * 100).toInt()}%"

    fun etaText(): String {
        if (finished) return ""
        if (!aiPhaseStarted) return "Estimated time: calculating…"
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)
        val frac = fraction().coerceAtLeast(0.1)
        val totalEstimateMs = (elapsedMs / frac).toLong()
        val remainingMs = (totalEstimateMs - elapsedMs).coerceAtLeast(0L)
        return "Estimated time remaining: ${formatDuration(remainingMs)}"
    }

    private fun formatDuration(ms: Long): String {
        val sec = (ms / 1000).coerceAtLeast(1)
        return when {
            sec < 90 -> "${sec}s"
            sec < 3600 -> "${sec / 60}m ${sec % 60}s"
            else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
        }
    }

    companion object {
        private val MODEL_ATTEMPT = Pattern.compile(
            """Gemini:\s*trying\s+.+?\s+\((\d+)/(\d+)\)""",
            Pattern.CASE_INSENSITIVE,
        )
        private val CHUNK = Pattern.compile(
            """Optimizer pages\s+(\d+)/(\d+)""",
            Pattern.CASE_INSENSITIVE,
        )
    }
}