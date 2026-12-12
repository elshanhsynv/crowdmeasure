package com.crowdmeasure.sdk.internal.measurement.collectors

import androidx.annotation.WorkerThread
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

/**
 * TCP-connect latency: up to [ATTEMPTS] socket connects, each timed until the TCP handshake
 * completes. This is not ICMP ping, and a failed connect is not the same as a lost packet (a lost
 * SYN is retransmitted and shows as a slower sample).
 */
internal object PingCollector {

    private const val ATTEMPTS = 5
    private const val CONNECT_TIMEOUT_MS = 3_000L
    private const val TOTAL_TIMEOUT_MS = 8_000L

    /**
     * Connects to [connectedAddress] (the address the HTTP probes used) when known, else to the
     * first address DNS returns for [url]'s host. Connects that cannot start within
     * [TOTAL_TIMEOUT_MS] are not attempted and do not count as failures. All values are null
     * when no address is known or no connect was attempted.
     */
    @WorkerThread
    fun run(
        okHttp: OkHttpClient,
        url: HttpUrl,
        connectedAddress: InetSocketAddress?,
        canceller: BlockingCallCanceller,
    ): PingResult {
        canceller.checkActive()

        val socketAddress = connectedAddress
            ?.takeIf { !it.isUnresolved }
            ?: resolve(okHttp, url)
            ?: return PingResult.UNAVAILABLE

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TOTAL_TIMEOUT_MS)
        val samples = ArrayList<Long>(ATTEMPTS)
        var attempted = 0
        var failures = 0

        for (i in 0 until ATTEMPTS) {
            canceller.checkActive()
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime())
            if (remainingMs <= 0L) break

            attempted++
            val sample = connectOnce(
                okHttp,
                socketAddress,
                remainingMs.coerceAtMost(CONNECT_TIMEOUT_MS).toInt(),
                canceller,
            )
            if (sample == null) {
                failures++
            } else {
                samples += sample
            }
        }

        if (attempted == 0) return PingResult.UNAVAILABLE
        return PingResult.from(samples, failures, attempted)
    }

    private fun resolve(okHttp: OkHttpClient, url: HttpUrl): InetSocketAddress? = try {
        okHttp.dns.lookup(url.host).firstOrNull()?.let { InetSocketAddress(it, url.port) }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }

    private fun connectOnce(
        okHttp: OkHttpClient,
        socketAddress: InetSocketAddress,
        timeoutMs: Int,
        canceller: BlockingCallCanceller,
    ): Long? {
        return try {
            okHttp.socketFactory.createSocket().use { socket ->
                canceller.track(socket)
                try {
                    val startNs = System.nanoTime()
                    socket.connect(socketAddress, timeoutMs)
                    elapsedMs(startNs) ?: 0L
                } finally {
                    canceller.untrack(socket)
                }
            }
        } catch (_: IOException) {
            canceller.checkActive()
            null
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            canceller.checkActive()
            null
        }
    }
}

internal data class PingResult(
    val avgMs: Long?,
    val minMs: Long?,
    val maxMs: Long?,
    val jitterMs: Long?,
    /** Failed connects out of those attempted; null when none was attempted. */
    val packetLossPct: Double?,
) {
    companion object {
        /** No address to connect to (DNS failed) or no time left: nothing was measured. */
        val UNAVAILABLE = PingResult(null, null, null, null, null)

        fun from(
            samples: List<Long>,
            failures: Int,
            attempts: Int,
        ): PingResult {
            require(attempts > 0) { "attempts must be positive" }
            require(failures in 0..attempts) { "failures must be between 0 and attempts" }

            return PingResult(
                avgMs = samples
                    .takeIf { it.isNotEmpty() }
                    ?.average()
                    ?.roundToLong(),
                minMs = samples.minOrNull(),
                maxMs = samples.maxOrNull(),
                jitterMs = jitter(samples),
                packetLossPct = (failures.toDouble() / attempts.toDouble()) * 100.0,
            )
        }
    }
}
