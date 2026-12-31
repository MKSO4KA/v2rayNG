package com.v2ray.ang.dto

import com.google.gson.annotations.SerializedName
import com.v2ray.ang.AppConfig

data class StreamSettingsBean(
    var network: String? = AppConfig.DEFAULT_NETWORK,
    var method: String? = null,
    var security: String? = null,
    var rawSettings: TcpSettingsBean? = null,
    var tcpSettings: TcpSettingsBean? = null,
    var kcpSettings: KcpSettingsBean? = null,
    var wsSettings: WsSettingsBean? = null,
    var httpupgradeSettings: HttpupgradeSettingsBean? = null,
    var xhttpSettings: XhttpSettingsBean? = null,
    var httpSettings: HttpSettingsBean? = null,
    var tlsSettings: TlsSettingsBean? = null,
    var quicSettings: QuicSettingBean? = null,
    var realitySettings: TlsSettingsBean? = null,
    var grpcSettings: GrpcSettingsBean? = null,
    var hysteriaSettings: HysteriaSettingsBean? = null,
    var xdriveSettings: XdriveSettingsBean? = null,
    var masqueSettings: MasqueSettingsBean? = null,
    var finalmask: Any? = null,
    val dsSettings: Any? = null,
    var sockopt: SockoptBean? = null
) {
    data class TcpSettingsBean(
        var header: HeaderBean = HeaderBean(),
        val acceptProxyProtocol: Boolean? = null
    ) {
        data class HeaderBean(
            var type: String = "none",
            var request: RequestBean? = null,
            var response: Any? = null
        ) {
            data class RequestBean(
                var path: List<String> = ArrayList(),
                var headers: HeadersBean = HeadersBean(),
                val version: String? = null,
                val method: String? = null
            ) {
                data class HeadersBean(
                    var Host: List<String>? = ArrayList(),
                    @SerializedName("User-Agent") val userAgent: List<String>? = null,
                    @SerializedName("Accept-Encoding") val acceptEncoding: List<String>? = null,
                    val Connection: List<String>? = null,
                    val Pragma: Any? = null
                )
            }
        }
    }

    data class KcpSettingsBean(
        var mtu: Int = 1350,
        var tti: Int = 50,
        var uplinkCapacity: Int = 12,
        var downlinkCapacity: Int = 100,
        var congestion: Boolean = false,
        var readBufferSize: Int = 1,
        var writeBufferSize: Int = 1
    )

    data class WsSettingsBean(
        var path: String? = null,
        var host: String? = null,
        var headers: Map<String, String>? = null,
        val maxEarlyData: Int? = null,
        val useBrowserForwarding: Boolean? = null,
        val acceptProxyProtocol: Boolean? = null
    )

    data class HttpupgradeSettingsBean(
        var path: String? = null,
        var host: String? = null,
        val acceptProxyProtocol: Boolean? = null
    )

    data class XhttpSettingsBean(
        var path: String? = null,
        var host: String? = null,
        var mode: String? = null,
        var extra: Any? = null,
    )

    data class HttpSettingsBean(
        var host: List<String> = ArrayList(),
        var path: String? = null
    )

    data class SockoptBean(
        var TcpNoDelay: Boolean? = null,
        var tcpKeepAliveIdle: Int? = null,
        var tcpFastOpen: Boolean? = null,
        var tproxy: String? = null,
        var mark: Int? = null,
        var dialerProxy: String? = null,
        var domainStrategy: String? = null,
        var addressPortStrategy: String? = null,
        var happyEyeballs: HappyEyeballsBean? = null,
    )

    data class HappyEyeballsBean(
        var prioritizeIPv6: Boolean? = null,
        var maxConcurrentTry: Int? = 4,
        var tryDelayMs: Int? = 250,
        var interleave: Int? = null,
    )

    data class TlsSettingsBean(
        var allowInsecure: Boolean = false,
        var serverName: String? = null,
        val alpn: List<String>? = null,
        val minVersion: String? = null,
        val maxVersion: String? = null,
        val preferServerCipherSuites: Boolean? = null,
        val cipherSuites: String? = null,
        val fingerprint: String? = null,
        val certificates: List<Any>? = null,
        val disableSystemRoot: Boolean? = null,
        val enableSessionResumption: Boolean? = null,
        var echConfigList: String? = null,
        var verifyPeerCertByName: String? = null,
        var pinnedPeerCertSha256: String? = null,
        val rejectUnknownSni: Boolean? = null,
        val curvePreferences: List<String>? = null,
        val echSockopt: SockoptBean? = null,
        val useSystemCA: Boolean? = null,
        var publicKey: String? = null,
        var shortId: String? = null,
        var spiderX: String? = null,
        var mldsa65Verify: String? = null
    )

    data class QuicSettingBean(
        var security: String = "none",
        var key: String = "",
        var header: HeaderBean = HeaderBean()
    ) {
        data class HeaderBean(var type: String = "none")
    }

    data class GrpcSettingsBean(
        var serviceName: String = "",
        var authority: String? = null,
        var multiMode: Boolean? = null,
        var idle_timeout: Int? = null,
        var health_check_timeout: Int? = null
    )

    data class HysteriaSettingsBean(
        var version: Int,
        var auth: String? = null
    )

    /**
     * Xray `xdriveSettings`: object storage transport (upstream `0969f2ad`, extended by `9a60ca10`).
     * Mirrors Xray-core `XDriveConfig` (infra/conf/transport_method.go). Every field is
     * optional so that a user-supplied extra JSON object can be deserialized into it.
     */
    data class XdriveSettingsBean(
        var service: String? = null,
        var remoteFolder: String? = null,
        var secrets: List<String>? = null,
        var segmentBytes: Int? = null,
        var flushIntervalMs: Int? = null,
        var pollIntervalMs: Int? = null,
        var maxPollIntervalMs: Int? = null,
        var sessionTtlSeconds: Int? = null,
        var concurrency: Int? = null,
        var eagerWindowMs: Int? = null,
        var holeTimeoutMs: Int? = null,
        var template: com.google.gson.JsonObject? = null,
        var s3: S3Bean? = null,
        var xmux: XmuxSettingsBean? = null
    ) {
        data class S3Bean(
            var endpoint: String? = null,
            var region: String? = null,
            var bucket: String? = null,
            var pathStyle: Boolean? = null
        )

        data class XmuxSettingsBean(
            var maxConnections: Any? = null,
            var maxConcurrency: Any? = null,
            var cMaxReuseTimes: Any? = null,
            var hMaxRequestTimes: Any? = null,
            var hMaxReusableSecs: Any? = null,
            var hKeepAlivePeriod: Any? = null
        )
    }

    /** Xray `masqueSettings`: MASQUE (+WARP) transport (upstream `b17fd69d`). */
    data class MasqueSettingsBean(
        var host: String? = null,
        var path: String? = null,
        var user: String? = null,
        var pass: String? = null,
        var headers: Map<String, String>? = null,
        var warp: WarpBean? = null
    ) {
        data class WarpBean(
            var privateKey: String,
            var publicKey: String,
            var address: List<String>
        )
    }

    data class FinalMaskBean(
        var tcp: List<MaskBean>? = null,
        var udp: List<MaskBean>? = null,
        var quicParams: QuicParamsBean? = null
    ) {
        data class MaskBean(
            var type: String,
            var settings: MaskSettingsBean? = null
        ) {
            data class MaskSettingsBean(
                val password: String? = null,
                val header: String? = null,
                val value: String? = null,
                val packets: String? = null,
                val length: String? = null,
                val delay: String? = null,
                val maxSplit: String? = null,
                val reset: Int? = null,
                val noise: List<NoiseMaskBean>? = null,
                val packetSize: String? = null,
                /* Upstream e10fafe6: port hopping moved from quicParams.udpHop to a `udphop` mask. */
                val mode: String? = null,
                val interval: String? = null,
                val remotePorts: String? = null
            ) {
                data class NoiseMaskBean(
                    val rand: String? = null,
                    val delay: String? = null,
                )
            }
        }

        data class QuicParamsBean(
            var congestion: String? = null,
            var brutalUp: String? = null,
            var brutalDown: String? = null,
        )
    }
}
