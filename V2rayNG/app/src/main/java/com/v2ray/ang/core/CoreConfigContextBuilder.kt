package com.v2ray.ang.core

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.CoreConfigContext
import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.enums.CoreResolvedType
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

/**
 * Build runtime context from the selected profile.
 *
 * All outbound type analysis is completed here for both the selected profile
 * and routing targets. Custom profiles are returned immediately without
 * entering the normal analysis flow.
 */
object CoreConfigContextBuilder {

    /**
     * Load one profile and produce a fully analyzed context.
     *
     * Null is returned only when the selected profile cannot be loaded.
     */
    fun build(context: Context, guid: String): CoreConfigContext? {
        val config = MmkvManager.decodeServerConfig(guid) ?: return null

        // CUSTOM: return immediately — CoreConfigManager handles this path on its own.
        if (config.configType == EConfigType.CUSTOM) {
            return CoreConfigContext(context = context, guid = guid, isCustom = true)
        }

        if (config.configType == EConfigType.SMART_POOL) {
            return com.v2ray.ang.smartpool.SmartPoolConfigBuilder.buildContext(context, guid, config)
        }

        // Step 1: Resolve the main outbound (always tag = TAG_PROXY).
        val primaryResolvedOutbound = resolveOutbound(AppConfig.TAG_PROXY, ProfileEntry(guid, config)) ?: run {
            LogUtil.e(AppConfig.TAG, "Failed to resolve main outbound for '${config.remarks}'")
            return null
        }

        return CoreConfigContext(
            context = context,
            guid = guid,
            resolvedOutbounds = listOf(primaryResolvedOutbound),
        )
    }

    /**
     * Region of the user's routing rulesets for the DNS region validation (upstream `5fa043e9`):
     * the last two rulesets of the list must be a `geoip:<region>` / `geosite:<region>` pair with
     * the same region. clean-core has no ruleset editor — the rules the config is built with are
     * the only source, so a pair like that is the only way a region appears today.
     */
    internal fun calculateRoutingRegionForDns(
        rules: List<com.v2ray.ang.dto.V2rayConfig.RoutingBean.RulesBean>?
    ): String? = CoreConfigDnsBuilder.routingRegionFromRulesets(rules)

    /**
     * Resolve one outbound target into a normalized outbound entry.
     *
     * Custom profiles are ignored at this stage and produce no entry.
     */
    private fun resolveOutbound(tag: String, entry: ProfileEntry): CoreConfigContext.ResolvedOutbound? {
        if (entry.profile.configType == EConfigType.CUSTOM) {
            return null
        }

        val resolvedEntries = listOf(entry)
        val resolvedType = CoreResolvedType.NORMAL

        return CoreConfigContext.ResolvedOutbound(
            tag = tag,
            entry = entry,
            resolvedEntries = resolvedEntries,
            resolvedType = resolvedType,
        )
    }

}
