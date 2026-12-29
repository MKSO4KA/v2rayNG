package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * T9: the "Allow connections from the LAN" switch opens the local socks ports (10808, 10807)
 * on all interfaces and keeps them on loopback when it is off (the default).
 */
class CoreConfigAllowLanTest {

    private fun template(): V2rayConfig {
        val candidates = listOf("src/main/assets", "app/src/main/assets", "V2rayNG/app/src/main/assets")
        val dir = candidates.map { File(it) }.firstOrNull { File(it, "v2ray_config.json").isFile }
            ?: error("v2ray_config.json not found from ${File(".").absolutePath}")
        return JsonUtil.fromJson(File(dir, "v2ray_config.json").readText(), V2rayConfig::class.java)!!
    }

    @Test
    fun allInterfacesConstantIsTheWildcardAddress() {
        assertEquals("0.0.0.0", AppConfig.ALL_INTERFACES)
        assertEquals("127.0.0.1", AppConfig.LOOPBACK)
    }

    @Test
    fun lanListenHostFollowsTheSwitchAndIsOffByDefault() {
        assertEquals("127.0.0.1", CoreConfigInboundBuilder.lanListenHost(sharingEnabled = false))
        assertEquals("0.0.0.0", CoreConfigInboundBuilder.lanListenHost(sharingEnabled = true))
        // no MMKV in JVM: the preference reads as unset, so the switch must stay off
        assertEquals("127.0.0.1", CoreConfigInboundBuilder.lanListenHost(), "LAN sharing must be off by default")
    }

    @Test
    fun socksAndDirectSocksStayOnLoopbackWhenSharingIsOff() {
        val config = template()

        CoreConfigInboundBuilder.configureInbounds(config, listenHost = AppConfig.LOOPBACK)

        val socks = config.inbounds.first { it.tag == "socks" }
        assertEquals("127.0.0.1", socks.listen)
        assertEquals(10808, socks.port)
        assertEquals("noauth", socks.settings?.auth, "socks auth must not change with the switch")

        val direct = config.inbounds.firstOrNull { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertNotNull(direct, "VPN mode must still raise socks-10807")
        assertEquals("127.0.0.1", direct?.listen)
        assertEquals(10807, direct?.port)
        assertEquals("noauth", direct?.settings?.auth, "10807 stays noauth (T1)")
    }

    @Test
    fun socksAndDirectSocksListenOnAllInterfacesWhenSharingIsOn() {
        val config = template()

        CoreConfigInboundBuilder.configureInbounds(config, listenHost = AppConfig.ALL_INTERFACES)

        val socks = config.inbounds.first { it.tag == "socks" }
        assertEquals("0.0.0.0", socks.listen, "LAN sharing must open the local socks inbound")
        assertEquals(10808, socks.port)
        assertEquals("noauth", socks.settings?.auth, "socks auth must not change with the switch")

        val direct = config.inbounds.firstOrNull { it.tag == AppConfig.TAG_SOCKS_DIRECT }
        assertNotNull(direct, "VPN mode must still raise socks-10807")
        assertEquals("0.0.0.0", direct?.listen, "LAN sharing must open socks-10807 too")
        assertEquals(10807, direct?.port)
        assertEquals("noauth", direct?.settings?.auth)
        // only the two public local proxy ports are opened: the internal pool ports keep loopback
        val opened = config.inbounds.filter { it.listen == AppConfig.ALL_INTERFACES }.map { it.tag }
        assertEquals(setOf("socks", AppConfig.TAG_SOCKS_DIRECT), opened.toSet())
    }

    @Test
    fun switchingSharingOnDoesNotChangeRoutingShape() {
        val off = template().also {
            CoreConfigInboundBuilder.configureInbounds(it, listenHost = AppConfig.LOOPBACK)
            CoreConfigManager.configureRouting(it)
        }
        val on = template().also {
            CoreConfigInboundBuilder.configureInbounds(it, listenHost = AppConfig.ALL_INTERFACES)
            CoreConfigManager.configureRouting(it)
        }

        assertEquals(off.inbounds.map { it.tag }, on.inbounds.map { it.tag }, "inbound set must not depend on the switch")
        assertEquals(off.inbounds.map { it.port }, on.inbounds.map { it.port }, "ports must not depend on the switch")
        assertEquals(off.outbounds.map { it.tag }, on.outbounds.map { it.tag })
        assertEquals(off.routing.rules.map { it.outboundTag }, on.routing.rules.map { it.outboundTag })

        val rule = on.routing.rules.first { it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true }
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, rule.outboundTag, "socks-10807 must still go to direct-original")
    }

    @Test
    fun ruleOrderKeepsDirectSocksAtZeroAbovePrivateIps() {
        val config = template()

        CoreConfigInboundBuilder.configureInbounds(config, listenHost = AppConfig.ALL_INTERFACES)
        CoreConfigManager.configureRouting(config)

        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, config.routing.rules.first().outboundTag)
        val privateIpIndex = config.routing.rules.indexOfFirst { it.ip == AppConfig.PRIVATE_IP_LIST }
        assertTrue(privateIpIndex > 0, "private IP rule must stay below the direct socks rule")
        assertEquals(AppConfig.TAG_PROXY, config.outbounds.first().tag, "default outbound must stay the profile proxy")
    }
}
