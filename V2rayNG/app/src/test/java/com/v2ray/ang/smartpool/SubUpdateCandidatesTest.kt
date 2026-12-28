package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T6-4: порядок кандидатов на обновление через ноды пула (чистая функция без Android):
 * лидер → стендби по latencyMs → живые → холодные, без дублей по порту и без чёрных нод.
 */
class SubUpdateCandidatesTest {

    private fun node(port: Int, latency: Long, name: String = "Node-$port") =
        SubUpdateNode(key = "hash-$port", remarks = name, localPort = port, latencyMs = latency)

    @Test
    fun testLeaderComesFirstThenStandbysByLatencyThenAliveThenCold() {
        val leader = node(30001, 500)
        val hot = listOf(node(30003, 200), node(30002, 100))
        val alive = listOf(node(30005, 900), node(30004, 300))
        val cold = listOf(node(30006, 0), node(30007, -1))

        val plan = SubUpdateCandidates.plan(leader, hot, alive, cold)

        assertEquals(listOf(30001, 30002, 30003, 30004, 30005, 30006, 30007), plan.map { it.localPort })
        assertEquals(30001, plan.first().localPort, "лидер всегда первым")
    }

    @Test
    fun testDeadAndCoolingDownNodesAreExcludedByCaller() {
        // Живые/стендби фильтруются в SmartPoolManager (isAvailable && latencyMs > 0); холодные — отдельно.
        val plan = SubUpdateCandidates.plan(
            leader = node(30001, 100),
            hot = emptyList(),
            alive = listOf(node(30010, 50)),
            cold = listOf(node(30011, -1))
        )
        assertEquals(listOf(30001, 30010, 30011), plan.map { it.localPort })
    }

    @Test
    fun testNoDuplicatePortsEvenIfNodeAppearsInSeveralLists() {
        val leader = node(30001, 100)
        val plan = SubUpdateCandidates.plan(
            leader = leader,
            hot = listOf(node(30001, 100), node(30002, 200)),
            alive = listOf(node(30002, 200), node(30003, 300)),
            cold = listOf(node(30003, 300), node(30001, 100))
        )
        assertEquals(listOf(30001, 30002, 30003), plan.map { it.localPort })
        assertEquals(plan.size, plan.map { it.localPort }.toSet().size)
    }

    @Test
    fun testBlacklistedNodesAreSkipped() {
        val plan = SubUpdateCandidates.plan(
            leader = node(30001, 100),
            hot = listOf(node(30002, 200)),
            alive = listOf(node(30003, 300)),
            isBlacklisted = { key -> key == "hash-30001" || key == "hash-30003" }
        )
        assertEquals(listOf(30002), plan.map { it.localPort })
    }

    @Test
    fun testLimitIsRespected() {
        val all = (0 until 40).map { node(30001 + it, it.toLong() + 1) }
        val plan = SubUpdateCandidates.plan(
            leader = all.first(),
            hot = all.subList(1, 10),
            alive = all.subList(10, 40),
            limit = SubUpdateLimits.MAX_NODE_ATTEMPTS
        )
        assertEquals(SubUpdateLimits.MAX_NODE_ATTEMPTS, plan.size)
        assertEquals(30001, plan.first().localPort)

        assertTrue(SubUpdateCandidates.plan(all.first(), all.subList(1, 10), all.subList(10, 40), limit = 0).isEmpty())
        assertEquals(3, SubUpdateCandidates.plan(all.first(), all.subList(1, 10), all.subList(10, 40), limit = 3).size)
    }

    @Test
    fun testEmptyInputGivesEmptyPlan() {
        assertTrue(SubUpdateCandidates.plan(null, emptyList(), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun testSingleLeaderOnly() {
        val plan = SubUpdateCandidates.plan(node(30001, 50), emptyList(), emptyList())
        assertEquals(1, plan.size)
        assertEquals("Node-30001", plan.first().remarks)
        assertFalse(plan.first().remarks.isBlank())
    }

    @Test
    fun testManagerWithoutBalancerGivesEmptyCandidates() {
        // Пул не запущен (balancer == null) — кандидатов нет, каскад уходит в эфемерный уровень.
        val candidates = SmartPoolManager.getPoolUpdateCandidates()
        assertTrue(candidates.isEmpty())
    }
}
