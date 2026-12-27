package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.util.LogUtil
import java.util.Locale

/**
 * Maps the stored [BalancerRoutingPack]s onto routing rules of a SmartPool config.
 *
 * Inside a pool only the tags `out-3000X`, `direct`, `block`, `direct-original` and `socks-10807`
 * exist, so a rule of an upstream config is translated like this:
 *
 * | upstream target | in the pool |
 * |---|---|
 * | balancer (`routing.balancers[]`), group outbound, a real node | dropped — inside the pool that is the default route (the leader), and a node cannot be pinned |
 * | `freedom` / `direct*` | `outboundTag = "direct"` |
 * | `blackhole` / `block*` | `outboundTag = "block"` |
 * | `dns` | dropped — the pool has no dns outbound |
 * | a rule with `inboundTag` | dropped — those inbounds do not exist in the pool |
 *
 * Only the matchers `domain`, `ip`, `port`, `network`, `protocol` survive; `source`, `sourcePort`,
 * `user` and `attrs` are dropped, and a rule with no matcher left is dropped too. A pack carrying an
 * unparsable `regexp:` is dropped as a whole (a WARN is logged) so that a bad upstream pattern can
 * never stop the core from starting. Anything unexpected is counted and never thrown.
 */
object BalancerRoutingMapper {

    const val DEFAULT_MAX_RULES = 200

    private const val TAG = SmartPoolConstants.TAG
    private const val OUT_DIRECT = "direct"
    private const val OUT_BLOCK = "block"

