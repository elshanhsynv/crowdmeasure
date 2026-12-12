package com.crowdmeasure.sdk.internal.measurement.collectors

import androidx.annotation.WorkerThread
import com.crowdmeasure.sdk.model.PerformanceInfo
import com.crowdmeasure.sdk.model.ProtocolType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.roundToLong

object PerformanceCollector {

    private const val STALL_THRESHOLD_MS = 1_500L
    private const val MAX_SERVER_REGION_LENGTH = 64

    /**
     * Runs [attempts] sequential lightweight HTTPS probes against [endpointUrl], then the
     * TCP-connect samples of [PingCollector] against the address the probes connected to.
     *
     * This collector measures application-level HTTPS responsiveness, not raw ICMP RTT
     * and not raw IP packet loss.
     *
     * The HTTP probes together take at most [timeoutMs]: each call gets what is left of that
     * budget, and probes that cannot start in time count as failed. The TCP-connect samples have
     * their own limit (see [PingCollector]). Cancelling the caller cancels the call or socket in
     * flight instead of waiting for it.
     *
     * A dedicated OkHttp connection pool is used so the first probe is not warmed by
     * previous app requests made through the parent client. Subsequent probes may reuse
     * the connection intentionally.
     *
     * DNS may still be affected by Android/OS resolver cache.
     */
    suspend fun run(
        okHttp: OkHttpClient,
        endpointUrl: String,
        endpointId: String,
        attempts: Int = 8,
        timeoutMs: Long = 10_000,
    ): PerformanceInfo = coroutineScope {
        val parsedUrl = endpointUrl.toHttpUrl().also { url ->
            require(url.scheme == "https") {
                "HTTPS endpoints only. Got: ${url.scheme}"
            }
        }
        val canceller = BlockingCallCanceller()
        val work = async {
            runInterruptible { measure(okHttp, parsedUrl, endpointId, attempts, timeoutMs, canceller) }
        }
        try {
            work.await()
        } catch (e: CancellationException) {
            // Blocking socket reads do not react to thread interrupts; cancel them directly.
            canceller.cancel()
            throw e
        }
    }

    @WorkerThread
    private fun measure(
        okHttp: OkHttpClient,
        parsedUrl: HttpUrl,
        endpointId: String,
        attempts: Int,
        timeoutMs: Long,
        canceller: BlockingCallCanceller,
    ): PerformanceInfo {
        /*
         * This dedicated pool prevents EnvironmentCollector or other app requests
         * from warming this measurement run.
         *
         * The pool is still shared across this run's probes, so probe #1 is the
         * connection setup probe and later probes can measure keep-alive behavior.
         */
        val measurementClient = okHttp.newBuilder()
            .connectionPool(ConnectionPool())
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        val outcomes = mutableListOf<ProbeOutcome>()
        var failures = 0

        repeat(attempts) {
            canceller.checkActive()
            val remainingNs = deadlineNs - System.nanoTime()
            val outcome = if (remainingNs > 0) {
                singleProbe(measurementClient, parsedUrl, remainingNs, canceller)
            } else {
                null
            }
            canceller.checkActive()
            if (outcome != null) outcomes += outcome
            if (outcome?.accepted != true) failures++
        }

        val probes = outcomes.filter { it.accepted }
        val latencySamples = probes.map { it.httpLatencyMs }
        val ttfbSamples = probes.mapNotNull { it.timings.ttfbMs }

        val stalls = latencySamples.count { it >= STALL_THRESHOLD_MS }
        val maxStallMs = latencySamples
            .filter { it >= STALL_THRESHOLD_MS }
            .maxOrNull()

        val firstSuccessfulProbe = probes.firstOrNull()

        val protocol = probes
            .firstOrNull { it.protocol != ProtocolType.UNKNOWN }
            ?.protocol
            ?: ProtocolType.UNKNOWN

        val probeFailurePct = (failures.toDouble() / attempts.toDouble()) * 100.0

        // Ping the address the HTTP probes actually used, so both describe the same server.
        val connectedAddress = outcomes.firstNotNullOfOrNull { it.timings.connectedAddress }
        val ping = PingCollector.run(okHttp, parsedUrl, connectedAddress, canceller)

        return PerformanceInfo(
            endpointId = endpointId,
            // Connection setup is a network round trip even when the server then refuses (429/5xx).
            dnsMs = outcomes.firstNotNullOfOrNull { it.timings.dnsMs },
            connectMs = outcomes.firstNotNullOfOrNull { it.timings.connectMs },
            tlsMs = outcomes.firstNotNullOfOrNull { it.timings.tlsMs },
            ttfbAvgMs = ttfbSamples
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.roundToLong(),
            ttfbP95Ms = percentile(ttfbSamples, 0.95),
            httpLatencyAvgMs = latencySamples
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.roundToLong(),
            httpLatencyP95Ms = percentile(latencySamples, 0.95),
            jitterMs = jitter(latencySamples),
            pingAvgMs = ping.avgMs,
            pingMinMs = ping.minMs,
            pingMaxMs = ping.maxMs,
            pingJitterMs = ping.jitterMs,
            pingPacketLossPct = ping.packetLossPct,
            probeFailurePct = probeFailurePct,
            probesAttempted = attempts,
            probesSucceeded = probes.size,
            probesFailed = failures,
            stallsCount = stalls.takeIf { latencySamples.isNotEmpty() },
            maxStallMs = maxStallMs,
            // Rejected answers (429, 5xx) are reported here too, so a rate limit stays visible.
            httpStatus = outcomes.firstOrNull()?.httpStatus,
            serverRegion = firstSuccessfulProbe?.serverRegion,
            firstResponseBodyStarted = firstSuccessfulProbe?.responseBodyStarted,
            protocol = protocol,
        )
    }

