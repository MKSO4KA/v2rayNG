package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BalancerRoutingMapperTest {

    private var seq = 0

    private fun pack(vararg rules: Map<String, Any?>, label: String = "pack-${++seq}"): BalancerRoutingPack =
        BalancerRoutingPack(id = "rp_test_$seq", label = label, sourceSubId = "sub-1", rules = rules.toList())

    private fun rule(
        targetTag: String = "direct-out",
        targetProtocol: String? = "freedom",
        balancerTag: String? = null,
        extra: Map<String, Any?> = emptyMap()
    ): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        map.putAll(extra)
        map["outboundTag"] = targetTag
        if (balancerTag != null) map["balancerTag"] = balancerTag
        if (targetProtocol != null) map[BalancerRoutingPack.KEY_TARGET_PROTOCOL] = targetProtocol
        return map
    }

    private fun directRule(domain: String) = rule(extra = mapOf("domain" to listOf(domain)))

    @Test
    fun balancerTargetIsDropped() {
        val p = pack(rule(targetTag = "auto-bal", targetProtocol = "selector", balancerTag = "auto-bal", extra = mapOf("domain" to listOf("domain:ads.example"))))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_PROXY])
    }

    @Test
    fun groupSelectorTargetIsDropped() {
        val p = pack(rule(targetTag = "manual", targetProtocol = "selector", extra = mapOf("domain" to listOf("domain:ads.example"))))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_PROXY])
    }

    @Test
    fun nodeTargetIsDropped() {
        val p = pack(rule(targetTag = "n1", targetProtocol = "vless", extra = mapOf("domain" to listOf("domain:n1.example"))))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_PROXY])
    }

    @Test
    fun ruleWithInboundTagIsDropped() {
        val p = pack(
            rule(
                targetProtocol = "freedom",
                extra = mapOf("domain" to listOf("domain:example.com"), "inboundTag" to listOf("inbound-10808"))
            )
        )

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_INBOUND])
    }

    @Test
    fun dnsTargetIsDropped() {
        val p = pack(rule(targetTag = "dns-out", targetProtocol = "dns", extra = mapOf("domain" to listOf("domain:dns.example"))))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_DNS])
    }

    @Test
    fun freedomMapsToTheDirectOutbound() {
        val p = pack(directRule("domain:example.com"))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(1, mapped.added)
        val bean = mapped.rules.single()
        assertEquals("field", bean.type)
        assertEquals("direct", bean.outboundTag)
        assertEquals(listOf("domain:example.com"), bean.domain)
    }

    @Test
    fun blackholeMapsToTheBlockOutbound() {
        val p = pack(rule(targetTag = "block-out", targetProtocol = "blackhole", extra = mapOf("domain" to listOf("full:blocked.example"))))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(1, mapped.added)
        assertEquals("block", mapped.rules.single().outboundTag)
        assertEquals(listOf("full:blocked.example"), mapped.rules.single().domain)
    }

    @Test
    fun onlyWhitelistedMatchersSurvive() {
        val p = pack(
            rule(
                targetProtocol = "freedom",
                extra = mapOf(
                    "domain" to listOf("domain:example.com"),
                    "port" to 443,
                    "network" to "tcp",
                    "protocol" to listOf("http"),
                    "source" to listOf("10.0.0.0/8"),
                    "sourcePort" to "5555",
                    "user" to listOf("alice"),
                    "attrs" to "{\"tlsVersion\":\"1.3\"}"
                )
            )
        )

        val mapped = BalancerRoutingMapper.map(listOf(p))

        val bean = mapped.rules.single()
        assertEquals("443", bean.port)
        assertEquals("tcp", bean.network)
        assertEquals(listOf("http"), bean.protocol)
        assertNull(bean.source)
        assertNull(bean.sourcePort)
        assertNull(bean.user)
        assertNull(bean.attrs)
    }

    @Test
    fun geositeAndExtMatchersAreDropped() {
        val p = pack(
            rule(
                targetProtocol = "freedom",
                extra = mapOf("domain" to listOf("geosite:category-ads", "ext:custom.dat", "domain:ok.example"))
            )
        )

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(1, mapped.added)
        assertEquals(listOf("domain:ok.example"), mapped.rules.single().domain)
    }

    @Test
    fun invalidRegexpRejectsTheWholePack() {
        val good = directRule("domain:good.example")
        val bad = rule(extra = mapOf("domain" to listOf("regexp:[")))
        val p = pack(good, bad)

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added, "a pack with an unparsable regexp must not reach the core")
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_INVALID])
    }

    @Test
    fun ruleWithoutMatchersIsDropped() {
        val p = pack(rule(targetProtocol = "freedom"))

        val mapped = BalancerRoutingMapper.map(listOf(p))

        assertEquals(0, mapped.added)
        assertEquals(1, mapped.dropped[BalancerRoutingMapper.KIND_EMPTY])
    }

    @Test
    fun duplicateRulesOfTwoPacksAreAddedOnce() {
        val first = pack(directRule("domain:dup.example"), label = "a")
        val second = pack(directRule("domain:dup.example"), label = "b")

        val mapped = BalancerRoutingMapper.map(listOf(first, second))

        assertEquals(1, mapped.added)
    }

    @Test
    fun capsTheNumberOfRulesPerConfig() {
        val rules = (1..250).map { directRule("domain:d$it.example") }.toTypedArray()
        val p = pack(*rules)

        val mapped = BalancerRoutingMapper.map(listOf(p), maxRules = 200)

        assertEquals(200, mapped.added)
        assertEquals(50, mapped.capped)
    }

    @Test
    fun rulesKeepThePackOrder() {
        val first = pack(
            directRule("domain:first.example"),
            rule(targetProtocol = "blackhole", extra = mapOf("domain" to listOf("domain:first-block.example"))),
            label = "a"
        )
        val second = pack(directRule("domain:second.example"), label = "b")

        val mapped = BalancerRoutingMapper.map(listOf(first, second))

        assertEquals(
            listOf("domain:first.example", "domain:first-block.example", "domain:second.example"),
            mapped.rules.map { it.domain?.single() }
        )
        assertEquals(listOf("direct", "block", "direct"), mapped.rules.map { it.outboundTag })
    }

    @Test
    fun kindOfFallsBackToTheTagName() {
        assertEquals(BalancerRoutingMapper.OutboundKind.DIRECT, BalancerRoutingMapper.kindOf(null, "direct-2"))
        assertEquals(BalancerRoutingMapper.OutboundKind.BLOCK, BalancerRoutingMapper.kindOf(null, "block-ads"))
        assertEquals(BalancerRoutingMapper.OutboundKind.DNS, BalancerRoutingMapper.kindOf(null, "dns-out"))
        assertEquals(BalancerRoutingMapper.OutboundKind.PROXY, BalancerRoutingMapper.kindOf(null, "auto"))
        assertEquals(BalancerRoutingMapper.OutboundKind.BLOCK, BalancerRoutingMapper.kindOf("blackhole", "whatever"))
        assertEquals(BalancerRoutingMapper.OutboundKind.DIRECT, BalancerRoutingMapper.kindOf("freedom", "whatever"))
    }

    @Test
    fun emptySelectionGivesNoRules() {
        val mapped = BalancerRoutingMapper.map(emptyList())

        assertEquals(0, mapped.added)
        assertEquals(0, mapped.capped)
        assertTrue(mapped.rules.isEmpty())
        assertTrue(mapped.dropped.values.all { it == 0 })
    }
}
