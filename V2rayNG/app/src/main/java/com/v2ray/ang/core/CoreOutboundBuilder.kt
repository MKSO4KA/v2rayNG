package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig.OutboundBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.extension.nullIfBlank
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil

object CoreOutboundBuilder {
    fun convert(profileItem: ProfileItem): OutboundBean? {
        val outbound = when (profileItem.configType) {
            EConfigType.VMESS -> CoreOutboundProtocolBuilder.toOutboundVmess(profileItem)
            EConfigType.SHADOWSOCKS -> CoreOutboundProtocolBuilder.toOutboundShadowsocks(profileItem)
            EConfigType.SOCKS -> CoreOutboundProtocolBuilder.toOutboundSocks(profileItem)
            EConfigType.VLESS -> CoreOutboundProtocolBuilder.toOutboundVless(profileItem)
            EConfigType.TROJAN -> CoreOutboundProtocolBuilder.toOutboundTrojan(profileItem)
            EConfigType.WIREGUARD -> CoreOutboundProtocolBuilder.toOutboundWireguard(profileItem)
            EConfigType.HYSTERIA2 -> CoreOutboundProtocolBuilder.toOutboundHysteria2(profileItem)
            EConfigType.MASQUE -> CoreOutboundProtocolBuilder.toOutboundMasque(profileItem)
            EConfigType.HTTP -> CoreOutboundProtocolBuilder.toOutboundHttp(profileItem)
            else -> null
        }

        outbound ?: return null
        if (!applyMuxSettings(outbound, profileItem)) return null
        return outbound
    }

    /**
     * Upstream `679d634b`: mux is a per-profile option written into `settings.multiplex`
     * (maxInnerConns/xudpMaxInnerConns/xudpProxyUDP443/maxReuseTimes/xudpMaxReuseTimes).
     * Only VMESS/VLESS over transports that can carry it (everything but XHTTP) get a
     * multiplex section; any other protocol or a disabled switch writes none.
     */
    private fun applyMuxSettings(outbound: OutboundBean, profileItem: ProfileItem): Boolean {
        try {
            if (outbound.streamSettings?.network == NetworkType.XDRIVE.type) {
                // Xray-core refuses an xdrive outbound unless Mux carries every connection,
                // so the profile mux switch does not apply to this transport (upstream 9a60ca10).
                outbound.settings = outbound.settings ?: OutboundBean.OutSettingsBean()
                outbound.settings!!.multiplex = buildXdriveMux(
                    maxInnerConns = profileItem.muxMaxInnerConns,
                    xudpMaxInnerConns = profileItem.muxXudpMaxInnerConns,
                    xudpProxyUDP443 = profileItem.muxXudpProxyUDP443,
                    maxReuseTimes = profileItem.muxMaxReuseTimes,
                    xudpMaxReuseTimes = profileItem.muxXudpMaxReuseTimes,
                )
                return true
            }
            val protocol = outbound.protocol
            val muxEnabled = profileItem.muxEnabled == true
                && (protocol.equals(EConfigType.VLESS.name, true) || protocol.equals(EConfigType.VMESS.name, true))
                && outbound.streamSettings?.network != NetworkType.XHTTP.type
            if (!muxEnabled) {
                outbound.settings?.multiplex = null
                return true
            }
            // XTLS Vision owns the TCP stream, so only the XUDP pool can be multiplexed.
            val xtlsFlow = protocol.equals(EConfigType.VLESS.name, true)
                && !outbound.settings?.flow.isNullOrEmpty()
            outbound.settings = outbound.settings ?: OutboundBean.OutSettingsBean()
            outbound.settings!!.multiplex = OutboundBean.OutSettingsBean.MuxBean(
                maxInnerConns = if (xtlsFlow) null else {
                    profileItem.muxMaxInnerConns?.takeIf { it > 0 }
                        ?: AppConfig.DEFAULT_MUX_MAX_INNER_CONNS.toInt()
                },
                xudpMaxInnerConns = profileItem.muxXudpMaxInnerConns?.takeIf { it >= 0 }
                    ?: AppConfig.DEFAULT_MUX_XUDP_MAX_INNER_CONNS.toInt(),
                xudpProxyUDP443 = profileItem.muxXudpProxyUDP443
                    ?.takeIf { it == "reject" || it == "allow" || it == "skip" },
                maxReuseTimes = if (xtlsFlow) null else profileItem.muxMaxReuseTimes?.takeIf { it >= 0 },
                xudpMaxReuseTimes = profileItem.muxXudpMaxReuseTimes?.takeIf { it >= 0 },
            )
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to apply mux settings to outbound", e)
            return false
        }
        return true
    }

