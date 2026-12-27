package com.v2ray.ang.smartpool

import java.io.Serializable

/**
 * A "pack" of routing rules harvested from one balancer/aggregating group of an upstream JSON
 * subscription, so that the routing of those groups is no longer thrown away when the nodes are
 * imported. A pack is one selectable unit in the SmartPool screen: the owner ticks one or more of
 * them next to `tolerance` and [com.v2ray.ang.smartpool.SmartPoolConfigBuilder] puts their mapped
 * rules into the pool config.
 *
 * [rules] are the upstream `routing.rules[]` entries, kept with the upstream field names
 * (`domain`, `ip`, `port`, `network`, `protocol`, `inboundTag`, `outboundTag`, `balancerTag`,
 * `source`, `sourcePort`, `user`, `attrs`) plus the extractor-computed target protocol under
 * [KEY_TARGET_PROTOCOL]. [BalancerRoutingMapper] is the only consumer: it applies the whitelist,
 * resolves the target and drops what has no meaning inside a pool.
 *
 * [id] is a stable hash of the label and the rule content, so a selection made by the user
 * survives a subscription refresh that yields the same balancer again.
 */
data class BalancerRoutingPack(
    var id: String = "",
    var label: String = "",
    var sourceSubId: String = "",
    var sourceRemarks: String = "",
    var rules: List<Map<String, Any?>> = emptyList(),
    var capturedAt: Long = 0L
) : Serializable {

    fun ruleCount(): Int = rules.size

    companion object {
        /** Rule key carrying the protocol of the outbound the rule pointed at (`freedom`, `dns`, …). */
        const val KEY_TARGET_PROTOCOL = "_targetProtocol"

        const val MAX_PACKS_PER_SUBSCRIPTION = 32
        const val MAX_RULES_PER_PACK = 500
    }
}
