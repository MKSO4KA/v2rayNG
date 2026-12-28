package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * D3-2 (отчёт 39): ручной `GET /sweep` идёт на многопоточном `Dispatchers.IO` — блокирующие пробы
 * (`doProbe`, сокет) выполняются реально параллельно, `Semaphore(SWEEP_CONCURRENCY)` работает.
 *
 * При возврате к `runBlocking {}` без диспетчера пробы идут строго по одной, и тесты падают по
 * времени: 24 × 150 мс = 3 600 мс и 24 × 100 мс = 2 400 мс против порога 1 500 мс.
 */
class SmartPoolSweepParallelTest {

    private fun createNode(index: Int): ProfileItem {
        return ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.7.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
        }
    }

    @Test
    fun testSweepPathUsedByRespondSweepRunsBlockingProbesInParallel() {
        val balancer = SmartPoolBalancer((1..24).map { createNode(it) })
        // Блокирующая проба, как настоящая: держит поток 150 мс и отвечает положительным rtt.
        val prober = SmartPoolProber(balancer, probeFunc = { _, _ ->
            Thread.sleep(150L)
            120L
        })
        val server = SmartPoolStatusServer(balancer, null, prober = prober)

        val startedAt = System.currentTimeMillis()
        val result = server.sweepOnIo(prober)
        val elapsed = System.currentTimeMillis() - startedAt

        assertFalse(result.busy)
        assertEquals(24, result.total)
        assertEquals(24, result.alive)
        assertEquals(0, result.dead)
        assertEquals(0, result.unprobed)
        assertEquals(1.0, result.aliveRatio, 1e-9)
        // 24 ноды / 12 параллельно × 150 мс ≈ 300 мс; последовательно было бы ≥ 3 600 мс.
        assertTrue(
            elapsed < 1500L,
            "обмер обязан идти параллельно (ожидание ~300 мс, порог 1500 мс), факт: $elapsed мс"
        )
        assertFalse(prober.isSweepInFlight(), "single-flight должен освободиться после обмера")
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testHttpGetSweepEndpointAnswersWithinParallelBudget() {
        val balancer = SmartPoolBalancer((1..24).map { createNode(it) })
        val prober = SmartPoolProber(balancer, probeFunc = { _, _ ->
            Thread.sleep(100L)
            110L
        })
        val freePort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val server = SmartPoolStatusServer(balancer, null, port = freePort, prober = prober)

        val startedAt = System.currentTimeMillis()
        server.start()
        try {
            val response = httpSweep(freePort)
            val elapsed = System.currentTimeMillis() - startedAt

            assertTrue(
                response.startsWith("HTTP/1.1 200 OK"),
                "ожидался 200 OK, факт: ${response.lineSequence().firstOrNull()}"
            )
            val body = response.substringAfter("\r\n\r\n")
            val json = JsonUtil.fromJson(body, Map::class.java) as Map<String, Any?>
            assertEquals(24, (json["total"] as Number).toInt())
            assertEquals(24, (json["alive"] as Number).toInt())
            assertEquals(0, (json["dead"] as Number).toInt())
            assertTrue((json["elapsedMs"] as Number).toLong() > 0L)
            // 24 ноды / 12 × 100 мс ≈ 200 мс (+ старт сервера); последовательно было бы ≥ 2 400 мс.
            assertTrue(
                elapsed < 1500L,
                "GET /sweep обязан уложиться в параллельный бюджет (порог 1500 мс), факт: $elapsed мс"
            )
        } finally {
            server.stop()
        }
    }

    /** Шлёт `GET /sweep` на локальный порт (с коротким ожиданием поднятия сокета) и читает ответ целиком. */
    private fun httpSweep(port: Int): String {
        val deadline = System.currentTimeMillis() + 5000L
        var lastError: Exception? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { socket ->
                    socket.soTimeout = 15000
                    socket.connect(InetSocketAddress("127.0.0.1", port), 1000)
                    val out = socket.getOutputStream()
                    out.write(("GET /sweep HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return socket.getInputStream().readBytes().toString(Charsets.UTF_8)
                }
            } catch (e: Exception) {
                lastError = e
                Thread.sleep(20L)
            }
        }
        throw AssertionError("не удалось получить ответ /sweep на 127.0.0.1:$port: ${lastError?.javaClass?.simpleName}", lastError)
    }
}
