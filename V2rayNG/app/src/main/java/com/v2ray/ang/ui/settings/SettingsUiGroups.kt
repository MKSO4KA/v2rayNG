package com.v2ray.ang.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.handler.MmkvManager.rememberMmkvString
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.service.QuickTileResolver
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.ui.compose.CollapsiblePreferenceGroupHeader
import com.v2ray.ang.ui.compose.SettingsEditItem
import com.v2ray.ang.ui.compose.SettingsListItem
import com.v2ray.ang.ui.compose.SettingsSwitchItem

@Composable
fun UiSettingsGroup(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    quickTileAutoUpdateIntervalText: String,
    onQuickTileAutoUpdateIntervalChange: (String) -> Unit,
    onApplyQuickTile: (QuickTileSettingsPlan.Fields) -> Unit,
    modifier: Modifier = Modifier,
) {
    // [modifier] carries the start focus of the screen (report 87, C13: «Настройки» с пульта):
    // the first thing the D-pad lands on is the header of the first group, and down from there
    // walks the rows.
    CollapsiblePreferenceGroupHeader(title = stringResource(R.string.title_ui_settings), expanded = expanded, onExpandedChange = onExpandedChange, modifier = modifier)
    if (!expanded) return
    var speedEnabled by rememberMmkvBool(AppConfig.PREF_SPEED_ENABLED, false)
    var confirmRemove by rememberMmkvBool(AppConfig.PREF_CONFIRM_REMOVE, false)
    var doubleColumnDisplay by rememberMmkvBool(AppConfig.PREF_DOUBLE_COLUMN_DISPLAY, false)
    var homeScreenEnabled by rememberMmkvBool(AppConfig.PREF_HOME_SCREEN_ENABLED, false)
    var language by rememberMmkvString(AppConfig.PREF_LANGUAGE, "auto")
    var qsTileMode by rememberMmkvString(AppConfig.PREF_QS_TILE_MODE, QuickTileResolver.MODE_LAST_SELECTED)
    var qsTileTargetGuid by rememberMmkvString(AppConfig.PREF_QS_TILE_TARGET_GUID, "")

    SettingsSwitchItem(stringResource(R.string.title_pref_speed_enabled), stringResource(R.string.summary_pref_speed_enabled), checked = speedEnabled, onCheckedChange = { speedEnabled = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_confirm_remove), stringResource(R.string.summary_pref_confirm_remove), checked = confirmRemove, onCheckedChange = { confirmRemove = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_double_column_display), stringResource(R.string.summary_pref_double_column_display), checked = doubleColumnDisplay, onCheckedChange = { doubleColumnDisplay = it; SettingsChangeManager.makeSetupGroupTab() })
    SettingsSwitchItem(stringResource(R.string.title_pref_home_screen), stringResource(R.string.summary_pref_home_screen), checked = homeScreenEnabled, onCheckedChange = { homeScreenEnabled = it })
    SettingsListItem(stringResource(R.string.title_language), stringArrayResource(R.array.language_select).toList(), stringArrayResource(R.array.language_select_value).toList(), selectedValue = language, onSelected = { language = it; AppLocaleManager.setApplicationLanguage(it) })
    SettingsListItem(stringResource(R.string.title_pref_qs_tile_mode), stringArrayResource(R.array.qs_tile_mode_entries).toList(), stringArrayResource(R.array.qs_tile_mode_values).toList(), selectedValue = qsTileMode, onSelected = { qsTileMode = it })

    if (QuickTileSettingsPlan.visibility(qsTileMode).smartPoolTarget) {
        val smartPoolEntries = remember {
            val smartPoolGuids = MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)
            val allGuids = (smartPoolGuids + MmkvManager.decodeAllServerList()).distinct()
            allGuids.mapNotNull {
                val cfg = MmkvManager.decodeServerConfig(it)
                if (cfg?.configType == EConfigType.SMART_POOL) it to cfg.remarks else null
            }
        }
        if (smartPoolEntries.isNotEmpty()) {
            val entries = smartPoolEntries.map { it.second }
            val values = smartPoolEntries.map { it.first }
            val selected = if (values.contains(qsTileTargetGuid)) qsTileTargetGuid else values.first()
            SettingsListItem(
                title = stringResource(R.string.title_pref_qs_tile_target_smartpool),
                entries = entries,
                values = values,
                selectedValue = selected,
                onSelected = { qsTileTargetGuid = it }
            )
        }
    }

    QuickTileModeFields(
        mode = qsTileMode,
        targetGuid = qsTileTargetGuid,
        autoUpdateIntervalText = quickTileAutoUpdateIntervalText,
        onAutoUpdateIntervalChange = onQuickTileAutoUpdateIntervalChange,
        onApply = onApplyQuickTile
    )
}

/**
 * Fields the selected tile mode needs: the regex of mode `3`, the Gist source of mode `4` and the
 * pool settings both modes share. Every field is stored as it is edited, the apply action then
 * derives the global pool and re-schedules the auto-update task through the ViewModel.
 */
