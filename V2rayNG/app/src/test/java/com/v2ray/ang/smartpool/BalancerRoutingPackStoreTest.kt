package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pure merge/select/trim logic of the routing pack store. MMKV is not initialized in the JVM
 * tests, so [BalancerRoutingPackStore.saveForSubscription] is expected to be a no-op there.
 */
class BalancerRoutingPackStoreTest {

    private fun pack(id: String, subId: String, subRemarks: String = "sub", rules: Int = 1, capturedAt: Long = 1L) =
        BalancerRoutingPack(
            id = id,
            label = "balancer-$id",
            sourceSubId = subId,
            sourceRemarks = subRemarks,
            rules = (1..rules).map { mapOf("domain" to listOf("domain:d$it.example"), "outboundTag" to "direct") },
            capturedAt = capturedAt
        )

    @Test
    fun mergeReplacesOnlyThePacksOfItsOwnSubscription() {
        val existing = listOf(pack("rp_a", "sub-1"), pack("rp_b", "sub-2"))

        val merged = BalancerRoutingPackStore.mergeForSubscription(existing, "sub-1", listOf(pack("rp_c", "sub-1")))

        assertEquals(listOf("rp_c", "rp_b"), merged.map { it.id })
        assertTrue(merged.none { it.id == "rp_a" }, "the pack of the refreshed subscription is gone")
        assertTrue(merged.any { it.id == "rp_b" && it.sourceSubId == "sub-2" })
    }

    @Test
    fun mergeKeepsOneCopyOfAPackAndPrefersTheFreshProvenance() {
        val existing = listOf(pack("rp_a", "sub-1", subRemarks = "old name"))

        val merged = BalancerRoutingPackStore.mergeForSubscription(existing, "sub-2", listOf(pack("rp_a", "sub-2", subRemarks = "new name")))

        assertEquals(1, merged.size)
        assertEquals("new name", merged.single().sourceRemarks)
        assertEquals("sub-2", merged.single().sourceSubId)
    }

    @Test
    fun selectKeepsTheOrderOfTheIdsAndIgnoresUnknownOnes() {
        val packs = listOf(pack("rp_a", "sub-1"), pack("rp_b", "sub-1"), pack("rp_c", "sub-2"))

        val selected = BalancerRoutingPackStore.selectFrom(packs, listOf("rp_c", "rp_gone", "rp_a"))

        assertEquals(listOf("rp_c", "rp_a"), selected.map { it.id })
        assertTrue(BalancerRoutingPackStore.selectFrom(packs, emptyList()).isEmpty())
    }

    @Test
    fun trimToSizeDropsTheOldestPacksFirst() {
        val packs = listOf(
            pack("rp_old", "sub-1", capturedAt = 100L, rules = 5),
            pack("rp_mid", "sub-1", capturedAt = 200L, rules = 5),
            pack("rp_new", "sub-1", capturedAt = 300L, rules = 5)
        )
        val fullSize = com.v2ray.ang.util.JsonUtil.toJson(packs).toByteArray(Charsets.UTF_8).size

        val trimmed = BalancerRoutingPackStore.trimToSize(packs, fullSize / 2)

        assertNotNull(trimmed)
        assertEquals(listOf("rp_new"), trimmed?.map { it.id })
        assertNull(BalancerRoutingPackStore.trimToSize(packs, 10), "a single pack above the budget gives no pack")
    }

    @Test
    fun saveIsANoOpWithoutMmkv() {
        val saved = BalancerRoutingPackStore.saveForSubscription("sub-1", "Import sub", listOf(pack("rp_a", "sub-1")))

        assertEquals(0, saved)
        assertTrue(BalancerRoutingPackStore.list().isEmpty())
        assertTrue(BalancerRoutingPackStore.find(listOf("rp_a")).isEmpty())
    }
}