    /**
     * Whether a completed HTTP answer counts as a successful probe. Rate limiting (429) and
     * server or gateway errors (5xx) measure the server's refusal, not the network, so they
     * count as failed probes. Other statuses, including redirects, 403 and 416, are valid
     * network round trips.
     */
    internal fun isAcceptedStatus(code: Int): Boolean = code != 429 && code !in 500..599

    private data class ProbeOutcome(
        val accepted: Boolean,
        val httpLatencyMs: Long,
        val httpStatus: Int,
        val serverRegion: String?,
        val protocol: ProtocolType,
        val responseBodyStarted: Boolean,
        val timings: CallTimings,
    )

    /** Written from OkHttp's connect threads (fast fallback), read after the call. */
    private class CallTimings {
        @Volatile var dnsMs: Long? = null
        @Volatile var connectMs: Long? = null
        @Volatile var tlsMs: Long? = null
        @Volatile var ttfbMs: Long? = null
        @Volatile var connectedAddress: InetSocketAddress? = null
    }

    /** Null when the call failed before a complete HTTP answer. */
    private fun singleProbe(
        baseClient: OkHttpClient,
        url: HttpUrl,
        timeoutNs: Long,
        canceller: BlockingCallCanceller,
    ): ProbeOutcome? {
        val timings = CallTimings()

        /*
         * A fresh listener is attached for this one call, so timings cannot be
         * overwritten by another probe.
         */
        val client = baseClient.newBuilder()
            .eventListener(TimingEventListener(timings))
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Cache-Control", "no-store")
            .header("Pragma", "no-cache")
            .header("Accept-Encoding", "identity")
            // One byte is enough to time the first body byte. Servers that honour this send
            // 206 with a single byte, so the probe does not download the whole page and the
            // connection stays reusable; servers that ignore it answer as before.
            .header("Range", "bytes=0-0")
            .build()

        val call = client.newCall(request)
        // Bounds the whole call (DNS, connect, TLS, first byte) by what is left of the budget.
        call.timeout().timeout(timeoutNs, TimeUnit.NANOSECONDS)
        canceller.track(call)

        val startNs = System.nanoTime()

        return try {
            call.execute().use { response ->
                val bodyStarted = response.body.source().request(1)

                val httpLatencyMs = elapsedMs(startNs) ?: 0L

                val protocol = when (response.protocol) {
                    Protocol.HTTP_2 -> ProtocolType.HTTP2
                    Protocol.HTTP_1_1 -> ProtocolType.HTTP1_1
                    else -> ProtocolType.UNKNOWN
                }

                ProbeOutcome(
                    accepted = isAcceptedStatus(response.code),
                    httpLatencyMs = httpLatencyMs,
                    httpStatus = response.code,
                    serverRegion = extractServerRegion(response.headers),
                    protocol = protocol,
                    responseBodyStarted = bodyStarted,
                    timings = timings,
                )
            }
        } catch (_: IOException) {
            null
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            null
        } finally {
            canceller.untrack(call)
        }
    }

