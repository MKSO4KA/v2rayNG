package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T5-2: `/status` и `/sweep` отвечают «сколько нод и на каком шаге упало» новыми ключами,
 * при этом прежние ключи и их взаимный порядок не меняются.
 */
class SmartPoolStatusFailStageTest {

    private val legacyProbeKeys = listOf(
        "total", "probed", "unprobed", "alive", "dead", "aliveRatio", "byProtocol", "byNetwork"
    )
    private val newProbeKeys = listOf("failStages", "byProtocolFail", "byTrait", "failMsAvg", "testUrls")
    private val legacyColdKeys = listOf(
        "remarks", "port", "latencyMs", "failCount", "protocol", "server", "isAvailable",
        "cooldownRemainingSec", "probed", "probeCount", "lastProbeAt", "lastProbeOk"
    )
    private val newColdKeys = listOf("lastFailStage", "lastFailMs", "lastFailAt", "lastSocksRep", "lastProbeError")

    private fun createNode(index: Int, security: String? = null): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.5.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
            this.security = security
            host = "cdn.example.com"
        }

    @Suppress("UNCHECKED_CAST")
    private fun statusMap(balancer: SmartPoolBalancer, prober: SmartPoolProber? = null): Map<String, Any?> {
        val server = SmartPoolStatusServer(balancer, null, prober = prober)
        val map = JsonUtil.fromJson(server.buildStatusJson(), Map::class.java)
        assertNotNull(map, "/status должен быть валидным JSON")
        return map as Map<String, Any?>
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testProbeFailStagesSumToDeadAndLegacyKeysKeepValuesAndOrder() {
        val balancer = SmartPoolBalancer((1..6).map { createNode(it, if (it <= 3) "reality" else "tls") })
        val nodes = balancer.listAll().associateBy { it.localPort }
        nodes.getValue(30001).markProbeOutcome(ProbeOutcome.ok(90L))
        nodes.getValue(30002).markProbeOutcome(ProbeOutcome.ok(110L))
        nodes.getValue(30003).markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_SOCKS_CONNECT, 1200L, socksRep = 5))
        nodes.getValue(30004).markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_SOCKS_CONNECT, 800L, socksRep = 1))
        nodes.getValue(30005).markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_TLS, 2000L, errorClass = "SSLHandshakeException"))
        // 30006 не пробовали вовсе

        val map = statusMap(balancer)
        val probe = map["probe"] as Map<String, Any?>

        // Прежние ключи: состав и порядок не изменились, значения прежние
        assertEquals(legacyProbeKeys, probe.keys.toList().take(legacyProbeKeys.size))
        assertEquals(6, (probe["total"] as Number).toInt())
        assertEquals(5, (probe["probed"] as Number).toInt())
        assertEquals(1, (probe["unprobed"] as Number).toInt())
        assertEquals(2, (probe["alive"] as Number).toInt())
        assertEquals(3, (probe["dead"] as Number).toInt())
        assertEquals(0.33, (probe["aliveRatio"] as Number).toDouble(), 1e-9)

        // Новые ключи — после прежних
        assertEquals(newProbeKeys, probe.keys.toList().drop(legacyProbeKeys.size))

        val failStages = probe["failStages"] as Map<String, Any?>
        assertEquals(3, failStages.values.sumOf { (it as Number).toInt() }, "сумма стадий = probe.dead")
        assertEquals(2, (failStages["socks_connect"] as Number).toInt())
        assertEquals(1, (failStages["tls"] as Number).toInt())
        assertFalse(failStages.containsKey("ok"), "живые ноды в failStages не попадают")

        val byProtocolFail = probe["byProtocolFail"] as Map<String, Any?>
        val vlessFail = byProtocolFail["vless"] as Map<String, Any?>
        assertEquals(2, (vlessFail["socks_connect"] as Number).toInt())
        assertEquals(1, (vlessFail["tls"] as Number).toInt())

        // failMsAvg — среднее по мёртвым: (1200 + 800 + 2000) / 3 = 1333
        assertEquals(1333, (probe["failMsAvg"] as Number).toInt())
        assertTrue((probe["testUrls"] as List<*>).isEmpty(), "без prober список URL пуст")

        // byTrait — корзины по признакам (security:reality / security:tls, каждая total = 3)
        val byTrait = probe["byTrait"] as Map<String, Any?>
        val reality = byTrait["security:reality"] as Map<String, Any?>
        assertEquals(3, (reality["total"] as Number).toInt())
        assertEquals(2, (reality["alive"] as Number).toInt())
        assertEquals(0.67, (reality["aliveRatio"] as Number).toDouble(), 1e-9)
        val tls = byTrait["security:tls"] as Map<String, Any?>
        assertEquals(3, (tls["total"] as Number).toInt())
        assertEquals(0, (tls["alive"] as Number).toInt())
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testColdExposesFailStageFieldsAfterLastProbeOk() {
        val balancer = SmartPoolBalancer((1..3).map { createNode(it, "tls") })
        val nodes = balancer.listAll().associateBy { it.localPort }
        nodes.getValue(30001).markProbeOutcome(ProbeOutcome.ok(70L))
        nodes.getValue(30002).markProbeOutcome(
            ProbeOutcome.fail(ProbeOutcome.STAGE_SOCKS_CONNECT, 1500L, socksRep = 4, errorClass = "SocketException")
        )
        nodes.getValue(30003).markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_BUDGET, 2500L, errorClass = "SocketTimeoutException"))

        val map = statusMap(balancer)
        val cold = map["cold"] as List<Map<String, Any?>>
        val coldByPort = cold.associateBy { (it["port"] as Number).toInt() }

        // Прежние поля cold[] — состав и порядок на месте, lastProbeOk на месте
        val deadNode = coldByPort.getValue(30002)
        assertEquals(legacyColdKeys, deadNode.keys.toList().take(legacyColdKeys.size))
        assertEquals(newColdKeys, deadNode.keys.toList().drop(legacyColdKeys.size))
        assertEquals(false, deadNode["lastProbeOk"])
        assertEquals(true, deadNode["probed"], "пробу делали — просто она не ответила")

        // T5-2: новые поля заполнены у упавшей ноды
        assertEquals(ProbeOutcome.STAGE_SOCKS_CONNECT, deadNode["lastFailStage"])
        assertEquals(1500L, (deadNode["lastFailMs"] as Number).toLong())
        assertTrue((deadNode["lastFailAt"] as Number).toLong() > 0L)
        assertEquals(4, (deadNode["lastSocksRep"] as Number).toInt())
        assertEquals("SocketException", deadNode["lastProbeError"])

        val budgetNode = coldByPort.getValue(30003)
        assertEquals(ProbeOutcome.STAGE_BUDGET, budgetNode["lastFailStage"])
        assertEquals("SocketTimeoutException", budgetNode["lastProbeError"])
        assertNull(budgetNode["lastSocksRep"], "код SOCKS есть только у стадии socks_connect")

        // У живой ноды (лидер) стадия отказа не хранится: /status не должен держать старую стадию
        val leader = map["leader"] as Map<String, Any?>
        assertEquals(true, leader["lastProbeOk"])
    }

    @Test
    fun testSuccessfulProbeClearsPreviousFailStage() {
        val state = SmartNodeState(createNode(1), localPort = 30001)
        state.markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_TLS, 900L, errorClass = "SSLHandshakeException"))
        assertEquals(ProbeOutcome.STAGE_TLS, state.lastFailStage)
        assertFalse(state.lastProbeOk)

        state.markProbeOutcome(ProbeOutcome.ok(120L))
        assertTrue(state.lastProbeOk)
        assertNull(state.lastFailStage)
        assertEquals(0L, state.lastFailMs)
        assertEquals(0L, state.lastFailAt)
        assertNull(state.lastSocksRep)
        assertNull(state.lastProbeError)
        assertEquals(2, state.probeCount, "счётчик проб не меняет прежний смысл")
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testSweepJsonAppendsNewKeysAfterLegacyNine() = runBlocking {
        val profiles = (1..4).map { createNode(it, "tls") }
        val balancer = SmartPoolBalancer(profiles)
        val prober = SmartPoolProber(balancer, probeFunc = { port, _ ->
            when (port) {
                30001, 30002 -> 100L
                else -> -1L
            }
        })
        val result = prober.fullSweep(timeoutMs = 100L, concurrency = 2)
        assertFalse(result.busy)

        val json = result.toJsonMap()
        val legacy = listOf(
            "elapsedMs", "total", "alive", "dead", "unprobed", "aliveRatio",
            "byProtocol", "byNetwork", "deadByProtocol"
        )
        assertEquals(legacy, json.keys.toList().take(legacy.size), "прежние 9 ключей и их порядок не изменились")
        assertEquals(
            listOf("failStages", "byProtocolFail", "byTrait", "failMsAvg", "testUrls"),
            json.keys.toList().drop(legacy.size)
        )
        assertEquals(4, (json["total"] as Number).toInt())
        assertEquals(2, (json["alive"] as Number).toInt())
        assertEquals(2, (json["dead"] as Number).toInt())

        // Инжектированная проба (probeFunc) классифицируется стадией `custom`; сумма = dead
        val failStages = json["failStages"] as Map<String, Any?>
        assertEquals(2, failStages.values.sumOf { (it as Number).toInt() })
        assertEquals(2, (failStages[ProbeOutcome.STAGE_CUSTOM] as Number).toInt())
        val byProtocolFail = json["byProtocolFail"] as Map<String, Any?>
        assertEquals(2, ((byProtocolFail["vless"] as Map<String, Any?>)["custom"] as Number).toInt())

        // testUrls — публичные цели пробы: основной gstatic, резервный cloudflare (customTestUrls пуст)
        val urls = json["testUrls"] as List<*>
        assertEquals(SmartPoolConstants.TEST_URL_FALLBACK, urls.first())
        assertEquals(SmartPoolConstants.TEST_URL_RESERVE, urls.last())

        // /status с prober отдаёт тот же список URL в probe.testUrls
        val map = statusMap(balancer, prober)
        val probe = map["probe"] as Map<String, Any?>
        assertEquals(urls, probe["testUrls"] as List<*>)
    }
}
