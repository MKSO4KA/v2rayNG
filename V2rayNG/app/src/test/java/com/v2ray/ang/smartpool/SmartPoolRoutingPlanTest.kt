package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmartPoolRoutingPlanTest {

    private fun pack(id: String, label: String, subRemarks: String, rules: Int) = BalancerRoutingPack(
        id = id,
        label = label,
        sourceSubId = "sub-1",
        sourceRemarks = subRemarks,
        rules = (1..rules).map { mapOf("domain" to listOf("domain:d$it.example"), "outboundTag" to "direct") }
    )

    @Test
    fun parseIdsTrimsDropsBlankAndDuplicates() {
        assertEquals(listOf("rp_a", "rp_b"), SmartPoolRoutingPlan.parseIds(" rp_a , ,rp_b,rp_a "))
        assertTrue(SmartPoolRoutingPlan.parseIds(null).isEmpty())
        assertTrue(SmartPoolRoutingPlan.parseIds("  ").isEmpty())
    }

    @Test
    fun optionsCarryTheBalancerTheSubscriptionAndTheRuleCount() {
        val options = SmartPoolRoutingPlan.options(listOf(pack("rp_a", "Balancer A", "Import sub", 7)))

        assertEquals(1, options.size)
        assertEquals("rp_a", options.single().id)
        assertEquals("Balancer A", options.single().label)
        assertEquals("Import sub", options.single().sourceRemarks)
        assertEquals(7, options.single().ruleCount)
    }

    @Test
    fun applySelectionMapsOnlyTheSelectedPacksAndIgnoresUnknownIds() {
        val store = listOf(pack("rp_a", "A", "sub", 2), pack("rp_b", "B", "sub", 3))
        val mapped = SmartPoolRoutingPlan.applySelection("rp_a,rp_unknown") { ids ->
            BalancerRoutingPackStore.selectFrom(store, ids)
        }

        assertEquals(2, mapped.added, "only the rules of rp_a are mapped")
    }

    @Test
    fun emptySelectionMapsNothing() {
        val mapped = SmartPoolRoutingPlan.applySelection(null) { error("the store must not be read") }

        assertEquals(0, mapped.added)
        assertTrue(mapped.rules.isEmpty())
    }

    @Test
    fun statusSummaryIsZeroWithoutSelection() {
        val summary = SmartPoolRoutingPlan.statusSummary("")

        assertEquals(0, summary["packs"])
        assertEquals(0, summary["rules"])
    }
}
