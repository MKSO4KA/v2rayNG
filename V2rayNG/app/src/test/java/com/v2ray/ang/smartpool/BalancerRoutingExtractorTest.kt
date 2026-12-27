package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BalancerRoutingExtractorTest {

    private val fixture = """
    {
      "remarks": "Happ Big",
      "outbounds": [
        {"tag": "n1", "protocol": "vless", "server": "1.1.1.1", "server_port": 443, "uuid": "u1"},
        {"tag": "n2", "protocol": "vless", "server": "1.1.1.2", "server_port": 443, "uuid": "u2"},
        {"tag": "auto", "protocol": "urltest", "remarks": "Fast Balancer", "outbounds": ["n1", "n2"]},
        {"tag": "manual", "protocol": "selector", "remarks": "Manual Balancer", "outbounds": ["n1", "auto"]},
        {"tag": "direct-out", "protocol": "freedom"},
        {"tag": "block-out", "protocol": "blackhole"},
        {"tag": "dns-out", "protocol": "dns"}
      ],
      "routing": {
        "domainStrategy": "AsIs",
        "balancers": [{"tag": "auto-bal", "selector": ["n1"], "strategy": {"type": "leastPing"}}],
        "rules": [
          {"domain": ["domain:example.com"], "outboundTag": "direct-out"},
          {"domain": ["full:blocked.example"], "outboundTag": "block-out"},
          {"domain": ["domain:ads.example"], "balancerTag": "auto-bal"},
          {"domain": ["domain:manual.example"], "outboundTag": "manual"},
          {"ip": ["10.0.0.0/8"], "outboundTag": "direct-out"},
          {"domain": ["domain:n1.example"], "outboundTag": "n1"},
          {"inboundTag": ["inbound-10808"], "outboundTag": "direct-out"}
        ]
      }
    }
    """.trimIndent()

    @Test
    fun extractsOnePackPerBalancerAndASharedPack() {
        val packs = BalancerRoutingExtractor.extractFromPayload(fixture, "sub-1", "Import sub")

        val labels = packs.map { it.label }
        assertEquals(3, packs.size, "two balancers + the shared bucket, got $labels")
        assertTrue(labels.contains("Happ Big: auto-bal"), "balancer tag pack: $labels")
        assertTrue(labels.contains("Manual Balancer"), "selector remarks pack: $labels")
        assertTrue(labels.contains("Happ Big: общий"), "shared pack: $labels")
        assertTrue(packs.all { it.ruleCount() > 0 })
    }

    @Test
    fun packKeepsSourceProvenance() {
        val packs = BalancerRoutingExtractor.extractFromPayload(fixture, "sub-1", "Import sub")

        assertTrue(packs.isNotEmpty())
        assertTrue(packs.all { it.sourceSubId == "sub-1" })
        assertTrue(packs.all { it.sourceRemarks == "Import sub" })
        assertTrue(packs.all { it.id.startsWith("rp_") })
    }

    @Test
    fun packIdIsStableWhenOutboundsAreReordered() {
        val original = BalancerRoutingExtractor.extractFromPayload(configA()).map { it.id }.toSet()
        val reordered = BalancerRoutingExtractor.extractFromPayload(configB()).map { it.id }.toSet()

        assertEquals(3, original.size)
        assertEquals(original, reordered, "the same balancers and rules must keep their pack ids")
    }

    @Test
    fun recordsTheProtocolOfTheTargetOutbound() {
        val packs = BalancerRoutingExtractor.extractFromPayload(fixture)
        val rules = packs.flatMap { it.rules }

        val direct = rules.first { it["outboundTag"] == "direct-out" }
        assertEquals("freedom", direct[BalancerRoutingPack.KEY_TARGET_PROTOCOL])
        val node = rules.first { it["outboundTag"] == "n1" }
        assertEquals("vless", node[BalancerRoutingPack.KEY_TARGET_PROTOCOL])
        val balancer = rules.first { it["balancerTag"] == "auto-bal" }
        assertEquals("selector", balancer[BalancerRoutingPack.KEY_TARGET_PROTOCOL])
    }

    @Test
    fun uriSubscriptionPayloadGivesNoPacks() {
        val payload = "vless://11111111-1111-1111-1111-111111111111@example.com:443#node-1\n" +
            "trojan://pass@example.org:443#node-2"

        assertTrue(BalancerRoutingExtractor.extractFromPayload(payload, "sub-1", "Import sub").isEmpty())
        assertTrue(BalancerRoutingExtractor.extractFromPayload("", "sub-1", "Import sub").isEmpty())
        assertTrue(BalancerRoutingExtractor.extractFromPayload(null).isEmpty())
    }

    @Test
    fun brokenOrMissingRoutingGivesNoPacks() {
        val brokenRouting = """{"outbounds": [{"tag": "n1", "protocol": "vless"}], "routing": "not-a-map"}"""
        val routingWithoutRules = """{"outbounds": [{"tag": "n1", "protocol": "vless"}], "routing": {"domainStrategy": "AsIs"}}"""
        val brokenJson = """{"outbounds": ["""

        assertTrue(BalancerRoutingExtractor.extractFromPayload(brokenRouting).isEmpty())
        assertTrue(BalancerRoutingExtractor.extractFromPayload(routingWithoutRules).isEmpty())
        assertTrue(BalancerRoutingExtractor.extractFromPayload(brokenJson).isEmpty())
    }

    @Test
    fun configWithoutRootRemarksNamesThePackAfterTheTag() {
        val json = standalone(remarks = null)

        val packs = BalancerRoutingExtractor.extractFromPayload(json)

        assertEquals(2, packs.size, "the balancer pack plus the shared pack: ${packs.map { it.label }}")
        assertTrue(packs.any { it.label == "auto-bal (без имени)" }, packs.map { it.label }.toString())
        assertTrue(packs.any { it.label == "happ_node: routing" }, packs.map { it.label }.toString())
    }

    @Test
    fun arrayPayloadMergesThePacksOfEveryConfig() {
        val second = standalone(remarks = "Second", balancerRule = """{"domain": ["domain:second.example"], "balancerTag": "auto-bal"}""")
        val payload = "[${configA().trim()},${second.trim()}]"

        val packs = BalancerRoutingExtractor.extractFromPayload(payload, "sub-1", "Import sub")

        assertEquals(5, packs.size, "3 packs of the first config + 2 of the second: ${packs.map { it.label }}")
        assertEquals(packs.size, packs.map { it.id }.distinct().size)
    }

    @Test
    fun capsPacksAtThirtyTwoPerSubscription() {
        val outbounds = (1..33).joinToString(",") { """{"tag": "g$it", "protocol": "selector", "remarks": "Balancer $it"}""" }
        val rules = (1..33).joinToString(",") { """{"domain": ["domain:b$it.example"], "outboundTag": "g$it"}""" }
        val json = """{"remarks": "Many", "outbounds": [$outbounds], "routing": {"rules": [$rules]}}"""

        val packs = BalancerRoutingExtractor.extractFromPayload(json)

        assertEquals(BalancerRoutingPack.MAX_PACKS_PER_SUBSCRIPTION, packs.size)
    }

    @Test
    fun capsRulesPerPackAtFiveHundred() {
        val rules = (1..600).joinToString(",") { """{"domain": ["domain:d$it.example"], "balancerTag": "auto-bal"}""" }
        val json = standalone(balancerRule = null, extraRules = rules)

        val packs = BalancerRoutingExtractor.extractFromPayload(json)

        assertEquals(BalancerRoutingPack.MAX_RULES_PER_PACK, packs.first { it.label.contains("auto-bal") }.ruleCount())
    }

    private fun configA(): String = config(
        listOf(
            """{"tag": "n1", "protocol": "vless"}""",
            """{"tag": "auto", "protocol": "urltest", "remarks": "Fast Balancer"}""",
            """{"tag": "manual", "protocol": "selector", "remarks": "Manual Balancer"}""",
            """{"tag": "direct-out", "protocol": "freedom"}"""
        )
    )

    private fun configB(): String = config(
        listOf(
            """{"tag": "direct-out", "protocol": "freedom"}""",
            """{"tag": "manual", "protocol": "selector", "remarks": "Manual Balancer"}""",
            """{"tag": "n1", "protocol": "vless"}""",
            """{"tag": "auto", "protocol": "urltest", "remarks": "Fast Balancer"}"""
        )
    )

    private fun config(outbounds: List<String>): String = """
    {
      "remarks": "Happ Big",
      "outbounds": [${outbounds.joinToString(",")}],
      "routing": {
        "balancers": [{"tag": "auto-bal"}],
        "rules": [
          {"domain": ["domain:example.com"], "outboundTag": "direct-out"},
          {"domain": ["domain:ads.example"], "balancerTag": "auto-bal"},
          {"domain": ["domain:manual.example"], "outboundTag": "manual"}
        ]
      }
    }
    """.trimIndent()

    private fun standalone(
        remarks: String? = "Solo",
        balancerRule: String? = """{"domain": ["domain:ads.example"], "balancerTag": "auto-bal"}""",
        extraRules: String? = null
    ): String {
        val outboundList = listOf(
            """{"tag": "n1", "protocol": "vless"}""",
            """{"tag": "auto", "protocol": "urltest", "remarks": "Fast Balancer"}""",
            """{"tag": "direct-out", "protocol": "freedom"}"""
        ).joinToString(",")
        val rules = listOfNotNull(
            balancerRule,
            """{"ip": ["10.0.0.0/8"], "outboundTag": "direct-out"}""",
            extraRules
        ).joinToString(",")
        val remarksField = remarks?.let { """"remarks": "$it",""" } ?: ""
        return """{$remarksField "outbounds": [$outboundList], "routing": {"balancers": [{"tag": "auto-bal"}], "rules": [$rules]}}"""
    }
}
