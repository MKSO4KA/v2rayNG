package com.v2ray.ang.ui.subscription

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.toLongEx
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SubscriptionUpdater
import com.v2ray.ang.smartpool.MimicryProfile
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.v2ray.ang.ui.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.compose.FormDropdownField
import com.v2ray.ang.ui.compose.FormTextField
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.compose.SettingsMenuItem
import com.v2ray.ang.ui.compose.SettingsSwitchItem
import com.v2ray.ang.ui.compose.verticalScrollbar
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SubEditActivity : BaseComponentActivity() {
    private val editSubId by lazy { intent.getStringExtra("subId").orEmpty() }
    private val viewModel: SubEditViewModel by viewModels()
    private lateinit var suggestions: List<String>
    private lateinit var subItem: SubscriptionItem

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        suggestions = SettingsManager.getProfileRemarks(
            excludeConfigTypes = setOf(
                EConfigType.CUSTOM,
            )
        )
        subItem = MmkvManager.decodeSubscription(editSubId) ?: SubscriptionItem()
    }

    @Composable
    override fun ScreenContent() {
        val mimicryPresets by viewModel.mimicryPresets.collectAsStateWithLifecycle()
        SubEditScreen(
            editSubId = editSubId,
            initial = subItem,
            profileSuggestions = suggestions,
            mimicryPresets = mimicryPresets,
            onSaveMimicryPreset = { preset -> viewModel.saveMimicryPreset(preset) },
            onDeleteMimicryPreset = { name -> viewModel.deleteMimicryPreset(name) },
            onManageAutoGroups = if (editSubId.isNotEmpty()) {
                {
                    startActivity(
                        Intent(this, AutoGroupRulesActivity::class.java).putExtra("subId", editSubId)
                    )
                }
            } else null,
            onBackClick = { finish() },
            onSave = { saveServer(it) },
            onDelete = { deleteServer() }
        )
    }

    private fun saveServer(subItem: SubscriptionItem): Boolean {
        if (TextUtils.isEmpty(subItem.remarks)) {
            return false
        }
        if (subItem.url.isNotEmpty()) {
            if (!Utils.isValidUrl(subItem.url)) {
                return false
            }
            if (!Utils.isValidSubUrl(subItem.url) && !subItem.allowInsecureUrl) {
                return false
            }
        }

        if (subItem.autoUpdate && subItem.updateInterval < AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES) {
            return false
        }

        MmkvManager.encodeSubscription(editSubId, subItem)
        SubscriptionUpdater.syncOne(subId = editSubId)
        SettingsChangeManager.makeSetupGroupTab()
        toastSuccess(R.string.toast_success)
        finish()
        return true
    }

    private fun deleteServer(): Boolean {
        if (editSubId.isNotEmpty()) {
            lifecycleScope.launch(Dispatchers.IO) {
                SettingsManager.removeSubscriptionWithDefault(editSubId)
                SettingsChangeManager.makeSetupGroupTab()
                launch(Dispatchers.Main) { finish() }
            }
        }
        return true
    }
}

