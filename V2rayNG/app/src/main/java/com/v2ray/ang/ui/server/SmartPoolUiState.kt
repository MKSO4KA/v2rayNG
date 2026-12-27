package com.v2ray.ang.ui.server

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.SmartPoolManager
import com.v2ray.ang.smartpool.SmartPoolRoutingPlan

class SmartPoolUiState(
    remarks: String = SmartPoolConstants.SMART_POOL_REMARKS,
    subscriptionId: String = "",
    targetSubId: String = "",
    policyType: String = POLICY_LOWEST_LATENCY,
    filterRegex: String = "",
    interval: String = "20s",
    tolerance: String = "30.0",
    validationMethod: String = METHOD_NORMAL_PING,
    subUpdateInterval: String = "",
    portLimit: String = SmartPoolConstants.DEFAULT_PORT_LIMIT.toString()
) {
    var remarks by mutableStateOf(remarks)
    var subscriptionId by mutableStateOf(subscriptionId)
    var targetSubId by mutableStateOf(targetSubId)
    var policyType by mutableStateOf(policyType)
    var filterRegex by mutableStateOf(filterRegex)
    var interval by mutableStateOf(interval)
    var tolerance by mutableStateOf(tolerance)
    var validationMethod by mutableStateOf(validationMethod)
    var subUpdateInterval by mutableStateOf(subUpdateInterval)
    var portLimit by mutableStateOf(portLimit)

    /** Ids of the routing packs (from JSON balancer subscriptions) applied to this pool. */
    var routingPackIds by mutableStateOf<Set<String>>(emptySet())

    /** Packs the editor can offer; loaded by the activity from the store (a composable never reads MMKV). */
    var routingPackOptions by mutableStateOf<List<SmartPoolRoutingPackOption>>(emptyList())

    var isRemarksError by mutableStateOf(false)
    var isRegexError by mutableStateOf(false)

    fun toProfileItem(initialConfig: ProfileItem): ProfileItem {
        val parsedLimit = portLimit.toIntOrNull()?.coerceIn(SmartPoolConstants.MIN_PORT_LIMIT, SmartPoolConstants.MAX_PORT_LIMIT)
            ?: SmartPoolConstants.DEFAULT_PORT_LIMIT
        return initialConfig.copy(
            configType = EConfigType.SMART_POOL,
            remarks = remarks,
            server = AppConfig.LOOPBACK,
            serverPort = SmartPoolConstants.DISPATCHER_PORT.toString(),
            subscriptionId = subscriptionId.ifBlank { initialConfig.subscriptionId },
            smartPoolTargetSubId = targetSubId.takeUnless { it == SmartPoolConstants.SMART_POOL_GROUP_ID }.orEmpty(),
            smartPoolPolicyType = policyType,
            smartPoolFilterRegex = filterRegex,
            smartPoolInterval = interval,
            smartPoolTolerance = tolerance.toDoubleOrNull() ?: 30.0,
            smartPoolValidationMethod = validationMethod,
            smartPoolSubUpdateInterval = subUpdateInterval,
            smartPoolPortLimit = parsedLimit,
            smartPoolRoutingPackIds = routingPackIds
                .filter { it.isNotBlank() }
                .sorted()
                .joinToString(",")
                .takeIf { it.isNotBlank() }
        )
    }

    companion object {
        const val POLICY_LOWEST_LATENCY = "lowest_latency"
        const val POLICY_RANDOM = "random"
        const val POLICY_ROUND_ROBIN = "round_robin"

        const val METHOD_NORMAL_PING = "normal_ping"
        const val METHOD_OKHTTP = "okhttp"

        fun fromProfileItem(
            profile: ProfileItem,
            fallbackSubId: String = "",
            routingPackOptions: List<SmartPoolRoutingPackOption> = emptyList()
        ): SmartPoolUiState {
            val assignedSubId = profile.subscriptionId.ifBlank { fallbackSubId }
            val state = SmartPoolUiState(
                remarks = profile.remarks.ifBlank { SmartPoolConstants.SMART_POOL_REMARKS },
                subscriptionId = assignedSubId,
                targetSubId = SmartPoolManager.normalizeTargetSubId(profile.smartPoolTargetSubId) ?: "",
                policyType = profile.smartPoolPolicyType ?: POLICY_LOWEST_LATENCY,
                filterRegex = profile.smartPoolFilterRegex ?: "",
                interval = profile.smartPoolInterval ?: "20s",
                tolerance = (profile.smartPoolTolerance ?: 30.0).toString(),
                validationMethod = profile.smartPoolValidationMethod ?: METHOD_NORMAL_PING,
                subUpdateInterval = profile.smartPoolSubUpdateInterval ?: "",
                portLimit = (profile.smartPoolPortLimit ?: SmartPoolConstants.DEFAULT_PORT_LIMIT).toString()
            )
            state.routingPackOptions = routingPackOptions
            val saved = SmartPoolRoutingPlan.parseIds(profile.smartPoolRoutingPackIds).toSet()
            // An option list that is known drops ids whose pack is gone; without a list the saved
            // selection is kept untouched, so opening and saving the editor cannot lose it.
            state.routingPackIds = if (routingPackOptions.isEmpty()) saved else saved.intersect(routingPackOptions.map { it.id }.toSet())
            return state
        }
    }
}

/** One routing pack as the pool editor lists it: which balancer, which subscription, how many rules. */
data class SmartPoolRoutingPackOption(
    val id: String,
    val label: String,
    val sourceRemarks: String,
    val ruleCount: Int
)
