package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch

/**
 * D3 (отчёт 37): полное время одной пробы ограничено `timeoutMs` (дедлайн на всю пробу,
 * а не отдельный таймаут на каждое блокирующее чтение).
 */
class SmartPoolSweepDeadlineTest {

    private fun createNode(index: Int): ProfileItem {
        return ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.4.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
        }
    }

    @Test
    fun testRemainingMsReturnsBudgetLeft() {
        assertEquals(600, SmartPoolProber.remainingMs(1000L, 400L))
        assertEquals(0, SmartPoolProber.remainingMs(1000L, 1000L))
        assertEquals(-500, SmartPoolProber.remainingMs(1000L, 1500L))
        assertEquals(Int.MAX_VALUE, SmartPoolProber.remainingMs(Long.MAX_VALUE, 0L))
        assertEquals(Int.MIN_VALUE, SmartPoolProber.remainingMs(0L, Long.MAX_VALUE))
    }

    @Test
    fun testProbeOfSilentServerStaysInsideTimeout() {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val accepted = CountDownLatch(1)
        val serverThread = Thread {
            runCatching {
                server.accept().use {
                    accepted.countDown()
                    // «Молчащий» сервер: соединение принято, ответа нет — проба обязана выйти по таймауту.
                    Thread.sleep(5000)
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()
        try {
            val prober = SmartPoolProber(SmartPoolBalancer(emptyList()))
            val startedAt = System.currentTimeMillis()
            val rtt = prober.probeLocalSocks(server.localPort, timeoutMs = 300L)
            val elapsed = System.currentTimeMillis() - startedAt

            assertEquals(-1L, rtt, "молчащий сервер не должен считаться живой нодой")
            assertTrue(
                elapsed < 1500L,
                "проба обязана уложиться в timeoutMs=300 (запас на планировщик), факт: ${elapsed} мс"
            )
        } finally {
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun testFullSweepWithSlowProbeFuncFinishesAndCountsDeadNodes() = runBlocking {
        val balancer = SmartPoolBalancer((1..4).map { createNode(it) })
        // Медленный прогбер: спит дольше timeoutMs и отвечает -1 — обмер всё равно завершается.
        val prober = SmartPoolProber(balancer, probeFunc = { _, timeoutMs ->
            Thread.sleep(timeoutMs.coerceAtMost(40L))
            -1L
        })

        val startedAt = System.currentTimeMillis()
        val result = prober.fullSweep(timeoutMs = 30L, concurrency = 2)
        val elapsed = System.currentTimeMillis() - startedAt

        assertFalse(result.busy)
        assertEquals(4, result.total)
        assertEquals(0, result.alive)
        assertEquals(4, result.dead)
        assertEquals(0, result.unprobed)
        assertEquals(0.0, result.aliveRatio, 1e-9)
        assertEquals(4, result.deadByProtocol["vless"])
        assertEquals(0, (result.byProtocol.getValue("vless")["alive"] as Number).toInt())
        assertTrue(elapsed < 5000L, "обмер с медленными пробами должен завершиться, факт: $elapsed мс")
        assertFalse(prober.isSweepInFlight(), "single-flight должен освободиться после обмера")
        assertTrue(balancer.listAll().all { it.probeCount == 1 && !it.lastProbeOk })
    }

    @Test
    fun testFullSweepSingleFlightIsNotBrokenBySlowProbes() = runBlocking {
        val balancer = SmartPoolBalancer((1..3).map { createNode(it) })
        val prober = SmartPoolProber(balancer, probeFunc = { _, _ ->
            Thread.sleep(120L)
            90L
        })
        val first = prober.fullSweep(timeoutMs = 200L, concurrency = 3)
        assertFalse(first.busy, "первый обмер проходит; single-flight уже освобождён после завершения")
        assertEquals(3, first.alive)

        // После завершения обмера single-flight свободен — второй вызов снова проходит
        val second = prober.fullSweep(timeoutMs = 200L, concurrency = 3)
        assertFalse(second.busy)
        assertEquals(3, second.total)
        assertFalse(prober.isSweepInFlight())
    }
}
