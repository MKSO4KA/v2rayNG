package com.v2ray.ang.ui.settings

import android.app.Application
import android.content.Intent
import android.provider.Settings
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SubscriptionUpdater
import com.v2ray.ang.service.QuickTileAutoUpdatePolicy
import com.v2ray.ang.ui.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Outcome of applying the Quick Tile settings, reported once to the screen. */
enum class QuickTileApplyResult { APPLIED, INVALID_AUTO_UPDATE_INTERVAL }

class SettingsViewModel(application: Application) : BaseViewModel(application) {

    private val _systemVpnSettingsAvailable = MutableStateFlow(false)
    val systemVpnSettingsAvailable = _systemVpnSettingsAvailable.asStateFlow()

    private val _quickTileAutoUpdateIntervalText = MutableStateFlow(
        MmkvManager.decodeSettingsLong(
            AppConfig.PREF_QS_TILE_AUTO_UPDATE_INTERVAL,
            QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES
        ).toString()
    )
    val quickTileAutoUpdateIntervalText = _quickTileAutoUpdateIntervalText.asStateFlow()

    private val _quickTileApplyResult = MutableStateFlow<QuickTileApplyResult?>(null)
    val quickTileApplyResult = _quickTileApplyResult.asStateFlow()

    suspend fun refreshSystemVpnSettingsAvailability() {
        _systemVpnSettingsAvailable.value = withContext(Dispatchers.IO) {
            Intent(Settings.ACTION_VPN_SETTINGS).resolveActivity(getApplication<Application>().packageManager) != null
        }
    }

    fun onQuickTileAutoUpdateIntervalChanged(text: String) {
        _quickTileAutoUpdateIntervalText.value = text
    }

    fun consumeQuickTileApplyResult() {
        _quickTileApplyResult.value = null
    }

    /**
     * Decides what applying the Quick Tile settings writes, without writing anything: the stored
     * profiles are handed over so [QuickTileResolver.planGlobalPool] can tell whether the global
     * pool already carries those settings.
     */
    fun planQuickTileSettings(fields: QuickTileSettingsPlan.Fields): QuickTileSettingsPlan.ApplyPlan =
        QuickTileSettingsPlan.plan(fields, storedQuickTileProfiles())

    /**
     * Persists the Quick Tile settings, materialises the global pool when the plan asks for it and
     * re-schedules the tile auto-update task.
     *
     * An auto-update interval the scheduler cannot use is rejected and nothing is written, as on
     * the master Quick Tile screen.
     */
    fun applyQuickTileSettings(fields: QuickTileSettingsPlan.Fields): QuickTileApplyResult {
        val plan = planQuickTileSettings(fields)
        if (!plan.valid) {
            _quickTileApplyResult.value = QuickTileApplyResult.INVALID_AUTO_UPDATE_INTERVAL
            return QuickTileApplyResult.INVALID_AUTO_UPDATE_INTERVAL
        }

        val mode = fields.mode.trim()
        val visibility = QuickTileSettingsPlan.visibility(mode)
        MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_MODE, mode)
        MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_TARGET_GUID, fields.targetGuid.trim())
        MmkvManager.encodeSettings(
            AppConfig.PREF_QS_TILE_VAL,
            QuickTileSettingsPlan.storedValue(mode, fields.value)
        )
        MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_AUTO_UPDATE, fields.autoUpdate)
        MmkvManager.encodeSettings(
            AppConfig.PREF_QS_TILE_AUTO_UPDATE_INTERVAL,
            plan.autoUpdateIntervalMinutes
        )
        if (visibility.intervalTolerance) {
            MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_INTERVAL, fields.interval.trim())
            MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_TOLERANCE, fields.tolerance.trim())
        }
        if (visibility.blocklist) {
            val blocklistUrl = fields.blocklistUrl.trim()
            MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_BLOCKLIST_URL, blocklistUrl)
            if (blocklistUrl.isEmpty()) {
                MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_BLOCKLIST_JSON, "")
            }
        }
        if (visibility.gist) {
            MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_GIST_URL, fields.gistUrl.trim())
            MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_RULE_REMARKS, fields.ruleRemarks.trim())
        }
        plan.pool?.let { (guid, profile) -> MmkvManager.encodeServerConfig(guid, profile) }

        SubscriptionUpdater.syncQsTile(getApplication())
        _quickTileApplyResult.value = QuickTileApplyResult.APPLIED
        return QuickTileApplyResult.APPLIED
    }

    /** Stored profiles as guid to config pairs; empty until the storage is initialized. */
    private fun storedQuickTileProfiles(): List<Pair<String, ProfileItem>> {
        if (!MmkvManager.isInitialized) return emptyList()
        return MmkvManager.decodeAllServerList().mapNotNull { guid ->
            MmkvManager.decodeServerConfig(guid)?.let { guid to it }
        }
    }
}
