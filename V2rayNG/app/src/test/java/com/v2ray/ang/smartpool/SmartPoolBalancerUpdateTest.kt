package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T15-1 (отчёт 95): пересборка состава пула при обновлении подписки.
 * Порты позиционные (`BASE_POOL_PORT + индекс`), состояние переносится по hash, удержанные
 * «старые» ноды помечаются `isStale` и вытесняются первыми.
 */
class SmartPoolBalancerUpdateTest {

    private fun node(i: Int, remarks: String = "Node-$i"): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.${i / 250}.${i % 250}.1"
            serverPort = "443"
            password = "pwd-$i"
            this.remarks = remarks
        }

    private fun SmartPoolBalancer.markAllHealthy(latency: Long = 100L) {
        listAll().forEach {
            it.latencyMs = latency
            it.lastProbeOk = true
            it.probeCount = 1
        }
    }

    @Test
    fun testFullPoolPlusNewNodesGetsUniquePositionalPorts() {
        val limit = 16
        val balancer = SmartPoolBalancer((1..limit).map { node(it) }, maxPortLimit = limit)
        balancer.markAllHealthy()

        val replacement = (101..(100 + limit)).map { node(it) }
        assertTrue(balancer.differentialUpdate(replacement), "Полная замена состава должна вернуть true")

        val nodes = balancer.listAll()
        assertEquals(limit, nodes.size)
        val ports = nodes.map { it.localPort }
        assertEquals(limit, ports.distinct().size, "Порты всех нод должны быть уникальны")
        assertEquals((0 until limit).map { SmartPoolConstants.BASE_POOL_PORT + it }, ports)
        assertEquals(0, nodes.count { it.isStale }, "Старым нодам не хватило места — все вытеснены")
    }

    @Test
    fun testPartialReplacementKeepsPortsUnique() {
        // Сценарий дефекта Д-1 (отчёт 94): лимит заполнен, часть нод совпала, часть новая.
        val limit = 8
        val balancer = SmartPoolBalancer((1..limit).map { node(it) }, maxPortLimit = limit)
        balancer.markAllHealthy()

        val update = (1..4).map { node(it) } + (101..104).map { node(it) }
        assertTrue(balancer.differentialUpdate(update))

        val nodes = balancer.listAll()
        assertEquals(limit, nodes.size)
        val ports = nodes.map { it.localPort }
        assertEquals(limit, ports.distinct().size, "Дублей портов быть не должно")
        assertEquals((0 until limit).map { SmartPoolConstants.BASE_POOL_PORT + it }, ports)
    }

    @Test
    fun testOldLiveNodesRetainedWithinLimitAsStaleAndEvictedFirst() {
        val limit = 4
        val balancer = SmartPoolBalancer((1..limit).map { node(it) }, maxPortLimit = limit)
        balancer.markAllHealthy()

        // Подписка даёт меньше лимита: 2 новых узла при лимите 4.
        assertTrue(balancer.differentialUpdate(listOf(node(10), node(11))))
        val afterFirst = balancer.listAll()
        assertEquals(4, afterFirst.size, "Пул добирается старыми живыми нодами до лимита")
        assertEquals(2, afterFirst.count { !it.isStale })
        assertEquals(2, afterFirst.count { it.isStale })
        assertTrue(afterFirst.filter { it.isStale }.all { it.profile.remarks in (1..4).map { i -> "Node-$i" } })
        assertEquals(
            (0 until limit).map { SmartPoolConstants.BASE_POOL_PORT + it },
            afterFirst.map { it.localPort },
            "Порты остаются позиционными 30001..30004"
        )

        // Следующее обновление приносит ещё 2 новых узла: stale-ноды вытесняются первыми.
        assertTrue(balancer.differentialUpdate(listOf(node(10), node(11), node(12), node(13))))
        val afterSecond = balancer.listAll()
        assertEquals(4, afterSecond.size)
        assertEquals(0, afterSecond.count { it.isStale })
        assertEquals(setOf("Node-10", "Node-11", "Node-12", "Node-13"), afterSecond.map { it.profile.remarks }.toSet())

        // Вернувшаяся в подписку удержанная нода перестаёт быть stale.
        assertTrue(balancer.differentialUpdate(listOf(node(11), node(12), node(13), node(1))))
        val afterThird = balancer.listAll()
        assertEquals(4, afterThird.size)
        val returned = afterThird.first { it.profile.remarks == "Node-1" }
        assertFalse(returned.isStale, "Нода, вернувшаяся в подписку, снова обычная")
    }

    @Test
    fun testDeadNodeIsNeverRetained() {
        val limit = 4
        val balancer = SmartPoolBalancer((1..limit).map { node(it) }, maxPortLimit = limit)
        balancer.markAllHealthy()
        val dead = balancer.listAll().first { it.profile.remarks == "Node-3" }
        dead.failCount = SmartPoolConstants.MAX_CONSECUTIVE_FAILS
        val deadHash = dead.hash

        assertTrue(balancer.differentialUpdate(listOf(node(1))))
        val nodes = balancer.listAll()
        assertEquals(3, nodes.size, "1 совпавшая + 2 живых удержанных; мёртвая не удерживается")
        assertTrue(nodes.none { it.hash == deadHash }, "Нода с failCount >= 24 не удерживается никогда")
        assertTrue(nodes.none { it.profile.remarks == "Node-3" })
        assertEquals(2, nodes.count { it.isStale })
    }

    @Test
    fun testMatchedNodeKeepsStateAndNewNodeStartsFresh() {
        val balancer = SmartPoolBalancer(listOf(node(1), node(2)))
        val matched = balancer.listAll().first { it.profile.remarks == "Node-1" }
        matched.latencyMs = 123L
        matched.failCount = 5
        matched.cooldownUntil = System.currentTimeMillis() + 60_000L
        matched.probeCount = 3
        matched.lastProbeOk = true

        assertTrue(balancer.differentialUpdate(listOf(node(1), node(9))))
        val after = balancer.listAll()
        assertEquals(2, after.size, "Node-2 не измерялась и не удерживается")
        val matchedAfter = after.first { it.profile.remarks == "Node-1" }
        assertEquals(123L, matchedAfter.latencyMs)
        assertEquals(0, matchedAfter.failCount)
        assertEquals(0L, matchedAfter.cooldownUntil)
        assertEquals(3, matchedAfter.probeCount)
        assertFalse(matchedAfter.isStale)
        assertEquals(SmartPoolConstants.BASE_POOL_PORT, matchedAfter.localPort)
        assertTrue(matchedAfter.isAvailable(), "Сброшенный cooldown делает ноду доступной")

        val fresh = after.first { it.profile.remarks == "Node-9" }
        assertEquals(-1L, fresh.latencyMs)
        assertEquals(0, fresh.failCount)
        assertEquals(0, fresh.probeCount)
        assertEquals(0L, fresh.cooldownUntil)
        assertFalse(fresh.isStale)
        assertEquals(SmartPoolConstants.BASE_POOL_PORT + 1, fresh.localPort)
    }

    @Test
    fun testFastPathKeepsLeaderAndLatency() {
        val balancer = SmartPoolBalancer(listOf(node(1), node(2), node(3)))
        val leader = balancer.getCurrentLeader()!!
        leader.latencyMs = 77L
        leader.probeCount = 2
        val portsBefore = balancer.listAll().map { it.localPort }

        assertFalse(balancer.differentialUpdate(listOf(node(1), node(2), node(3))), "Тот же состав — fast path")

        assertEquals(leader.hash, balancer.getCurrentLeader()?.hash)
        assertEquals(77L, balancer.getCurrentLeader()?.latencyMs)
        assertEquals(2, balancer.getCurrentLeader()?.probeCount)
        assertEquals(portsBefore, balancer.listAll().map { it.localPort })
        assertEquals(0, balancer.listAll().count { it.isStale })
    }
}
