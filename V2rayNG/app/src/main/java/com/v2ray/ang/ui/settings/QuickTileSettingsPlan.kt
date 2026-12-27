package com.v2ray.ang.ui.settings

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.service.QuickTileAutoUpdatePolicy
import com.v2ray.ang.service.QuickTileResolver

/**
 * Presentation rules of the Quick Tile part of the settings screen, kept out of the composable so
 * every branch is a plain JVM test: which fields a tile mode needs, and what applying the tile
 * configuration has to write.
 */
object QuickTileSettingsPlan {

    /** Values the Quick Tile section edits, exactly as the form holds them when the user applies. */
    data class Fields(
        val mode: String = QuickTileResolver.MODE_LAST_SELECTED,
        val value: String = "",
        val targetGuid: String = "",
        val interval: String = QuickTileResolver.DEFAULT_INTERVAL,
        val tolerance: String = QuickTileResolver.DEFAULT_TOLERANCE.toString(),
        val gistUrl: String = "",
        val ruleRemarks: String = "",
        val blocklistUrl: String = "",
        val autoUpdate: Boolean = false,
        val autoUpdateIntervalText: String = QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES.toString()
    )

    /** Fields the section shows for a tile mode; every field that is not set here stays hidden. */
    data class Visibility(
        val smartPoolTarget: Boolean = false,
        val regex: Boolean = false,
        val gist: Boolean = false,
        val blocklist: Boolean = false,
        val intervalTolerance: Boolean = false,
        val autoUpdate: Boolean = false
    )

    /** What applying the tile configuration writes: the auto-update interval and the global pool. */
    data class ApplyPlan(
        val valid: Boolean = true,
        val autoUpdateIntervalMinutes: Long = QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES,
        val pool: Pair<String, ProfileItem>? = null
    )

    /**
     * Fields of a mode: the target pool picker belongs to mode `1`, the regex to mode `3`, the Gist
     * source and the auto-update to mode `4`; modes `3` and `4` share the blocklist, the interval
     * and the tolerance, because both route through one global pool. Modes `0` and `2`, and any
     * unknown value, need nothing but the mode itself.
     */
    fun visibility(mode: String): Visibility = when (mode.trim()) {
        QuickTileResolver.MODE_SMART_POOL -> Visibility(smartPoolTarget = true)
        QuickTileResolver.MODE_REGEX -> Visibility(
            regex = true,
            blocklist = true,
            intervalTolerance = true
        )
        QuickTileResolver.MODE_GIST -> Visibility(
            gist = true,
            blocklist = true,
            intervalTolerance = true,
            autoUpdate = true
        )
        else -> Visibility()
    }

    /**
     * Decides what applying [fields] writes.
     *
     * [ApplyPlan.valid] is false when the user turned auto-update on and left an interval the
     * scheduler cannot use — not a number, or below
     * [AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES]; the screen reports it and writes nothing, as
     * the master Quick Tile screen did. Otherwise the interval is the typed one when it is a
     * schedulable number and the daily default when it is not.
     *
     * [ApplyPlan.pool] is the global pool to store, taken from [QuickTileResolver.planGlobalPool],
     * so the pool the screen writes is the one the tile itself materialises. It is `null` for
     * modes `0`/`1`/`2`, for a blank regex and for a pool that already carries those settings.
     */
    fun plan(fields: Fields, profiles: List<Pair<String, ProfileItem>>): ApplyPlan {
        val intervalMinutes = fields.autoUpdateIntervalText.trim().toLongOrNull()
        val schedulable = intervalMinutes?.takeIf { it >= AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES }
        val autoUpdateIntervalMinutes =
            schedulable ?: QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES
        if (fields.autoUpdate && schedulable == null) {
            return ApplyPlan(valid = false, autoUpdateIntervalMinutes = autoUpdateIntervalMinutes)
        }

        val snapshot = QuickTileResolver.Snapshot(
            mode = fields.mode.trim(),
            value = fields.value.trim(),
            targetGuid = fields.targetGuid.trim(),
            interval = fields.interval,
            toleranceText = fields.tolerance,
            profiles = profiles
        )
        return ApplyPlan(
            valid = true,
            autoUpdateIntervalMinutes = autoUpdateIntervalMinutes,
            pool = QuickTileResolver.planGlobalPool(snapshot)
        )
    }

    /**
     * The regex the tile uses for [mode]: the typed one for mode `3`, and for mode `4` whatever the
     * Gist sync wrote into the value, because the Gist rule owns it. Modes that do not match by
     * regex store no value at all, so a stale pattern cannot survive a mode change.
     */
    fun storedValue(mode: String, value: String): String = when (mode.trim()) {
        QuickTileResolver.MODE_REGEX, QuickTileResolver.MODE_GIST -> value.trim()
        else -> ""
    }
}
