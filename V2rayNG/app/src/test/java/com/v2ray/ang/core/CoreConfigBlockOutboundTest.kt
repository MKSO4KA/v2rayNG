package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * U1-5: `block` is a `freedom` outbound carrying a blocking `firewall` rule (upstream `b925a50a`),
 * `blackhole` is not produced anywhere; DTO matches xray-core (upstream `0969f2ad`).
 */
class CoreConfigBlockOutboundTest {

    private fun templateDir(): File {
        val candidates = listOf(
            "src/main/assets",
            "app/src/main/assets",
            "V2rayNG/app/src/main/assets"
        )
        return candidates.map { File(it) }.firstOrNull { File(it, "v2ray_config.json").isFile }
            ?: error("v2ray_config.json not found from ${File(".").absolutePath}")
    }

    @Test
    fun templatesCarryFreedomBlockOutboundWithFirewall() {
        for (name in listOf("v2ray_config.json", "v2ray_config_with_tun.json")) {
            val text = File(templateDir(), name).readText()
            assertFalse(text.contains("blackhole"), "$name must not contain a blackhole outbound")
            val config = JsonUtil.fromJson(text, V2rayConfig::class.java)
            assertNotNull(config, "$name must parse into V2rayConfig")
            val block = config!!.outbounds.firstOrNull { it.tag == AppConfig.TAG_BLOCKED }
            assertNotNull(block, "$name must define the ${AppConfig.TAG_BLOCKED} outbound")
            assertEquals("freedom", block!!.protocol)
            val firewall = block.settings?.firewall
            assertEquals(1, firewall?.size, "$name: one firewall rule")
            assertEquals("block", firewall!!.first().action)
            assertEquals("http", firewall.first().reply?.type)
        }
    }

    @Test
    fun legacyBlackholeBlockOutboundIsMigrated() {
        val config = V2rayConfig(
            log = V2rayConfig.LogBean(),
            inbounds = arrayListOf(),
            outbounds = arrayListOf(
                V2rayConfig.OutboundBean(tag = AppConfig.TAG_PROXY, protocol = "vless"),
                V2rayConfig.OutboundBean(
                    tag = AppConfig.TAG_BLOCKED,
                    protocol = "blackhole",
                    settings = V2rayConfig.OutboundBean.OutSettingsBean(),
                    streamSettings = StreamSettingsBean()
                )
            ),
            routing = V2rayConfig.RoutingBean(domainStrategy = "AsIs", rules = arrayListOf())
        )

        CoreConfigManager.migrateBlockOutbound(config)

        val block = config.outbounds.first { it.tag == AppConfig.TAG_BLOCKED }
        assertEquals("freedom", block.protocol)
        assertEquals("block", block.settings?.firewall?.firstOrNull()?.action)
        assertEquals("http", block.settings?.firewall?.firstOrNull()?.reply?.type)
        assertNotNull(block.streamSettings, "streamSettings of the migrated outbound is kept")
        val json = JsonUtil.toJsonPretty(config)
        assertFalse(json!!.contains("blackhole"))
        assertTrue(json.contains("\"firewall\""))
    }

    @Test
    fun directOutboundIsNotTouchedByMigration() {
        val config = V2rayConfig(
            log = V2rayConfig.LogBean(),
            inbounds = arrayListOf(),
            outbounds = arrayListOf(
                V2rayConfig.OutboundBean(tag = AppConfig.TAG_DIRECT, protocol = AppConfig.PROTOCOL_FREEDOM)
            ),
            routing = V2rayConfig.RoutingBean(domainStrategy = "AsIs", rules = arrayListOf())
        )

        CoreConfigManager.migrateBlockOutbound(config)

        assertEquals(1, config.outbounds.size)
        assertNull(config.outbounds.first().settings?.firewall)
    }

    @Test
    fun streamAndTlsSettingsKeepSyncedXrayFields() {
        val stream = StreamSettingsBean(
            network = "raw",
            method = "auto",
            rawSettings = StreamSettingsBean.TcpSettingsBean(),
            xdriveSettings = StreamSettingsBean.XdriveSettingsBean(
                service = "s3",
                remoteFolder = "dir",
                secrets = listOf("secret"),
                concurrency = 2,
                xmux = StreamSettingsBean.XdriveSettingsBean.XmuxSettingsBean(maxConnections = 4)
            ),
            tlsSettings = StreamSettingsBean.TlsSettingsBean(
                serverName = "example.org",
                rejectUnknownSni = true,
                curvePreferences = listOf("X25519", "P256"),
                echSockopt = StreamSettingsBean.SockoptBean(),
                useSystemCA = true
            ),
            sockopt = StreamSettingsBean.SockoptBean(addressPortStrategy = "auto")
        )

        val json = JsonUtil.toJson(stream)
        listOf(
            "\"method\":\"auto\"",
            "\"rawSettings\"",
            "\"xdriveSettings\"",
            "\"xmux\"",
            "\"addressPortStrategy\":\"auto\"",
            "\"rejectUnknownSni\":true",
            "\"curvePreferences\"",
            "\"echSockopt\"",
            "\"useSystemCA\":true"
        ).forEach { assertTrue(json.contains(it), "serialized stream settings must contain $it: $json") }

        val back = JsonUtil.fromJson(json, StreamSettingsBean::class.java)!!
        assertEquals("auto", back.method)
        assertNotNull(back.rawSettings)
        assertEquals("s3", back.xdriveSettings?.service)
        assertEquals(4.0, back.xdriveSettings?.xmux?.maxConnections, "Gson reads a free-form number as Double")
        assertEquals("auto", back.sockopt?.addressPortStrategy)
        assertEquals(true, back.tlsSettings?.rejectUnknownSni)
        assertEquals(listOf("X25519", "P256"), back.tlsSettings?.curvePreferences)
        assertNotNull(back.tlsSettings?.echSockopt)
        assertEquals(true, back.tlsSettings?.useSystemCA)
    }
}
