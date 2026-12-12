package com.crowdmeasure.sdk.internal.measurement.collectors

import kotlinx.coroutines.CancellationException
import okhttp3.Call
import java.io.Closeable

/**
 * Stops the blocking OkHttp call or socket connect currently in flight when the measurement is
 * cancelled. Thread interrupts alone do not wake a thread blocked in a socket read or connect.
 */
internal class BlockingCallCanceller {
    private val lock = Any()
    private var cancelled = false
    private var current: Any? = null

    fun track(call: Call) = track(call as Any)

    fun track(socket: Closeable) = track(socket as Any)

    fun untrack(item: Any) = synchronized(lock) {
        if (current === item) current = null
    }

    fun cancel() {
        val item = synchronized(lock) {
            cancelled = true
            current.also { current = null }
        }
        stop(item)
    }

    /** Throws [CancellationException] once [cancel] was called or the thread was interrupted. */
    fun checkActive() {
        val stopped = synchronized(lock) { cancelled }
        if (stopped || Thread.currentThread().isInterrupted) {
            throw CancellationException("Performance probe cancelled")
        }
    }

    private fun track(item: Any) {
        val stopNow = synchronized(lock) {
            if (!cancelled) current = item
            cancelled
        }
        if (stopNow) stop(item)
    }

    private fun stop(item: Any?) {
        when (item) {
            is Call -> item.cancel()
            is Closeable -> runCatching { item.close() }
        }
    }
}
