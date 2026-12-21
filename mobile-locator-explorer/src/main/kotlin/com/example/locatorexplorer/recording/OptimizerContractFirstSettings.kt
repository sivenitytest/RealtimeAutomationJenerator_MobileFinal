package com.example.locatorexplorer.recording

/**
 * Deterministic contract-first Flow Optimizer (pages + test from recording blocks).
 *
 * **Revert:** set [ENABLED] to `false` to use the legacy model / chunked optimizer again.
 */
object OptimizerContractFirstSettings {

    /** When true, [OptimizerContractPipeline] builds PAGE_FILEs and test without model hallucination. */
    const val ENABLED: Boolean = true

    /** Ignore step blocks that live inside `/* … */` block comments. */
    const val STRIP_BLOCK_COMMENTS: Boolean = true

    /** Fail soft: emit warnings instead of dropping duplicate-body methods. */
    const val WARN_ON_DUPLICATE_METHOD_BODIES: Boolean = true
}