@Composable
private fun QuickTileModeFields(
    mode: String,
    targetGuid: String,
    autoUpdateIntervalText: String,
    onAutoUpdateIntervalChange: (String) -> Unit,
    onApply: (QuickTileSettingsPlan.Fields) -> Unit
) {
    val visibility = QuickTileSettingsPlan.visibility(mode)
    var value by rememberMmkvString(AppConfig.PREF_QS_TILE_VAL, "")
    var interval by rememberMmkvString(AppConfig.PREF_QS_TILE_INTERVAL, QuickTileResolver.DEFAULT_INTERVAL)
    var tolerance by rememberMmkvString(AppConfig.PREF_QS_TILE_TOLERANCE, QuickTileResolver.DEFAULT_TOLERANCE.toString())
    var gistUrl by rememberMmkvString(AppConfig.PREF_QS_TILE_GIST_URL, "")
    var ruleRemarks by rememberMmkvString(AppConfig.PREF_QS_TILE_RULE_REMARKS, "")
    var blocklistUrl by rememberMmkvString(AppConfig.PREF_QS_TILE_BLOCKLIST_URL, "")
    var autoUpdate by rememberMmkvBool(AppConfig.PREF_QS_TILE_AUTO_UPDATE, false)

    if (visibility.regex) {
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_regex),
            value = value,
            onValueChanged = { value = it }
        )
    }
    if (visibility.gist) {
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_gist_url),
            value = gistUrl,
            onValueChanged = { gistUrl = it }
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_rule_remarks),
            value = ruleRemarks,
            onValueChanged = { ruleRemarks = it }
        )
    }
    if (visibility.blocklist) {
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_blocklist_url),
            value = blocklistUrl,
            onValueChanged = { blocklistUrl = it }
        )
    }
    if (visibility.intervalTolerance) {
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_interval),
            value = interval,
            onValueChanged = { interval = it }
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_tolerance),
            value = tolerance,
            onValueChanged = { tolerance = it }
        )
    }
    if (visibility.autoUpdate) {
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_qs_tile_auto_update),
            summary = stringResource(R.string.summary_pref_qs_tile_auto_update),
            checked = autoUpdate,
            onCheckedChange = { autoUpdate = it }
        )
        SettingsEditItem(
            title = stringResource(R.string.title_pref_qs_tile_auto_update_interval),
            value = autoUpdateIntervalText,
            onValueChanged = onAutoUpdateIntervalChange
        )
    }

    Button(
        onClick = {
            onApply(
                QuickTileSettingsPlan.Fields(
                    mode = mode,
                    value = value,
                    targetGuid = targetGuid,
                    interval = interval,
                    tolerance = tolerance,
                    gistUrl = gistUrl,
                    ruleRemarks = ruleRemarks,
                    blocklistUrl = blocklistUrl,
                    autoUpdate = autoUpdate,
                    autoUpdateIntervalText = autoUpdateIntervalText
                )
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text = stringResource(R.string.action_qs_tile_apply))
    }
}

@Composable
fun VpnSettingsGroup(expanded: Boolean, onExpandedChange: (Boolean) -> Unit, isVpn: Boolean) {
    CollapsiblePreferenceGroupHeader(title = stringResource(R.string.title_vpn_settings), expanded = expanded, onExpandedChange = onExpandedChange)
    if (!expanded) return
    var ipv6Enabled by rememberMmkvBool(AppConfig.PREF_IPV6_ENABLED, false)
    var preferIpv6 by rememberMmkvBool(AppConfig.PREF_PREFER_IPV6, false)
    var localDns by rememberMmkvBool(AppConfig.PREF_LOCAL_DNS_ENABLED, false)
    var fakeDns by rememberMmkvBool(AppConfig.PREF_FAKE_DNS_ENABLED, false)
    var vpnDns by rememberMmkvString(AppConfig.PREF_VPN_DNS, "")
    var vpnMtu by rememberMmkvString(AppConfig.PREF_VPN_MTU, "")
    var useHevTun by rememberMmkvBool(AppConfig.PREF_USE_HEV_TUNNEL, true)

    SettingsSwitchItem(stringResource(R.string.title_pref_ipv6_enabled), stringResource(R.string.summary_pref_ipv6_enabled), checked = ipv6Enabled, onCheckedChange = { ipv6Enabled = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_prefer_ipv6), stringResource(R.string.summary_pref_prefer_ipv6), checked = preferIpv6, onCheckedChange = { preferIpv6 = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_local_dns_enabled), stringResource(R.string.summary_pref_local_dns_enabled), checked = localDns, enabled = isVpn, onCheckedChange = { localDns = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_fake_dns_enabled), stringResource(R.string.summary_pref_fake_dns_enabled), checked = fakeDns, enabled = isVpn && localDns, onCheckedChange = { fakeDns = it })
    SettingsEditItem(stringResource(R.string.title_pref_vpn_dns), value = vpnDns, enabled = isVpn && !localDns, onValueChanged = { vpnDns = it })
    SettingsEditItem(stringResource(R.string.title_pref_vpn_mtu), value = vpnMtu, enabled = isVpn, keyboardNumber = true, onValueChanged = { vpnMtu = it })
    SettingsSwitchItem(stringResource(R.string.title_pref_use_hev_tunnel), stringResource(R.string.summary_pref_use_hev_tunnel), checked = useHevTun, enabled = isVpn, onCheckedChange = { useHevTun = it })
}
