package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager

/**
 * Start screen of the remote/TV use case (T11-8, owner decision Q-2, option "b"):
 * a big animated "triangle" (VPN on/off) plus a SmartPool selector, drawn inside
 * [MainActivity] behind the [AppConfig.PREF_HOME_SCREEN_ENABLED] flag (off by default).
 *
 * The separate TV build (`tv` product flavor, `BuildConfig.TV_BUILD`) shows the same
 * screen as its only start screen: the flag is ignored there.
 */
enum class HomeGateScreen { Home, Main }

/**
 * Icon of the VPN toggle of the start screen (T11, owner: "как иконка Облака, а при
 * включении — иконку щита"): a cloud while the service is off, a shield while it runs.
 */
enum class HomeVpnIcon { CLOUD, SHIELD }

/** Pure mapping service state → home toggle icon. */
fun homeVpnIcon(isRunning: Boolean): HomeVpnIcon =
    if (isRunning) HomeVpnIcon.SHIELD else HomeVpnIcon.CLOUD

/**
 * Pure gate: the start screen is shown when the owner enabled it (or this is the TV
 * build, where it is always the start screen) and no overlay of the main screen is
 * open. [isRunning] does not change the screen: both states of the service are shown
 * on the start screen.
 *
 * [openMainList] is the "Open app" button of the start screen (T11, defect D1): once it
 * is set, the regular screen is shown — in the TV build too, where [tvBuild] would
 * otherwise always keep the start screen. `true` therefore always turns the start
 * screen off.
 */
fun shouldShowHome(
    homeScreenEnabled: Boolean,
    hasOverlay: Boolean,
    isRunning: Boolean,
    tvBuild: Boolean = false,
    openMainList: Boolean = false,
): Boolean = !openMainList && (tvBuild || homeScreenEnabled) && !hasOverlay

/** One entry of the SmartPool selector of the start screen (domain ID + label). */
data class SmartPoolOption(val guid: String, val remarks: String)

/** A stored profile with its domain ID (a profile is addressed by the GUID key, not by an index). */
data class StoredProfile(val guid: String, val profile: ProfileItem)

/** Label of a selector entry: the remarks, or a stable readable fallback when they are blank. */
fun smartPoolLabel(remarks: String, guid: String): String =
    remarks.ifBlank { "SmartPool ${guid.take(4)}" }

/**
 * Profiles of the SmartPool selector: every stored profile of type [EConfigType.SMART_POOL]
 * — both the pools of the Gist group and the ones created by hand — in storage order,
 * de-duplicated by GUID (a profile that appears in two lists is one entry).
 */
fun smartPoolOptions(profiles: List<StoredProfile>): List<SmartPoolOption> {
    val seen = HashSet<String>()
    return profiles
        .filter { it.profile.configType == EConfigType.SMART_POOL && seen.add(it.guid) }
        .map { SmartPoolOption(guid = it.guid, remarks = smartPoolLabel(it.profile.remarks, it.guid)) }
}

/** True when the selector has nothing to offer and must show its placeholder. */
fun isSmartPoolPlaceholderVisible(options: List<SmartPoolOption>): Boolean = options.isEmpty()

object HomeGate {
    /** Whether the start screen is enabled (MMKV, off by default). */
    fun isHomeScreenEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_HOME_SCREEN_ENABLED, false)
}

/**
 * Reads the stored SmartPool profiles for the start screen: every guid of
 * [MmkvManager.decodeAllServerList] (the default list, every group and every
 * subscription, de-duplicated), then their configs. Called off the composition
 * (from the activity on resume), never on every recomposition.
 */
fun loadSmartPoolProfiles(): List<StoredProfile> {
    val seen = HashSet<String>()
    return MmkvManager.decodeAllServerList()
        .filter { seen.add(it) }
        .mapNotNull { guid ->
            MmkvManager.decodeServerConfig(guid)?.let { StoredProfile(guid, it) }
        }
}
