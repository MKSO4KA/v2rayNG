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
        val leader = map["leader"] as Map<String, Any?>
        assertTrue(leader["port"] != null)
        // N1 (отчёт 39): lastProbeOk виден и у лидера (30001 прошёл пробу 100L)
        assertEquals(true, leader["lastProbeOk"])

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
        // N1 (отчёт 39): lastProbeOk в cold[] — «мерили, не ответило» и «не мерили» различимы по полю
        assertEquals(false, cold2["lastProbeOk"])
        assertEquals(false, cold3["lastProbeOk"])
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testLastProbeOkIsExposedForLeaderStandbyStashAndCold() {
        val balancer = SmartPoolBalancer((1..4).map { createNode(it) })
        val byPort = balancer.listAll().associateBy { it.localPort }

        val leader = byPort.getValue(30001)
        leader.latencyMs = 100L
        leader.markProbe(100L)
        balancer.setEarlyLeader(leader)

        val standby = byPort.getValue(30002)
        standby.latencyMs = 120L
        standby.markProbe(120L)
        balancer.addEarlyStandby(standby)

        val stashNode = byPort.getValue(30003)
        stashNode.latencyMs = 130L
        stashNode.markProbe(130L)
        val recruiter = SmartPoolRecruiter(balancer, toleranceMs = 30.0)
        recruiter.warmStash.offer(stashNode)

        val coldNode = byPort.getValue(30004)
        coldNode.markProbe(-1L)

        val json = SmartPoolStatusServer(balancer, recruiter).buildStatusJson()
        val map = JsonUtil.fromJson(json, Map::class.java) as Map<String, Any?>

        val leaderMap = map["leader"] as Map<String, Any?>
        assertEquals(30001, (leaderMap["port"] as Number).toInt())
        assertEquals(true, leaderMap["lastProbeOk"])

        val standbys = map["standbys"] as List<Map<String, Any?>>
        assertEquals(true, standbys.first { (it["port"] as Number).toInt() == 30002 }["lastProbeOk"])

        val stash = map["stash"] as List<Map<String, Any?>>
        assertEquals(true, stash.first { (it["port"] as Number).toInt() == 30003 }["lastProbeOk"])

        val cold = map["cold"] as List<Map<String, Any?>>
        val coldMap = cold.first { (it["port"] as Number).toInt() == 30004 }
        assertEquals(false, coldMap["lastProbeOk"])
        assertEquals(true, coldMap["probed"])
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
