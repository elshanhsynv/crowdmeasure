package com.crowdmeasure.sdk.model

import kotlinx.serialization.Serializable

@Serializable
data class PerformanceInfo(
    val endpointId: String,

    /**
     * DNS lookup duration for the first observed DNS lookup in this run.
     *
     * Null means OkHttp did not perform a DNS lookup during the measured calls,
     * or the timing was not observable.
     */
    val dnsMs: Long? = null,

    /**
     * TCP connect duration for the first observed new connection, from the winning
     * attempt's start to the start of the TLS handshake (the handshake is in [tlsMs]).
     * Through a proxy this is the connect to the proxy.
     */
    val connectMs: Long? = null,

    /**
     * TLS handshake duration for the first observed TLS handshake.
     *
     * Null may mean the connection was reused, TLS timing was not observable,
     * or the request failed before TLS.
     */
    val tlsMs: Long? = null,

    /**
     * Average time from request headers being sent to response headers starting.
     *
     * This is application-level HTTP TTFB, not full request duration.
     */
    val ttfbAvgMs: Long? = null,

    /**
     * 95th percentile of per-probe TTFB values.
     */
    val ttfbP95Ms: Long? = null,

    /**
     * Average HTTP probe latency.
     *
     * Measured from immediately before execute() until either:
     * - the first response-body byte is available, or
     * - response headers are received for an empty-body response.
     *
     * This is not ICMP RTT.
     */
    val httpLatencyAvgMs: Long? = null,

    /**
     * 95th percentile HTTP probe latency.
     */
    val httpLatencyP95Ms: Long? = null,

    /**
     * Average absolute difference between consecutive successful HTTP latency samples.
     */
    val jitterMs: Long? = null,

    /**
     * Average successful TCP connect round-trip latency.
     */
    val pingAvgMs: Long? = null,

    /**
     * Minimum successful TCP connect round-trip latency.
     */
    val pingMinMs: Long? = null,

    /**
     * Maximum successful TCP connect round-trip latency.
     */
    val pingMaxMs: Long? = null,

    /**
     * Average absolute difference between consecutive successful TCP connect samples.
     */
    val pingJitterMs: Long? = null,

    /**
     * Percentage of attempted TCP connects that failed. Not packet loss: a lost SYN is
     * retransmitted and shows as a slower sample. Null when no connect was attempted.
     */
    val pingPacketLossPct: Double? = null,

    /**
     * Percentage of probes that failed at the application/HTTP client level: the call
     * failed or timed out, did not start within the probe's time limit, or the server
     * answered 429 or 5xx.
     *
     * This is not raw network packet loss.
     */
    val probeFailurePct: Double? = null,

    val probesAttempted: Int = 0,
    val probesSucceeded: Int = 0,
    val probesFailed: Int = 0,

    val stallsCount: Int? = null,
    val maxStallMs: Long? = null,

    /**
     * First HTTP status observed from a completed HTTP response, including 429/5xx
     * answers that count as failed probes. Usually 206, as probes request one byte.
     */
    val httpStatus: Int? = null,

    /**
     * CDN/server edge region if exposed through known headers.
     *
     * Null when no known region-like header is available.
     */
    val serverRegion: String? = null,

    /**
     * Whether the first successful response had at least one body byte available.
     */
    val firstResponseBodyStarted: Boolean? = null,

    val protocol: ProtocolType = ProtocolType.UNKNOWN,
)
