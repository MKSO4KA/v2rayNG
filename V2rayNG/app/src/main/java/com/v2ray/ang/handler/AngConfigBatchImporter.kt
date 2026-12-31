package com.v2ray.ang.handler

import android.text.TextUtils
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.fmt.CustomFmt
import com.v2ray.ang.fmt.CustomOutboundFmt
import com.v2ray.ang.fmt.Hysteria2Fmt
import com.v2ray.ang.fmt.MasqueFmt
import com.v2ray.ang.fmt.ShadowsocksFmt
import com.v2ray.ang.fmt.SocksFmt
import com.v2ray.ang.fmt.TrojanFmt
import com.v2ray.ang.fmt.V2rayNFmt
import com.v2ray.ang.fmt.VlessFmt
import com.v2ray.ang.fmt.VmessFmt
import com.v2ray.ang.fmt.WireguardFmt
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.SubParseTelemetry
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import java.util.Locale

object AngConfigBatchImporter {
    data class ParsedProfile(val profile: ProfileItem, val rawConfig: String? = null)

    private val configFmtParsers: Map<String, (String) -> ProfileItem?> by lazy {
        mapOf(
            EConfigType.VMESS.protocolScheme to VmessFmt::parse,
            EConfigType.SHADOWSOCKS.protocolScheme to ShadowsocksFmt::parse,
            EConfigType.SOCKS.protocolScheme to SocksFmt::parse,
            AppConfig.SOCKS4 to SocksFmt::parse,
            AppConfig.SOCKS5 to SocksFmt::parse,
            EConfigType.TROJAN.protocolScheme to TrojanFmt::parse,
            EConfigType.VLESS.protocolScheme to VlessFmt::parse,
            EConfigType.WIREGUARD.protocolScheme to WireguardFmt::parse,
            EConfigType.HYSTERIA2.protocolScheme to Hysteria2Fmt::parse,
            EConfigType.MASQUE.protocolScheme to MasqueFmt::parse,
            AppConfig.HY2 to Hysteria2Fmt::parse,
        )
    }

    fun parseBatchConfig(servers: String?, subid: String, append: Boolean, logTelemetry: Boolean = true): Int {
        if (servers == null) return 0
        val subItem = MmkvManager.decodeSubscription(subid)
        val (allConfigs, telemetry) = parseBatchLines(servers.lines().distinct().reversed(), subid) { line ->
            parseConfig(line, subid, subItem)
        }
        if (allConfigs.isNotEmpty()) commitProfiles(allConfigs.map(::ParsedProfile), subid, append)
        // D1: телеметрия парсера на штатном пути обновления подписки (одна строка, без адресов/UUID).
        if (logTelemetry && telemetry.uri > 0) SubParseTelemetry.log(telemetry)
        return allConfigs.size
    }

    /**
     * D1: разбор строк подписки со счётчиками телеметрии. Чистая функция (без MMKV и сети):
     * `v2rayn://`-строки уходят в [V2rayNFmt.parse], остальные — в [parseLine].
     * Порядок результата прежний: сначала профили `V2rayNFmt`, затем разобранные строки.
     */
    fun parseBatchLines(
        lines: List<String>,
        subid: String,
        parseLine: (String) -> ProfileItem?
    ): Pair<List<ProfileItem>, SubParseTelemetry.Counters> {
        val configs = mutableListOf<ProfileItem>()
        val v2raynLines = mutableListOf<String>()
        val telemetry = SubParseTelemetry.Builder()
        lines.forEach { line ->
            val isV2rayn = line.startsWith(AppConfig.V2RAYNFMTS, ignoreCase = true)
            val scheme = telemetry.acceptLine(line, if (isV2rayn) "v2rayn" else null)
            if (isV2rayn) {
                v2raynLines.add(line)
            } else {
                // D1: исключение в разборе одной строки не роняет и не теряет молча всю подписку.
                val parsed = runCatching { parseLine(line) }
                    .onFailure { e ->
                        LogUtil.w(SmartPoolConstants.TAG, "📋 [Sub] parse error ${e.javaClass.simpleName} on ${scheme ?: "line"} line")
                    }.getOrNull()
                if (parsed != null) {
                    configs.add(parsed)
                    telemetry.acceptParsed(scheme ?: parsed.configType.name.lowercase(Locale.ROOT))
                }
            }
        }
        val v2raynProfiles = V2rayNFmt.parse(v2raynLines, subid)
        telemetry.acceptParsed("v2rayn", v2raynProfiles.size)
        return Pair(v2raynProfiles + configs, telemetry.build())
    }

