package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * U1-6: DNS package of upstream `5fa043e9` / `ef06bac9` / `35f5c4e5` — region validation, the
 * parallel/serve-stale switches, `disableFallbackIfMatch`, `finalQuery`, and the order of the
 * rules the DNS block adds (`socks-10807 → direct-original` must stay at index 0).
 */
class CoreConfigDnsRegionTest {

    private fun emptyConfig(): V2rayConfig = V2rayConfig(
        log = V2rayConfig.LogBean(),
        inbounds = arrayListOf(),
        outbounds = arrayListOf(),
        routing = V2rayConfig.RoutingBean(domainStrategy = "AsIs", rules = arrayListOf())
    )

    @Test
    fun regionComesFromTheGeoipGeositePairOfTheLastRulesets() {
        val direct = AppConfig.TAG_DIRECT
        assertEquals(
            "cn",
            CoreConfigDnsBuilder.routingRegionFromRulesets(
                listOf(
                    RulesBean(ip = listOf("geoip:us"), outboundTag = direct),
                    RulesBean(ip = listOf("geoip:cn"), outboundTag = direct),
                    RulesBean(domain = listOf("geosite:cn"), outboundTag = direct)
                )
            )
        )
        assertNull(CoreConfigDnsBuilder.routingRegionFromRulesets(listOf(RulesBean(ip = listOf("geoip:cn")))))
        assertNull(CoreConfigDnsBuilder.routingRegionFromRulesets(null))
        assertNull(
            CoreConfigDnsBuilder.routingRegionFromRulesets(
                listOf(
                    RulesBean(ip = listOf("geoip:cn"), outboundTag = direct),
                    RulesBean(domain = listOf("geosite:ru"), outboundTag = direct)
                )
            ),
            "regions of the pair must match"
        )
        assertNull(
            CoreConfigDnsBuilder.routingRegionFromRulesets(
                listOf(
                    RulesBean(ip = listOf("geoip:cn", "geoip:ru"), outboundTag = direct),
                    RulesBean(domain = listOf("geosite:cn"), outboundTag = direct)
                )
            ),
            "a ruleset with more than one entry is not a region pair"
        )
        // Upstream 8b4e966a: only a `direct` pair names the region of the shared DNS policy.
        assertNull(
            CoreConfigDnsBuilder.routingRegionFromRulesets(
                listOf(
                    RulesBean(ip = listOf("geoip:cn"), outboundTag = AppConfig.TAG_PROXY),
                    RulesBean(domain = listOf("geosite:cn"), outboundTag = direct)
                )
            ),
            "a proxy-routed pair does not select the DNS region"
        )
        assertNull(
            CoreConfigDnsBuilder.routingRegionFromRulesets(
                listOf(
                    RulesBean(ip = listOf("geoip:cn"), outboundTag = direct),
                    RulesBean(domain = listOf("geosite:cn"), outboundTag = AppConfig.TAG_PROXY)
                )
            ),
            "the geosite rule must be direct too"
        )
    }

    @Test
    fun regionValidationAddsExpectIpsServersOnlyWhenEnabled() {
        val withRegion = emptyConfig()
        CoreConfigDnsBuilder.configureDns(withRegion, routingRegion = "cn", validateRegion = true, serveStale = false, parallelQuery = false)
        val validated = withRegion.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>()
            .filter { it.expectIPs == listOf("geoip:cn") }
        assertTrue(validated.isNotEmpty(), "region validation must add servers with expectIPs")
        validated.forEach {
            assertEquals(listOf("geosite:cn"), it.domains)
            assertEquals(true, it.skipFallback)
        }
        assertTrue(validated.any { it.tag == AppConfig.TAG_DOMESTIC_DNS }, "domestic region servers keep the domestic tag")
        assertTrue(validated.any { it.tag == null }, "remote region servers carry no tag")

        val withoutRegion = emptyConfig()
        CoreConfigDnsBuilder.configureDns(withoutRegion, routingRegion = null, validateRegion = true, serveStale = false, parallelQuery = false)
        assertTrue(
            withoutRegion.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>().none { it.expectIPs != null },
            "no region → no region-validated servers"
        )

        val validationOff = emptyConfig()
        CoreConfigDnsBuilder.configureDns(validationOff, routingRegion = "cn", validateRegion = false, serveStale = false, parallelQuery = false)
        assertTrue(
            validationOff.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>().none { it.expectIPs != null },
            "PREF_DNS_VALIDATE_REGION=false turns region validation off"
        )
        assertEquals(
            withRegion.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>().count { it.expectIPs == null },
            validationOff.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>().size,
            "with validation off only the plain domestic servers remain"
        )
    }

