package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * T7: the Gist blacklist of the regular profile path is applied in VPN mode only. In proxy-only
 * mode (`Proxy only`, no tunnel) the blacklist rule is skipped, while the `block` outbound of the
 * template stays in the config (routing packs refer to it).
 */
class CoreConfigBlacklistProxyOnlyTest {

    private val patterns = listOf("domain:rezvorck.github.io", "domain:tigr1234566.github.io")

    private fun template(): V2rayConfig {
        val candidates = listOf("src/main/assets", "app/src/main/assets", "V2rayNG/app/src/main/assets")
        val dir = candidates.map { File(it) }.firstOrNull { File(it, "v2ray_config.json").isFile }
            ?: error("v2ray_config.json not found from ${File(".").absolutePath}")
        return JsonUtil.fromJson(File(dir, "v2ray_config.json").readText(), V2rayConfig::class.java)!!
    }

    @Test
    fun proxyOnlySkipsBlacklistOnProfilePath() {
        val config = template()
        config.inbounds.clear()
        config.outbounds.removeAll { it.tag != AppConfig.TAG_BLOCKED }

        CoreConfigManager.configureRouting(config, patterns, applyGistBlacklist = false)

        assertTrue(
            config.routing.rules.none { it.outboundTag == AppConfig.TAG_BLOCKED },
            "proxy-only must not carry the blacklist rule: ${config.routing.rules}"
        )
        assertEquals(1, config.routing.rules.size, "only the private-IP rule (no socks-10807 inbound in this fixture)")
        assertEquals(AppConfig.TAG_DIRECT, config.routing.rules.first().outboundTag)
        assertNotNull(config.outbounds.firstOrNull { it.tag == AppConfig.TAG_BLOCKED }, "the block outbound stays")
        val json = JsonUtil.toJsonPretty(config)!!
        assertTrue(!json.contains("domain:rezvorck.github.io"), json)
    }

    @Test
    fun vpnModeKeepsBlacklistOnProfilePath() {
        val config = template()
        config.inbounds.clear()
        config.outbounds.removeAll { it.tag != AppConfig.TAG_BLOCKED }

        CoreConfigManager.configureRouting(config, patterns, applyGistBlacklist = true)

        val rule = config.routing.rules.first()
        assertEquals(AppConfig.TAG_BLOCKED, rule.outboundTag)
        assertEquals(patterns, rule.domain)
        assertNull(rule.ip)
        assertNull(rule.inboundTag)
        assertEquals(2, config.routing.rules.size, "blacklist + private IP")
    }

    @Test
    fun defaultFollowsSettingsModeAndInJvmIsVpn() {
        val config = template()
        config.inbounds.clear()
        config.outbounds.removeAll { it.tag != AppConfig.TAG_BLOCKED }

        // no MMKV in JVM: SettingsManager.isVpnMode() is true, so the flag defaults to "apply"
        CoreConfigManager.configureRouting(config, patterns)

        val rule = config.routing.rules.first()
        assertEquals(AppConfig.TAG_BLOCKED, rule.outboundTag)
        assertEquals(patterns, rule.domain)
    }
}
