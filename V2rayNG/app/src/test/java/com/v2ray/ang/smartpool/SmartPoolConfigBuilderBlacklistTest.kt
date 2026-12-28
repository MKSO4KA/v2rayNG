package com.v2ray.ang.smartpool

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * U1-5: the Gist blacklist of the pool must block traffic. The rule goes right after the
 * `socks-10807` rule and points at the `block` outbound, which must carry the xray freedom
 * `firewall` (`action = block`, `reply.type = http`).
 */
class SmartPoolConfigBuilderBlacklistTest {

    private val patterns = listOf("domain:rezvorck.github.io", "domain:tigr1234566.github.io")

    private fun nodes(count: Int): List<ProfileItem> = (1..count).map { i ->
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "Node-$i"
            server = "192.168.10.${(i % 250) + 1}"
            serverPort = (10000 + i).toString()
            password = "uuid-$i"
        }
    }

    @Test
    fun blacklistRuleGoesAfterDirectSocksAndPointsAtBlock() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = patterns
        )

        assertEquals(5, config.routing.rules.size, "2 nodes + blacklist + private IP + direct socks 10807")
        val rules = config.routing.rules
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), rules[0].inboundTag)

        val blacklistRule = rules[1]
        assertEquals(AppConfig.TAG_BLOCKED, blacklistRule.outboundTag)
        assertEquals(patterns, blacklistRule.domain)
        assertNull(blacklistRule.inboundTag, "the blacklist rule must match every inbound, pool ports included")
        assertNull(blacklistRule.ip)
        assertEquals("field", blacklistRule.type)

        assertNotNull(config.outbounds.firstOrNull { it.tag == AppConfig.TAG_BLOCKED })
    }

    @Test
    fun blockOutboundCarriesFreedomFirewallInTheConfigJson() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = patterns
        )
        val json = JsonUtil.toJsonPretty(config)!!

        assertTrue(json.contains("\"firewall\""), "block outbound must serialize its firewall: $json")
        assertTrue(json.contains("\"action\": \"block\"") || json.contains("\"action\":\"block\""))
        assertTrue(json.contains("\"type\": \"http\"") || json.contains("\"type\":\"http\""))
        assertTrue(json.contains("domain:rezvorck.github.io"))

        val block = config.outbounds.first { it.tag == AppConfig.TAG_BLOCKED }
        assertEquals("freedom", block.protocol)
        val firewall = block.settings?.firewall
        assertEquals(1, firewall?.size)
        assertEquals("block", firewall!!.first().action)
        assertNull(firewall.first().network, "no network filter: xray blackholes only an all-networks rule")
        assertNull(firewall.first().port)
        assertNull(firewall.first().ip)
        assertNull(firewall.first().delay)
        assertEquals("http", firewall.first().reply?.type)

        val streamJson = JsonUtil.toJson(block.streamSettings)
        assertTrue(!streamJson.contains("dialerProxy"), "dialerProxy disables the freedom firewall: $streamJson")
        assertTrue(!streamJson.contains("sockopt"), "the pool block outbound must not carry sockopt: $streamJson")
    }

    @Test
    fun noBlacklistPatternsKeepsRulesUnchanged() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = emptyList()
        )
        assertEquals(4, config.routing.rules.size, "2 nodes + private IP + direct socks 10807")
        assertTrue(config.routing.rules.none { it.outboundTag == AppConfig.TAG_BLOCKED })
    }
}
