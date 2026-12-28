package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmartPoolStatusProbeSectionTest {

    private fun createNode(index: Int, type: EConfigType = EConfigType.VLESS, network: String? = null): ProfileItem {
        return ProfileItem.create(type).apply {
            server = "10.1.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
            this.network = network
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun statusMap(balancer: SmartPoolBalancer): Map<String, Any?> {
        val server = SmartPoolStatusServer(balancer, null)
        val json = server.buildStatusJson()
        val map = JsonUtil.fromJson(json, Map::class.java)
        assertNotNull(map, "/status должен быть валидным JSON")
        return map as Map<String, Any?>
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testProbeSectionAnswersAliveRatioAndKeepsLegacyKeys() {
        val balancer = SmartPoolBalancer(
            listOf(
                createNode(1, EConfigType.VLESS, "tcp"),
                createNode(2, EConfigType.VLESS, "xhttp"),
                createNode(3, EConfigType.HYSTERIA2, "tcp"),
                createNode(4, EConfigType.HYSTERIA2, "tcp")
            )
        )
        val nodes = balancer.listAll().associateBy { it.localPort }
        nodes.getValue(30001).markProbe(100L)
        nodes.getValue(30001).latencyMs = 100L
        nodes.getValue(30002).markProbe(-1L)

        val map = statusMap(balancer)

        // T-auto: старые ключи /status на месте (формат только расширяется)
        listOf("leader", "standbys", "stash", "cold", "recruiter", "pool", "memory").forEach { key ->
            assertTrue(map.containsKey(key), "/status должен сохранять ключ '$key'")
        }
        val pool = map["pool"] as Map<String, Any?>
        assertEquals(4, (pool["total"] as Number).toInt())
        assertTrue((map["leader"] as Map<String, Any?>)["port"] != null)

        // T4-3: новая секция probe
        val probe = map["probe"] as Map<String, Any?>
        assertEquals(4, (probe["total"] as Number).toInt())
        assertEquals(2, (probe["probed"] as Number).toInt())
        assertEquals(2, (probe["unprobed"] as Number).toInt())
        assertEquals(1, (probe["alive"] as Number).toInt())
        assertEquals(1, (probe["dead"] as Number).toInt())
        assertTrue(probe["aliveRatio"] is Number, "aliveRatio должен быть числом, не строкой")
        assertEquals(0.25, (probe["aliveRatio"] as Number).toDouble(), 1e-9)

        val byProtocol = probe["byProtocol"] as Map<String, Any?>
        val vless = byProtocol["vless"] as Map<String, Any?>
        assertEquals(2, (vless["total"] as Number).toInt())
        assertEquals(1, (vless["alive"] as Number).toInt())
        assertEquals(1, (vless["dead"] as Number).toInt())
        assertEquals(0, (vless["unprobed"] as Number).toInt())
        assertEquals(0.5, (vless["aliveRatio"] as Number).toDouble(), 1e-9)
        val hysteria2 = byProtocol["hysteria2"] as Map<String, Any?>
        assertEquals(2, (hysteria2["total"] as Number).toInt())
        assertEquals(0, (hysteria2["alive"] as Number).toInt())
        assertEquals(2, (hysteria2["unprobed"] as Number).toInt())

        val byNetwork = probe["byNetwork"] as Map<String, Any?>
        assertEquals(3, ((byNetwork["tcp"] as Map<String, Any?>)["total"] as Number).toInt())
        assertEquals(1, ((byNetwork["xhttp"] as Map<String, Any?>)["total"] as Number).toInt())

        // T4-3: cold[] получил поля пробы, старые поля не тронуты
        val cold = map["cold"] as List<Map<String, Any?>>
        assertTrue(cold.isNotEmpty())
        val coldByPort = cold.associateBy { (it["port"] as Number).toInt() }
        val cold2 = coldByPort.getValue(30002)
        listOf("remarks", "port", "latencyMs", "failCount", "protocol", "server", "isAvailable", "cooldownRemainingSec").forEach {
            assertTrue(cold2.containsKey(it), "cold[] должен сохранять поле '$it'")
        }
        assertEquals(true, cold2["probed"])
        assertEquals(1, (cold2["probeCount"] as Number).toInt())
        assertTrue((cold2["lastProbeAt"] as Number).toLong() > 0L)
        val cold3 = coldByPort.getValue(30003)
        assertEquals(false, cold3["probed"])
        assertEquals(0, (cold3["probeCount"] as Number).toInt())
        assertEquals(0L, (cold3["lastProbeAt"] as Number).toLong())
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testEmptyPoolGivesZeroRatioWithoutDivisionByZero() {
        val balancer = SmartPoolBalancer(emptyList())
        val map = statusMap(balancer)
        val probe = map["probe"] as Map<String, Any?>
        assertEquals(0, (probe["total"] as Number).toInt())
        assertEquals(0, (probe["probed"] as Number).toInt())
        assertEquals(0, (probe["unprobed"] as Number).toInt())
        assertEquals(0, (probe["alive"] as Number).toInt())
        assertEquals(0, (probe["dead"] as Number).toInt())
        assertEquals(0.0, (probe["aliveRatio"] as Number).toDouble(), 1e-9)
        assertTrue((probe["byProtocol"] as Map<String, Any?>).isEmpty())
    }

    @Test
    fun testProbeStatsSummaryIsPureAndCountsAliveDeadUnprobed() {
        val nodes = listOf(
            SmartNodeState(createNode(1, EConfigType.VLESS, "tcp"), localPort = 30001).apply { markProbe(50L) },
            SmartNodeState(createNode(2, EConfigType.VLESS, "tcp"), localPort = 30002).apply { markProbe(-1L) },
            SmartNodeState(createNode(3, EConfigType.VLESS, "tcp"), localPort = 30003)
        )
        val summary = SmartPoolProbeStats.summary(nodes)
        assertEquals(3, (summary["total"] as Number).toInt())
        assertEquals(2, (summary["probed"] as Number).toInt())
        assertEquals(1, (summary["unprobed"] as Number).toInt())
        assertEquals(1, (summary["alive"] as Number).toInt())
        assertEquals(1, (summary["dead"] as Number).toInt())
        assertEquals(0.33, (summary["aliveRatio"] as Number).toDouble(), 1e-9)
    }
}
