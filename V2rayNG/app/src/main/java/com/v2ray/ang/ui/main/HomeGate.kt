package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.smartpool.SmartPoolConstants

/**
 * Start screen of the remote/TV use case (T11-8, owner decision Q-2, option "b"):
 * a big animated "triangle" (VPN on/off) plus a SmartPool selector, drawn inside
 * [MainActivity] behind the [AppConfig.PREF_HOME_SCREEN_ENABLED] flag (off by default).
 */
enum class HomeGateScreen { Home, Main }

/**
 * Pure gate: the start screen is shown only when the owner enabled it and no
 * overlay of the main screen is open. [isRunning] does not change the screen:
 * both states of the service are shown on the start screen.
 */
fun shouldShowHome(homeScreenEnabled: Boolean, hasOverlay: Boolean, isRunning: Boolean): Boolean =
    homeScreenEnabled && !hasOverlay

/** One entry of the SmartPool selector of the start screen (domain ID + label). */
data class SmartPoolOption(val guid: String, val remarks: String)

/** A stored profile with its domain ID (a profile is addressed by the GUID key, not by an index). */
data class StoredProfile(val guid: String, val profile: ProfileItem)

/** Profiles of the SmartPool group that the start screen offers (domain IDs, never indexes). */
fun smartPoolOptions(profiles: List<StoredProfile>): List<SmartPoolOption> =
    profiles.filter { it.profile.configType == EConfigType.SMART_POOL }
        .map { SmartPoolOption(guid = it.guid, remarks = it.profile.remarks) }

/** True when the selector has nothing to offer and must show its placeholder. */
fun isSmartPoolPlaceholderVisible(options: List<SmartPoolOption>): Boolean = options.isEmpty()

object HomeGate {
    /** Whether the start screen is enabled (MMKV, off by default). */
    fun isHomeScreenEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_HOME_SCREEN_ENABLED, false)
}

/**
 * Reads the SmartPool profiles for the start screen. Called from a `remember { }`
 * initialisation, not on every recomposition: MMKV is never read from a composable body.
 */
fun loadSmartPoolProfiles(): List<StoredProfile> {
    val guids = MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)
    return guids.mapNotNull { guid ->
        MmkvManager.decodeServerConfig(guid)?.let { StoredProfile(guid, it) }
    }
}
