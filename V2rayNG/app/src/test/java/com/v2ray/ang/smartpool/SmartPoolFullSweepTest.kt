package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SmartPoolFullSweepTest {

    private fun createNode(index: Int, type: EConfigType = EConfigType.VLESS): ProfileItem {
        return ProfileItem.create(type).apply {
            server = "10.2.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testFullSweepCountsAliveRatioAndProtocolsWithoutTouchingLeader() = runBlocking {
        val profiles = (1..9).map { createNode(it, EConfigType.VLESS) } + createNode(10, EConfigType.HYSTERIA2)
        val balancer = SmartPoolBalancer(profiles)
        val deadPort = 30010 // 10-я нода — hysteria2, «не ответила»
        val leaderBefore = balancer.getCurrentLeader()?.localPort
        assertEquals(30001, leaderBefore)

        val prober = SmartPoolProber(balancer, probeFunc = { port, _ ->
            if (port == deadPort) -1L else 100L + (port - 30001)
        })
        val result = prober.fullSweep(timeoutMs = 50L, concurrency = 4)

        assertFalse(result.busy)
        assertEquals(10, result.total)
        assertEquals(9, result.alive)
        assertEquals(1, result.dead)
        assertEquals(0, result.unprobed)
        assertEquals(0.9, result.aliveRatio, 1e-9)

        val byProtocol = result.byProtocol
        val vless = byProtocol.getValue("vless")
        assertEquals(9, (vless["total"] as Number).toInt())
        assertEquals(9, (vless["alive"] as Number).toInt())
        assertEquals(0, (vless["dead"] as Number).toInt())
        val hysteria2 = byProtocol.getValue("hysteria2")
        assertEquals(1, (hysteria2["total"] as Number).toInt())
        assertEquals(0, (hysteria2["alive"] as Number).toInt())
        assertEquals(1, (hysteria2["dead"] as Number).toInt())
        assertEquals(1, result.deadByProtocol["hysteria2"])
        assertEquals(0, result.deadByProtocol["vless"])
        assertEquals(10, (result.byNetwork.getValue("tcp")["total"] as Number).toInt())

        // T4-4: политика лидера/стендби не меняется
        assertEquals(leaderBefore, balancer.getCurrentLeader()?.localPort)
        assertEquals(0, balancer.getStandbyCount())

        // Полный обмер прошёл по всем нодам: счётчики, задержки, отметки времени
        val all = balancer.listAll()
        assertTrue(all.all { it.probeCount == 1 })
        assertTrue(all.all { it.lastProbeAt > 0L })
        val first = all.first { it.localPort == 30001 }
        assertEquals(100L, first.latencyMs)
        assertTrue(first.lastProbeOk)
        val dead = all.first { it.localPort == deadPort }
        assertFalse(dead.lastProbeOk)
        // Не ответившая нода не «обнуляется» — прежняя latencyMs сохраняется (см. отчёт 34, §5)
        assertEquals(-1L, dead.latencyMs)

        // JSON-форма ответа /sweep: ровно ожидаемые ключи
        val json = result.toJsonMap()
        listOf("elapsedMs", "total", "alive", "dead", "unprobed", "aliveRatio", "byProtocol", "byNetwork", "deadByProtocol").forEach {
            assertTrue(json.containsKey(it), "/sweep должен содержать ключ '$it'")
        }
        assertTrue(json["aliveRatio"] is Double)
    }

    @Test
    fun testSecondSweepIsBusyWhileFirstIsInFlight() = runBlocking {
        val balancer = SmartPoolBalancer((1..3).map { createNode(it) })
        val release = CountDownLatch(1)
        val prober = SmartPoolProber(balancer, probeFunc = { _, _ ->
            release.await(5, TimeUnit.SECONDS)
            120L
        })

        val first = CompletableDeferred<SweepResult>()
        val job = launch(Dispatchers.Default) { first.complete(prober.fullSweep(timeoutMs = 50L, concurrency = 2)) }

        val deadline = System.currentTimeMillis() + 5000
        while (!prober.isSweepInFlight() && System.currentTimeMillis() < deadline) {
            delay(10)
        }
        assertTrue(prober.isSweepInFlight(), "Первый обмер должен быть в полёте")

        // single-flight: второй вызов не запускает второй обмер
        val second = prober.fullSweep(timeoutMs = 50L, concurrency = 2)
        assertTrue(second.busy)
        assertEquals(0, second.total)

        release.countDown()
        val finished = first.await()
        job.join()

        assertFalse(finished.busy)
        assertEquals(3, finished.total)
        assertEquals(3, finished.alive)
        assertEquals(1.0, finished.aliveRatio, 1e-9)
        assertFalse(prober.isSweepInFlight(), "После завершения single-flight должен освободиться")
    }

    @Test
    fun testFullSweepSurvivesThrowingProbeFunc() = runBlocking {
        val balancer = SmartPoolBalancer((1..3).map { createNode(it) })
        val prober = SmartPoolProber(balancer, probeFunc = { port, _ ->
            if (port == 30002) throw IllegalStateException("boom") else 80L
        })
        val result = prober.fullSweep(timeoutMs = 50L, concurrency = 2)
        assertFalse(result.busy)
        assertEquals(3, result.total)
        assertEquals(2, result.alive)
        assertEquals(1, result.dead)
        assertEquals(0, result.unprobed)
        assertEquals(0.67, result.aliveRatio, 1e-9)
    }
}
