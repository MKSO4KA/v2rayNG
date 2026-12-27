package com.v2ray.ang.smartpool

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.system.measureNanoTime

/**
 * The routing packs of a pool must land strictly between the `in-3000X` rules and the private-IP
 * rule: higher up, a domain rule of a pack would swallow the traffic of the pool ports and bypass
 * the leader. With no pack selected the config must stay byte-for-byte what it was before.
 */
class SmartPoolConfigBuilderRoutingPackTest {

    private fun nodes(count: Int): List<ProfileItem> = (1..count).map { i ->
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "Node-$i"
            server = "192.168.10.${(i % 250) + 1}"
            serverPort = (10000 + i).toString()
            password = "uuid-$i"
        }
    }

    private fun packRules(count: Int): List<RulesBean> = (1..count).map { i ->
        RulesBean(
            type = "field",
            outboundTag = if (i % 2 == 0) "block" else AppConfig.TAG_DIRECT,
            domain = listOf("domain:pack$i.example")
        )
    }

    @Test
    fun emptyRoutingPacksGiveTheSameConfigAsBefore() {
        val pool = nodes(2)
        val defaultCall = SmartPoolConfigBuilder.buildMultiInboundConfig(null, pool, maxPorts = 2)
        val explicitEmpty = SmartPoolConfigBuilder.buildMultiInboundConfig(null, pool, maxPorts = 2, routingPacks = emptyList())

        assertEquals(JsonUtil.toJson(defaultCall), JsonUtil.toJson(explicitEmpty))
        assertEquals(4, explicitEmpty.routing.rules.size, "2 nodes + private IP + direct socks 10807")
        assertEquals(3, explicitEmpty.inbounds.size, "2 pool ports + direct socks 10807")
        assertEquals(5, explicitEmpty.outbounds.size, "2 nodes + direct + block + direct-original")
    }

    @Test
    fun routingPacksGoAfterInboundRulesAndBeforeThePrivateIpRule() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes(2), maxPorts = 2, routingPacks = packRules(2))

        val rules = config.routing.rules
        assertEquals(6, rules.size, "2 nodes + 2 packs + private IP + direct socks 10807")
        val lastInboundRule = rules.indexOfLast { !it.inboundTag.isNullOrEmpty() && it.outboundTag?.startsWith("out-") == true }
        val firstPackRule = rules.indexOfFirst { it.domain?.firstOrNull()?.startsWith("domain:pack") == true }
        val privateIpRule = rules.indexOfFirst { it.ip?.containsAll(AppConfig.PRIVATE_IP_LIST) == true }

        assertEquals(2, lastInboundRule, "node rules occupy 1..2 (10807 is at 0)")
        assertEquals(3, firstPackRule, "packs start right after the last in-3000X rule")
        assertEquals(5, privateIpRule, "the private-IP rule stays last")
        assertTrue(firstPackRule > lastInboundRule && firstPackRule < privateIpRule)
    }

    @Test
    fun directSocksRuleStaysAtPositionZeroWithPacks() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes(2), maxPorts = 2, routingPacks = packRules(3))

        val first = config.routing.rules.first()
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), first.inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, first.outboundTag)
        assertNotNull(config.inbounds.firstOrNull { it.tag == AppConfig.TAG_SOCKS_DIRECT })
        assertEquals(1, config.routing.rules.count { it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true })
    }

    @Test
    fun domainStrategyStaysIpIfNonMatchWithPacks() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes(2), maxPorts = 2, routingPacks = packRules(2))

        assertEquals("IPIfNonMatch", config.routing.domainStrategy)
    }

    @Test
    fun packsDoNotTouchInboundsOrOutbounds() {
        val withoutPacks = SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes(3), maxPorts = 3)
        val withPacks = SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes(3), maxPorts = 3, routingPacks = packRules(4))

        assertEquals(JsonUtil.toJson(withoutPacks.inbounds), JsonUtil.toJson(withPacks.inbounds))
        assertEquals(JsonUtil.toJson(withoutPacks.outbounds), JsonUtil.toJson(withPacks.outbounds))
        assertEquals(withoutPacks.routing.rules.size + 4, withPacks.routing.rules.size)
    }

    @Test
    fun builds150NodesWith200PackRulesWithinTwoSeconds() {
        val pool = nodes(150)
        val rules = packRules(200)
        lateinit var config: V2rayConfig

        val elapsedMs = measureNanoTime {
            config = SmartPoolConfigBuilder.buildMultiInboundConfig(null, pool, maxPorts = 150, routingPacks = rules)
        } / 1_000_000.0

        assertEquals(151, config.inbounds.size)
        assertEquals(153, config.outbounds.size)
        assertEquals(150 + 200 + 1 + 1, config.routing.rules.size)
        assertEquals(AppConfig.TAG_SOCKS_DIRECT, config.routing.rules.first().inboundTag?.single())
        assertEquals(AppConfig.TAG_DIRECT, config.routing.rules.last().outboundTag)
        assertTrue(elapsedMs < 2000.0, "150 nodes + 200 pack rules took $elapsedMs ms")
    }
}
