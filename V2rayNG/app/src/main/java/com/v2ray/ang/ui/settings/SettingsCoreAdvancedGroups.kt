package com.v2ray.ang.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.handler.MmkvManager.rememberMmkvString
import com.v2ray.ang.ui.compose.CollapsiblePreferenceGroupHeader
import com.v2ray.ang.ui.compose.SettingsEditItem
import com.v2ray.ang.ui.compose.SettingsListItem
import com.v2ray.ang.ui.compose.SettingsMenuItem
import com.v2ray.ang.ui.compose.SettingsSwitchItem

@Composable
fun CoreSettingsGroup(expanded: Boolean, onExpandedChange: (Boolean) -> Unit) {
    CollapsiblePreferenceGroupHeader(title = stringResource(R.string.title_core_settings), expanded = expanded, onExpandedChange = onExpandedChange)
    if (!expanded) return
    var sniffingEnabled by rememberMmkvBool(AppConfig.PREF_SNIFFING_ENABLED, true)
    var socksPort by rememberMmkvString(AppConfig.PREF_SOCKS_PORT, "")
    var remoteDns by rememberMmkvString(AppConfig.PREF_REMOTE_DNS, "")
    var domesticDns by rememberMmkvString(AppConfig.PREF_DOMESTIC_DNS, "")
    var dnsParallelQuery by rememberMmkvBool(AppConfig.PREF_DNS_PARALLEL_QUERY, false)
    var dnsServeStale by rememberMmkvBool(AppConfig.PREF_DNS_SERVE_STALE, false)
    var dnsValidateRegion by rememberMmkvBool(AppConfig.PREF_DNS_VALIDATE_REGION, true)
    var hysteriaPortHoppingInterval by rememberMmkvString(AppConfig.PREF_HYSTERIA_PORT_HOPPING_INTERVAL, "30")
    var mode by rememberMmkvString(AppConfig.PREF_MODE, AppConfig.VPN)
    var useHevTun by rememberMmkvBool(AppConfig.PREF_USE_HEV_TUNNEL, true)
    var localProxyEnabled by rememberMmkvBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)
    var proxySharing by rememberMmkvBool(AppConfig.PREF_PROXY_SHARING, false)
    // Same rule as CoreConfigInboundBuilder: hev-TUN forces the local proxy on in VPN mode.
    val effectiveLocalProxy = (mode == AppConfig.VPN && useHevTun) || localProxyEnabled

    SettingsSwitchItem(stringResource(R.string.title_pref_sniffing_enabled), stringResource(R.string.summary_pref_sniffing_enabled), checked = sniffingEnabled, onCheckedChange = { sniffingEnabled = it })
    SettingsEditItem(stringResource(R.string.title_pref_socks_port), value = socksPort, keyboardNumber = true, onValueChanged = { socksPort = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_proxy_sharing_enabled), stringResource(R.string.summary_pref_proxy_sharing_enabled), checked = proxySharing, enabled = effectiveLocalProxy, onCheckedChange = { proxySharing = it })
    SettingsEditItem(stringResource(R.string.title_pref_remote_dns), value = remoteDns, onValueChanged = { remoteDns = it })
    SettingsEditItem(stringResource(R.string.title_pref_domestic_dns), value = domesticDns, onValueChanged = { domesticDns = it })
    SettingsSwitchItem(stringResource(R.string.title_dns_parallel_query), stringResource(R.string.summary_dns_parallel_query), checked = dnsParallelQuery, onCheckedChange = { dnsParallelQuery = it })
    SettingsSwitchItem(stringResource(R.string.title_dns_serve_stale), stringResource(R.string.summary_dns_serve_stale), checked = dnsServeStale, onCheckedChange = { dnsServeStale = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_dns_validate_region), stringResource(R.string.summary_pref_dns_validate_region), checked = dnsValidateRegion, onCheckedChange = { dnsValidateRegion = it })
    SettingsEditItem(stringResource(R.string.title_pref_hysteria_port_hopping_interval), value = hysteriaPortHoppingInterval, onValueChanged = { hysteriaPortHoppingInterval = it })
}

@Composable
fun AdvancedSettingsGroup(expanded: Boolean, onExpandedChange: (Boolean) -> Unit, systemVpnSettingsAvailable: Boolean, onSystemVpnSettingsClicked: () -> Unit) {
    CollapsiblePreferenceGroupHeader(title = stringResource(R.string.title_advanced), expanded = expanded, onExpandedChange = onExpandedChange)
    if (!expanded) return
    var isBooted by rememberMmkvBool(AppConfig.PREF_IS_BOOTED, false)
    var delayTestUrl by rememberMmkvString(AppConfig.PREF_DELAY_TEST_URL, "")
    var realPingTimeout by rememberMmkvString(AppConfig.PREF_REAL_PING_TIMEOUT, "0")
    var autoRemoveInvalidAfterTest by rememberMmkvBool(AppConfig.PREF_AUTO_REMOVE_INVALID_AFTER_TEST, false)
    var autoSortAfterTest by rememberMmkvBool(AppConfig.PREF_AUTO_SORT_AFTER_TEST, false)

    SettingsSwitchItem(stringResource(R.string.title_pref_is_booted), stringResource(R.string.summary_pref_is_booted), checked = isBooted, onCheckedChange = { isBooted = it })
    if (systemVpnSettingsAvailable) {
        SettingsMenuItem(stringResource(R.string.title_system_vpn_settings), subtitle = stringResource(R.string.summary_system_vpn_settings), onClick = onSystemVpnSettingsClicked)
    }
    SettingsEditItem(stringResource(R.string.title_pref_delay_test_url), value = delayTestUrl, onValueChanged = { delayTestUrl = it })
    SettingsEditItem(stringResource(R.string.title_pref_real_ping_timeout), value = realPingTimeout, keyboardNumber = true, onValueChanged = { realPingTimeout = it })
    // Post-test cleanup and sorting switches (upstream `1d28f586`): the update dialog of a
    // subscription carries them too, these keep them reachable from the settings screen.
    SettingsSwitchItem(stringResource(R.string.title_pref_auto_remove_invalid_after_test), stringResource(R.string.summary_pref_auto_remove_invalid_after_test), checked = autoRemoveInvalidAfterTest, onCheckedChange = { autoRemoveInvalidAfterTest = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_auto_sort_after_test), stringResource(R.string.summary_pref_auto_sort_after_test), checked = autoSortAfterTest, onCheckedChange = { autoSortAfterTest = it })
}

@Composable
fun ModeSettingsGroup(expanded: Boolean, onExpandedChange: (Boolean) -> Unit, onModeHelpClicked: () -> Unit) {
    CollapsiblePreferenceGroupHeader(title = stringResource(R.string.title_mode_settings), expanded = expanded, onExpandedChange = onExpandedChange)
    if (!expanded) return
    var mode by rememberMmkvString(AppConfig.PREF_MODE, AppConfig.VPN)
    SettingsListItem(stringResource(R.string.title_mode), stringArrayResource(R.array.mode_entries).toList(), stringArrayResource(R.array.mode_value).toList(), selectedValue = mode, onSelected = { mode = it })
    SettingsMenuItem(stringResource(R.string.title_mode_help), onClick = onModeHelpClicked)
}
