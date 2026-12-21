package com.example.locatorexplorer.debug

import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/** Cooperative cancel for Project/Debug agent connect + chat requests. */
class AgentOperationHandle {
    private val cancelled = AtomicBoolean(false)

    fun reset() {
        cancelled.set(false)
    }

    fun cancel() {
        cancelled.set(true)
    }

    fun isCancelled(): Boolean = cancelled.get()

    fun throwIfCancelled() {
        if (cancelled.get()) throw CancellationException("Cancelled")
    }
}