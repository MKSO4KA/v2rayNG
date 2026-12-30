package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig.OutboundBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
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

    fun populateTransportSettings(streamSettings: StreamSettingsBean, profileItem: ProfileItem): String? =
        CoreOutboundTransportBuilder.populateTransportSettings(streamSettings, profileItem)

    fun populateTlsSettings(streamSettings: StreamSettingsBean, profileItem: ProfileItem, sniExt: String?) =
        CoreOutboundTlsBuilder.populateTlsSettings(streamSettings, profileItem, sniExt)

    fun updateOutboundFinalMask(streamSettings: StreamSettingsBean, profileItem: ProfileItem) =
        CoreOutboundTlsBuilder.updateOutboundFinalMask(streamSettings, profileItem)
}
