package com.v2ray.ang.service

import com.v2ray.ang.AppConfig

/**
 * Scheduling decision for the Quick Tile auto-update task, which runs under the reserved
 * [AppConfig.QS_TILE_RESERVED_ID] instead of a subscription id.
 *
 * The decision is pure so the interval clamp, the default interval and the initial delay are
 * asserted by a JVM test; the caller only reads the settings and hands the numbers over.
 */
object QuickTileAutoUpdatePolicy {

    const val DEFAULT_INTERVAL_MINUTES = 1440L
    private const val MIN_DELAY_FLOOR_MILLIS = 5_000L

    data class Plan(
        val shouldRun: Boolean = false,
        val intervalMinutes: Long = DEFAULT_INTERVAL_MINUTES,
        val initialDelayMillis: Long = 0L
    )

    /**
     * With auto-update off nothing is scheduled. A stored interval at or below zero means "not
     * configured" and falls back to [DEFAULT_INTERVAL_MINUTES]; a smaller positive one is clamped
     * up to [minIntervalMinutes], as `SubscriptionUpdater` does for a subscription interval.
     *
     * The initial delay keeps the task aligned to the last run: it fires immediately when the task
     * never ran, otherwise once the remaining part of the interval has passed. [forceReplace]
     * keeps the 5 second floor of a re-scheduled task, so a task that has just run is not
     * enqueued to fire at once.
     */
    fun plan(
        autoUpdate: Boolean,
        intervalMinutes: Long,
        lastUpdateMillis: Long,
        nowMillis: Long,
        forceReplace: Boolean,
        minIntervalMinutes: Long = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES
    ): Plan {
        val interval = if (intervalMinutes > 0L) {
            maxOf(minIntervalMinutes, intervalMinutes)
        } else {
            DEFAULT_INTERVAL_MINUTES
        }
        if (!autoUpdate) return Plan(shouldRun = false, intervalMinutes = interval)

        val intervalMillis = interval * 60_000L
        var initialDelayMillis = if (lastUpdateMillis <= 0L) {
            0L
        } else {
            maxOf(0L, lastUpdateMillis + intervalMillis - nowMillis)
        }
        if (forceReplace && initialDelayMillis < MIN_DELAY_FLOOR_MILLIS) {
            initialDelayMillis = MIN_DELAY_FLOOR_MILLIS
        }
        return Plan(
            shouldRun = true,
            intervalMinutes = interval,
            initialDelayMillis = initialDelayMillis
        )
    }
}