    private val GROUP_PROTOCOLS = setOf("selector", "urltest", "loadbalance", "fallback")
    private val NODE_PROTOCOLS = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "ss", "hysteria", "hysteria2", "hy2", "wireguard", "socks", "http"
    )
    private val DOMAIN_PREFIXES = setOf("domain", "full", "regexp", "geosite", "keyword", "substr", "ext", "dotless")
    private val DROPPED_PREFIXES = setOf("geosite", "ext")

    enum class OutboundKind { PROXY, DIRECT, BLOCK, DNS, NODE }

    data class MappedRouting(
        val rules: List<RulesBean>,
        val added: Int,
        val dropped: Map<String, Int>,
        val capped: Int
    ) {
        fun droppedCount(): Int = dropped.values.sum()
        fun droppedDetail(): String =
            "inbound=${dropped[KIND_INBOUND] ?: 0}, proxy=${dropped[KIND_PROXY] ?: 0}, dns=${dropped[KIND_DNS] ?: 0}, " +
                "empty=${dropped[KIND_EMPTY] ?: 0}, invalid=${dropped[KIND_INVALID] ?: 0}"
    }

    const val KIND_INBOUND = "inbound"
    const val KIND_PROXY = "proxy"
    const val KIND_DNS = "dns"
    const val KIND_EMPTY = "empty"
    const val KIND_INVALID = "invalid"

    /** A pack that cannot be applied at all (an invalid `regexp:` pattern in one of its rules). */
    private class PackRejectedException(message: String) : Exception(message)

    /** Classifies an outbound by its protocol and, when the protocol says nothing, by its tag. */
    fun kindOf(protocol: String?, tag: String?): OutboundKind {
        val proto = protocol?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val name = tag?.trim()?.lowercase(Locale.ROOT).orEmpty()
        when {
            proto == "freedom" || proto == "direct" -> return OutboundKind.DIRECT
            proto == "blackhole" || proto == "block" -> return OutboundKind.BLOCK
            proto == "dns" -> return OutboundKind.DNS
            proto in GROUP_PROTOCOLS || proto == "balancer" -> return OutboundKind.PROXY
            proto in NODE_PROTOCOLS -> return OutboundKind.NODE
        }
        return when {
            name == "direct" || name.startsWith("direct-") || name.startsWith("direct_") || name == "freedom" -> OutboundKind.DIRECT
            name == "block" || name.startsWith("block-") || name.startsWith("block_") || name == "blackhole" -> OutboundKind.BLOCK
            name == "dns" || name.startsWith("dns-") || name.startsWith("dns_") -> OutboundKind.DNS
            else -> OutboundKind.PROXY
        }
    }

    /**
     * Translates [packs] (in selection order) into pool rules, capped at [maxRules] rules per config.
     * Never throws: a pack that fails validation is skipped and its rules are counted as `invalid`.
     */
    fun map(packs: List<BalancerRoutingPack>, maxRules: Int = DEFAULT_MAX_RULES): MappedRouting {
        val dropped = linkedMapOf(
            KIND_INBOUND to 0,
            KIND_PROXY to 0,
            KIND_DNS to 0,
            KIND_EMPTY to 0,
            KIND_INVALID to 0
        )
        val out = ArrayList<RulesBean>()
        val seen = HashSet<String>()
        var capped = 0

        for (pack in packs) {
            if (pack.rules.isEmpty()) continue
            val accepted = ArrayList<RulesBean>()
            val acceptedKeys = ArrayList<String>()
            try {
                for (raw in pack.rules) {
                    val rule = mapRule(raw, dropped) ?: continue
                    val key = dedupeKey(rule)
                    if (!seen.add(key)) continue
                    accepted.add(rule)
                    acceptedKeys.add(key)
                }
                accepted.forEachIndexed { index, rule ->
                    if (out.size >= maxRules) {
                        capped++
                        seen.remove(acceptedKeys[index])
                    } else {
                        out.add(rule)
                    }
                }
            } catch (e: Exception) {
                // Roll the pack back as a whole: an invalid regexp must not reach the core.
                LogUtil.w(
                    TAG,
                    "SmartPool: routing pack '${pack.label}' skipped: ${e.message ?: e.javaClass.simpleName}"
                )
                for (key in acceptedKeys) seen.remove(key)
                dropped[KIND_INVALID] = (dropped[KIND_INVALID] ?: 0) + 1
            }
        }
        return MappedRouting(rules = out, added = out.size, dropped = dropped, capped = capped)
    }

    private fun mapRule(raw: Map<String, Any?>, dropped: MutableMap<String, Int>): RulesBean? {
        val inboundTag = asStringList(raw["inboundTag"])
        if (!inboundTag.isNullOrEmpty()) {
            bump(dropped, KIND_INBOUND)
            return null
        }

        val targetTag = (raw["outboundTag"] as? String)?.takeIf { it.isNotBlank() }
        val balancerTag = (raw["balancerTag"] as? String)?.takeIf { it.isNotBlank() }
        val protocol = raw[BalancerRoutingPack.KEY_TARGET_PROTOCOL] as? String
        val kind = if (balancerTag != null && protocol.isNullOrBlank()) {
            OutboundKind.PROXY
        } else {
            kindOf(protocol, targetTag ?: balancerTag)
        }
        val outboundTag = when (kind) {
            OutboundKind.DIRECT -> OUT_DIRECT
            OutboundKind.BLOCK -> OUT_BLOCK
            OutboundKind.DNS -> {
                bump(dropped, KIND_DNS)
                return null
            }
            OutboundKind.PROXY, OutboundKind.NODE -> {
                bump(dropped, KIND_PROXY)
                return null
            }
        }

        val domain = cleanDomains(asStringList(raw["domain"]))
        val ip = cleanIps(asStringList(raw["ip"]))
        val port = cleanPort(raw["port"])
        val network = cleanNetwork(raw["network"])
        val protocols = asStringList(raw["protocol"])?.map { it.lowercase(Locale.ROOT) }?.filter { it.isNotEmpty() }?.distinct()

        if (domain.isNullOrEmpty() && ip.isNullOrEmpty() && port == null && network == null && protocols.isNullOrEmpty()) {
            bump(dropped, KIND_EMPTY)
            return null
        }
        return RulesBean(
            type = "field",
            ip = ip?.takeIf { it.isNotEmpty() },
            domain = domain?.takeIf { it.isNotEmpty() },
            outboundTag = outboundTag,
            port = port,
            network = network,
            protocol = protocols?.takeIf { it.isNotEmpty() }
        )
    }

    /**
     * Keeps only Xray-understood domain matchers: bare domains and the prefixes `domain:`, `full:`,
     * `regexp:`, `keyword:`, `substr:`, `dotless:`. `geosite:` and `ext:` need data files the pool
     * does not ship and an unknown `foo:` prefix is dropped; a `regexp:` that does not compile
     * rejects the whole pack ([PackRejectedException]).
     */
    private fun cleanDomains(entries: List<String>?): List<String>? {
        if (entries.isNullOrEmpty()) return null
        val result = ArrayList<String>()
        for (raw in entries) {
            val entry = raw.trim()
            if (entry.isEmpty()) continue
            val colon = entry.indexOf(':')
            val slash = entry.indexOf('/')
            val hasPrefix = colon > 0 && (slash < 0 || colon < slash)
            if (!hasPrefix) {
                result.add(entry)
                continue
            }
            val prefix = entry.substring(0, colon).lowercase(Locale.ROOT)
            val rest = entry.substring(colon + 1)
            if (prefix !in DOMAIN_PREFIXES) {
                if (prefix.all { it.isLetter() }) continue
                result.add(entry)
                continue
            }
            if (prefix in DROPPED_PREFIXES) continue
            if (rest.isBlank()) continue
            if (prefix == "regexp") {
                try {
                    Regex(rest)
                } catch (e: Exception) {
                    throw PackRejectedException("invalid regexp: $rest")
                }
            }
            result.add("$prefix:$rest")
        }
        return result.distinct()
    }

    private fun cleanIps(entries: List<String>?): List<String>? {
        if (entries.isNullOrEmpty()) return null
        val result = entries.map { it.trim() }.filter { entry ->
            entry.isNotEmpty() && (entry.startsWith("geoip:") || IP_PATTERN.matches(entry))
        }
        return result.distinct().takeIf { it.isNotEmpty() }
    }

    private val IP_PATTERN = Regex("^[0-9a-fA-F:.]+(/\\d{1,3})?$")
    private val PORT_PATTERN = Regex("^\\d+([-,]\\d+)*$")

    private fun cleanPort(value: Any?): String? {
        val text = when (value) {
            is String -> value.trim()
            is Number -> value.toString()
            else -> return null
        }
        if (text.isEmpty() || !PORT_PATTERN.matches(text)) return null
        return text
    }

    private fun cleanNetwork(value: Any?): String? {
        val text = (value as? String)?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when (text) {
            "tcp", "udp", "tcp,udp", "udp,tcp" -> text
            else -> null
        }
    }

    private fun dedupeKey(rule: RulesBean): String = listOf(
        rule.domain.orEmpty().sorted().joinToString(","),
        rule.ip.orEmpty().sorted().joinToString(","),
        rule.port.orEmpty(),
        rule.network.orEmpty(),
        rule.protocol.orEmpty().sorted().joinToString(","),
        rule.outboundTag.orEmpty()
    ).joinToString("|")

    private fun asStringList(value: Any?): List<String>? = when (value) {
        is List<*> -> value.mapNotNull { item ->
            when (item) {
                null -> null
                is String -> item.trim()
                is Number -> item.toString()
                else -> null
            }
        }?.filter { it.isNotEmpty() }
        is String -> value.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) }
        is Number -> listOf(value.toString())
        else -> null
    }

    private fun bump(dropped: MutableMap<String, Int>, key: String) {
        dropped[key] = (dropped[key] ?: 0) + 1
    }
}
