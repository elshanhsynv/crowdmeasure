package com.crowdmeasure.sdk.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

/**
 * Public-network identity snapshot derived from an IP-geolocation lookup.
 *
 * [publicIp] — public IPv4 address returned by the lookup service. Over a VPN this is the VPN's
 * exit address.
 *
 * [ispName] — ISP name as reported by the lookup service, without the AS number (e.g. "Vodafone").
 *
 * [asn] — Autonomous System Number; useful for ISP-level aggregation server-side.
 *
 * All fields are null when the lookup was skipped (public IP disabled, or the network is not one
 * the SDK may use for requests) or failed (offline, timeout, captive portal, unreadable answer).
 * [ispName] and [asn] are also null when only the fallback service answered.
 */
@Serializable
data class IpInfo(
    @SerialName("publicIp")
    val publicIp: String? = null,
    val ispName: String? = null,
    val asn: Int? = null,
)
