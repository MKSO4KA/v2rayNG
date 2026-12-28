package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmartPoolProbeStatsTest {

    private fun createNode(index: Int, name: String = "Node-$index"): ProfileItem {
        return ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.0.0.$index"
            serverPort = "443"
            remarks = name
        }
    }

    @Test
    fun testMarkProbeSeparatesUnprobedFromFailedProbe() {
        val node = SmartNodeState(createNode(1), localPort = 30001)

        // «Ещё не мерили»: счётчика нет, effectiveRTT = MAX_VALUE (прежнее поведение -1)
        assertEquals(0, node.probeCount)
        assertEquals(0L, node.lastProbeAt)
        assertFalse(node.lastProbeOk)
        assertEquals(Long.MAX_VALUE, node.effectiveRTT())

        node.markProbe(120L)
        assertEquals(1, node.probeCount)
        assertTrue(node.lastProbeOk)
        assertTrue(node.lastProbeAt > 0L)

        // «Мерили — не ответило»: счётчик растёт, lastProbeOk = false
        node.markProbe(-1L)
        assertEquals(2, node.probeCount)
        assertFalse(node.lastProbeOk)
        node.markProbe(0L)
        assertEquals(3, node.probeCount)
        assertFalse(node.lastProbeOk)
    }

    @Test
    fun testRecruiterMarksSlowLiveNodeButKeepsItOutOfStash() = runBlocking {
        val balancer = SmartPoolBalancer((1..12).map { createNode(it) })
        val byPort = balancer.listAll().associateBy { it.localPort }

        val leader = byPort.getValue(30001)
        leader.latencyMs = 50L
        balancer.setEarlyLeader(leader)
        for (port in 30002..30009) {
            val standby = byPort.getValue(port)
            standby.latencyMs = 60L + (port - 30002) * 10L // 60..130
            balancer.addEarlyStandby(standby)
        }
        assertEquals(8, balancer.getStandbyCount())
        assertEquals(130L, balancer.getWorstStandbyRTT())

        val slowPort = 30010
        val deadPort = 30011
        val recruiter = SmartPoolRecruiter(balancer, toleranceMs = 30.0) { port, _ ->
            if (port == slowPort) 400L else -1L
        }
        recruiter.runColdRecruitPass()

        // T4-2: живая, но медленная нода больше не остаётся «-1»
        val slow = balancer.listAll().first { it.localPort == slowPort }
        assertEquals(1, slow.probeCount)
        assertTrue(slow.lastProbeOk)
        assertEquals(400L, slow.latencyMs)
        assertEquals(0, slow.failCount)
        assertTrue(slow.lastSuccessTime > 0L)
        // ...но политика отбора не изменилась: в тёплый пул и стендби она не попала
        assertFalse(recruiter.warmStash.any { it.localPort == slowPort })
        assertEquals(8, balancer.getStandbyCount())

        // D4-остаток (отчёт 39): cutoff-таймаут рекрутёра — не проба liveness. Нода, не ответившая
        // за cutoff, не переводится в lastProbeOk=false и не получает probeCount: счётчики пробы
        // обновляет только успешный ответ (иначе короткий cutoff рушил /status.probe.aliveRatio).
        val dead = balancer.listAll().first { it.localPort == deadPort }
        assertEquals(0, dead.probeCount)
        assertFalse(dead.lastProbeOk)
        assertEquals(0L, dead.lastProbeAt)
        assertEquals(-1L, dead.latencyMs)
    }

    @Test
    fun testProbeActiveRingMarksEveryProbedNode() = runBlocking {
        val balancer = SmartPoolBalancer((1..4).map { createNode(it) })
        val prober = SmartPoolProber(balancer, probeFunc = { port, _ -> if (port == 30001) 90L else -1L })
        prober.probeActiveRing()

        val nodes = balancer.listAll().associateBy { it.localPort }
        assertEquals(1, nodes.getValue(30001).probeCount)
        assertTrue(nodes.getValue(30001).lastProbeOk)
        // Кольцо = лидер + стендби + тёплый пул; холодные ноды (30002..30004) не пробуются
        assertEquals(0, nodes.getValue(30002).probeCount)
        // Лидер ответил, его задержка записана
        assertEquals(90L, balancer.getCurrentLeader()?.latencyMs)
    }
}
