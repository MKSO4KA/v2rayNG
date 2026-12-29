package com.v2ray.ang.smartpool

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T9: in the pool config (path B) the LAN switch opens socks-10807 on all interfaces and
 * never touches the internal pool ports 30001+ (they must keep loopback).
 */
class SmartPoolConfigBuilderAllowLanTest {

    private fun nodes(count: Int): List<ProfileItem> = (1..count).map { i ->
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "Node-$i"
            server = "192.168.10.${(i % 250) + 1}"
            serverPort = (10000 + i).toString()
            password = "uuid-$i"
        }
    }

    @Test
    fun poolInboundsAlwaysKeepLoopback() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = emptyList()
        )

        val poolInbounds = config.inbounds.filter { it.tag?.startsWith(SmartPoolConstants.TAG_IN_PREFIX) == true }
        assertEquals(2, poolInbounds.size)
        poolInbounds.forEach {
            assertEquals(AppConfig.LOOPBACK, it.listen, "internal pool port ${it.tag} must never be exposed to the LAN")
            assertEquals("password", it.settings?.auth)
        }
    }

    @Test
    fun directSocksIsBuiltOnLoopbackByDefault() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = emptyList()
        )

        val directSocks = config.inbounds.first { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertEquals("127.0.0.1", directSocks.listen, "LAN sharing is off by default")
        assertEquals(10807, directSocks.port)
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)
    }

    @Test
    fun directSocksTakesTheLanListenHostAndKeepsRuleOrder() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = emptyList()
        )
        // rebuild the direct socks inbound with the LAN host the way addDirectSocksExit does it
        config.inbounds.removeAll { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        config.routing.rules.removeAll { it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true }

        SmartPoolConfigBuilder.addDirectSocksExit(config, listenHost = AppConfig.ALL_INTERFACES)

        val directSocks = config.inbounds.first { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertEquals("0.0.0.0", directSocks.listen)
        assertEquals(10807, directSocks.port)
        assertEquals("noauth", directSocks.settings?.auth)
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)
        val privateIpIndex = config.routing.rules.indexOfFirst { it.ip == AppConfig.PRIVATE_IP_LIST }
        assertTrue(privateIpIndex > 0, "private IP rule must stay below the direct socks rule")

        // only socks-10807 is opened: the internal pool ports stay on loopback
        assertTrue(
            config.inbounds.filter { it.listen == AppConfig.ALL_INTERFACES }.all { it.tag == AppConfig.TAG_SOCKS_DIRECT },
            "only socks-10807 may listen on all interfaces"
        )
    }

    @Test
    fun directSocksExitWithLoopbackHostKeepsEverythingLoopback() {
        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(2), maxPorts = 2, blacklistPatterns = emptyList()
        )
        config.inbounds.removeAll { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        config.routing.rules.removeAll { it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true }
        val inboundCountBefore = config.inbounds.size
        val ruleCountBefore = config.routing.rules.size

        SmartPoolConfigBuilder.addDirectSocksExit(config, listenHost = AppConfig.LOOPBACK)

        assertEquals(inboundCountBefore + 1, config.inbounds.size, "one inbound added, nothing else")
        assertEquals(ruleCountBefore + 1, config.routing.rules.size, "one rule added, nothing else")
        assertTrue(config.inbounds.none { it.listen == AppConfig.ALL_INTERFACES }, "no LAN listener with the switch off")
        assertNotNull(config.outbounds.firstOrNull { it.tag == AppConfig.TAG_DIRECT_ORIGINAL })
    }

    @Test
    fun directSocksExitDefaultsToTheSwitchAndIsOffInJvm() {
        val config = V2rayConfig(
            log = V2rayConfig.LogBean(),
            inbounds = arrayListOf(
                V2rayConfig.InboundBean(tag = "in-30001", port = 30001, protocol = "socks", listen = AppConfig.LOOPBACK)
            ),
            outbounds = arrayListOf(),
            routing = V2rayConfig.RoutingBean(domainStrategy = "IPIfNonMatch", rules = arrayListOf())
        )

        SmartPoolConfigBuilder.addDirectSocksExit(config)

        val directSocks = config.inbounds.firstOrNull { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertNotNull(directSocks, "VPN mode in JVM must raise socks-10807")
        assertEquals("127.0.0.1", directSocks?.listen, "no MMKV in JVM: the LAN switch reads as off")
    }
}
