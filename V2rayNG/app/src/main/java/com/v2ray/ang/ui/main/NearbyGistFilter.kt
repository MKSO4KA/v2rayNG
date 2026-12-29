package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.MmkvManager

/**
 * Gist settings of the outgoing Nearby package (T11-б, owner's request: "nearby ... должен
 * мочь передать отдельным переключателем конфиги такие как гисты").
 *
 * The package of `master` carried no settings at all (`NearbyPackageImporter.collect` ships an
 * empty map, because the settings storage mixes device-local switches with shareable links), so
 * a Gist link never left the device. With the toggle on, only the Gist keys below are shipped;
 * with it off the package stays exactly as it was (no settings, no Gist link).
 *
 * The decision itself is pure and JVM-testable; reading MMKV and touching the package happen
 * through [loadLocalGistSettings] and [com.v2ray.ang.ui.main.NearbySharingViewModel].
 */
object NearbyGistFilter {

    /** The Gist links and switches this build keeps in the settings storage. */
    val GIST_SETTING_KEYS: List<String> = listOf(
        AppConfig.PREF_GIST_RULES_URL,
        AppConfig.PREF_GIST_POOL_URL,
        AppConfig.PREF_GIST_BLACKLIST_URL,
        AppConfig.PREF_QS_TILE_GIST_URL,
        AppConfig.PREF_GIST_AUTO_SYNC_ENABLED,
    )

    /** Whether [key] is one of the Gist settings. */
    fun isGistKey(key: String): Boolean = GIST_SETTING_KEYS.any { it == key }

    /**
     * Drops the Gist keys when [includeGist] is false and keeps every entry when it is true.
     * The receiver's import plan compares each key with what it already has, so a key that is
     * already set on the other device is still skipped there.
     */
    fun filterSettings(settings: Map<String, String>, includeGist: Boolean): Map<String, String> =
        if (includeGist) settings.toMap() else settings.filterKeys { !isGistKey(it) }

    /**
     * The settings map the sender ships: the Gist keys of [localSettings] that have a non-blank
     * value, and nothing at all when the toggle is off.
     */
    fun outgoingSettings(localSettings: Map<String, String?>, includeGist: Boolean): Map<String, String> {
        if (!includeGist) return emptyMap()
        val gist = localSettings
            .filterKeys { isGistKey(it) }
            .mapNotNull { (key, value) -> value?.takeIf { it.isNotBlank() }?.let { key to it } }
            .toMap()
        return filterSettings(gist, includeGist = true)
    }

    /** Reads the Gist settings of this device from MMKV (storage side, never from the composition). */
    fun loadLocalGistSettings(): Map<String, String?> =
        GIST_SETTING_KEYS.associateWith { MmkvManager.decodeSettingsString(it) }
}
