package com.v2ray.ang.dto.entities

import java.io.Serializable

/**
 * One auto rule: which nodes an auto group takes ([regex]) and how its balancer behaves.
 *
 * A rule is either written in the subscription editor or parsed from a Gist rules JSON, which is
 * what [isFromGist] distinguishes. In clean-core a rule materialises as an
 * [com.v2ray.ang.enums.EConfigType.SMART_POOL] profile; [type] keeps the master numbering below.
 */
data class AutoGroupRule(
    var id: String = "",
    var remarks: String = "",
    var regex: String = "",
    var type: String = TYPE_LEAST_PING,
    var tolerance: Double? = DEFAULT_TOLERANCE,
    var interval: String? = DEFAULT_INTERVAL,
    var isFromGist: Boolean = false,
    /** CSV of routing pack ids the pool of this rule applies; blank keeps the pool's own choice. */
    var routingPackIds: String? = null
) : Serializable {

    companion object {
        const val TYPE_LEAST_PING = "0"
        const val TYPE_LEAST_LOAD = "1"
        const val TYPE_RANDOM = "2"
        const val TYPE_ROUND_ROBIN = "3"

        const val DEFAULT_TOLERANCE = 50.0
        const val DEFAULT_INTERVAL = "3m"
    }
}