    // -------------------------------------------------------------------------
    // EventListener
    //
    // One TimingEventListener instance is used per HTTP call. OkHttp 5 races TCP
    // connects to several addresses on separate threads (fast fallback), so per-address
    // start times are kept and fields are volatile.
    //
    // dnsMs:
    //   DNS lookup duration, if DNS was performed.
    //
    // connectMs:
    //   TCP connection establishment of the attempt that won: its connectStart until
    //   the TLS handshake starts (or connectEnd without TLS). OkHttp's connectEnd fires
    //   after TLS, so connectStart..connectEnd would include the handshake.
    //
    // tlsMs:
    //   TLS handshake duration, if a TLS handshake was performed.
    //
    // ttfbMs:
    //   Time from request headers sent to response headers starting.
    // -------------------------------------------------------------------------

    private class TimingEventListener(
        private val timings: CallTimings,
    ) : EventListener() {

        @Volatile private var dnsStartNs = 0L
        private val connectStartNs = ConcurrentHashMap<InetSocketAddress, Long>()
        @Volatile private var tlsStartNs = 0L
        @Volatile private var requestHeadersEndNs = 0L

        override fun dnsStart(call: Call, domainName: String) {
            dnsStartNs = System.nanoTime()
        }

        override fun dnsEnd(
            call: Call,
            domainName: String,
            inetAddressList: List<InetAddress>,
        ) {
            timings.dnsMs = elapsedMs(dnsStartNs)
        }

        override fun connectStart(
            call: Call,
            inetSocketAddress: InetSocketAddress,
            proxy: Proxy,
        ) {
            connectStartNs[inetSocketAddress] = System.nanoTime()
        }

        override fun secureConnectStart(call: Call) {
            tlsStartNs = System.nanoTime()
        }

        override fun secureConnectEnd(call: Call, handshake: Handshake?) {
            timings.tlsMs = elapsedMs(tlsStartNs)
        }

        override fun connectEnd(
            call: Call,
            inetSocketAddress: InetSocketAddress,
            proxy: Proxy,
            protocol: Protocol?,
        ) {
            timings.connectMs = tcpConnectMs(
                startNs = connectStartNs[inetSocketAddress] ?: 0L,
                tlsStartNs = tlsStartNs,
                endNs = System.nanoTime(),
            )
            timings.connectedAddress = inetSocketAddress
        }

        override fun requestHeadersEnd(call: Call, request: Request) {
            requestHeadersEndNs = System.nanoTime()
        }

        override fun responseHeadersStart(call: Call) {
            if (requestHeadersEndNs > 0L) {
                timings.ttfbMs = elapsedMs(requestHeadersEndNs)
            }
        }
    }

    /**
     * TCP connect time of one attempt: from [startNs] to the TLS start when a handshake followed
     * that attempt's start, else to [endNs]. Null without a start time.
     */
    internal fun tcpConnectMs(startNs: Long, tlsStartNs: Long, endNs: Long): Long? {
        if (startNs <= 0L) return null
        val tcpEndNs = if (tlsStartNs >= startNs) tlsStartNs else endNs
        return TimeUnit.NANOSECONDS.toMillis(tcpEndNs - startNs).coerceAtLeast(0L)
    }

    /** Header values are server-controlled; keep only a short label. */
    private fun extractServerRegion(headers: Headers): String? =
        rawServerRegion(headers)?.trim()?.take(MAX_SERVER_REGION_LENGTH)?.takeIf { it.isNotEmpty() }

    private fun rawServerRegion(headers: Headers): String? {
        // Cloudflare: CF-RAY = "<ray_id>-<IATA>", e.g. "7c1abc-AMS"
        headers["cf-ray"]?.let { value ->
            val dash = value.lastIndexOf('-')
            if (dash in 1 until value.lastIndex) {
                return value.substring(dash + 1).trim().takeIf { it.isNotEmpty() }
            }
        }

        // CloudFront: X-Amz-Cf-Pop, e.g. "FRA56-P1"
        headers["x-amz-cf-pop"]?.let { value ->
            return value.trim().takeIf { it.isNotEmpty() }
        }

        // Fastly: X-Served-By can be a list; take the first non-empty token.
        headers["x-served-by"]?.let { value ->
            return value
                .split(',', ' ')
                .firstOrNull { it.isNotBlank() }
                ?.trim()
        }

        // Akamai: customer-configured and format varies.
        headers["x-akamai-edgescape"]?.let { value ->
            return value.trim().takeIf { it.isNotEmpty() }
        }
        return headers["server"]
    }

    private fun percentile(samples: List<Long>, p: Double): Long? {
        if (samples.isEmpty()) return null

        val sorted = samples.sorted()
        val idx = ceil(p * sorted.size)
            .toInt()
            .coerceIn(1, sorted.size) - 1

        return sorted[idx]
    }
}
