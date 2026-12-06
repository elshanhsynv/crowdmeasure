package com.crowdmeasure.sdk.internal

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TelephonyNetworkSpecifier
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.crowdmeasure.sdk.DefaultDataMnoEligibility
import com.crowdmeasure.sdk.DefaultDataMnoEligibilityState

/** The network traffic currently goes over, and which SIM carries it if it is mobile data. */
internal data class ActiveNetworkState(
    val network: Network?,
    /** true = cellular, false = another transport (Wi-Fi, Ethernet…), null = unknown/no network. */
    val isCellular: Boolean?,
    /** The subscription carrying [network], when the platform reports it (API 30+). */
    val subscriptionId: Int?,
)

internal class DefaultDataMnoEligibilityEvaluator(
    private val context: Context,
    requiredMnoId: String?,
    private val requireNotRoaming: Boolean,
) {
    private val requiredMnoId = requiredMnoId?.trim()

    fun isRestricted(): Boolean = requiredMnoId != null || requireNotRoaming

    fun hasRequiredMno(): Boolean = requiredMnoId != null

    fun evaluate(): DefaultDataMnoEligibility = evaluate(activeNetworkState(), requireNotRoaming)

    /**
     * Whether network requests (uploads) may run on [network] without charging a non-target SIM:
     * allowed on any non-cellular network; on mobile data (or an unknown network) only when the
     * SIM carrying the data is the target MNO. Roaming is not considered here.
     */
    fun evaluateForNetworkRequests(
        network: ActiveNetworkState = activeNetworkState(),
    ): DefaultDataMnoEligibility =
        if (requiredMnoId == null) DefaultDataMnoEligibility()
        else evaluate(network, requireNotRoaming = false)

    private fun evaluate(
        network: ActiveNetworkState,
        requireNotRoaming: Boolean,
    ): DefaultDataMnoEligibility {
        val configuredMnoId = requiredMnoId
        if (configuredMnoId == null && !requireNotRoaming) return DefaultDataMnoEligibility()

        // The target MNO is only enforced while traffic goes over mobile data.
        val skipMnoCheck = configuredMnoId != null && network.isCellular == false
        if (skipMnoCheck && !requireNotRoaming) {
            return classifyDefaultDataMnoEligibility(
                requiredMnoId = configuredMnoId,
                defaultDataMnoId = null,
                activeNetworkIsCellular = false,
            )
        }
        val required = configuredMnoId.takeUnless { skipMnoCheck }
        val unavailable = DefaultDataMnoEligibility(
            state = DefaultDataMnoEligibilityState.UNAVAILABLE,
            requiredMnoId = configuredMnoId,
            requireNotRoaming = requireNotRoaming,
        )

        if (!hasPhoneStatePermission()) return unavailable

        val subscriptions = context.getSystemService(SubscriptionManager::class.java)
            ?: return unavailable
        val dataSubscriptionId = network.subscriptionId?.takeIf(SubscriptionManager::isValidSubscriptionId)
            ?: dataSubscriptionId()
            ?: return unavailable
        val subscription = runCatching {
            subscriptions.activeSubscriptionInfoList.orEmpty()
                .firstOrNull { it.subscriptionId == dataSubscriptionId }
        }.getOrNull() ?: return unavailable

        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return unavailable
        val dataTelephony = runCatching {
            telephony.createForSubscriptionId(dataSubscriptionId)
        }.getOrElse { return unavailable }
        val homeMnoId = if (required == null) {
            null
        } else {
            listOfNotNull(subscription.mccString, subscription.mncString)
                .takeIf { it.size == 2 }
                ?.joinToString(separator = "")
                ?: runCatching { dataTelephony.simOperator }.getOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                ?: return unavailable
        }
        val roaming = if (requireNotRoaming) {
            runCatching { dataTelephony.isNetworkRoaming }.getOrElse { return unavailable }
        } else {
            null
        }

        return classifyDefaultDataMnoEligibility(
            requiredMnoId = configuredMnoId,
            defaultDataMnoId = homeMnoId,
            requireNotRoaming = requireNotRoaming,
            defaultDataRoaming = roaming,
            activeNetworkIsCellular = network.isCellular,
        )
    }

    /**
     * The SIM mobile data currently goes through. With auto data switch (Android 14+) this can
     * temporarily differ from the default data SIM, and it is the one that gets charged.
     */
    private fun dataSubscriptionId(): Int? {
        val active = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { SubscriptionManager.getActiveDataSubscriptionId() }.getOrNull()
        } else null
        return active?.takeIf(SubscriptionManager::isValidSubscriptionId)
            ?: runCatching { SubscriptionManager.getDefaultDataSubscriptionId() }.getOrNull()
                ?.takeIf(SubscriptionManager::isValidSubscriptionId)
    }

    fun activeNetworkState(): ActiveNetworkState = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return@runCatching null
        val network = connectivity.activeNetwork ?: return@runCatching null
        val capabilities = connectivity.getNetworkCapabilities(network)
            ?: return@runCatching ActiveNetworkState(network, null, null)
        val cellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val subscriptionId = if (cellular && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            (capabilities.networkSpecifier as? TelephonyNetworkSpecifier)?.subscriptionId
        } else null
        ActiveNetworkState(network, cellular, subscriptionId)
    }.getOrNull() ?: ActiveNetworkState(null, null, null)

    private fun hasPhoneStatePermission() =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED
}

