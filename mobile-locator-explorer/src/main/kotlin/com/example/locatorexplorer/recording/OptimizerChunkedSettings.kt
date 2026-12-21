package com.example.locatorexplorer.recording

/**
 * Chunked Flow Optimizer for long recordings.
 *
 * **Easy revert:** set [ENABLED] to `false` to always use the original single-call optimizer.
 */
object OptimizerChunkedSettings {

    /** Master switch — `false` restores legacy behavior for all selections. */
    const val ENABLED: Boolean = false

    /** Use chunked pipeline when step block count exceeds this (legacy path if equal or below). */
    const val BLOCK_THRESHOLD: Int = 14

    /** Step blocks per model call when chunking (pages-only phase). */
    const val BLOCKS_PER_CHUNK: Int = 8

    fun shouldUseChunked(blockCount: Int): Boolean =
        ENABLED && blockCount > BLOCK_THRESHOLD
}