    /**
     * @param subid подписка-владелец; пустой — импорт без подписки (ссылка, QR, текст), который
     * ничего не заменяет (upstream fe8f0315): пустой subid складывает профили в группу по
     * умолчанию, а её профили никакая подписка восстановить не может.
     */
    fun commitProfiles(configs: List<ParsedProfile>, subid: String, append: Boolean) {
        val keyToProfile = linkedMapOf<String, ProfileItem>()
        val rawConfigs = mutableMapOf<String, String>()
        configs.forEach { parsed ->
            val key = Utils.getUuid()
            keyToProfile[key] = parsed.profile
            parsed.rawConfig?.let { raw -> rawConfigs[key] = raw }
        }
        MmkvManager.saveServerProfiles(keyToProfile, rawConfigs, subid, append || subid.isBlank())
    }

    fun parseCustomConfigServer(server: String?, subid: String, append: Boolean, logTelemetry: Boolean = true): Int {
        if (server == null) return 0
        val smartNodes = com.v2ray.ang.smartpool.SmartSubFetcher.parseNodesFromPayload(server, logTelemetry)
        if (smartNodes.isNotEmpty()) {
            val subItem = MmkvManager.decodeSubscription(subid)
            val filteredNodes = if (subItem?.filter.isNotNullEmpty()) {
                smartNodes.filter { Regex(subItem?.filter.orEmpty()).containsMatchIn(it.remarks) }
            } else {
                smartNodes
            }
            if (filteredNodes.isNotEmpty()) {
                val configs = filteredNodes.map { node ->
                    node.subscriptionId = subid
                    node.description = AngConfigManager.generateDescription(node)
                    ParsedProfile(node)
                }
                commitProfiles(configs, subid, append)
                return configs.size
            }
        }
        if (server.contains("inbounds") && server.contains("outbounds") && server.contains("routing")) {
            val serverList: Array<Any> = JsonUtil.fromJson(server, Array<Any>::class.java) ?: arrayOf()
            if (serverList.isNotEmpty()) {
                val configs = serverList.reversed().map { srv ->
                    val config = CustomFmt.parse(JsonUtil.toJson(srv))
                    config.subscriptionId = subid
                    config.description = AngConfigManager.generateDescription(config)
                    ParsedProfile(config, JsonUtil.toJsonPretty(srv) ?: "")
                }
                commitProfiles(configs, subid, append)
                return configs.size
            }
            val config = CustomFmt.parse(server)
            config.subscriptionId = subid
            config.description = AngConfigManager.generateDescription(config)
            commitProfiles(listOf(ParsedProfile(config, server)), subid, append)
            return 1
        } else if (!server.contains("outbounds") && server.contains("protocol")) {
            // Upstream 1b45020c (#6401): one bare xray outbound object, kept verbatim as the profile.
            try {
                val (config, rawOutbound) = CustomOutboundFmt.parse(server)
                config.subscriptionId = subid
                config.description = AngConfigManager.generateDescription(config)
                commitProfiles(
                    configs = listOf(ParsedProfile(config, rawOutbound)),
                    subid = subid,
                    append = append,
                )
                return 1
            } catch (e: ProfileStorageException) {
                throw e
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to parse custom outbound", e)
            }
            return 0
        } else if (server.startsWith("[Interface]") && server.contains("[Peer]")) {
            val config = WireguardFmt.parseWireguardConfFile(server)
            config.subscriptionId = subid
            config.description = AngConfigManager.generateDescription(config)
            commitProfiles(listOf(ParsedProfile(config, server)), subid, append)
            return 1
        }
        return 0
    }

    fun parseConfig(str: String?, subid: String, subItem: SubscriptionItem?): ProfileItem? {
        if (str.isNullOrEmpty()) return null
        val config = configFmtParsers.firstNotNullOfOrNull { (scheme, parser) ->
            if (str.startsWith(scheme)) parser(str) else null
        } ?: return null
        if (subItem?.filter.isNotNullEmpty() && config.remarks.isNotNullEmpty()) {
            val matched = Regex(subItem?.filter.orEmpty()).containsMatchIn(config.remarks)
            if (!matched) return null
        }
        config.subscriptionId = subid
        config.description = AngConfigManager.generateDescription(config)
        return config
    }
}
