package com.v2ray.ang.core

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

object CoreConfigInboundBuilder {
    fun needTun(): Boolean = SettingsManager.isVpnMode() && !SettingsManager.isUsingHevTun()

    /**
     * T9: single source of truth for the bind address of the locally exposed proxy ports
     * (socks 10808, socks-10807, and the pool dispatcher on 10808). The "Allow connections
     * from the LAN" switch (`PREF_PROXY_SHARING`, default off) opens them on all interfaces;
     * otherwise they stay on loopback.
     */
    fun lanListenHost(
        sharingEnabled: Boolean = MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING) == true
    ): String = if (sharingEnabled) AppConfig.ALL_INTERFACES else AppConfig.LOOPBACK

    fun configureInbounds(v2rayConfig: V2rayConfig, listenHost: String = lanListenHost()) {
        val vpn = SettingsManager.isVpnMode()
        val useHev = SettingsManager.isUsingHevTun()
        val forcedByHev = vpn && useHev
        val enableLocalProxy = forcedByHev || MmkvManager.decodeSettingsBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)
        val socksPort = SettingsManager.getSocksPort()
        val socksUsername = SettingsManager.getSocksUsername()
        val socksPassword = SettingsManager.getSocksPassword()
        val inbound1 = v2rayConfig.inbounds[0]
        if (inbound1.settings == null) inbound1.settings = V2rayConfig.InboundBean.InSettingsBean()
        inbound1.listen = listenHost
        inbound1.port = socksPort
        val udpEnabled = MmkvManager.decodeSettingsBool(AppConfig.PREF_SOCKS_ENABLE_UDP, AppConfig.DEFAULT_SOCKS_ENABLE_UDP)
        inbound1.settings?.udp = udpEnabled
        if (socksUsername != null && socksPassword != null) {
            inbound1.settings?.auth = "password"
            inbound1.settings?.accounts = listOf(V2rayConfig.InboundBean.InSettingsBean.SocksAccountBean(user = socksUsername, pass = socksPassword))
        } else {
            inbound1.settings?.auth = "noauth"
            inbound1.settings?.accounts = null
        }
        val fakedns = MmkvManager.decodeSettingsBool(AppConfig.PREF_FAKE_DNS_ENABLED) == true
        val sniffAllTlsAndHttp = MmkvManager.decodeSettingsBool(AppConfig.PREF_SNIFFING_ENABLED, true) != false
        val sniffEnabled = fakedns || sniffAllTlsAndHttp
        val routeOnlyEnabled = MmkvManager.decodeSettingsBool(AppConfig.PREF_ROUTE_ONLY_ENABLED, false)
        inbound1.sniffing?.enabled = sniffEnabled
        inbound1.sniffing?.routeOnly = routeOnlyEnabled
        if (!sniffAllTlsAndHttp) inbound1.sniffing?.destOverride?.clear()
        if (fakedns) inbound1.sniffing?.destOverride?.add("fakedns")

        if (!Utils.isXray()) {
            val inbound2 = JsonUtil.fromJson(JsonUtil.toJson(inbound1), V2rayConfig.InboundBean::class.java) ?: error("Failed to clone inbound template")
            inbound2.tag = EConfigType.HTTP.name.lowercase()
            inbound2.port = SettingsManager.getHttpPort()
            inbound2.protocol = EConfigType.HTTP.name.lowercase()
            inbound2.settings?.auth = null
            inbound2.settings?.udp = null
            v2rayConfig.inbounds.add(inbound2)
        }
        if (!enableLocalProxy) {
            v2rayConfig.inbounds.removeIf { it.protocol == "socks" || it.protocol == "http" }
        }
        if (needTun()) {
            val inboundTun = v2rayConfig.inbounds.firstOrNull { e -> e.tag == "tun" }
            inboundTun?.settings?.mtu = SettingsManager.getVpnMtu()
            inboundTun?.sniffing = inbound1.sniffing
        }
        val httpPort = SettingsManager.getHttpPort()
        val directSocks = CoreDirectSocks.shouldEnable(vpn, enableLocalProxy, socksPort, httpPort)
        if (enableLocalProxy && listenHost == AppConfig.ALL_INTERFACES) {
            val ports = if (directSocks) "10808/10807" else "10808"
            LogUtil.i(SmartPoolConstants.TAG, "SmartPool: LAN sharing on — socks listen=${AppConfig.ALL_INTERFACES} ($ports)")
        }
        if (directSocks) {
            CoreDirectSocks.addInboundAndOutbound(
                v2rayConfig,
                udpEnabled = udpEnabled,
                sniffEnabled = sniffEnabled,
                routeOnly = routeOnlyEnabled,
                listenHost = listenHost
            )
        } else if (vpn) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: direct socks 10807 skipped: localProxy=$enableLocalProxy, socksPort=$socksPort, httpPort=$httpPort"
            )
        }
    }
}
