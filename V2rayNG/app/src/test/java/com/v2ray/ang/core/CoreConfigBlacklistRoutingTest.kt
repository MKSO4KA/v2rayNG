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
 * U1-5 on the regular profile path: the blacklist rule goes to index 0 and points at the `block`
 * outbound of the template, which is a `freedom` outbound with a blocking `firewall`.
 */
class CoreConfigBlacklistRoutingTest {

    private val patterns = listOf("domain:rezvorck.github.io", "domain:tigr1234566.github.io")

    private fun template(): V2rayConfig {
        val candidates = listOf("src/main/assets", "app/src/main/assets", "V2rayNG/app/src/main/assets")
        val dir = candidates.map { File(it) }.firstOrNull { File(it, "v2ray_config.json").isFile }
            ?: error("v2ray_config.json not found from ${File(".").absolutePath}")
        return JsonUtil.fromJson(File(dir, "v2ray_config.json").readText(), V2rayConfig::class.java)!!
    }

    @Test
    fun blacklistRuleIsFirstAndPointsAtTheFreedomBlockOutbound() {
        val config = template()
        config.inbounds.clear()
        config.outbounds.removeAll { it.tag != AppConfig.TAG_BLOCKED }

        CoreConfigManager.configureRouting(config, patterns)
        CoreConfigManager.migrateBlockOutbound(config)

        val rule = config.routing.rules.first()
        assertEquals(AppConfig.TAG_BLOCKED, rule.outboundTag)
        assertEquals(patterns, rule.domain)
        assertNull(rule.ip)
        assertEquals("field", rule.type)

        val block = config.outbounds.first { it.tag == AppConfig.TAG_BLOCKED }
        assertEquals("freedom", block.protocol)
        assertEquals("block", block.settings?.firewall?.firstOrNull()?.action)
        assertEquals("http", block.settings?.firewall?.firstOrNull()?.reply?.type)
        assertNull(block.settings?.firewall?.firstOrNull()?.network)

        val json = JsonUtil.toJsonPretty(config)!!
        assertTrue(json.contains("\"outboundTag\": \"block\""), json)
        assertTrue(json.contains("\"firewall\""), json)
        assertTrue(!json.contains("blackhole"), json)
        assertNotNull(config.routing.rules.lastOrNull { it.outboundTag == AppConfig.TAG_DIRECT })
    }

    @Test
    fun noPatternsAddsNoBlockruleOnTheProfilePath() {
        val config = template()
        config.inbounds.clear()
        config.routing.rules.clear()

        CoreConfigManager.configureRouting(config, emptyList())

        assertTrue(config.routing.rules.none { it.outboundTag == AppConfig.TAG_BLOCKED })
        assertEquals(1, config.routing.rules.size, "only the private-IP rule (no socks-10807 inbound in this fixture)")
    }
}
