package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.util.LogUtil

/**
 * Local loopback exit on 127.0.0.1:10807 that carries "original" device traffic: the inbound feeds a
 * dedicated `direct-original` freedom outbound with `domainStrategy: AsIs`, so both connections and
 * DNS resolution go out through the device instead of the tunnel or the SmartPool leader.
 *
 * Shared by both config paths (regular profile and SmartPool profile) so tag, port, UDP flag and
 * routing rule cannot drift apart.
 */
object CoreDirectSocks {
    const val PORT = 10807

    val inboundTag: String get() = AppConfig.TAG_SOCKS_DIRECT
    val outboundTag: String get() = AppConfig.TAG_DIRECT_ORIGINAL

    private val sniffDestOverride = arrayListOf("http", "tls", "quic")

    /** Pure decision: raise 10807 only in VPN mode, with local proxies on, and never on a taken port. */
    fun shouldEnable(
        vpnMode: Boolean,
        localProxyEnabled: Boolean,
        socksPort: Int,
        httpPort: Int,
        candidatePort: Int = PORT
    ): Boolean = vpnMode && localProxyEnabled && socksPort != candidatePort && httpPort != candidatePort

    fun buildInbound(
        udpEnabled: Boolean,
        sniffEnabled: Boolean,
        routeOnly: Boolean,
        listenHost: String = AppConfig.LOOPBACK
    ): V2rayConfig.InboundBean =
        V2rayConfig.InboundBean(
            tag = AppConfig.TAG_SOCKS_DIRECT,
            port = PORT,
            protocol = "socks",
            listen = listenHost,
            settings = V2rayConfig.InboundBean.InSettingsBean(
                auth = "noauth",
                udp = udpEnabled,
                accounts = null
            ),
            sniffing = V2rayConfig.InboundBean.SniffingBean(
                enabled = sniffEnabled,
                destOverride = ArrayList(sniffDestOverride),
                routeOnly = routeOnly
            )
        )

    fun buildOutbound(): V2rayConfig.OutboundBean =
        V2rayConfig.OutboundBean(
            protocol = AppConfig.PROTOCOL_FREEDOM,
            tag = AppConfig.TAG_DIRECT_ORIGINAL,
            settings = V2rayConfig.OutboundBean.OutSettingsBean(),
            streamSettings = StreamSettingsBean(sockopt = StreamSettingsBean.SockoptBean(domainStrategy = "AsIs"))
        )

    fun buildRule(): V2rayConfig.RoutingBean.RulesBean =
        V2rayConfig.RoutingBean.RulesBean(
            type = "field",
            inboundTag = arrayListOf(AppConfig.TAG_SOCKS_DIRECT),
            outboundTag = AppConfig.TAG_DIRECT_ORIGINAL
        )

    /**
     * Appends the inbound and its outbound (idempotent, never moves the default outbound).
     * The routing rule is added at position 0 by [prependRule] once every other rule is in place.
     *
     * @return true when the inbound was added by this call.
     */
    fun addInboundAndOutbound(
        v2rayConfig: V2rayConfig,
        udpEnabled: Boolean,
        sniffEnabled: Boolean,
        routeOnly: Boolean,
        listenHost: String = AppConfig.LOOPBACK
    ): Boolean {
        if (v2rayConfig.outbounds.none { it.tag == AppConfig.TAG_DIRECT_ORIGINAL }) {
            v2rayConfig.outbounds.add(buildOutbound())
        }
        if (v2rayConfig.inbounds.any { it.tag == AppConfig.TAG_SOCKS_DIRECT }) return false
        val portOwner = v2rayConfig.inbounds.firstOrNull { it.port == PORT }
        if (portOwner != null) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: direct socks 10807 skipped: port $PORT is already used by inbound '${portOwner.tag}'"
            )
            return false
        }
        v2rayConfig.inbounds.add(buildInbound(udpEnabled, sniffEnabled, routeOnly, listenHost))
        LogUtil.i(
            SmartPoolConstants.TAG,
            "SmartPool: direct socks $listenHost:$PORT → ${AppConfig.TAG_DIRECT_ORIGINAL} (udp=$udpEnabled, sniff=$sniffEnabled)"
        )
        return true
    }

    /**
     * Puts `inboundTag=[socks-10807] → direct-original` at position 0 so blacklist and private-IP
     * rules cannot shadow it. Idempotent; requires the inbound to be present.
     *
     * @return true when the rule was inserted by this call.
     */
    fun prependRule(v2rayConfig: V2rayConfig): Boolean {
        if (v2rayConfig.inbounds.none { it.tag == AppConfig.TAG_SOCKS_DIRECT }) return false
        val exists = v2rayConfig.routing.rules.any {
            it.inboundTag?.contains(AppConfig.TAG_SOCKS_DIRECT) == true && it.outboundTag == AppConfig.TAG_DIRECT_ORIGINAL
        }
        if (exists) return false
        v2rayConfig.routing.rules.add(0, buildRule())
        return true
    }
}
