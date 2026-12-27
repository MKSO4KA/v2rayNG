package com.v2ray.ang.ui.subscription

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.smartpool.MimicryPresets
import com.v2ray.ang.smartpool.MimicryProfile
import com.v2ray.ang.smartpool.SmartRadarDialog
import com.v2ray.ang.ui.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.compose.FormTextField
import com.v2ray.ang.ui.compose.InputDialog
import com.v2ray.ang.ui.compose.InputField
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.Utils

@Composable
fun SubMimicrySection(
    userAgent: String,
    onUserAgentChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    hwid: String,
    onHwidChange: (String) -> Unit,
    os: String,
    onOsChange: (String) -> Unit,
    osVer: String,
    onOsVerChange: (String) -> Unit,
    appVer: String,
    onAppVerChange: (String) -> Unit,
    encoding: String,
    onEncodingChange: (String) -> Unit,
    locale: String,
    onLocaleChange: (String) -> Unit,
    lang: String,
    onLangChange: (String) -> Unit,
    onProfileApplied: (MimicryProfile) -> Unit,
    presets: List<MimicryProfile> = emptyList(),
    onSavePreset: (MimicryProfile) -> Boolean = { false },
    onDeletePreset: (String) -> Boolean = { false }
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var showRadarDialog by remember { mutableStateOf(false) }
    var showPresetSelector by rememberSaveable { mutableStateOf(false) }
    var showSavePresetDialog by rememberSaveable { mutableStateOf(false) }
    var newPresetName by rememberSaveable { mutableStateOf("") }
    var pendingDeleteName by rememberSaveable { mutableStateOf("") }
    var selectedPresetName by rememberSaveable { mutableStateOf("") }

    fun currentProfile(): MimicryProfile = MimicryProfile(
        userAgent = userAgent.ifBlank { "v2rayNG/1.8.5" },
        model = model,
        hwid = hwid,
        os = os,
        osVer = osVer,
        appVer = appVer,
        encoding = encoding.ifBlank { "gzip" },
        locale = locale,
        lang = lang
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.title_mimicry_profile),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Happ Preset button
                IconButton(
                    onClick = {
                        onProfileApplied(MimicryProfile.HAPP_DEFAULT)
                        context.toastSuccess(R.string.toast_mimicry_happ_applied)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_restore_24dp),
                        contentDescription = stringResource(R.string.mimicry_action_happ_preset),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Smart Radar button
                IconButton(
                    onClick = { showRadarDialog = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_scan_24dp),
                        contentDescription = stringResource(R.string.mimicry_action_radar),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Copy Profile button
                IconButton(
                    onClick = {
                        val profile = currentProfile()
                        val json = JsonUtil.toJsonPretty(profile) ?: JsonUtil.toJson(profile)
                        clipboardManager.setText(AnnotatedString(json))
                        context.toastSuccess(R.string.toast_mimicry_copied)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = stringResource(R.string.mimicry_action_copy),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Paste Profile button
                IconButton(
                    onClick = {
                        try {
                            val rawText = Utils.getClipboard(context)
                            if (rawText.isNullOrBlank()) {
                                context.toast(R.string.toast_none_data_clipboard)
                                return@IconButton
                            }
                            val parsed = JsonUtil.fromJsonSafe(rawText, MimicryProfile::class.java)
                            if (parsed != null) {
                                onProfileApplied(parsed)
                                context.toastSuccess(R.string.toast_mimicry_pasted)
                            } else {
                                context.toast(R.string.toast_mimicry_invalid_json)
                            }
                        } catch (e: Exception) {
                            context.toast(R.string.toast_mimicry_invalid_json)
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_cloud_download_24dp),
                        contentDescription = stringResource(R.string.mimicry_action_paste),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // Saved presets button
                IconButton(
                    onClick = {
                        if (presets.isEmpty()) context.toast(R.string.mimicry_preset_empty) else showPresetSelector = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_select_all_24dp),
                        contentDescription = stringResource(R.string.mimicry_action_presets),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Save preset button
                IconButton(
                    onClick = {
                        newPresetName = selectedPresetName
                        showSavePresetDialog = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_save_24dp),
                        contentDescription = stringResource(R.string.mimicry_action_save_preset),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (selectedPresetName.isNotBlank()) {
            Text(
                text = selectedPresetName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            )
        }

        FormTextField(stringResource(R.string.sub_setting_user_agent), userAgent, onUserAgentChange)
        FormTextField(stringResource(R.string.mimicry_model), model, onModelChange)
        FormTextField(stringResource(R.string.mimicry_hwid), hwid, onHwidChange)
        FormTextField(stringResource(R.string.mimicry_os), os, onOsChange)
        FormTextField(stringResource(R.string.mimicry_os_ver), osVer, onOsVerChange)
        FormTextField(stringResource(R.string.mimicry_app_ver), appVer, onAppVerChange)
        FormTextField(stringResource(R.string.mimicry_encoding), encoding, onEncodingChange)
        FormTextField(stringResource(R.string.mimicry_locale), locale, onLocaleChange)
        FormTextField(stringResource(R.string.mimicry_lang), lang, onLangChange)
    }

    if (showRadarDialog) {
        SmartRadarDialog(
            onDismiss = { showRadarDialog = false },
            onProfileCaptured = {
                onProfileApplied(it)
                context.toastSuccess(R.string.toast_mimicry_pasted)
            }
        )
    }

    val presetAppliedTemplate = stringResource(R.string.mimicry_preset_applied)
    val presetSavedTemplate = stringResource(R.string.mimicry_preset_saved)

    if (showPresetSelector) {
        MimicryPresetSelectionDialog(
            presets = presets,
            onApply = { preset ->
                onProfileApplied(preset)
                selectedPresetName = MimicryPresets.label(preset)
                showPresetSelector = false
                context.toastSuccess(presetAppliedTemplate.format(MimicryPresets.label(preset)))
            },
            onRequestDelete = {
                pendingDeleteName = it.name
                showPresetSelector = false
            },
            onDismiss = { showPresetSelector = false }
        )
    }

    if (showSavePresetDialog) {
        InputDialog(
            title = stringResource(R.string.mimicry_preset_save),
            fields = listOf(InputField(label = stringResource(R.string.mimicry_preset_name), value = newPresetName)),
            onFieldChange = { _, value -> newPresetName = value },
            confirmText = stringResource(R.string.action_ok),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                val name = newPresetName.trim()
                val saved = name.isNotEmpty() && onSavePreset(currentProfile().copy(name = name))
                showSavePresetDialog = false
                if (saved) {
                    selectedPresetName = name
                    context.toastSuccess(presetSavedTemplate.format(name))
                }
            },
            onDismiss = {
                showSavePresetDialog = false
                newPresetName = ""
            }
        )
    }

    if (pendingDeleteName.isNotBlank()) {
        val deletedName = pendingDeleteName
        DeleteConfirmDialog(
            message = stringResource(R.string.mimicry_preset_delete_confirm, deletedName),
            onConfirm = {
                pendingDeleteName = ""
                if (onDeletePreset(deletedName)) {
                    if (selectedPresetName == deletedName) selectedPresetName = ""
                    context.toastSuccess(R.string.mimicry_preset_deleted)
                }
            },
            onDismiss = { pendingDeleteName = "" }
        )
    }
}

@Composable
private fun MimicryPresetSelectionDialog(
    presets: List<MimicryProfile>,
    onApply: (MimicryProfile) -> Unit,
    onRequestDelete: (MimicryProfile) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mimicry_preset_select)) },
        text = {
            LazyColumn {
                items(presets, key = { it.name }) { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onApply(preset) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = MimicryPresets.label(preset),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRequestDelete(preset) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_24dp),
                                contentDescription = stringResource(
                                    R.string.mimicry_preset_delete,
                                    MimicryPresets.label(preset)
                                ),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}
