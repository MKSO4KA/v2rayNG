package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager

object CoreConfigDnsBuilder {
    fun configureFakeDns(v2rayConfig: V2rayConfig) {
        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_LOCAL_DNS_ENABLED) == true
            && MmkvManager.decodeSettingsBool(AppConfig.PREF_FAKE_DNS_ENABLED) == true
        ) {
            v2rayConfig.fakedns = listOf(V2rayConfig.FakednsBean())
        }
    }

    fun configureLocalDns(v2rayConfig: V2rayConfig) {
        val localDnsEnabled = MmkvManager.decodeSettingsBool(AppConfig.PREF_LOCAL_DNS_ENABLED) == true
        if (localDnsEnabled && MmkvManager.decodeSettingsBool(AppConfig.PREF_FAKE_DNS_ENABLED) == true) {
            v2rayConfig.dns?.servers?.add(
                0,
                V2rayConfig.DnsBean.ServersBean(address = "fakedns")
            )

        }
        if (SettingsManager.isVpnMode()) {
            val inboundTag = if (SettingsManager.isUsingHevTun()) "socks" else "tun"
            v2rayConfig.routing.rules.add(
                0,
                V2rayConfig.RoutingBean.RulesBean(
                    inboundTag = arrayListOf(inboundTag),
                    outboundTag = "dns-out",
                    port = "53",
                )
            )
            if (v2rayConfig.outbounds.none { e -> e.protocol == "dns" && e.tag == "dns-out" }) {
                v2rayConfig.outbounds.add(V2rayConfig.OutboundBean(protocol = "dns", tag = "dns-out", settings = null, streamSettings = null))
            }
        }
    }

    /**
     * Builds the `dns` block of the config (upstream `5fa043e9`, `ef06bac9`, `35f5c4e5`).
     *
     * Server order: region-validated servers (only with [routingRegion]) → domestic servers of the
     * direct region → remote servers → nothing else. The last domestic server carries
     * `finalQuery = true`, and the DNS block always asks for `disableFallbackIfMatch`.
     *
     * The routing rules added here go to the END of `routing.rules` — never to index 0, so the
     * `socks-10807 → direct-original` rule of T1/T3 stays first.
     */
    fun configureDns(
        v2rayConfig: V2rayConfig,
        routingRegion: String? = null,
        validateRegion: Boolean = MmkvManager.decodeSettingsBool(AppConfig.PREF_DNS_VALIDATE_REGION, true),
        serveStale: Boolean = MmkvManager.decodeSettingsBool(AppConfig.PREF_DNS_SERVE_STALE, false),
        parallelQuery: Boolean = MmkvManager.decodeSettingsBool(AppConfig.PREF_DNS_PARALLEL_QUERY, false),
    ) {
        val servers = ArrayList<Any>()
        val remoteDns = SettingsManager.getRemoteDnsServers()
        val domesticDns = SettingsManager.getDomesticDnsServers()
        val hosts = buildDnsHostsFromRoutingRules()

        if (validateRegion) addRegionValidatedServers(servers, routingRegion, remoteDns, domesticDns)

        domesticDns.forEachIndexed { index, address ->
            servers.add(
                V2rayConfig.DnsBean.ServersBean(
                    address = address,
                    skipFallback = true,
                    finalQuery = if (index == domesticDns.lastIndex) true else null,
                    tag = AppConfig.TAG_DOMESTIC_DNS
                )
            )
        }
        remoteDns.forEach { servers.add(it) }

        v2rayConfig.dns = V2rayConfig.DnsBean(
            servers = servers,
            hosts = hosts,
            tag = AppConfig.TAG_DNS,
            disableFallbackIfMatch = true,
            serveStale = serveStale,
            enableParallelQuery = parallelQuery
        )
        v2rayConfig.routing.rules.add(
            V2rayConfig.RoutingBean.RulesBean(
                outboundTag = AppConfig.TAG_DIRECT,
                inboundTag = arrayListOf(AppConfig.TAG_DOMESTIC_DNS),
                domain = null
            )
        )
        v2rayConfig.routing.rules.add(
            V2rayConfig.RoutingBean.RulesBean(outboundTag = AppConfig.TAG_PROXY, inboundTag = arrayListOf(AppConfig.TAG_DNS), domain = null)
        )
    }

    /**
     * Domestic and remote resolvers answer the region's domains and must return the region's IPs
     * (`expectIPs`); a mismatch makes Xray fall back to the next server. Empty region — no servers.
     */
    private fun addRegionValidatedServers(
        servers: ArrayList<Any>,
        routingRegion: String?,
        remoteDns: List<String>,
        domesticDns: List<String>,
    ) {
        val region = routingRegion?.trim()
        if (region.isNullOrEmpty()) return
        val regionDomains = listOf("geosite:$region")
        val geoipRegion = arrayListOf("geoip:$region")

        domesticDns.forEach { address ->
            servers.add(
                V2rayConfig.DnsBean.ServersBean(
                    address = address,
                    domains = regionDomains,
                    expectIPs = geoipRegion,
                    skipFallback = true,
                    tag = AppConfig.TAG_DOMESTIC_DNS
                )
            )
        }
        remoteDns.forEach { address ->
            servers.add(
                V2rayConfig.DnsBean.ServersBean(
                    address = address,
                    domains = regionDomains,
                    expectIPs = geoipRegion,
                    skipFallback = true,
                )
            )
        }
    }

    /**
     * Region of the user's routing ruleset pair (upstream `5fa043e9`, tightened by `8b4e966a`): the
     * last two global rules must be `ip = [geoip:<region>]` followed by `domain = [geosite:<region>]`
     * with the same `<region>` and both routing to `direct`. Anything else — no pair, a different
     * outbound tag, different regions, extra entries — gives null (no validation).
     */
    internal fun routingRegionFromRulesets(rules: List<RulesBean>?): String? {
        if (rules == null) return null
        // App-scoped rules cannot choose the region of the shared DNS policy (upstream 200225f7).
        val global = rules.filter { CoreConfigManager.appliesToAllApps(it) }
        if (global.size < 2) return null
        val (secondLast, last) = global.takeLast(2)
        if (secondLast.outboundTag != AppConfig.TAG_DIRECT || last.outboundTag != AppConfig.TAG_DIRECT) return null
        val ip = secondLast.ip
        val domain = last.domain
        if (ip == null || ip.size != 1 || !ip[0].startsWith("geoip:")) return null
        if (domain == null || domain.size != 1 || !domain[0].startsWith("geosite:")) return null
        val geoRegion = ip[0].substringAfter("geoip:")
        val siteRegion = domain[0].substringAfter("geosite:")
        return if (geoRegion.isNotEmpty() && geoRegion == siteRegion) geoRegion else null
    }

    fun buildDnsHostsFromRoutingRules(): MutableMap<String, Any> {
        val hosts = mutableMapOf<String, Any>()
        hosts[AppConfig.GOOGLEAPIS_CN_DOMAIN] = AppConfig.GOOGLEAPIS_COM_DOMAIN
        hosts[AppConfig.DNS_ALIDNS_DOMAIN] = AppConfig.DNS_ALIDNS_ADDRESSES
        hosts[AppConfig.DNS_CISCO_SSE_DOMAIN] = AppConfig.DNS_CISCO_SSE_ADDRESSES
        hosts[AppConfig.DNS_CISCO_UMBRELLA_DOMAIN] = AppConfig.DNS_CISCO_UMBRELLA_ADDRESSES
        hosts[AppConfig.DNS_CLOUDFLARE_ONE_DOMAIN] = AppConfig.DNS_CLOUDFLARE_ONE_ADDRESSES
        hosts[AppConfig.DNS_CLOUDFLARE_ONEDOT_DNS_DOMAIN] = AppConfig.DNS_CLOUDFLARE_ONEDOT_DNS_ADDRESSES
        hosts[AppConfig.DNS_CLOUDFLARE_DNS_COM_DOMAIN] = AppConfig.DNS_CLOUDFLARE_DNS_COM_ADDRESSES
        hosts[AppConfig.DNS_CLOUDFLARE_DNS_DOMAIN] = AppConfig.DNS_CLOUDFLARE_DNS_ADDRESSES
        hosts[AppConfig.DNS_CLOUDFLARE_WARP_DOMAIN] = AppConfig.DNS_CLOUDFLARE_WARP_ADDRESSES
        hosts[AppConfig.DNS_DNSPOD_DOH_DOMAIN] = AppConfig.DNS_DNSPOD_DOH_ADDRESSES
        hosts[AppConfig.DNS_DNSPOD_DOT_DOMAIN] = AppConfig.DNS_DNSPOD_DOT_ADDRESSES
        hosts[AppConfig.DNS_GOOGLE_DOMAIN] = AppConfig.DNS_GOOGLE_ADDRESSES
        hosts[AppConfig.DNS_QUAD9_DOMAIN] = AppConfig.DNS_QUAD9_ADDRESSES
        hosts[AppConfig.DNS_SB_DOMAIN] = AppConfig.DNS_SB_ADDRESSES
        hosts[AppConfig.DNS_YANDEX_DOMAIN] = AppConfig.DNS_YANDEX_ADDRESSES

        val userHosts = MmkvManager.decodeSettingsString(AppConfig.PREF_DNS_HOSTS)
        if (userHosts.isNotNullEmpty()) {
            val userHostsMap = userHosts?.split(",").orEmpty()
                .filter { it.isNotBlank() && it.contains(":") }
                .associate {
                    val parts = it.split(":", limit = 2)
                    parts[0].trim() to parts[1].trim()
                }
            hosts.putAll(userHostsMap)
        }
        return hosts
    }
}
