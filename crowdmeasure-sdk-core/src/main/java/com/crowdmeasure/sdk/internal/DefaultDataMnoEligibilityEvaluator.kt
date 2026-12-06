package com.crowdmeasure.sdk.internal

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.crowdmeasure.sdk.DefaultDataMnoEligibility
import com.crowdmeasure.sdk.DefaultDataMnoEligibilityState

internal class DefaultDataMnoEligibilityEvaluator(
    private val context: Context,
    requiredMnoId: String?,
    private val requireNotRoaming: Boolean,
) {
    private val requiredMnoId = requiredMnoId?.trim()

    fun isRestricted(): Boolean = requiredMnoId != null || requireNotRoaming

    fun evaluate(): DefaultDataMnoEligibility {
        val configuredMnoId = requiredMnoId
        if (!isRestricted()) return DefaultDataMnoEligibility()

        // The target MNO is only enforced while traffic goes over mobile data.
        val activeNetworkIsCellular = activeNetworkIsCellular()
        val skipMnoCheck = configuredMnoId != null && activeNetworkIsCellular == false
        if (skipMnoCheck && !requireNotRoaming) {
            return classifyDefaultDataMnoEligibility(
                requiredMnoId = configuredMnoId,
                defaultDataMnoId = null,
                activeNetworkIsCellular = false,
            )
        }
        val required = configuredMnoId.takeUnless { skipMnoCheck }
        val unavailable = { unavailable(configuredMnoId) }

        if (!hasPhoneStatePermission()) return unavailable()

        val subscriptions = context.getSystemService(SubscriptionManager::class.java)
            ?: return unavailable()
        val defaultSubscriptionId = runCatching {
            SubscriptionManager.getDefaultDataSubscriptionId()
        }.getOrNull()?.takeIf(SubscriptionManager::isValidSubscriptionId)
            ?: return unavailable()
        val subscription = runCatching {
            subscriptions.activeSubscriptionInfoList.orEmpty()
                .firstOrNull { it.subscriptionId == defaultSubscriptionId }
        }.getOrNull() ?: return unavailable()

        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: return unavailable()
        val defaultDataTelephony = runCatching {
            telephony.createForSubscriptionId(defaultSubscriptionId)
        }.getOrElse { return unavailable() }
        val homeMnoId = if (required == null) {
            null
        } else {
            listOfNotNull(subscription.mccString, subscription.mncString)
                .takeIf { it.size == 2 }
                ?.joinToString(separator = "")
                ?: runCatching { defaultDataTelephony.simOperator }.getOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                ?: return unavailable()
        }
        val roaming = if (requireNotRoaming) {
            runCatching { defaultDataTelephony.isNetworkRoaming }.getOrElse {
                return unavailable()
            }
        } else {
            null
        }

        return classifyDefaultDataMnoEligibility(
            requiredMnoId = configuredMnoId,
            defaultDataMnoId = homeMnoId,
            requireNotRoaming = requireNotRoaming,
            defaultDataRoaming = roaming,
            activeNetworkIsCellular = activeNetworkIsCellular,
        )
    }

    /**
     * Whether network requests (uploads) may run right now without charging a non-target SIM:
     * allowed on any non-cellular network; on mobile data (or an unknown network) only when the
     * default data SIM is the target MNO. Roaming is not considered here.
     */
    fun evaluateForNetworkRequests(): DefaultDataMnoEligibility {
        val required = requiredMnoId ?: return DefaultDataMnoEligibility()
        val activeNetworkIsCellular = activeNetworkIsCellular()
        val homeMnoId = if (activeNetworkIsCellular == false) null else defaultDataHomeMnoId()
        return classifyDefaultDataMnoEligibility(
            requiredMnoId = required,
            defaultDataMnoId = homeMnoId,
            activeNetworkIsCellular = activeNetworkIsCellular,
        )
    }

    private fun defaultDataHomeMnoId(): String? {
        if (!hasPhoneStatePermission()) return null
        val subscriptions = context.getSystemService(SubscriptionManager::class.java) ?: return null
        val subId = runCatching { SubscriptionManager.getDefaultDataSubscriptionId() }
            .getOrNull()?.takeIf(SubscriptionManager::isValidSubscriptionId) ?: return null
        val subscription = runCatching {
            subscriptions.activeSubscriptionInfoList.orEmpty().firstOrNull { it.subscriptionId == subId }
        }.getOrNull() ?: return null
        return listOfNotNull(subscription.mccString, subscription.mncString)
            .takeIf { it.size == 2 }
            ?.joinToString(separator = "")
            ?: runCatching {
                context.getSystemService(TelephonyManager::class.java)
                    ?.createForSubscriptionId(subId)?.simOperator
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** true = cellular, false = another transport (Wi-Fi, Ethernet…), null = unknown/no network. */
    private fun activeNetworkIsCellular(): Boolean? = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return@runCatching null
        val network = connectivity.activeNetwork ?: return@runCatching null
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return@runCatching null
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }.getOrNull()

    private fun hasPhoneStatePermission() =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED

    private fun unavailable(required: String?) = DefaultDataMnoEligibility(
        state = DefaultDataMnoEligibilityState.UNAVAILABLE,
        requiredMnoId = required,
        requireNotRoaming = requireNotRoaming,
    )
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
