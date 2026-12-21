package com.example.locatorexplorer.debug

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Periodic elapsed-time ticks while a debug Send request is in flight. */
class DebugRequestHeartbeat(
    private val onTick: (elapsedSeconds: Long, statusLine: String) -> Unit,
) {
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "debug-heartbeat").apply { isDaemon = true }
    }
    private val startedNanos = System.nanoTime()
    @Volatile
    var statusLine: String = "Working…"
    private var future: ScheduledFuture<*>? = null

    fun start() {
        future = scheduler.scheduleAtFixedRate(
            {
                val elapsed = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startedNanos)
                onTick(elapsed, statusLine)
            },
            2,
            3,
            TimeUnit.SECONDS,
        )
    }

    fun stop() {
        future?.cancel(false)
        scheduler.shutdownNow()
    }
}