    @Test
    fun serveStaleAndParallelQueryFollowTheSettings() {
        val defaults = emptyConfig()
        CoreConfigDnsBuilder.configureDns(defaults, validateRegion = false, serveStale = false, parallelQuery = false)
        val dns = defaults.dns!!
        assertEquals(false, dns.serveStale)
        assertEquals(false, dns.enableParallelQuery)
        assertEquals(true, dns.disableFallbackIfMatch)
        assertEquals(AppConfig.TAG_DNS, dns.tag)

        val enabled = emptyConfig()
        CoreConfigDnsBuilder.configureDns(enabled, validateRegion = false, serveStale = true, parallelQuery = true)
        assertEquals(true, enabled.dns!!.serveStale)
        assertEquals(true, enabled.dns!!.enableParallelQuery)
    }

    @Test
    fun onlyTheLastDomesticServerCarriesFinalQuery() {
        val config = emptyConfig()
        CoreConfigDnsBuilder.configureDns(config, validateRegion = false, serveStale = false, parallelQuery = false)
        val domestic = config.dns!!.servers!!.filterIsInstance<V2rayConfig.DnsBean.ServersBean>()
            .filter { it.tag == AppConfig.TAG_DOMESTIC_DNS }
        assertTrue(domestic.isNotEmpty())
        domestic.forEachIndexed { index, server ->
            assertEquals(index == domestic.lastIndex, server.finalQuery == true, "finalQuery only on the last domestic server")
        }
    }

    @Test
    fun dnsRulesAreAppendedAndNeverPushTheDirectSocksRuleFromIndexZero() {
        val config = emptyConfig()
        config.routing.rules.add(
            RulesBean(
                type = "field",
                inboundTag = arrayListOf(AppConfig.TAG_SOCKS_DIRECT),
                outboundTag = AppConfig.TAG_DIRECT_ORIGINAL
            )
        )
        config.routing.rules.add(RulesBean(outboundTag = AppConfig.TAG_DIRECT, ip = ArrayList(AppConfig.PRIVATE_IP_LIST)))

        CoreConfigDnsBuilder.configureDns(config, validateRegion = false, serveStale = false, parallelQuery = false)

        val rules = config.routing.rules
        assertEquals(listOf(AppConfig.TAG_SOCKS_DIRECT), rules.first().inboundTag, "socks-10807 must stay first")
        assertEquals(AppConfig.TAG_DIRECT_ORIGINAL, rules.first().outboundTag)
        val domesticDirect = rules.indexOfFirst { it.inboundTag == listOf(AppConfig.TAG_DOMESTIC_DNS) }
        val proxyDns = rules.indexOfFirst { it.inboundTag == listOf(AppConfig.TAG_DNS) }
        assertEquals(rules.size - 2, domesticDirect, "domestic-dns rule is appended, not inserted at 0")
        assertEquals(rules.size - 1, proxyDns)
        assertEquals(AppConfig.TAG_DIRECT, rules[domesticDirect].outboundTag)
        assertEquals(AppConfig.TAG_PROXY, rules[proxyDns].outboundTag)
        assertFalse(rules.any { it.inboundTag?.any { tag -> tag.startsWith(AppConfig.TAG_DOMESTIC_DNS + "_") } == true }, "no per-rule domestic tags anymore")
    }
}
