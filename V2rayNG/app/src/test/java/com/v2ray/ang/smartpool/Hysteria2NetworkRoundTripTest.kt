package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.fmt.Hysteria2Fmt
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/**
 * T5-4: наблюдение отчёта 47 §3.4-3 — в `probe.byNetwork` отчётов 40/44/46 не было ключа
 * `hysteria`, хотя hy2-нод 37 и суммы сходились к 212 (то есть hy2 считались в `tcp`).
 *
 * Тест отвечает на вопрос по коду: URI-ветка (`Hysteria2Fmt.parse`) ставит `network=hysteria`,
 * и это значение переживает JSON-сериализацию профиля, а после починки Q4 его больше не затирает
 * и сама конвертация. Значит, корзина `byNetwork:hysteria` обязана появиться в `/status`,
 * как только ноды пула пришли из URI-подписки — это и проверяется на этапе 3.
 */
class Hysteria2NetworkRoundTripTest {

    private val hy2Uri = "hysteria2://hy2-secret@hy.example.com:8443?sni=hy.example.com&alpn=h3#NL-1"

    @Test
    fun testParsedHysteria2KeepsNetworkAsHysteria() {
        val parsed = Hysteria2Fmt.parse(hy2Uri)
        assertEquals(EConfigType.HYSTERIA2, parsed.configType)
        assertEquals("hysteria", parsed.network)
        assertEquals("tls", parsed.security)
        assertEquals("8443", parsed.serverPort)
    }

    @Test
    fun testNetworkSurvivesJsonRoundTripOfProfile() {
        val parsed = Hysteria2Fmt.parse(hy2Uri)
        val json = JsonUtil.toJson(parsed)
        val restored = JsonUtil.fromJson(json, ProfileItem::class.java)
        assertNotNull(restored)
        assertEquals("hysteria", restored!!.network)
        assertEquals(parsed.alpn, restored.alpn)
        assertEquals(parsed.password, restored.password)
    }

    @Test
    fun testNetworkKeyIsHysteriaForParsedNodeAndTcpForNetworklessOne() {
        val parsedState = SmartNodeState(Hysteria2Fmt.parse(hy2Uri), localPort = 30001)
        parsedState.markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_BUDGET, 2500L))
        assertEquals("hysteria", SmartPoolProbeStats.networkKey(parsedState))

        // Профиль hy2 без объявленного network (например, из JSON-ветки) остаётся в корзине tcp —
        // именно это смешивало hy2 с TCP-транспортами в byNetwork отчётов 40/44/46.
        val networkless = SmartNodeState(
            ProfileItem.create(EConfigType.HYSTERIA2).apply {
                server = "hy2.example.com"
                serverPort = "8443"
                remarks = "hy2-json"
            }, localPort = 30002
        )
        assertEquals("tcp", SmartPoolProbeStats.networkKey(networkless))

        val byNetwork = SmartPoolProbeStats.groupBy(listOf(parsedState, networkless)) { SmartPoolProbeStats.networkKey(it) }
        assertEquals(1, (byNetwork.getValue("hysteria")["total"] as Number).toInt())
        assertEquals(1, (byNetwork.getValue("tcp")["total"] as Number).toInt())
    }

    @Test
    fun testHysteria2NodeIsTraitBucketSeparatedByProtocolAndObfs() {
        val salamander = Hysteria2Fmt.parse(
            "hysteria2://hy2-secret@hy.example.com:8443?sni=hy.example.com&obfs=salamander&obfs-password=obfspass#NL-1"
        )
        assertEquals("salamander", salamander.obfs)

        val states = listOf(
            SmartNodeState(salamander, localPort = 30001).apply { markProbeOutcome(ProbeOutcome.ok(70L)) },
            SmartNodeState(Hysteria2Fmt.parse(hy2Uri), localPort = 30002)
                .apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_TLS, 900L)) },
            SmartNodeState(Hysteria2Fmt.parse(hy2Uri), localPort = 30003)
                .apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_NO_STATUS, 400L)) }
        )

        val buckets = SmartPoolProbeStats.traitBuckets(states)
        val hy2 = buckets.getValue("protocol:hysteria2")
        assertEquals(3, (hy2["total"] as Number).toInt())
        assertEquals(1, (hy2["alive"] as Number).toInt())
        assertEquals(0.33, (hy2["aliveRatio"] as Number).toDouble(), 1e-9)
        // obfs:salamander — один, корзина с total < 3 отбрасывается
        assertEquals(false, buckets.containsKey("obfs:salamander"))
        // Секреты в признаках не появляются
        assertEquals(false, buckets.keys.joinToString("|").contains("obfspass"))
    }
}
