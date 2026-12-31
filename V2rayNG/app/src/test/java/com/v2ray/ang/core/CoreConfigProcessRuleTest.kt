package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.SmartPoolConfigBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * U1-7, port of upstream `8bc76fc4` / `200225f7`: an app-scoped routing rule must never be widened
 * into a rule for every app, and it must not take part in the shared DNS policy.
 */
class CoreConfigProcessRuleTest {

    private val direct = RulesBean(
        domain = listOf("domain:example.org"),
        process = listOf("app.one", "app.two"),
        outboundTag = AppConfig.TAG_DIRECT
    )

    private fun nodes(count: Int): List<ProfileItem> = (1..count).map { i ->
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "Node-$i"
            server = "192.168.10.${(i % 250) + 1}"
            serverPort = (10000 + i).toString()
            password = "uuid-$i"
        }
    }

    @Test
    fun missingProcessMatchesCannotTurnAnAppExceptionIntoAGlobalDirectRule() {
        assertNull(CoreConfigManager.buildUserRule(direct.copy()) { emptyList() })
        val global = direct.copy(process = null)
        val kept = CoreConfigManager.buildUserRule(global) { error("No packages to resolve") }
        assertEquals(global.domain, kept?.domain)
        assertEquals(global.outboundTag, kept?.outboundTag)
    }

    @Test
    fun partiallyResolvedRulesRetainBothTheUidAndDomainConstraints() {
        val rule = requireNotNull(CoreConfigManager.buildUserRule(direct.copy()) { listOf("12345") })
        assertEquals(listOf("12345"), rule.process)
        assertEquals(direct.domain, rule.domain)
        assertEquals(direct.outboundTag, rule.outboundTag)
    }

    @Test
    fun sanitizerDropsAppScopedRulesAndKeepsGlobalOnes() {
        val global = RulesBean(domain = listOf("domain:global.example"), outboundTag = AppConfig.TAG_BLOCKED)
        val kept = CoreConfigManager.sanitizeAppScopedRules(listOf(direct.copy(), global))
        assertEquals(listOf(global), kept)
        assertFalse(CoreConfigManager.appliesToAllApps(direct))
        assertTrue(CoreConfigManager.appliesToAllApps(global))
    }

    @Test
    fun appScopedPackRuleNeverReachesThePoolConfig() {
        val appScoped = RulesBean(domain = listOf("domain:app.example"), process = listOf("app.one"), outboundTag = AppConfig.TAG_BLOCKED)
        val global = RulesBean(domain = listOf("domain:global.example"), outboundTag = AppConfig.TAG_BLOCKED)

        val config = SmartPoolConfigBuilder.buildMultiInboundConfig(
            null, nodes(1), maxPorts = 1, routingPacks = listOf(appScoped, global)
        )

        assertTrue(
            config.routing.rules.none { it.domain?.contains("domain:app.example") == true },
            "an app-scoped rule has no UIDs to match and must be dropped, not widened"
        )
        assertTrue(config.routing.rules.any { it.domain?.contains("domain:global.example") == true })
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), config.routing.rules.first().inboundTag)
    }

    @Test
    fun appScopedRulesDoNotChooseTheRegionOfTheSharedDnsPolicy() {
        val appScopedIp = RulesBean(ip = listOf("geoip:cn"), process = listOf("app.one"), outboundTag = AppConfig.TAG_DIRECT)
        val appScopedDomain = RulesBean(domain = listOf("geosite:cn"), process = listOf("app.one"), outboundTag = AppConfig.TAG_DIRECT)

        assertNull(CoreConfigDnsBuilder.routingRegionFromRulesets(listOf(appScopedIp, appScopedDomain)))

        val global = listOf(
            RulesBean(ip = listOf("geoip:cn"), outboundTag = AppConfig.TAG_DIRECT),
            RulesBean(domain = listOf("geosite:cn"), outboundTag = AppConfig.TAG_DIRECT)
        )
        assertEquals("cn", CoreConfigDnsBuilder.routingRegionFromRulesets(listOf(appScopedIp) + global))
        assertEquals("cn", CoreConfigContextBuilder.calculateRoutingRegionForDns(global))
    }
}
