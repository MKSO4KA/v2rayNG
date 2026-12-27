package com.v2ray.ang.service

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuickTileAutoUpdatePolicyTest {

    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    @Test
    fun autoUpdateOffCancelsTheTask() {
        val plan = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = false,
            intervalMinutes = 1440L,
            lastUpdateMillis = now - 10 * minute,
            nowMillis = now,
            forceReplace = true
        )

        assertFalse(plan.shouldRun)
        assertEquals(0L, plan.initialDelayMillis)
        assertEquals(1440L, plan.intervalMinutes)
    }

    @Test
    fun taskThatNeverRanFiresWithoutDelayUnlessItIsReplaced() {
        val kept = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 60L,
            lastUpdateMillis = 0L,
            nowMillis = now,
            forceReplace = false
        )
        assertTrue(kept.shouldRun)
        assertEquals(0L, kept.initialDelayMillis)

        val replaced = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 60L,
            lastUpdateMillis = 0L,
            nowMillis = now,
            forceReplace = true
        )
        assertTrue(replaced.shouldRun)
        assertEquals(5_000L, replaced.initialDelayMillis)
    }

    @Test
    fun rescheduledTaskWaitsForTheRestOfTheInterval() {
        val plan = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 60L,
            lastUpdateMillis = now - 10 * minute,
            nowMillis = now,
            forceReplace = true
        )

        assertTrue(plan.shouldRun)
        assertEquals(60L, plan.intervalMinutes)
        assertEquals(50 * minute, plan.initialDelayMillis)
    }

    @Test
    fun overdueTaskFiresImmediatelyWhenThePolicyKeepsTheExistingWork() {
        val plan = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 60L,
            lastUpdateMillis = now - 120 * minute,
            nowMillis = now,
            forceReplace = false
        )

        assertTrue(plan.shouldRun)
        assertEquals(0L, plan.initialDelayMillis)

        val replaced = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 60L,
            lastUpdateMillis = now - 120 * minute,
            nowMillis = now,
            forceReplace = true
        )
        assertEquals(5_000L, replaced.initialDelayMillis)
    }

    @Test
    fun intervalBelowTheSubscriptionMinimumIsClamped() {
        val plan = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = true,
            intervalMinutes = 5L,
            lastUpdateMillis = 0L,
            nowMillis = now,
            forceReplace = false
        )

        assertEquals(AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES, plan.intervalMinutes)
        assertEquals(15L, plan.intervalMinutes)
    }

    @Test
    fun nonPositiveIntervalFallsBackToTheDailyDefault() {
        listOf(0L, -1L).forEach { stored ->
            val plan = QuickTileAutoUpdatePolicy.plan(
                autoUpdate = true,
                intervalMinutes = stored,
                lastUpdateMillis = 0L,
                nowMillis = now,
                forceReplace = false
            )

            assertEquals(QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES, plan.intervalMinutes, "stored=$stored")
            assertEquals(1440L, plan.intervalMinutes)
        }
    }

    @Test
    fun disabledTaskHasNoDelayWhateverTheStoredStateIs() {
        val plan = QuickTileAutoUpdatePolicy.plan(
            autoUpdate = false,
            intervalMinutes = 5L,
            lastUpdateMillis = now - 120 * minute,
            nowMillis = now,
            forceReplace = true
        )

        assertFalse(plan.shouldRun)
        assertEquals(0L, plan.initialDelayMillis)
        assertEquals(15L, plan.intervalMinutes)
    }
}
