package com.v2ray.ang.smartpool

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreConfigDomainResolver
import com.v2ray.ang.core.CoreConfigInboundBuilder
import com.v2ray.ang.core.CoreConfigManager
import com.v2ray.ang.core.CoreDirectSocks
import com.v2ray.ang.core.CoreOutboundBuilder
import com.v2ray.ang.dto.CoreConfigContext
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.V2rayConfig.InboundBean
import com.v2ray.ang.dto.V2rayConfig.OutboundBean
import com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.smartpool.gist.GistSyncManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

object SmartPoolConfigBuilder {
    private const val DEFAULT_TEMPLATE = """
    {
      "log": { "loglevel": "error" },
      "dns": {
        "queryStrategy": "UseIPv4",
        "servers": ["tcp+local://1.1.1.1:53", "8.8.8.8", "1.1.1.1", "localhost"]
      },
      "inbounds": [{
        "tag": "in-template", "listen": "127.0.0.1", "port": 10808, "protocol": "socks",
        "settings": { "auth": "noauth", "udp": true },
        "sniffing": { "enabled": true, "destOverride": ["http", "tls", "quic"] }
      }],
      "outbounds": [],
      "routing": { "domainStrategy": "IPIfNonMatch", "rules": [] }
    }
    """

    fun buildContext(context: Context, guid: String, profile: ProfileItem): CoreConfigContext {
        return CoreConfigContext(context = context, guid = guid, isCustom = true)
    }

