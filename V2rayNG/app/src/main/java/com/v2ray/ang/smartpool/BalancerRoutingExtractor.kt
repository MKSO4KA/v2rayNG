package com.v2ray.ang.smartpool

import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.security.MessageDigest
import java.util.Locale
import java.util.TreeMap

/**
 * Pulls [BalancerRoutingPack]s out of an upstream JSON config (the aggregated "balancer" config of
 * a subscription) so its `routing` is no longer dropped when [SmartSubFetcher] imports the nodes.
 *
 * Pure Kotlin on top of Gson: no Android, no MMKV, no network — fully testable on the JVM.
 *
 * Grouping: a rule whose target is a balancer (`balancerTag`), or a group outbound
 * (`selector|urltest|loadbalance|fallback`), belongs to the pack of that tag; a rule aimed at
 * nothing group-like lands in the shared pack of the config (`"<remarks>: общий"` / `"happ_node:
 * routing"`). Names come from the group's `remarks|name|ps`, then `root.remarks|name|ps`, then
 * `"<tag> (без имени)"`.
 *
 * Any malformed `routing` yields an empty list and a WARN: importing nodes must never fail because
 * of routing.
 */
object BalancerRoutingExtractor {

    private const val TAG = SmartPoolConstants.TAG
    private val GROUP_PROTOCOLS = setOf("selector", "urltest", "loadbalance", "fallback")
    private val RULE_KEYS = listOf(
        "domain", "ip", "protocol", "inboundTag", "source", "user", // list-valued
        "port", "sourcePort", "network", "attrs", "outboundTag", "balancerTag" // scalar
    )

    /**
     * Extracts the packs from a raw subscription payload: a single JSON config, an array of them
     * (all packs of every element are merged, duplicate ids kept once), or any non-JSON payload
     * (URI list, base64, blank) which gives no packs at all.
     */
    fun extractFromPayload(payload: String?, sourceSubId: String = "", sourceRemarks: String = ""): List<BalancerRoutingPack> {
        if (payload.isNullOrBlank()) return emptyList()
        val trimmed = payload.trim()
        return runCatching {
            when {
                trimmed.startsWith("[") -> {
                    val list = JsonUtil.fromJson(trimmed, Array<Any>::class.java) ?: return@runCatching emptyList()
                    val packs = ArrayList<BalancerRoutingPack>()
                    for (item in list) {
                        val root = item as? Map<*, *> ?: continue
                        packs.addAll(extractRoutingPacks(root, sourceSubId, sourceRemarks))
                    }
                    packs.distinctBy { it.id }
                }
                trimmed.startsWith("{") -> {
                    val root = JsonUtil.fromJson(trimmed, Map::class.java) ?: return@runCatching emptyList()
                    extractRoutingPacks(root, sourceSubId, sourceRemarks)
                }
                else -> emptyList()
            }
        }.onFailure {
            LogUtil.w(TAG, "📦 [RoutingPack] Не удалось разобрать routing из подписки '$sourceRemarks'", it)
        }.getOrDefault(emptyList())
    }

    /** Extracts the packs of one parsed JSON config object. Never throws. */
    fun extractRoutingPacks(root: Map<*, *>, sourceSubId: String = "", sourceRemarks: String = ""): List<BalancerRoutingPack> {
        return runCatching { extractInternal(root, sourceSubId, sourceRemarks) }
            .onFailure { LogUtil.w(TAG, "📦 [RoutingPack] routing конфига не разобран, пул строится без паков", it) }
            .getOrDefault(emptyList())
    }