    fun createInitOutbound(configType: EConfigType): OutboundBean? {
        return when (configType) {
            EConfigType.VMESS,
            EConfigType.VLESS,
            EConfigType.SHADOWSOCKS,
            EConfigType.SOCKS,
            EConfigType.HTTP,
            EConfigType.MASQUE,
            EConfigType.TROJAN -> OutboundBean(
                protocol = configType.name.lowercase(),
                settings = OutboundBean.OutSettingsBean(),
                streamSettings = StreamSettingsBean()
            )
            EConfigType.WIREGUARD -> OutboundBean(
                protocol = configType.name.lowercase(),
                settings = OutboundBean.OutSettingsBean(
                    secretKey = "",
                    peers = listOf(OutboundBean.OutSettingsBean.WireGuardBean())
                )
            )
            EConfigType.HYSTERIA,
            EConfigType.HYSTERIA2 -> OutboundBean(
                protocol = EConfigType.HYSTERIA.name.lowercase(),
                settings = OutboundBean.OutSettingsBean(),
                streamSettings = StreamSettingsBean()
            )
            else -> null
        }
    }

    /**
     * Upstream `9a60ca10`: builds `xdriveSettings` from a profile.
     *
     * The extra JSON object may hold any XDriveConfig field (s3, template, xmux, timings...);
     * the dedicated service, remote folder and secrets fields override it when set.
     *
     * @return the settings, or null when the extra JSON is not a valid XDriveConfig object.
     */
    fun buildXdriveSettings(profileItem: ProfileItem): StreamSettingsBean.XdriveSettingsBean? {
        val extra = profileItem.xdriveExtra?.nullIfBlank()
        val settings = if (extra == null) {
            StreamSettingsBean.XdriveSettingsBean()
        } else {
            JsonUtil.fromJsonSafe(extra, StreamSettingsBean.XdriveSettingsBean::class.java) ?: return null
        }
        profileItem.xdriveService?.nullIfBlank()?.let { settings.service = it.trim() }
        // "Google Drive" is the deprecated spelling Xray-core still maps to "google-drive".
        if (settings.service.isNullOrBlank() || settings.service == "Google Drive") {
            settings.service = AppConfig.XDRIVE_SERVICE_GOOGLE_DRIVE
        }
        profileItem.path?.nullIfBlank()?.let { settings.remoteFolder = it.trim() }
        profileItem.xdriveSecrets?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null }
            ?.let { settings.secrets = it }
        return settings
    }

    /**
     * Mux settings for an xdrive outbound: always enabled, with the user's mux preferences
     * coerced into the ranges Xray-core accepts for xdrive (no negative pool sizes, no "skip").
     */
    fun buildXdriveMux(
        maxInnerConns: Int?,
        xudpMaxInnerConns: Int?,
        xudpProxyUDP443: String?,
        maxReuseTimes: Int? = null,
        xudpMaxReuseTimes: Int? = null,
    ): OutboundBean.OutSettingsBean.MuxBean =
        OutboundBean.OutSettingsBean.MuxBean(
            maxInnerConns = maxInnerConns?.takeIf { it > 0 }
                ?: AppConfig.DEFAULT_MUX_MAX_INNER_CONNS.toInt(),
            xudpMaxInnerConns = xudpMaxInnerConns?.takeIf { it >= 0 }
                ?: AppConfig.DEFAULT_MUX_XUDP_MAX_INNER_CONNS.toInt(),
            xudpProxyUDP443 = xudpProxyUDP443?.takeIf { it == "reject" || it == "allow" },
            maxReuseTimes = maxReuseTimes?.takeIf { it >= 0 },
            xudpMaxReuseTimes = xudpMaxReuseTimes?.takeIf { it >= 0 },
        )

    fun populateTransportSettings(streamSettings: StreamSettingsBean, profileItem: ProfileItem): String? =
        CoreOutboundTransportBuilder.populateTransportSettings(streamSettings, profileItem)

    fun populateTlsSettings(streamSettings: StreamSettingsBean, profileItem: ProfileItem, sniExt: String?) =
        CoreOutboundTlsBuilder.populateTlsSettings(streamSettings, profileItem, sniExt)

    fun updateOutboundFinalMask(streamSettings: StreamSettingsBean, profileItem: ProfileItem) =
        CoreOutboundTlsBuilder.updateOutboundFinalMask(streamSettings, profileItem)
}