    /**
     * T7: the Gist blacklist is applied in VPN mode only. In proxy-only mode (`Proxy only`, no
     * tunnel) the pattern rule is skipped; the `block` outbound is added either way, because
     * routing packs refer to it.
     */
    fun buildMultiInboundConfig(
        context: Context?,
        rawNodes: List<ProfileItem>,
        maxPorts: Int = SmartPoolConstants.DEFAULT_PORT_LIMIT,
        routingPacks: List<RulesBean> = emptyList(),
        blacklistPatterns: List<String> = GistSyncManager.getSavedBlacklistPatterns(),
        applyGistBlacklist: Boolean = SettingsManager.isVpnMode()
    ): V2rayConfig {
        val startedAtNs = System.nanoTime()
        val deduped = SmartPoolNodeFilter.filterAndDeduplicate(rawNodes)
        val nonQuarantined = deduped
            .filterNot { com.v2ray.ang.smartpool.crash.SmartPoolQuarantineManager.isQuarantined(it) }
        val validNodes = nonQuarantined.take(maxPorts)
        if (validNodes.isEmpty()) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: 0 inbound (raw=${rawNodes.size}, dedup=${deduped.size}, quarantined=${deduped.size - nonQuarantined.size}, maxPorts=$maxPorts)"
            )
        }
        val asset = context?.let { runCatching { Utils.readTextFromAssets(it, "v2ray_config.json") }.getOrNull() }
        val jsonText = if (!asset.isNullOrBlank()) asset else DEFAULT_TEMPLATE
        val v2rayConfig = JsonUtil.fromJson(jsonText, V2rayConfig::class.java)
            ?: JsonUtil.fromJson(DEFAULT_TEMPLATE, V2rayConfig::class.java)
            ?: error("Failed to load V2rayConfig template")

        val templateInbound = v2rayConfig.inbounds.firstOrNull()
        val templateInboundJson = if (templateInbound != null) JsonUtil.toJson(templateInbound) else null

        v2rayConfig.log.loglevel = "error"
        v2rayConfig.remarks = SmartPoolConstants.SMART_POOL_REMARKS
        v2rayConfig.inbounds.clear()
        v2rayConfig.outbounds.clear()
        v2rayConfig.routing.rules.clear()
        v2rayConfig.routing.domainStrategy = "IPIfNonMatch"

        val blacklistDomains = ArrayList<String>()
        val blacklistIps = ArrayList<String>()
        blacklistPatterns.forEach {
            if (it.startsWith("ip:") || it.startsWith("geoip:")) blacklistIps.add(it)
            else blacklistDomains.add(it)
        }
        if (blacklistDomains.isNotEmpty() || blacklistIps.isNotEmpty()) {
            if (applyGistBlacklist) {
                v2rayConfig.routing.rules.add(
                    RulesBean(
                        type = "field",
                        outboundTag = AppConfig.TAG_BLOCKED,
                        domain = if (blacklistDomains.isNotEmpty()) blacklistDomains else null,
                        ip = if (blacklistIps.isNotEmpty()) blacklistIps else null
                    )
                )
            } else {
                LogUtil.i(
                    SmartPoolConstants.TAG,
                    "SmartPool: proxy-only mode — Gist blacklist skipped (patterns=${blacklistPatterns.size})"
                )
            }
        }

        validNodes.forEachIndexed { i, node ->
            val port = SmartPoolConstants.BASE_POOL_PORT + i
            val inTag = "${SmartPoolConstants.TAG_IN_PREFIX}$port"
            val outTag = "${SmartPoolConstants.TAG_OUT_PREFIX}$port"

            // Convert first: a node whose outbound cannot be built must not leave an inbound behind
            // without its own outbound and routing rule (its traffic would leak into a neighbour).
            val outbound = CoreOutboundBuilder.convert(node)
            if (outbound == null) {
                LogUtil.w(
                    SmartPoolConstants.TAG,
                    "SmartPool: node '${node.remarks}' skipped for port $port: outbound conversion returned null (type=${node.configType.name})"
                )
                return@forEachIndexed
            }

            val inBean = if (templateInboundJson != null) {
                JsonUtil.fromJson(templateInboundJson, InboundBean::class.java)
            } else null

            if (inBean != null) {
                inBean.tag = inTag
                inBean.listen = AppConfig.LOOPBACK
                inBean.port = port
                inBean.protocol = "socks"
                val (authUser, authPass) = SmartPoolManager.getPoolAuthCredentials()
                val socksAcc = listOf(InboundBean.InSettingsBean.SocksAccountBean(user = authUser, pass = authPass))
                if (inBean.settings == null) {
                    inBean.settings = InboundBean.InSettingsBean(auth = "password", udp = true, accounts = socksAcc)
                } else {
                    inBean.settings?.auth = "password"
                    inBean.settings?.udp = true
                    inBean.settings?.accounts = socksAcc
                }
                if (inBean.sniffing == null) {
                    inBean.sniffing = JsonUtil.fromJson("{\"enabled\":true,\"destOverride\":[\"http\",\"tls\",\"quic\"]}", InboundBean.SniffingBean::class.java)
                } else {
                    inBean.sniffing?.enabled = true
                    inBean.sniffing?.destOverride?.clear()
                    inBean.sniffing?.destOverride?.addAll(listOf("http", "tls", "quic"))
                }
                v2rayConfig.inbounds.add(inBean)
            }

            outbound.tag = outTag
            v2rayConfig.outbounds.add(outbound)
            v2rayConfig.routing.rules.add(RulesBean(type = "field", inboundTag = arrayListOf(inTag), outboundTag = outTag))
        }

        // Routing packs go below every in-3000X rule and above the private-IP rule: placed higher, a
        // domain rule of a pack would swallow the traffic of the pool ports and bypass the leader.
        // An app-scoped rule cannot be resolved to UIDs here, so it is dropped, never widened.
        val appSafePacks = CoreConfigManager.sanitizeAppScopedRules(routingPacks)
        if (appSafePacks.isNotEmpty()) {
            val lastInboundRule = v2rayConfig.routing.rules.indexOfLast { !it.inboundTag.isNullOrEmpty() }
            val insertAt = if (lastInboundRule >= 0) lastInboundRule + 1 else v2rayConfig.routing.rules.size
            v2rayConfig.routing.rules.addAll(insertAt, appSafePacks)
        }

        v2rayConfig.outbounds.add(OutboundBean(protocol = "freedom", tag = "direct", settings = OutboundBean.OutSettingsBean(), streamSettings = StreamSettingsBean()))
        // block is a freedom outbound with a blocking firewall rule (upstream b925a50a), never blackhole
        v2rayConfig.outbounds.add(CoreConfigManager.buildBlockOutbound(StreamSettingsBean()))
        v2rayConfig.routing.rules.add(RulesBean(outboundTag = AppConfig.TAG_DIRECT, ip = ArrayList(AppConfig.PRIVATE_IP_LIST)))
        addDirectSocksExit(v2rayConfig)
        // Domain resolution deferred asynchronously to Xray core via queryStrategy UseIPv4
        if (validNodes.size > 128) {
            val elapsedMs = (System.nanoTime() - startedAtNs) / 1_000_000.0
            LogUtil.i(
                SmartPoolConstants.TAG,
                "SmartPool: built multi-inbound config: nodes=${validNodes.size}, inbounds=${v2rayConfig.inbounds.size}, outbounds=${v2rayConfig.outbounds.size}, rules=${v2rayConfig.routing.rules.size}, directSocks=${CoreDirectSocks.inboundTag} in ${"%.1f".format(elapsedMs)} ms"
            )
        }
        return v2rayConfig
    }

    /**
     * Local exit on 127.0.0.1:10807 (or 0.0.0.0 when the LAN sharing switch is on) → direct-original,
     * same contract as the regular profile path.
     */
    internal fun addDirectSocksExit(
        v2rayConfig: V2rayConfig,
        listenHost: String = CoreConfigInboundBuilder.lanListenHost()
    ) {
        val vpnMode = SettingsManager.isVpnMode()
        val localProxyEnabled = (vpnMode && SettingsManager.isUsingHevTun()) ||
            MmkvManager.decodeSettingsBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)
        val socksPort = SettingsManager.getSocksPort()
        val httpPort = SettingsManager.getHttpPort()
        if (CoreDirectSocks.shouldEnable(vpnMode, localProxyEnabled, socksPort, httpPort)) {
            CoreDirectSocks.addInboundAndOutbound(
                v2rayConfig,
                udpEnabled = MmkvManager.decodeSettingsBool(AppConfig.PREF_SOCKS_ENABLE_UDP, AppConfig.DEFAULT_SOCKS_ENABLE_UDP),
                sniffEnabled = MmkvManager.decodeSettingsBool(AppConfig.PREF_SNIFFING_ENABLED, true) != false,
                routeOnly = MmkvManager.decodeSettingsBool(AppConfig.PREF_ROUTE_ONLY_ENABLED, false),
                listenHost = listenHost
            )
            CoreDirectSocks.prependRule(v2rayConfig)
        } else if (vpnMode) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: direct socks 10807 skipped: localProxy=$localProxyEnabled, socksPort=$socksPort, httpPort=$httpPort"
            )
        }
    }
}