    private fun extractInternal(root: Map<*, *>, sourceSubId: String, sourceRemarks: String): List<BalancerRoutingPack> {
        val routing = root["routing"] as? Map<*, *> ?: return emptyList()
        val rawRules = routing["rules"] as? List<*> ?: return emptyList()
        if (rawRules.isEmpty()) return emptyList()
        val rootRemarks = ((root["remarks"] ?: root["name"] ?: root["ps"]) as? String)?.trim()?.takeIf { it.isNotEmpty() }

        val tagProtocol = HashMap<String, String>()
        val tagNames = HashMap<String, String>()
        val groupTags = HashSet<String>()

        val outbounds = root["outbounds"] as? List<*> ?: emptyList<Any>()
        for (item in outbounds) {
            val ob = item as? Map<*, *> ?: continue
            val tag = (ob["tag"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val proto = ((ob["protocol"] as? String) ?: (ob["type"] as? String))?.lowercase(Locale.ROOT).orEmpty()
            tagProtocol[tag] = proto
            if (proto in GROUP_PROTOCOLS) groupTags.add(tag)
            ((ob["remarks"] ?: ob["name"] ?: ob["ps"]) as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { tagNames[tag] = it }
        }
        val balancers = routing["balancers"] as? List<*> ?: emptyList<Any>()
        for (item in balancers) {
            val balancer = item as? Map<*, *> ?: continue
            val tag = (balancer["tag"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (!tagProtocol.containsKey(tag)) tagProtocol[tag] = "selector"
            groupTags.add(tag)
            ((balancer["remarks"] ?: balancer["name"]) as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { tagNames.putIfAbsent(tag, it) }
        }

        val grouped = LinkedHashMap<String, MutableList<Map<String, Any?>>>()
        for (item in rawRules) {
            val rule = item as? Map<*, *> ?: continue
            val normalized = normalizeRule(rule, tagProtocol) ?: continue
            val owner = ownerTag(normalized, groupTags)
            grouped.getOrPut(owner) { ArrayList() }.add(normalized)
        }
        if (grouped.isEmpty()) return emptyList()

        val capturedAt = System.currentTimeMillis()
        val packs = ArrayList<BalancerRoutingPack>()
        for ((owner, rules) in grouped) {
            if (rules.isEmpty()) continue
            val label = when {
                owner.isNotEmpty() -> tagNames[owner]?.takeIf { it.isNotBlank() }
                    ?: rootRemarks?.let { "$it: $owner" }
                    ?: "$owner (без имени)"
                else -> rootRemarks?.let { "$it: общий" } ?: "happ_node: routing"
            }
            val limited = if (rules.size > BalancerRoutingPack.MAX_RULES_PER_PACK) {
                LogUtil.w(
                    TAG,
                    "📦 [RoutingPack] Пак '$label': правил ${rules.size}, обрезано до ${BalancerRoutingPack.MAX_RULES_PER_PACK}"
                )
                rules.take(BalancerRoutingPack.MAX_RULES_PER_PACK)
            } else rules
            packs.add(
                BalancerRoutingPack(
                    id = packId(label, limited),
                    label = label,
                    sourceSubId = sourceSubId,
                    sourceRemarks = sourceRemarks,
                    rules = limited,
                    capturedAt = capturedAt
                )
            )
        }
        if (packs.size > BalancerRoutingPack.MAX_PACKS_PER_SUBSCRIPTION) {
            LogUtil.w(
                TAG,
                "📦 [RoutingPack] Паков ${packs.size}, обрезано до ${BalancerRoutingPack.MAX_PACKS_PER_SUBSCRIPTION}"
            )
            return packs.take(BalancerRoutingPack.MAX_PACKS_PER_SUBSCRIPTION)
        }
        return packs
    }

    /** Which pack the rule belongs to: its balancer tag, a group outbound tag, or the shared pack. */
    private fun ownerTag(rule: Map<String, Any?>, groupTags: Set<String>): String {
        val balancerTag = rule["balancerTag"] as? String
        if (!balancerTag.isNullOrBlank()) return balancerTag.trim()
        val outboundTag = rule["outboundTag"] as? String
        if (!outboundTag.isNullOrBlank() && outboundTag.trim() in groupTags) return outboundTag.trim()
        return ""
    }

    /**
     * Keeps only the fields that can mean something inside a pool and records the protocol of the
     * target outbound under [BalancerRoutingPack.KEY_TARGET_PROTOCOL] so the mapper can tell a
     * `freedom` target from a node without the original config.
     */
    private fun normalizeRule(rule: Map<*, *>, tagProtocol: Map<String, String>): Map<String, Any?>? {
        val out = LinkedHashMap<String, Any?>()
        for (key in RULE_KEYS) {
            val value = rule[key] ?: continue
            when (key) {
                "domain", "ip", "protocol", "inboundTag", "source", "user" -> {
                    val list = asStringList(value) ?: continue
                    if (list.isNotEmpty()) out[key] = list
                }
                else -> {
                    val text = asScalarString(value) ?: continue
                    if (text.isNotEmpty()) out[key] = text
                }
            }
        }
        val targetTag = (out["outboundTag"] as? String)?.takeIf { it.isNotBlank() }
            ?: (out["balancerTag"] as? String)?.takeIf { it.isNotBlank() }
        val proto = targetTag?.let { tagProtocol[it] }?.lowercase(Locale.ROOT).orEmpty()
        if (proto.isNotEmpty()) out[BalancerRoutingPack.KEY_TARGET_PROTOCOL] = proto
        return out.takeIf { it.isNotEmpty() }
    }

    private fun asStringList(value: Any?): List<String>? = when (value) {
        is List<*> -> value.mapNotNull { asScalarString(it)?.takeIf { s -> s.isNotEmpty() } }
        else -> asScalarString(value)?.takeIf { it.isNotEmpty() }?.let { listOf(it) }
    }

    private fun asScalarString(value: Any?): String? = when (value) {
        null -> null
        is String -> value.trim()
        is Number -> value.toString()
        is Boolean -> value.toString()
        else -> null
    }

    /** `rp_<sha1(label + "\n" + canonical rules)[:16]>`, stable across outbound reordering. */
    fun packId(label: String, rules: List<Map<String, Any?>>): String {
        val canonical = canonicalJson(rules)
        val digest = MessageDigest.getInstance("SHA-1").digest("$label\n$canonical".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "rp_" + hex.take(16)
    }

    private fun canonicalJson(rules: List<Map<String, Any?>>): String = JsonUtil.toJson(canonical(rules))

    private fun canonical(value: Any?): Any? = when (value) {
        is Map<*, *> -> TreeMap<String, Any?>().also { sorted ->
            value.forEach { (k, v) -> if (k != null) sorted[k.toString()] = canonical(v) }
        }
        is List<*> -> value.map { canonical(it) }
        else -> value
    }
}
