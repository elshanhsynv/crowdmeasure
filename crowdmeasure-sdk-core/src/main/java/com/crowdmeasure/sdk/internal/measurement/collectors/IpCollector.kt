package com.crowdmeasure.sdk.internal.measurement.collectors

import androidx.annotation.WorkerThread
import com.crowdmeasure.sdk.model.IpInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Resolves the device's current public IP address and basic ISP metadata via
 * a lightweight JSON API call.
 *
 * ### Endpoint choice
 * Uses [https://ipinfo.io/json](https://ipinfo.io/json) by default:
 *  - Returns `ip`, `org` (ASN + ISP name), `country`, `region` in one call.
 *  - No API key required for low-volume use; add a token for production quotas.
 *  - Response is small (~200 bytes); no tracking beyond IP.
 *
 * ### Fallback
 * If ipinfo.io is unavailable, falls back to `https://api.ipify.org?format=json`
 * (IP only, no ISP metadata). Both hosts answer over IPv4 only, so the stored address is IPv4
 * whichever one answered. Both calls share one [TIMEOUT_MS] budget.
 *
 * Redirects are not followed, so a captive portal's redirect counts as a failed lookup.
 */
object IpCollector {

    private const val TIMEOUT_MS = 5_000L
    private const val PRIMARY_URL = "https://ipinfo.io/json"
    private const val FALLBACK_URL = "https://api.ipify.org?format=json"

    /**
     * Fetches public IP metadata. Returns [IpInfo] with all-null fields on
     * complete failure (network unavailable, timeout, captive portal, parse error).
     *
     * Blocks a worker thread for at most about [TIMEOUT_MS] ms; cancelling the caller
     * interrupts the request.
     */
    @WorkerThread
    suspend fun collect(okHttp: OkHttpClient): IpInfo {
        val client = okHttp.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)
        val info = runInterruptible {
            get(client, PRIMARY_URL, deadlineNanos)?.let(::parsePrimary)
                ?: get(client, FALLBACK_URL, deadlineNanos)?.let(::parseFallback)
        }
        currentCoroutineContext().ensureActive()
        return info ?: IpInfo()
    }

    private fun parsePrimary(body: String): IpInfo? = parseJson(body) { json ->
        val ip = IpCollectorLogic.validIp(json.optString("ip")) ?: return@parseJson null
        val (asn, ispName) = IpCollectorLogic.parseOrg(json.optString("org"))
        IpInfo(publicIp = ip, ispName = ispName, asn = asn)
    }

    private fun parseFallback(body: String): IpInfo? = parseJson(body) { json ->
        IpCollectorLogic.validIp(json.optString("ip"))?.let { IpInfo(publicIp = it) }
    }

    private inline fun parseJson(body: String, read: (JSONObject) -> IpInfo?): IpInfo? = try {
        read(JSONObject(body))
    } catch (e: Exception) {
        null
    }

    /** Null on any failure, a non-2xx answer (including a redirect) or an empty body. */
    private fun get(client: OkHttpClient, url: String, deadlineNanos: Long): String? {
        val remainingNanos = deadlineNanos - System.nanoTime()
        if (remainingNanos <= 0) return null
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .build()
        val call = client.newCall(request)
        // Bounds the whole call (DNS, connect, TLS, body) by what is left of the budget.
        call.timeout().timeout(remainingNanos, TimeUnit.NANOSECONDS)
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) return null
                response.body.string().ifBlank { null }
            }
        } catch (e: Exception) {
            // Includes InterruptedIOException when the caller is cancelled; runInterruptible
            // and the ensureActive check in collect turn that into cancellation.
            null
        }
    }
}

internal object IpCollectorLogic {

    /**
     * The address when [raw] looks like an IPv4 or IPv6 literal, else null (for example a portal
     * page that happened to be JSON). No DNS lookup is made.
     */
    fun validIp(raw: String?): String? {
        val ip = raw?.trim().orEmpty()
        if (ip.isEmpty() || ip.length > 45) return null
        val ipv4 = ip.count { it == '.' } == 3 && ip.split('.').all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all(Char::isDigit) && part.toInt() <= 255
        }
        val ipv6 = ':' in ip &&
            ip.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        return ip.takeIf { ipv4 || ipv6 }
    }

    /** ipinfo's `org` is "AS1234 ISP Name Ltd": returns the ASN and the name without the AS part. */
    fun parseOrg(raw: String?): Pair<Int?, String?> {
        val org = raw?.trim()?.ifBlank { null } ?: return null to null
        val first = org.substringBefore(' ')
        val asn = first.takeIf { it.startsWith("AS", ignoreCase = true) }?.drop(2)?.toIntOrNull()
        val name = if (asn != null) org.substringAfter(' ', "").trim() else org
        return asn to name.ifBlank { null }
    }
}
