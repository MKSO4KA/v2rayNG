package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DirectSocksInboundTest {

    private fun minimalConfig(): V2rayConfig = V2rayConfig(
        log = V2rayConfig.LogBean(),
        inbounds = arrayListOf(
            V2rayConfig.InboundBean(
                tag = "socks",
                port = 10808,
                protocol = "socks",
                listen = AppConfig.LOOPBACK,
                settings = V2rayConfig.InboundBean.InSettingsBean(auth = "noauth", udp = true, userLevel = 8),
                sniffing = V2rayConfig.InboundBean.SniffingBean(
                    enabled = true,
                    destOverride = arrayListOf("http", "tls", "quic")
                )
            )
        ),
        outbounds = arrayListOf(
            V2rayConfig.OutboundBean(
                tag = AppConfig.TAG_PROXY,
                protocol = "vless",
                settings = V2rayConfig.OutboundBean.OutSettingsBean(address = "example.com", port = 443)
            ),
            V2rayConfig.OutboundBean(
                tag = AppConfig.TAG_DIRECT,
                protocol = AppConfig.PROTOCOL_FREEDOM,
                settings = V2rayConfig.OutboundBean.OutSettingsBean()
            ),
            V2rayConfig.OutboundBean(
                tag = AppConfig.TAG_BLOCKED,
                protocol = "blackhole",
                settings = V2rayConfig.OutboundBean.OutSettingsBean()
            )
        ),
        routing = V2rayConfig.RoutingBean(domainStrategy = "AsIs", rules = arrayListOf())
    )

    @Test
    fun testShouldEnableOnlyInVpnMode() {
        assertTrue(CoreDirectSocks.shouldEnable(vpnMode = true, localProxyEnabled = true, socksPort = 10808, httpPort = 10808))
        assertFalse(CoreDirectSocks.shouldEnable(vpnMode = false, localProxyEnabled = true, socksPort = 10808, httpPort = 10808))
        assertFalse(CoreDirectSocks.shouldEnable(vpnMode = true, localProxyEnabled = false, socksPort = 10808, httpPort = 10808))
        assertFalse(CoreDirectSocks.shouldEnable(vpnMode = true, localProxyEnabled = true, socksPort = 10807, httpPort = 10808))
        assertFalse(CoreDirectSocks.shouldEnable(vpnMode = true, localProxyEnabled = true, socksPort = 10808, httpPort = 10807))
    }

    @Test
    fun testInboundShape() {
        val inbound = CoreDirectSocks.buildInbound(udpEnabled = true, sniffEnabled = true, routeOnly = false)

        assertEquals(AppConfig.TAG_SOCKS_DIRECT, inbound.tag)
        assertEquals("socks-10807", inbound.tag)
        assertEquals("socks", inbound.protocol)
        assertEquals("127.0.0.1", inbound.listen)
        assertEquals(10807, inbound.port)
        assertEquals("noauth", inbound.settings?.auth)
        assertNull(inbound.settings?.accounts)
        assertEquals(true, inbound.settings?.udp)
        assertTrue(inbound.sniffing?.enabled == true)
        assertEquals(listOf("http", "tls", "quic"), inbound.sniffing?.destOverride)
        assertFalse(inbound.sniffing?.destOverride?.contains("fakedns") == true, "10807 must not sniff via fakedns")
    }

    @Test
    fun testUdpFollowsPreference() {
        assertFalse(CoreDirectSocks.buildInbound(udpEnabled = false, sniffEnabled = true, routeOnly = false).settings?.udp == true)
        assertTrue(CoreDirectSocks.buildInbound(udpEnabled = true, sniffEnabled = true, routeOnly = false).settings?.udp == true)
    }

    @Test
    fun testListenHostDefaultsToLoopbackAndAcceptsLanAddress() {
        val loopback = CoreDirectSocks.buildInbound(udpEnabled = true, sniffEnabled = true, routeOnly = false)
        assertEquals(AppConfig.LOOPBACK, loopback.listen, "10807 must stay on loopback unless the LAN switch is on")
        val lan = CoreDirectSocks.buildInbound(udpEnabled = true, sniffEnabled = true, routeOnly = false, listenHost = AppConfig.ALL_INTERFACES)
        assertEquals("0.0.0.0", lan.listen)
        assertEquals(10807, lan.port)
        assertEquals("noauth", lan.settings?.auth, "opening 10807 must not change its auth contract (T1)")
    }

    @Test
    fun testAddInboundAndOutboundCarriesLanListenHost() {
        val config = minimalConfig()

        assertTrue(CoreDirectSocks.addInboundAndOutbound(config, udpEnabled = true, sniffEnabled = true, routeOnly = false, listenHost = AppConfig.ALL_INTERFACES))
        assertTrue(CoreDirectSocks.prependRule(config))

        val inbound = config.inbounds.first { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertEquals(AppConfig.ALL_INTERFACES, inbound.listen)
        assertEquals(10807, inbound.port)
        assertEquals("noauth", inbound.settings?.auth)
        assertTrue(config.outbounds.any { it.tag == AppConfig.TAG_DIRECT_ORIGINAL })
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)
    }

    @Test
    fun testOutboundIsFreedomAsIs() {
        val outbound = CoreDirectSocks.buildOutbound()

        assertEquals("freedom", outbound.protocol)
        assertEquals("direct-original", outbound.tag)
        assertEquals("AsIs", outbound.streamSettings?.sockopt?.domainStrategy)
        val settings = outbound.settings ?: throw AssertionError("settings must be present, not null")
        assertNull(settings.address)
        assertNull(settings.port)
    }

    @Test
    fun testRuleTargetsDirectOriginalByInboundTag() {
        val rule = CoreDirectSocks.buildRule()

        assertEquals("field", rule.type)
        assertEquals(listOf("socks-10807"), rule.inboundTag)
        assertEquals("direct-original", rule.outboundTag)
    }

    @Test
    fun testAddInboundAndOutboundIsIdempotentAndKeepsDefaultOutbound() {
        val config = minimalConfig()
        val defaultOutbound = config.outbounds.first()

        assertTrue(CoreDirectSocks.addInboundAndOutbound(config, udpEnabled = true, sniffEnabled = true, routeOnly = false))
        assertFalse(CoreDirectSocks.addInboundAndOutbound(config, udpEnabled = true, sniffEnabled = true, routeOnly = false))
        assertTrue(CoreDirectSocks.prependRule(config))
        assertFalse(CoreDirectSocks.prependRule(config))

        assertEquals(1, config.inbounds.count { it.tag == AppConfig.TAG_SOCKS_DIRECT })
        assertEquals(1, config.outbounds.count { it.tag == AppConfig.TAG_DIRECT_ORIGINAL })
        assertEquals(1, config.routing.rules.count { it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true })
        assertTrue(config.outbounds.first() === defaultOutbound, "Default outbound must stay first")
    }

    @Test
    fun testPathAPrependsRuleAbovePrivateIp() {
        val config = minimalConfig()

        CoreConfigInboundBuilder.configureInbounds(config)
        CoreConfigManager.configureRouting(config)

        val inbound = config.inbounds.firstOrNull { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertNotNull(inbound, "Path A must add the direct socks inbound")
        assertEquals(10807, inbound?.port)
        assertTrue(config.outbounds.any { it.tag == AppConfig.TAG_DIRECT_ORIGINAL }, "Path A must add the direct-original outbound")
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)

        val privateIpIndex = config.routing.rules.indexOfFirst { it.ip == AppConfig.PRIVATE_IP_LIST }
        assertTrue(privateIpIndex > 0, "Private IP rule must stay below the direct socks rule")
        assertEquals(AppConfig.TAG_PROXY, config.outbounds.first().tag, "Default outbound must remain the profile proxy")
    }

    @Test
    fun testPathBAddsDirectSocksInbound() {
        val nodes = (1..2).mapIndexed { index, _ ->
            com.v2ray.ang.dto.entities.ProfileItem.create(com.v2ray.ang.enums.EConfigType.VLESS).apply {
                remarks = "Node-$index"
                server = "1.2.3.${index + 4}"
                serverPort = "443"
                password = "uuid-$index"
            }
        }

        val config = com.v2ray.ang.smartpool.SmartPoolConfigBuilder.buildMultiInboundConfig(null, nodes, maxPorts = 2)

        assertEquals(3, config.inbounds.size)
        val directSocks = config.inbounds.last()
        assertEquals(AppConfig.TAG_SOCKS_DIRECT, directSocks.tag)
        assertEquals("noauth", directSocks.settings?.auth)
        assertNull(directSocks.settings?.accounts)
        assertTrue(config.outbounds.any { it.tag == AppConfig.TAG_DIRECT_ORIGINAL })
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)
        assertEquals("out-30001", config.outbounds.first().tag)

        val poolInbounds = config.inbounds.filter { it.tag?.startsWith(com.v2ray.ang.smartpool.SmartPoolConstants.TAG_IN_PREFIX) == true }
        assertEquals(2, poolInbounds.size)
        poolInbounds.forEach { assertEquals("password", it.settings?.auth, "Pool inbounds must keep password auth") }
    }
}