@Composable
fun SubEditScreen(
    editSubId: String,
    initial: SubscriptionItem,
    profileSuggestions: List<String>,
    mimicryPresets: List<MimicryProfile>,
    onSaveMimicryPreset: (MimicryProfile) -> Boolean,
    onDeleteMimicryPreset: (String) -> Boolean,
    onManageAutoGroups: (() -> Unit)? = null,
    onBackClick: () -> Unit,
    onSave: (SubscriptionItem) -> Boolean,
    onDelete: () -> Unit
) {
    //val context = LocalContext.current
    var remarks by rememberSaveable { mutableStateOf(initial.remarks.orEmpty()) }
    var isRemarksError by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf(initial.url.orEmpty()) }
    var isUrlError by rememberSaveable { mutableStateOf(false) }
    var userAgent by rememberSaveable { mutableStateOf(initial.userAgent.orEmpty()) }
    var mimicryModel by rememberSaveable { mutableStateOf(initial.mimicryModel.orEmpty()) }
    var mimicryHwid by rememberSaveable { mutableStateOf(initial.mimicryHwid.orEmpty()) }
    var mimicryOs by rememberSaveable { mutableStateOf(initial.mimicryOs.orEmpty()) }
    var mimicryOsVer by rememberSaveable { mutableStateOf(initial.mimicryOsVer.orEmpty()) }
    var mimicryAppVer by rememberSaveable { mutableStateOf(initial.mimicryAppVer.orEmpty()) }
    var mimicryEncoding by rememberSaveable { mutableStateOf(initial.mimicryEncoding.orEmpty()) }
    var mimicryLocale by rememberSaveable { mutableStateOf(initial.mimicryLocale.orEmpty()) }
    var mimicryLang by rememberSaveable { mutableStateOf(initial.mimicryLang.orEmpty()) }
    var requestHeaders by rememberSaveable { mutableStateOf(initial.requestHeaders.orEmpty()) }
    var filter by rememberSaveable { mutableStateOf(initial.filter ?: "") }
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var autoUpdate by rememberSaveable { mutableStateOf(initial.autoUpdate) }
    var updateInterval by rememberSaveable { mutableStateOf(initial.updateInterval.toString()) }
    var isUpdateIntervalError by rememberSaveable { mutableStateOf(false) }
    var allowInsecureUrl by rememberSaveable { mutableStateOf(initial.allowInsecureUrl) }
    var prevProfile by rememberSaveable { mutableStateOf(initial.prevProfile ?: "") }
    var nextProfile by rememberSaveable { mutableStateOf(initial.nextProfile ?: "") }
    var autoGroupGistUrl by rememberSaveable { mutableStateOf(initial.autoGroupGistUrl.orEmpty()) }

    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    val confirmRemove = MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_REMOVE, false)
    val scrollState = rememberScrollState()
    val firstFieldFocusRequester = remember { FocusRequester() }

    // The remote starts on the first field of the subscription form.
    LaunchedEffect(Unit) {
        runCatching { firstFieldFocusRequester.requestFocus() }
    }

    fun buildSubItem(): SubscriptionItem {
        val subItem = MmkvManager.decodeSubscription(editSubId) ?: SubscriptionItem()
        subItem.remarks = remarks
        subItem.url = url
        subItem.userAgent = userAgent
        subItem.requestHeaders = requestHeaders
        subItem.mimicryModel = mimicryModel
        subItem.mimicryHwid = mimicryHwid
        subItem.mimicryOs = mimicryOs
        subItem.mimicryOsVer = mimicryOsVer
        subItem.mimicryAppVer = mimicryAppVer
        subItem.mimicryEncoding = mimicryEncoding
        subItem.mimicryLocale = mimicryLocale
        subItem.mimicryLang = mimicryLang
        subItem.filter = filter
        subItem.enabled = enabled
        subItem.autoUpdate = autoUpdate
        subItem.updateInterval = updateInterval.toLongEx()
        subItem.prevProfile = prevProfile
        subItem.nextProfile = nextProfile
        subItem.allowInsecureUrl = allowInsecureUrl
        subItem.autoGroupGistUrl = autoGroupGistUrl.trim()
        return subItem
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_sub_setting),
                onBackClick = onBackClick,
                actions = {
                    if (editSubId.isNotEmpty()) {
                        IconButton(onClick = {
                            if (confirmRemove) showDeleteConfirm = true else onDelete()
                        }) {
                            Icon(painterResource(R.drawable.ic_delete_24dp), contentDescription = stringResource(R.string.acc_delete))
                        }
                    }
                    IconButton(onClick = {
                        val remarksErr = remarks.isBlank()
                        val urlErr = url.isNotEmpty() && (
                            !Utils.isValidUrl(url) || (!Utils.isValidSubUrl(url) && !allowInsecureUrl)
                        )
                        val intervalErr = autoUpdate && updateInterval.toLongEx() < AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES

                        isRemarksError = remarksErr
                        isUrlError = urlErr
                        isUpdateIntervalError = intervalErr

                        val hasError = remarksErr || urlErr || intervalErr
                        if (!hasError) {
                            onSave(buildSubItem())
                        }
                    }) {
                        Icon(painterResource(R.drawable.ic_fab_check), contentDescription = stringResource(R.string.acc_save))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(scrollState)
                .verticalScrollbar(scrollState)
                .padding(vertical = 8.dp)
                .padding(bottom = 36.dp)
        ) {
            FormTextField(
                label = stringResource(R.string.sub_setting_remarks),
                value = remarks,
                onValueChange = { remarks = it },
                modifier = Modifier.focusRequester(firstFieldFocusRequester),
                isError = isRemarksError
            )
            FormTextField(
                label = stringResource(R.string.sub_setting_url),
                value = url,
                onValueChange = { url = it },
                isError = isUrlError,
                supportingText = if (isUrlError) stringResource(R.string.toast_invalid_url) else null
            )
            FormTextField(stringResource(R.string.sub_setting_request_headers), requestHeaders, { requestHeaders = it })
            SubMimicrySection(
                userAgent = userAgent,
                onUserAgentChange = { userAgent = it },
                model = mimicryModel,
                onModelChange = { mimicryModel = it },
                hwid = mimicryHwid,
                onHwidChange = { mimicryHwid = it },
                os = mimicryOs,
                onOsChange = { mimicryOs = it },
                osVer = mimicryOsVer,
                onOsVerChange = { mimicryOsVer = it },
                appVer = mimicryAppVer,
                onAppVerChange = { mimicryAppVer = it },
                encoding = mimicryEncoding,
                onEncodingChange = { mimicryEncoding = it },
                locale = mimicryLocale,
                onLocaleChange = { mimicryLocale = it },
                lang = mimicryLang,
                onLangChange = { mimicryLang = it },
                presets = mimicryPresets,
                onSavePreset = onSaveMimicryPreset,
                onDeletePreset = onDeleteMimicryPreset,
                onProfileApplied = { prof ->
                    userAgent = prof.userAgent
                    mimicryModel = prof.model
                    mimicryHwid = prof.hwid
                    mimicryOs = prof.os
                    mimicryOsVer = prof.osVer
                    mimicryAppVer = prof.appVer
                    mimicryEncoding = prof.encoding
                    mimicryLocale = prof.locale
                    mimicryLang = prof.lang
                }
            )
            FormTextField(stringResource(R.string.sub_setting_filter), filter, { filter = it })
            onManageAutoGroups?.let { onManage ->
                SettingsMenuItem(
                    title = stringResource(R.string.sub_setting_auto_group_rules),
                    subtitle = stringResource(R.string.sub_setting_auto_group_rules_summary),
                    onClick = onManage
                )
                FormTextField(
                    label = stringResource(R.string.sub_setting_auto_group_gist_url),
                    value = autoGroupGistUrl,
                    onValueChange = { autoGroupGistUrl = it }
                )
            }
            SettingsSwitchItem(
                title = stringResource(R.string.sub_setting_enable),
                checked = enabled,
                onCheckedChange = { enabled = it }
            )

            SettingsSwitchItem(
                title = stringResource(R.string.sub_auto_update),
                checked = autoUpdate,
                onCheckedChange = { autoUpdate = it }
            )

            FormTextField(
                label = stringResource(R.string.title_pref_auto_update_interval),
                value = updateInterval,
                onValueChange = { updateInterval = it },
                keyboardType = KeyboardType.Number,
                isError = isUpdateIntervalError,
                supportingText = if (isUpdateIntervalError) stringResource(R.string.toast_invalid_update_interval) else null
            )

            SettingsSwitchItem(
                title = stringResource(R.string.sub_allow_insecure_url),
                checked = allowInsecureUrl,
                onCheckedChange = { allowInsecureUrl = it }
            )
            FormDropdownField(
                label = stringResource(R.string.sub_setting_pre_profile),
                placeholder = stringResource(R.string.sub_setting_pre_profile_tip),
                value = prevProfile,
                options = profileSuggestions,
                onValueChange = { prevProfile = it },
                editable = true,
                supportingText = stringResource(R.string.sub_setting_entry_proxy_tip)
            )
            FormDropdownField(
                label = stringResource(R.string.sub_setting_next_profile),
                placeholder = stringResource(R.string.sub_setting_pre_profile_tip),
                value = nextProfile,
                options = profileSuggestions,
                onValueChange = { nextProfile = it },
                editable = true,
                supportingText = stringResource(R.string.sub_setting_exit_proxy_tip)
            )
            NavigationBarsSpacer()
        }
    }

    if (showDeleteConfirm) {
        DeleteConfirmDialog(
            message = stringResource(R.string.confirm_delete_subscription_group),
            itemName = initial.remarks,
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
