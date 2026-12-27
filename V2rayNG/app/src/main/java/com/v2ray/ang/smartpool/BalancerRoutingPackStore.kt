package com.v2ray.ang.smartpool

import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil

/**
 * Persistence of the routing packs harvested from JSON subscriptions ([BalancerRoutingPack]).
 *
 * One settings key holds the whole list ([PREF], JSON array), so the SmartPool screen can list the
 * packs of every subscription without knowing which one the pool points at ("Все группы"), and a
 * pack carries its [BalancerRoutingPack.sourceSubId] / [BalancerRoutingPack.sourceRemarks] to show
 * where it came from.
 *
 * On a successful parse of a subscription the packs of **that** subscription are replaced as a
 * whole and the packs of the others are left alone. The value is capped at [MAX_VALUE_BYTES].
 * The pure merge/select/trim helpers are static so they can be tested on the JVM without MMKV.
 */
object BalancerRoutingPackStore {

    const val PREF = "smartpool_balancer_routing_pack_v1"
    const val MAX_VALUE_BYTES = 256 * 1024
    const val MAX_TOTAL_PACKS = 128

    private const val TAG = SmartPoolConstants.TAG

    /** Packs currently stored; empty when MMKV is not ready or the value is unreadable. */
    fun list(): List<BalancerRoutingPack> {
        if (!MmkvManager.isInitialized) return emptyList()
        return parse(MmkvManager.decodeSettingsString(PREF))
    }

    fun parse(json: String?): List<BalancerRoutingPack> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            JsonUtil.fromJson(json, Array<BalancerRoutingPack>::class.java)?.toList().orEmpty()
        }.onFailure {
            LogUtil.w(TAG, "📦 [RoutingPack] Сохранённые паки не читаются, список пуст", it)
        }.getOrDefault(emptyList())
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
    }

    /**
     * Replaces the packs of [subId] with [packs], keeping the packs of other subscriptions.
     * A pack delivered again wins over the stored copy with the same id (fresh provenance).
     */
    fun mergeForSubscription(
        existing: List<BalancerRoutingPack>,
        subId: String,
        packs: List<BalancerRoutingPack>
    ): List<BalancerRoutingPack> {
        val fresh = packs
            .filter { it.id.isNotBlank() }
            .map { if (it.sourceSubId.isNullOrBlank()) it.copy(sourceSubId = subId) else it }
        val others = existing.filter { it.sourceSubId != subId && it.id.isNotBlank() }
        val merged = (fresh + others).distinctBy { it.id }
        return if (merged.size <= MAX_TOTAL_PACKS) merged else {
            LogUtil.w(TAG, "📦 [RoutingPack] Паков ${merged.size}, обрезано до $MAX_TOTAL_PACKS")
            merged.sortedByDescending { it.capturedAt }.take(MAX_TOTAL_PACKS)
        }
    }

    /** Packs for [ids] in the order of [ids]; unknown ids (a stale selection) are ignored. */
    fun selectFrom(packs: List<BalancerRoutingPack>, ids: Collection<String>): List<BalancerRoutingPack> {
        if (ids.isEmpty()) return emptyList()
        val byId = packs.associateBy { it.id }
        return ids.mapNotNull { byId[it.trim()] }.distinctBy { it.id }
    }

    /**
     * Keeps the serialized value within [maxBytes] by dropping the oldest packs
     * (`capturedAt`); returns `null` when even the newest pack alone exceeds the budget.
     */
    fun trimToSize(packs: List<BalancerRoutingPack>, maxBytes: Int = MAX_VALUE_BYTES): List<BalancerRoutingPack>? {
        if (packs.isEmpty()) return emptyList()
        var current = packs.toMutableList()
        while (current.isNotEmpty()) {
            val size = serializedSize(current)
            if (size <= maxBytes) return current
            val oldestIndex = current.indices.minByOrNull { current[it].capturedAt } ?: break
            current.removeAt(oldestIndex)
        }
        return null
    }

    private fun serializedSize(packs: List<BalancerRoutingPack>): Int =
        JsonUtil.toJson(packs).toByteArray(Charsets.UTF_8).size

    /**
     * Stores the packs of one subscription: replaces its previous packs, keeps the others, and
     * writes only when something actually changed.
     *
     * @return the number of packs of [subId] kept in the store (0 when nothing was stored, e.g.
     *   MMKV is not initialized or the subscription had no packs before and none now).
     */
    fun saveForSubscription(subId: String, subRemarks: String, packs: List<BalancerRoutingPack>): Int {
        if (subId.isBlank() || !MmkvManager.isInitialized) return 0
        val existing = list()
        val hadPacks = existing.any { it.sourceSubId == subId }
        if (packs.isEmpty() && !hadPacks) return 0
        val merged = mergeForSubscription(existing, subId, packs)
        val fitted = trimToSize(merged)
        if (fitted == null) {
            LogUtil.w(
                TAG,
                "📦 [RoutingPack] Паки подписки '$subRemarks' не сохранены: пак больше ${MAX_VALUE_BYTES / 1024} КБ"
            )
            return 0
        }
        if (fitted != existing) {
            MmkvManager.encodeSettings(PREF, JsonUtil.toJson(fitted))
        }
        val keptIds = packs.map { it.id }.toSet()
        return fitted.count { it.sourceSubId == subId && it.id in keptIds }
    }

    /** Packs for [ids] in the order of [ids]; unknown ids are ignored. */
    fun find(ids: Collection<String>): List<BalancerRoutingPack> = selectFrom(list(), ids)

    fun clear() {
        if (!MmkvManager.isInitialized) return
        MmkvManager.encodeSettings(PREF, "[]")
    }
}
