package com.v2ray.ang.core

import com.google.gson.JsonObject
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.V2rayConfig.OutboundBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.extension.nullIfBlank
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

object CoreOutboundProtocolBuilder {
    fun toOutboundVmess(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.VMESS)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.id = profileItem.password.orEmpty()
            it.security = profileItem.method
            it.level = AppConfig.DEFAULT_LEVEL
        }
        val sni = bean?.streamSettings?.let { CoreOutboundTransportBuilder.populateTransportSettings(it, profileItem) }
        bean?.streamSettings?.let { CoreOutboundTlsBuilder.populateTlsSettings(it, profileItem, sni) }
        return bean
    }

    fun toOutboundVless(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.VLESS)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.id = profileItem.password.orEmpty()
            it.encryption = profileItem.method
            // Upstream 9a60ca10: Xray-core rejects VLESS "flow" on the xdrive transport.
            it.flow = if (profileItem.network == NetworkType.XDRIVE.type) null else profileItem.flow
            it.level = AppConfig.DEFAULT_LEVEL
        }
        val sni = bean?.streamSettings?.let { CoreOutboundTransportBuilder.populateTransportSettings(it, profileItem) }
        bean?.streamSettings?.let { CoreOutboundTlsBuilder.populateTlsSettings(it, profileItem, sni) }
        return bean
    }

    fun toOutboundShadowsocks(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.SHADOWSOCKS)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.password = profileItem.password
            it.method = profileItem.method
            it.level = AppConfig.DEFAULT_LEVEL
        }
        val sni = bean?.streamSettings?.let { CoreOutboundTransportBuilder.populateTransportSettings(it, profileItem) }
        bean?.streamSettings?.let { CoreOutboundTlsBuilder.populateTlsSettings(it, profileItem, sni) }
        return bean
    }

    fun toOutboundTrojan(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.TROJAN)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.password = profileItem.password
            it.flow = profileItem.flow
            it.level = AppConfig.DEFAULT_LEVEL
        }
        val sni = bean?.streamSettings?.let { CoreOutboundTransportBuilder.populateTransportSettings(it, profileItem) }
        bean?.streamSettings?.let { CoreOutboundTlsBuilder.populateTlsSettings(it, profileItem, sni) }
        return bean
    }

    fun toOutboundSocks(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.SOCKS)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.level = AppConfig.DEFAULT_LEVEL
            if (profileItem.username.isNotNullEmpty()) {
                it.user = profileItem.username.orEmpty()
                it.pass = profileItem.password.orEmpty()
            }
        }
        return bean
    }

    fun toOutboundHttp(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.HTTP)
        bean?.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(profileItem)
            it.port = profileItem.serverPort.orEmpty().toInt()
            it.level = AppConfig.DEFAULT_LEVEL
            if (profileItem.username.isNotNullEmpty()) {
                it.user = profileItem.username.orEmpty()
                it.pass = profileItem.password.orEmpty()
            }
        }
        return bean
    }

    fun toOutboundWireguard(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.WIREGUARD)
        val rawAddresses = profileItem.localAddress?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null }
            ?: listOf(AppConfig.WIREGUARD_LOCAL_ADDRESS_V4, AppConfig.WIREGUARD_LOCAL_ADDRESS_V6)
        val addresses = if (MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED) == true) rawAddresses else rawAddresses.filter { !it.contains(":") }.ifEmpty { listOf(AppConfig.WIREGUARD_LOCAL_ADDRESS_V4) }
        // WIREGUARD_LOCAL_REMOTE_DNS is one comma-separated string: the core splits it element by
        // element, so a single element holding all addresses makes it panic on start.
        val defaultDns = AppConfig.WIREGUARD_LOCAL_REMOTE_DNS.split(",").map { it.trim() }
        val rawDNS = profileItem.remoteDNS?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null }
            ?: defaultDns
        // Upstream ffc96144: the new core resolves "local" itself, so only the IPv6 filter stays here.
        val remotes = if (MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED) == true) rawDNS else rawDNS.filter { !it.contains(":") }.ifEmpty { defaultDns.filter { !it.contains(":") } }

        bean?.settings?.let { wireguard ->
            wireguard.secretKey = profileItem.secretKey
            wireguard.address = addresses
            wireguard.port = null
            wireguard.peers?.firstOrNull()?.let {
                it.publicKey = profileItem.publicKey.orEmpty()
                it.preSharedKey = profileItem.preSharedKey?.nullIfBlank()
                it.endpoint = Utils.getIpv6Address(profileItem.server) + ":${profileItem.serverPort}"
            }
            wireguard.mtu = profileItem.mtu
            wireguard.remoteDNS = remotes
            wireguard.reserved = profileItem.reserved?.takeIf { it.isNotBlank() }?.split(",")?.filter { it.isNotBlank() }?.map { it.trim().toInt() }
        }
        if (!profileItem.finalMask.isNullOrBlank()) {
            bean?.streamSettings = OutboundBean.StreamSettingsBean()
            bean?.streamSettings?.let {
                CoreOutboundTlsBuilder.updateOutboundFinalMask(it, profileItem)
                it.network = null
            }
        }
        return bean
    }

    fun toOutboundMasque(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.MASQUE) ?: return null
        // T5-4: no mutation of the caller's ProfileItem; transport/TLS read a local copy.
        val effective = profileItem.copy(
            network = NetworkType.MASQUE.type,
            security = AppConfig.TLS,
            insecure = false,
            alpn = profileItem.alpn?.trim()?.nullIfBlank() ?: "h3"
        )

        val rawAddresses = effective.localAddress
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.ifEmpty { null }
            ?: listOf(AppConfig.MASQUE_LOCAL_ADDRESS_V4, AppConfig.MASQUE_LOCAL_ADDRESS_V6)

        val addresses = if (MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED) == true) {
            rawAddresses
        } else {
            rawAddresses.filter { !it.contains(":") }.ifEmpty { listOf(AppConfig.MASQUE_LOCAL_ADDRESS_V4) }
        }

        val defaultDns = AppConfig.MASQUE_LOCAL_REMOTE_DNS.split(",").map { it.trim() }
        val rawDNS = effective.remoteDNS
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.ifEmpty { null }
            ?: defaultDns
        val remotes = if (MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED) == true) {
            rawDNS
        } else {
            rawDNS.filter { !it.contains(":") }.ifEmpty { defaultDns.filter { !it.contains(":") } }
        }

        bean.settings?.let { masque ->
            masque.address = CoreOutboundTlsBuilder.getServerAddress(effective)
            masque.port = effective.serverPort.orEmpty().toInt()
            masque.remoteDNS = remotes
        }

        val warp = if (!effective.secretKey.isNullOrBlank() || !effective.publicKey.isNullOrBlank()) {
            StreamSettingsBean.MasqueSettingsBean.WarpBean(
                privateKey = effective.secretKey.orEmpty(),
                publicKey = effective.publicKey.orEmpty(),
                address = addresses
            )
        } else {
            null
        }
        val sni = bean.streamSettings?.let { stream ->
            stream.masqueSettings = StreamSettingsBean.MasqueSettingsBean(
                host = effective.host.nullIfBlank(),
                path = effective.path.nullIfBlank(),
                warp = warp
            )
            if (!effective.headers.isNullOrBlank()) {
                val headers = try {
                    JsonUtil.fromJson(effective.headers.orEmpty(), JsonObject::class.java)
                } catch (_: Exception) {
                    LogUtil.e(AppConfig.TAG, "Failed to build MASQUE outbound headers: invalid JSON")
                    return null
                }
                if (headers == null || headers.entrySet().any { !it.value.isJsonPrimitive || !it.value.asJsonPrimitive.isString }) {
                    LogUtil.e(AppConfig.TAG, "Failed to build MASQUE outbound headers: expected a JSON object with string values")
                    return null
                }
                stream.masqueSettings?.headers = headers.entrySet().associate { entry -> entry.key to entry.value.asString }
            }
            CoreOutboundTransportBuilder.populateTransportSettings(stream, effective)
        }

        bean.streamSettings?.let {
            val tlsProfile = effective.copy(
                publicKey = null,
                fingerPrint = if (effective.alpn == "h2") effective.fingerPrint else null,
                echConfigList = null
            )
            CoreOutboundTlsBuilder.populateTlsSettings(it, tlsProfile, sni)
        }
        return bean
    }

    fun toOutboundHysteria2(profileItem: ProfileItem): OutboundBean? {
        val bean = CoreOutboundBuilder.createInitOutbound(EConfigType.HYSTERIA2) ?: return null
        // T5-4 (Q4): раньше здесь писались `network`/`alpn` прямо в ProfileItem — объект живёт в
        // SmartNodeState.profile и в кэше профилей, поэтому объявленный в ссылке alpn затирался,
        // а мутация переживала конвертацию. Теперь всё, что нужно транспорту/TLS, — в локальной копии.
        val effective = profileItem.copy(network = NetworkType.HYSTERIA.type, alpn = "h3")
        bean.settings?.let {
            it.address = CoreOutboundTlsBuilder.getServerAddress(effective)
            it.port = effective.serverPort.orEmpty().toInt()
            it.version = 2
        }
        val sni = bean.streamSettings?.let { CoreOutboundTransportBuilder.populateTransportSettings(it, effective) }
        bean.streamSettings?.let { CoreOutboundTlsBuilder.populateTlsSettings(it, effective, sni) }
        return bean
    }
}
