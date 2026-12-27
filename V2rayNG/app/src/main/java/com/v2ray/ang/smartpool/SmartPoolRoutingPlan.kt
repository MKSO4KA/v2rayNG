package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.util.LogUtil

/**
 * Glue between the stored routing packs, the SmartPool screen and the config builders: the list of
 * selectable packs, the CSV of ids a pool profile carries in
 * [com.v2ray.ang.dto.entities.ProfileItem.smartPoolRoutingPackIds], and the mapping of the
 * selection into pool rules with the single INFO line the acceptance looks for.
 */
object SmartPoolRoutingPlan {

    /** One selectable pack as the pool editor shows it: which balancer and which subscription. */
    data class PackOption(
        val id: String,
        val label: String,
        val sourceRemarks: String,
        val ruleCount: Int
    )

    /** CSV of pack ids → ordered, blank-free, unique ids. */
    fun parseIds(csv: String?): List<String> =
        csv.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun options(packs: List<BalancerRoutingPack>): List<PackOption> =
        packs.map { PackOption(id = it.id, label = it.label, sourceRemarks = it.sourceRemarks, ruleCount = it.ruleCount()) }

    /** The packs a pool editor can offer today, in store order. */
    fun packOptions(): List<PackOption> = options(BalancerRoutingPackStore.list())

    /**
     * Maps the selection of a pool profile into routing rules of the pool config.
     *
     * @param packIdsCsv `ProfileItem.smartPoolRoutingPackIds`.
     * @param reader where the packs come from — injectable for tests, the store by default.
     */
    fun applySelection(
        packIdsCsv: String?,
        reader: (Collection<String>) -> List<BalancerRoutingPack> = BalancerRoutingPackStore::find
    ): BalancerRoutingMapper.MappedRouting {
        val ids = parseIds(packIdsCsv)
        if (ids.isEmpty()) return BalancerRoutingMapper.map(emptyList())
        val packs = reader(ids)
        val missing = ids.filter { id -> packs.none { it.id == id } }
        if (missing.isNotEmpty()) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: routing packs not found (stale selection ignored): ${missing.joinToString(",")}"
            )
        }
        if (packs.isEmpty()) return BalancerRoutingMapper.map(emptyList())
        val mapped = BalancerRoutingMapper.map(packs)
        LogUtil.i(
            SmartPoolConstants.TAG,
            "SmartPool: routing packs applied: packs=${packs.size}, selected=${packs.joinToString(",") { it.id }}, " +
                "added=${mapped.added}, dropped=${mapped.droppedCount()} (${mapped.droppedDetail()}), capped=${mapped.capped}"
        )
        return mapped
    }

    /** Convenience for the config builders: the rules of the selection, nothing when nothing is selected. */
    fun rulesFor(packIdsCsv: String?): List<RulesBean> = applySelection(packIdsCsv).rules

    /**
     * Compact summary for `/status` (В6): how many packs the pool selected and how many rules they
     * give. Never throws, so the status endpoint keeps answering even if the store is broken.
     */
    fun statusSummary(packIdsCsv: String?): Map<String, Any?> {
        return runCatching {
            val ids = parseIds(packIdsCsv)
            if (ids.isEmpty()) {
                mapOf<String, Any?>("packs" to 0, "rules" to 0)
            } else {
                val mapped = applySelection(packIdsCsv)
                mapOf<String, Any?>("packs" to parseIds(packIdsCsv).size, "rules" to mapped.added)
            }
        }.getOrDefault(mapOf("packs" to 0, "rules" to 0))
    }
}