/**
 * [activeNetworkIsCellular]: when `false` the target MNO is not enforced (the device is on
 * Wi-Fi or another non-cellular network). `null` (unknown) keeps the check, to fail closed.
 * The roaming requirement is enforced regardless of the active network.
 */
internal fun classifyDefaultDataMnoEligibility(
    requiredMnoId: String?,
    defaultDataMnoId: String?,
    requireNotRoaming: Boolean = false,
    defaultDataRoaming: Boolean? = null,
    activeNetworkIsCellular: Boolean? = null,
): DefaultDataMnoEligibility {
    val required = requiredMnoId?.trim()?.takeIf { it.isNotEmpty() }
    if (required == null && !requireNotRoaming) return DefaultDataMnoEligibility()
    if (requireNotRoaming && defaultDataRoaming == null) {
        return DefaultDataMnoEligibility(
            state = DefaultDataMnoEligibilityState.UNAVAILABLE,
            requiredMnoId = required,
            requireNotRoaming = true,
        )
    }
    if (requireNotRoaming && defaultDataRoaming == true) {
        return DefaultDataMnoEligibility(
            state = DefaultDataMnoEligibilityState.ROAMING,
            requiredMnoId = required,
            requireNotRoaming = true,
            defaultDataRoaming = true,
        )
    }
    if (required != null && activeNetworkIsCellular == false) {
        return DefaultDataMnoEligibility(
            state = DefaultDataMnoEligibilityState.NOT_ON_MOBILE_DATA,
            requiredMnoId = required,
            requireNotRoaming = requireNotRoaming,
            defaultDataRoaming = defaultDataRoaming,
        )
    }
    val resolved = if (required == null) null else defaultDataMnoId?.trim()?.takeIf { it.isNotEmpty() }
    if (required != null && resolved == null) {
        return DefaultDataMnoEligibility(
            state = DefaultDataMnoEligibilityState.UNAVAILABLE,
            requiredMnoId = required,
            requireNotRoaming = requireNotRoaming,
            defaultDataRoaming = defaultDataRoaming,
        )
    }
    return DefaultDataMnoEligibility(
        state = if (required == null) {
            DefaultDataMnoEligibilityState.NOT_ROAMING
        } else if (resolved == required) {
            DefaultDataMnoEligibilityState.MATCHED
        } else {
            DefaultDataMnoEligibilityState.MISMATCHED
        },
        requiredMnoId = required,
        defaultDataMnoId = resolved,
        requireNotRoaming = requireNotRoaming,
        defaultDataRoaming = defaultDataRoaming,
    )
}
