package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T15-3 (отчёт 95): аддитивные ключи `/status.pool` — `distinctPorts`, `stale`, `duplicatePorts`.
 * Старые ключи секции `pool` не меняются.
 */
class SmartPoolStatusPoolPortsTest {

    private fun createNode(index: Int): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.2.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
        }

    @Suppress("UNCHECKED_CAST")
    private fun poolSection(balancer: SmartPoolBalancer): Map<String, Any?> {
        val json = SmartPoolStatusServer(balancer, null).buildStatusJson()
        val map = JsonUtil.fromJson(json, Map::class.java)
        assertNotNull(map, "/status должен быть валидным JSON")
        return (map as Map<String, Any?>)["pool"] as Map<String, Any?>
    }

    @Test
    fun testPoolSectionKeepsLegacyKeysAndAddsPortLayoutKeys() {
        val balancer = SmartPoolBalancer((1..4).map { createNode(it) })
        val pool = poolSection(balancer)

        listOf("total", "available", "inCooldown", "activeConnections", "baselineLatencyMs").forEach {
            assertTrue(pool.containsKey(it), "pool должен сохранять ключ '$it'")
        }
        assertEquals(4, (pool["total"] as Number).toInt())
        assertEquals(4, (pool["distinctPorts"] as Number).toInt())
        assertEquals(0, (pool["stale"] as Number).toInt())
        assertEquals(0, (pool["duplicatePorts"] as Number).toInt())
    }

    @Test
    fun testDuplicatePortsAndStaleAreVisible() {
        val balancer = SmartPoolBalancer((1..4).map { createNode(it) })
        val nodes = balancer.listAll()
        // Имитируем коллизию портов (как было до T15-1) и удержанную «старую» ноду.
        nodes[1].localPort = nodes[0].localPort
        nodes[3].isStale = true

        val pool = poolSection(balancer)
        assertEquals(4, (pool["total"] as Number).toInt())
        assertEquals(3, (pool["distinctPorts"] as Number).toInt())
        assertEquals(1, (pool["duplicatePorts"] as Number).toInt())
        assertEquals(1, (pool["stale"] as Number).toInt())
    }
}
