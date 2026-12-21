package com.example.locatorexplorer.replay

import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

class ReplayCancelledException : CancellationException("Test on device cancelled.")

/**
 * Cooperative cancel for the replay worker thread (FluentWait / scroll loops poll this).
 */
class ReplayCancellation private constructor(
    private val cancelled: AtomicBoolean,
) {
    fun requestCancel() {
        cancelled.set(true)
    }

    fun isCancelled(): Boolean = cancelled.get()

    fun throwIfCancelled() {
        if (cancelled.get()) throw ReplayCancelledException()
    }

    companion object {
        private val active = ThreadLocal<ReplayCancellation?>()

        fun bind(cancellation: ReplayCancellation) {
            active.set(cancellation)
        }

        fun clear(cancellation: ReplayCancellation) {
            if (active.get() === cancellation) active.set(null)
        }

        fun current(): ReplayCancellation? = active.get()

        fun create(): ReplayCancellation = ReplayCancellation(AtomicBoolean(false))
    }
}