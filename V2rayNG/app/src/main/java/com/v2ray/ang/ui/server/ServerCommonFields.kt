package com.v2ray.ang.ui.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.ui.compose.FormDropdownField
import com.v2ray.ang.ui.compose.FormTextField
import com.v2ray.ang.ui.compose.SettingsSwitchItem

data class FieldOptions(
    val networkOptions: List<String>,
    val tcpHeaderOptions: List<String>,
    val kcpHeaderOptions: List<String>,
    val grpcModeOptions: List<String>,
    val xhttpModeOptions: List<String>,
    val xdriveServiceOptions: List<String>,
    val streamSecurityOptions: List<String>,
    val uTlsOptions: List<String>,
    val alpnOptions: List<String>,
    val browserDialerOptions: List<String>
) {
    /** Upstream 9ec203cb: TCP and KCP headers are not interchangeable. */
    fun headerOptionsFor(network: String): List<String>? = when (network) {
        NetworkType.TCP.type -> tcpHeaderOptions
        NetworkType.KCP.type -> kcpHeaderOptions
        else -> null
    }
}

@Composable
fun CommonBasicFields(state: ServerUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FormTextField(stringResource(R.string.server_lab_remarks), state.remarks, { state.remarks = it }, isError = state.isRemarksError)
        FormTextField(stringResource(R.string.server_lab_address), state.address, { state.address = it }, isError = state.isAddressError)
        FormTextField(stringResource(R.string.server_lab_port), state.port, { state.port = it }, keyboardType = KeyboardType.Number, isError = state.isPortError)
    }
}

/**
 * Upstream `679d634b`: mux is configured per profile (VMESS/VLESS) and lands in the outbound
 * `settings.multiplex`.
 */
@Composable
fun CommonMuxFields(state: ServerUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSwitchItem(
            title = stringResource(R.string.server_lab_mux_enabled),
            summary = stringResource(R.string.server_lab_summary_mux_enabled),
            checked = state.muxEnabled,
            onCheckedChange = { state.muxEnabled = it }
        )
        if (state.muxEnabled) {
            FormTextField(
                label = stringResource(R.string.server_lab_mux_max_inner_conns),
                value = state.muxMaxInnerConns.toString(),
                onValueChange = {
                    state.muxMaxInnerConns = it.toIntOrNull()
                        ?: AppConfig.DEFAULT_MUX_MAX_INNER_CONNS.toInt()
                },
                keyboardType = KeyboardType.Number
            )
            FormTextField(
                label = stringResource(R.string.server_lab_mux_max_reuse_times),
                value = state.muxMaxReuseTimes?.toString().orEmpty(),
                onValueChange = { state.muxMaxReuseTimes = it.toIntOrNull() },
                keyboardType = KeyboardType.Number
            )
            FormTextField(
                label = stringResource(R.string.server_lab_mux_xudp_max_inner_conns),
                value = state.muxXudpMaxInnerConns.toString(),
                onValueChange = {
                    state.muxXudpMaxInnerConns = it.toIntOrNull()
                        ?: AppConfig.DEFAULT_MUX_XUDP_MAX_INNER_CONNS.toInt()
                },
                keyboardType = KeyboardType.Number
            )
            FormTextField(
                label = stringResource(R.string.server_lab_mux_xudp_max_reuse_times),
                value = state.muxXudpMaxReuseTimes?.toString().orEmpty(),
                onValueChange = { state.muxXudpMaxReuseTimes = it.toIntOrNull() },
                keyboardType = KeyboardType.Number
            )
            FormDropdownField(
                stringResource(R.string.server_lab_mux_xudp_proxy_udp443),
                state.muxXudpProxyUDP443,
                listOf("reject", "allow", "skip"),
                { state.muxXudpProxyUDP443 = it }
            )
        }
    }
}

@Composable
fun CommonNetworkFields(state: ServerUiState, options: FieldOptions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FormDropdownField(stringResource(R.string.server_lab_network), state.network, options.networkOptions, { network ->
            if (network != state.network) {
                val headers = options.headerOptionsFor(network)
                if (headers != null && state.headerType !in headers) state.headerType = "none"
                state.network = network
            }
        })
        val headerOptions = when (state.network) {
            NetworkType.GRPC.type -> options.grpcModeOptions
            NetworkType.XHTTP.type -> options.xhttpModeOptions
            NetworkType.XDRIVE.type -> options.xdriveServiceOptions
            else -> options.headerOptionsFor(state.network).orEmpty()
        }
        if (headerOptions.size > 1) {
            val label = when (state.network) {
                NetworkType.GRPC.type -> R.string.server_lab_mode_type
                NetworkType.XHTTP.type -> R.string.server_lab_xhttp_mode
                NetworkType.XDRIVE.type -> R.string.server_lab_xdrive_service
                else -> R.string.server_lab_head_type
            }
            val curVal = when (state.network) {
                NetworkType.GRPC.type -> state.mode
                NetworkType.XHTTP.type -> state.xhttpMode
                NetworkType.XDRIVE.type -> state.xdriveService.ifBlank { headerOptions.first() }
                else -> state.headerType
            }
            FormDropdownField(stringResource(label), curVal, headerOptions, {
                when (state.network) {
                    NetworkType.GRPC.type -> state.mode = it
                    NetworkType.XHTTP.type -> state.xhttpMode = it
                    NetworkType.XDRIVE.type -> state.xdriveService = it
                    else -> state.headerType = it
                }
            })
        }
        // xdrive reaches a storage service, not an HTTP host, so it has no host field (upstream 9a60ca10).
        if (state.network != NetworkType.XDRIVE.type) {
            FormTextField(stringResource(R.string.server_lab_request_host6), if (state.network == NetworkType.GRPC.type) state.authority else state.host, { if (state.network == NetworkType.GRPC.type) state.authority = it else state.host = it })
        }
        if (state.network != NetworkType.KCP.type) {
            // Upstream 9a60ca10: for xdrive the path field is the remote storage folder.
            val pathLabel = if (state.network == NetworkType.XDRIVE.type) R.string.server_lab_xdrive_remote_folder else R.string.server_lab_path
            FormTextField(stringResource(pathLabel), if (state.network == NetworkType.GRPC.type) state.serviceName else state.path, { if (state.network == NetworkType.GRPC.type) state.serviceName = it else state.path = it })
        }
        if (state.network == NetworkType.XHTTP.type) {
            FormTextField(stringResource(R.string.server_lab_xhttp_extra), state.xhttpExtra, { state.xhttpExtra = it })
        }
        if (state.network == NetworkType.XDRIVE.type) {
            FormTextField(stringResource(R.string.server_lab_xdrive_secrets), state.xdriveSecrets, { state.xdriveSecrets = it })
            FormTextField(stringResource(R.string.server_lab_xdrive_extra), state.xdriveExtra, { state.xdriveExtra = it })
        }
        FormTextField(stringResource(R.string.server_lab_final_mask), state.finalMask, { state.finalMask = it })
    }
}
