package com.v2ray.ang.ui.server

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.smartpool.AutoGroupMatcher
import com.v2ray.ang.smartpool.SmartPoolManager
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.SmartPoolRoutingPlan
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.FormDropdownField
import com.v2ray.ang.ui.compose.FormMultiSelectField
import com.v2ray.ang.ui.compose.FormTextField
import com.v2ray.ang.ui.compose.MultiSelectOption

class ServerSmartPoolActivity : BaseComponentActivity() {
    private val editGuid by lazy { intent.getStringExtra("guid").orEmpty() }
    private val currentSubscriptionId by lazy { intent.getStringExtra("subscriptionId").orEmpty() }
    private val isRunning by lazy {
        intent.getBooleanExtra("isRunning", false) && editGuid.isNotEmpty() && editGuid == MmkvManager.getSelectServer()
    }
    private lateinit var initialConfig: ProfileItem

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SmartPoolManager.ensureSmartPoolGroup()
        initialConfig = MmkvManager.decodeServerConfig(editGuid) ?: ProfileItem.create(EConfigType.SMART_POOL).apply {
            subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
        }
    }

    @Composable
    override fun ScreenContent() {
        val packOptions = remember { SmartPoolRoutingPlan.packOptions() }
        val uiState = remember {
            SmartPoolUiState.fromProfileItem(
                initialConfig,
                currentSubscriptionId,
                packOptions.map { SmartPoolRoutingPackOption(it.id, it.label, it.sourceRemarks, it.ruleCount) }
            )
        }
        val packRows = packOptions.map { option ->
            MultiSelectOption(
                id = option.id,
                text = stringResource(
                    R.string.smartpool_routing_packs_option,
                    option.label,
                    option.sourceRemarks.ifBlank { "—" },
                    option.ruleCount
                )
            )
        }
        val allSubs = remember { MmkvManager.decodeSubscriptions().filter { it.guid != SmartPoolConstants.SMART_POOL_GROUP_ID } }
        val subOptions = remember(allSubs) { listOf("Все группы") + allSubs.map { it.subscription.remarks } }
        val allNodes = remember(uiState.targetSubId) {
            val guids = if (uiState.targetSubId.isBlank()) SmartPoolManager.getAllServerGuids() else MmkvManager.decodeServerList(uiState.targetSubId)
            guids.mapNotNull { MmkvManager.decodeServerConfig(it) }.filter { it.configType != EConfigType.SMART_POOL && it.configType != EConfigType.CUSTOM }
        }
        val matchedNodes by remember(allNodes, uiState.filterRegex) {
            derivedStateOf { AutoGroupMatcher.getFilteredRoutingProxies(allNodes, uiState.filterRegex) }
        }

        ServerEditorScaffold(
            title = stringResource(R.string.title_server),
            editGuid = editGuid,
            isRunning = isRunning,
            remarks = initialConfig.remarks,
            onBackClick = { finish() },
            onSaveClick = { saveSmartPool(uiState) },
            onDeleteClick = { deleteServer(editGuid) }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(label = stringResource(R.string.server_lab_remarks), value = uiState.remarks, onValueChange = { uiState.remarks = it }, isError = uiState.isRemarksError)
                val policyLabels = listOf(stringResource(R.string.smartpool_policy_lowest_latency), stringResource(R.string.smartpool_policy_random), stringResource(R.string.smartpool_policy_round_robin))
                val currentPolicyLabel = when (uiState.policyType) {
                    SmartPoolUiState.POLICY_RANDOM -> stringResource(R.string.smartpool_policy_random)
                    SmartPoolUiState.POLICY_ROUND_ROBIN -> stringResource(R.string.smartpool_policy_round_robin)
                    else -> stringResource(R.string.smartpool_policy_lowest_latency)
                }
                FormDropdownField(label = stringResource(R.string.smartpool_policy_type), value = currentPolicyLabel, options = policyLabels, onValueChange = { sel ->
                    uiState.policyType = when (sel) {
                        policyLabels[1] -> SmartPoolUiState.POLICY_RANDOM
                        policyLabels[2] -> SmartPoolUiState.POLICY_ROUND_ROBIN
                        else -> SmartPoolUiState.POLICY_LOWEST_LATENCY
                    }
                })
                val currentSubName = if (uiState.targetSubId.isBlank()) "Все группы" else allSubs.firstOrNull { it.guid == uiState.targetSubId }?.subscription?.remarks ?: "Все группы"
                FormDropdownField(label = stringResource(R.string.smartpool_source_group), value = currentSubName, options = subOptions, onValueChange = { chosen ->
                    uiState.targetSubId = allSubs.firstOrNull { it.subscription.remarks == chosen }?.guid.orEmpty()
                })
                FormTextField(label = stringResource(R.string.smartpool_filter_regex), value = uiState.filterRegex, onValueChange = { uiState.filterRegex = it; uiState.isRegexError = it.isNotBlank() && AutoGroupMatcher.compileFilter(it) == null }, isError = uiState.isRegexError, placeholder = "^(?!.*{flag:RU}).+$")
                FormTextField(label = stringResource(R.string.smartpool_port_limit), value = uiState.portLimit, onValueChange = { uiState.portLimit = it }, placeholder = "128, 256, 512, 1024")
                FormTextField(label = stringResource(R.string.smartpool_interval), value = uiState.interval, onValueChange = { uiState.interval = it })
                FormTextField(label = stringResource(R.string.smartpool_tolerance), value = uiState.tolerance, onValueChange = { uiState.tolerance = it })
                val selectedPackLabels = packOptions.filter { it.id in uiState.routingPackIds }.map { it.label }
                FormMultiSelectField(
                    label = stringResource(R.string.smartpool_routing_packs),
                    value = if (selectedPackLabels.isEmpty()) stringResource(R.string.smartpool_routing_packs_none)
                    else selectedPackLabels.joinToString(", "),
                    selectedIds = uiState.routingPackIds,
                    options = packRows,
                    onSelectionChange = { uiState.routingPackIds = it },
                    enabled = packOptions.isNotEmpty(),
                    supportingText = if (packOptions.isEmpty()) stringResource(R.string.smartpool_routing_packs_empty_hint)
                    else stringResource(R.string.smartpool_routing_packs_summary, uiState.routingPackIds.size, packOptions.size),
                    dialogTitle = stringResource(R.string.smartpool_routing_packs_dialog_title)
                )
                val valMethods = listOf(stringResource(R.string.smartpool_val_normal_ping), stringResource(R.string.smartpool_val_okhttp))
                val currentValMethod = if (uiState.validationMethod == SmartPoolUiState.METHOD_OKHTTP) valMethods[1] else valMethods[0]
                FormDropdownField(label = stringResource(R.string.smartpool_validation_method), value = currentValMethod, options = valMethods, onValueChange = { sel ->
                    uiState.validationMethod = if (sel == valMethods[1]) SmartPoolUiState.METHOD_OKHTTP else SmartPoolUiState.METHOD_NORMAL_PING
                })
                FormTextField(label = stringResource(R.string.smartpool_sub_update_interval), value = uiState.subUpdateInterval, onValueChange = { uiState.subUpdateInterval = it }, placeholder = "e.g. 60m")
                SmartPoolMatchedList(matchedNodes = matchedNodes, interval = uiState.interval, tolerance = uiState.tolerance)
            }
        }
    }

    private fun saveSmartPool(state: SmartPoolUiState): Boolean {
        state.isRemarksError = state.remarks.isBlank()
        if (state.isRemarksError) return false
        SmartPoolManager.ensureSmartPoolGroup()
        val config = state.toProfileItem(initialConfig)
        config.subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
        val savedGuid = MmkvManager.encodeServerConfig(editGuid, config)
        SmartPoolManager.onProxiesUpdated(state.targetSubId)
        toastSuccess(R.string.toast_success)
        ProfileEditorResult.finishSaved(this, savedGuid, isRunning)
        return true
    }

    private fun deleteServer(guid: String) {
        if (guid.isEmpty() || guid == MmkvManager.getSelectServer()) {
            toast(R.string.toast_action_not_allowed)
            return
        }
        MmkvManager.removeServer(guid)
        ProfileEditorResult.finishDeleted(this, guid)
    }
}
