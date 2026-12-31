package com.v2ray.ang.core

import android.content.Context
import android.text.TextUtils
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.ConfigResult
import com.v2ray.ang.dto.CoreConfigContext
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

object CoreConfigManager {
    private var initConfigCache: String? = null
    private var initConfigCacheWithTun: String? = null

    fun getV2rayConfig(context: Context, guid: String): ConfigResult {
        return try {
            val configContext = CoreConfigContextBuilder.build(context, guid)
                ?: return ConfigResult(status = false, guid = guid, errorMessage = "Failed to build config context")
            if (configContext.isCustom) {
                return CoreConfigCustomBuilder.buildV2rayCustomConfig(configContext, ::initV2rayConfig)
            }
            toConfigResult(configContext, buildUnifiedConfig(configContext))
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to get V2ray config", e)
            ConfigResult(status = false, guid = guid, errorMessage = "Failed to get V2ray config: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun getV2rayConfig4Speedtest(context: Context, guid: String): ConfigResult {
        return try {
            val configContext = CoreConfigContextBuilder.build(context, guid)
                ?: return ConfigResult(status = false, guid = guid, errorMessage = "Failed to build config context")
            if (configContext.isCustom) {
                return CoreConfigCustomBuilder.buildV2rayCustomConfig(configContext, ::initV2rayConfig)
            }
            val v2rayConfig = buildUnifiedConfig(configContext)
            postProcessForSpeedtest(v2rayConfig)
            toConfigResult(configContext, v2rayConfig)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to get V2ray config for speedtest", e)
            ConfigResult(status = false, guid = guid, errorMessage = "Failed to get V2ray config: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun buildUnifiedConfig(configContext: CoreConfigContext): V2rayConfig {
        require(configContext.resolvedOutbounds.isNotEmpty()) { "resolvedOutbounds must not be empty for a non-CUSTOM context" }
        val primaryResolvedOutbound = configContext.resolvedOutbounds.first()
        val v2rayConfig = initV2rayConfig(configContext)
        v2rayConfig.log.loglevel = MmkvManager.decodeSettingsString(AppConfig.PREF_LOGLEVEL) ?: "warning"
        v2rayConfig.remarks = primaryResolvedOutbound.entry.profile.remarks
        CoreConfigInboundBuilder.configureInbounds(v2rayConfig)
        if (v2rayConfig.outbounds.isNotEmpty()) v2rayConfig.outbounds.removeAt(0)
        val existingTags = v2rayConfig.outbounds.mapTo(mutableSetOf()) { it.tag }
        configContext.resolvedOutbounds.forEachIndexed { index, spec ->
            buildOutbounds(spec, index == 0, existingTags, v2rayConfig)
        }
        configureRouting(v2rayConfig)
        migrateBlockOutbound(v2rayConfig)
        CoreConfigDnsBuilder.configureFakeDns(v2rayConfig)
        CoreConfigDnsBuilder.configureDns(
            v2rayConfig,
            routingRegion = CoreConfigContextBuilder.calculateRoutingRegionForDns(v2rayConfig.routing.rules)
        )
        CoreConfigDnsBuilder.configureLocalDns(v2rayConfig)
        applySpeedDisabled(v2rayConfig)
        CoreConfigDomainResolver.resolveOutboundDomainsToHosts(v2rayConfig)
        return v2rayConfig
    }

    private fun buildOutbounds(resolvedOutbound: CoreConfigContext.ResolvedOutbound, prepend: Boolean, existingTags: MutableSet<String>, v2rayConfig: V2rayConfig) {
        if (resolvedOutbound.tag in existingTags) return
        val entry = resolvedOutbound.resolvedEntries.firstOrNull() ?: return
        val outbound = convertProfile2Outbound(entry) ?: return
        outbound.tag = resolvedOutbound.tag
        if (prepend) v2rayConfig.outbounds.add(0, outbound) else v2rayConfig.outbounds.add(outbound)
        existingTags.add(resolvedOutbound.tag)
    }

    /**
     * Convert one profile object into one outbound object.
     *
     * Upstream `1b45020c` (#6401): a CUSTOM_OUTBOUND profile keeps one raw outbound JSON
     * object instead of profile fields, so it is read back as-is.
     */
    private fun convertProfile2Outbound(entry: ProfileEntry): V2rayConfig.OutboundBean? {
        if (entry.profile.configType == EConfigType.CUSTOM_OUTBOUND) {
            MmkvManager.decodeServerRaw(entry.guid)?.let {
                return JsonUtil.fromJsonSafe(it, V2rayConfig.OutboundBean::class.java)
            }
            return null
        }
        return CoreOutboundBuilder.convert(entry.profile)
    }

    private fun postProcessForSpeedtest(v2rayConfig: V2rayConfig) {
        v2rayConfig.log.loglevel = MmkvManager.decodeSettingsString(AppConfig.PREF_LOGLEVEL) ?: "warning"
        v2rayConfig.inbounds.clear()
        v2rayConfig.routing.rules.clear()
        v2rayConfig.dns = null
        v2rayConfig.fakedns = null
        v2rayConfig.stats = null
        // Upstream 679d634b: the latency-test config drops mux so a probe measures the plain outbound.
        // Upstream 9a60ca10: an xdrive outbound keeps its multiplex, Xray-core refuses to load it without Mux.
        v2rayConfig.outbounds
            .filter { it.streamSettings?.network != NetworkType.XDRIVE.type }
            .forEach { key -> key.settings?.multiplex = null }
    }

    private fun toConfigResult(configContext: CoreConfigContext, v2rayConfig: V2rayConfig): ConfigResult {
        return ConfigResult(status = true, guid = configContext.guid, content = JsonUtil.toJsonPretty(v2rayConfig) ?: "")
    }

    private fun initV2rayConfig(configContext: CoreConfigContext): V2rayConfig {
        val context = configContext.context
        val assets = if (CoreConfigInboundBuilder.needTun()) {
            initConfigCacheWithTun ?: Utils.readTextFromAssets(context, "v2ray_config_with_tun.json").also { initConfigCacheWithTun = it }
        } else {
            initConfigCache ?: Utils.readTextFromAssets(context, "v2ray_config.json").also { initConfigCache = it }
        }
        if (TextUtils.isEmpty(assets)) error("Missing config template asset")
        return JsonUtil.fromJson(assets, V2rayConfig::class.java) ?: error("Failed to parse config template")
    }

    /**
     * Turns one saved user routing rule into a routing rule of the config, resolving its app
     * (process) scope (upstream `8bc76fc4`): `process` holds package names that [resolveUids]
     * converts to UID entries. A rule whose packages resolve to nothing is dropped — removing
     * only the process condition would apply its domain/IP/port constraints to every app.
     */
    internal fun buildUserRule(
        rule: V2rayConfig.RoutingBean.RulesBean,
        resolveUids: (List<String>) -> List<String>
    ): V2rayConfig.RoutingBean.RulesBean? {
        val packages = rule.process.orEmpty()
        if (packages.isNotEmpty()) rule.process = resolveUids(packages).ifEmpty { return null }
        return rule
    }

    /**
     * clean-core routes by domain, IP and port only: it has no package→UID resolution, so an
     * app-scoped rule can never match and must never be widened into a rule for every app.
     */
    internal fun sanitizeAppScopedRules(
        rules: List<V2rayConfig.RoutingBean.RulesBean>
    ): List<V2rayConfig.RoutingBean.RulesBean> = rules.mapNotNull { buildUserRule(it) { emptyList() } }

    /**
     * Shared DNS and LAN policy cannot distinguish apps (upstream `200225f7`): only a rule without
     * an app condition may take part in it.
     */
    internal fun appliesToAllApps(rule: V2rayConfig.RoutingBean.RulesBean): Boolean = rule.process.isNullOrEmpty()

    /**
     * The `block` outbound is a `freedom` outbound with a blocking `firewall` rule (upstream
     * `b925a50a`): a `blackhole` outbound is no longer produced. A template or an older config
     * that still carries `blackhole` under [AppConfig.TAG_BLOCKED] is migrated in place, the
     * rest of the outbound (streamSettings/sockopt) is kept.
     */
    internal fun migrateBlockOutbound(v2rayConfig: V2rayConfig) {
        val index = v2rayConfig.outbounds.indexOfFirst { it.tag == AppConfig.TAG_BLOCKED }
        if (index < 0) return
        val existing = v2rayConfig.outbounds[index]
        if (!existing.protocol.equals("blackhole", ignoreCase = true)) return
        v2rayConfig.outbounds[index] = buildBlockOutbound(existing.streamSettings)
    }

    /** Single source of the blocking outbound for the profile template and the pool config. */
    internal fun buildBlockOutbound(
        streamSettings: com.v2ray.ang.dto.StreamSettingsBean? = null
    ): V2rayConfig.OutboundBean {
        return V2rayConfig.OutboundBean(
            tag = AppConfig.TAG_BLOCKED,
            protocol = AppConfig.PROTOCOL_FREEDOM,
            settings = V2rayConfig.OutboundBean.OutSettingsBean(
                firewall = listOf(
                    V2rayConfig.OutboundBean.OutSettingsBean.FreedomFirewallBean(
                        action = "block",
                        reply = V2rayConfig.OutboundBean.OutSettingsBean.FreedomFirewallBean.ReplyBean(type = "http")
                    )
                )
            ),
            streamSettings = streamSettings
        )
    }

    private fun applySpeedDisabled(v2rayConfig: V2rayConfig) {
        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_SPEED_ENABLED) != true) {
            v2rayConfig.stats = null
            v2rayConfig.policy?.system = null
        }
    }

    /**
     * T7: the Gist blacklist is applied in VPN mode only. In proxy-only mode (`Proxy only`, no
     * tunnel) the pattern rule is skipped; the `block` outbound stays in the config either way,
     * because routing packs refer to it.
     */
    internal fun configureRouting(
        v2rayConfig: V2rayConfig,
        blacklistPatterns: List<String> = com.v2ray.ang.smartpool.gist.GistSyncManager.getSavedBlacklistPatterns(),
        applyGistBlacklist: Boolean = SettingsManager.isVpnMode()
    ) {
        v2rayConfig.routing.domainStrategy = "AsIs"
        val domains = ArrayList<String>()
        val ips = ArrayList<String>()
        blacklistPatterns.forEach {
            if (it.startsWith("ip:") || it.startsWith("geoip:")) ips.add(it)
            else domains.add(it)
        }
        if (!applyGistBlacklist) {
            if (blacklistPatterns.isNotEmpty()) {
                LogUtil.i(SmartPoolConstants.TAG, "SmartPool: proxy-only mode — Gist blacklist skipped (patterns=${blacklistPatterns.size})")
            }
        } else if (domains.isNotEmpty() || ips.isNotEmpty()) {
            v2rayConfig.routing.rules.add(0, V2rayConfig.RoutingBean.RulesBean(
                outboundTag = AppConfig.TAG_BLOCKED,
                domain = if (domains.isNotEmpty()) domains else null,
                ip = if (ips.isNotEmpty()) ips else null
            ))
        }
        v2rayConfig.routing.rules.add(V2rayConfig.RoutingBean.RulesBean(outboundTag = AppConfig.TAG_DIRECT, ip = AppConfig.PRIVATE_IP_LIST))
        // Last, so the direct socks rule lands above the blacklist rule inserted at 0 above.
        CoreDirectSocks.prependRule(v2rayConfig)
    }

}

