package com.v2ray.ang.ui.settings

import com.v2ray.ang.AppConfig
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.service.QuickTileAutoUpdatePolicy
import com.v2ray.ang.service.QuickTileResolver
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuickTileSettingsPlanTest {

    private fun storedGlobalPool(regex: String = "RU | DE") = QuickTileResolver.planGlobalPool(
        QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_REGEX, value = regex)
    )!!.second

    @Test
    fun everyModeShowsOnlyTheFieldsItUses() {
        val lastSelected = QuickTileSettingsPlan.visibility(QuickTileResolver.MODE_LAST_SELECTED)
        assertFalse(lastSelected.smartPoolTarget)
        assertFalse(lastSelected.regex)
        assertFalse(lastSelected.gist)
        assertFalse(lastSelected.blocklist)
        assertFalse(lastSelected.intervalTolerance)
        assertFalse(lastSelected.autoUpdate)

        val smartPool = QuickTileSettingsPlan.visibility(QuickTileResolver.MODE_SMART_POOL)
        assertTrue(smartPool.smartPoolTarget)
        assertFalse(smartPool.regex)
        assertFalse(smartPool.gist)
        assertFalse(smartPool.blocklist)
        assertFalse(smartPool.intervalTolerance)
        assertFalse(smartPool.autoUpdate)

        val bestPing = QuickTileSettingsPlan.visibility(QuickTileResolver.MODE_BEST_PING)
        assertFalse(bestPing.smartPoolTarget)
        assertFalse(bestPing.regex)
        assertFalse(bestPing.gist)
        assertFalse(bestPing.blocklist)
        assertFalse(bestPing.intervalTolerance)
        assertFalse(bestPing.autoUpdate)
    }

    @Test
    fun regexModeShowsThePatternTheBlocklistAndThePoolSettings() {
        val visibility = QuickTileSettingsPlan.visibility(QuickTileResolver.MODE_REGEX)

        assertTrue(visibility.regex)
        assertTrue(visibility.blocklist)
        assertTrue(visibility.intervalTolerance)
        assertFalse(visibility.gist)
        assertFalse(visibility.autoUpdate)
        assertFalse(visibility.smartPoolTarget)
    }

    @Test
    fun gistModeAddsTheGistSourceAndTheAutoUpdate() {
        val visibility = QuickTileSettingsPlan.visibility(QuickTileResolver.MODE_GIST)

        assertTrue(visibility.gist)
        assertTrue(visibility.blocklist)
        assertTrue(visibility.intervalTolerance)
        assertTrue(visibility.autoUpdate)
        assertFalse(visibility.regex)
        assertFalse(visibility.smartPoolTarget)
    }

    @Test
    fun unknownModeAndBlankModeShowNoFieldAndAreTrimmed() {
        val unknown = QuickTileSettingsPlan.visibility("7")
        assertFalse(unknown.smartPoolTarget)
        assertFalse(unknown.regex)
        assertFalse(unknown.gist)
        assertFalse(unknown.blocklist)
        assertFalse(unknown.intervalTolerance)
        assertFalse(unknown.autoUpdate)
        assertFalse(QuickTileSettingsPlan.visibility("  ").regex)
        assertTrue(QuickTileSettingsPlan.visibility(" 3 ").regex)
    }

    @Test
    fun applyPlanBuildsTheGlobalPoolForTheRegexMode() {
        val plan = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_REGEX,
                value = "  RU | DE ",
                interval = " 5m ",
                tolerance = " 25.5 ",
                autoUpdateIntervalText = "60"
            ),
            profiles = emptyList()
        )

        assertTrue(plan.valid)
        assertEquals(60L, plan.autoUpdateIntervalMinutes)
        val pool = plan.pool
        assertNotNull(pool)
        assertEquals("", pool!!.first)
        assertEquals(QuickTileResolver.GLOBAL_TARGET_REMARKS, pool.second.remarks)
        assertEquals(EConfigType.SMART_POOL, pool.second.configType)
        assertEquals("RU | DE", pool.second.smartPoolFilterRegex)
        assertEquals("5m", pool.second.smartPoolInterval)
        assertEquals(25.5, pool.second.smartPoolTolerance)
    }

    @Test
    fun applyPlanBuildsThePoolForTheGistModeToo() {
        val plan = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_GIST,
                value = "NL",
                interval = "",
                tolerance = "not a number",
                gistUrl = "https://gist.example.com/rules",
                ruleRemarks = "Europe"
            ),
            profiles = emptyList()
        )

        assertTrue(plan.valid)
        val pool = plan.pool
        assertNotNull(pool)
        assertEquals("NL", pool!!.second.smartPoolFilterRegex)
        assertEquals(QuickTileResolver.DEFAULT_INTERVAL, pool.second.smartPoolInterval)
        assertEquals(QuickTileResolver.DEFAULT_TOLERANCE, pool.second.smartPoolTolerance)
    }

    @Test
    fun applyPlanLeavesThePoolAloneForModesThatDoNotOwnIt() {
        listOf(
            QuickTileResolver.MODE_LAST_SELECTED,
            QuickTileResolver.MODE_SMART_POOL,
            QuickTileResolver.MODE_BEST_PING,
            "7"
        ).forEach { mode ->
            val plan = QuickTileSettingsPlan.plan(
                QuickTileSettingsPlan.Fields(mode = mode, value = "RU | DE"),
                profiles = emptyList()
            )
            assertTrue(plan.valid)
            assertNull(plan.pool, "mode $mode must not touch the global pool")
        }
    }

    @Test
    fun applyPlanLeavesThePoolAloneWithoutARegex() {
        listOf("", "   ").forEach { value ->
            val plan = QuickTileSettingsPlan.plan(
                QuickTileSettingsPlan.Fields(mode = QuickTileResolver.MODE_REGEX, value = value),
                profiles = listOf("guid-global" to storedGlobalPool())
            )
            assertTrue(plan.valid)
            assertNull(plan.pool)
        }
    }

    @Test
    fun applyPlanRewritesTheStoredPoolKeepingItsGuid() {
        val stored = storedGlobalPool().apply { smartPoolInterval = "1m" }

        val plan = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(mode = QuickTileResolver.MODE_REGEX, value = "RU | DE", interval = "10m"),
            profiles = listOf("guid-global" to stored)
        )

        assertNotNull(plan.pool)
        assertEquals("guid-global", plan.pool!!.first)
        assertEquals("10m", plan.pool!!.second.smartPoolInterval)
    }

    @Test
    fun applyPlanKeepsTheStoredPoolWhenItAlreadyMatches() {
        val stored = storedGlobalPool()

        val plan = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(mode = QuickTileResolver.MODE_REGEX, value = "RU | DE"),
            profiles = listOf("guid-global" to stored)
        )

        assertTrue(plan.valid)
        assertNull(plan.pool)
    }

    @Test
    fun applyPlanRejectsAnAutoUpdateIntervalTheSchedulerCannotUse() {
        listOf("", "  ", "abc", "0", "-5", "5", "14").forEach { text ->
            val plan = QuickTileSettingsPlan.plan(
                QuickTileSettingsPlan.Fields(
                    mode = QuickTileResolver.MODE_GIST,
                    value = "RU",
                    autoUpdate = true,
                    autoUpdateIntervalText = text
                ),
                profiles = emptyList()
            )
            assertFalse(plan.valid, "autoUpdate interval '$text' must be rejected")
            assertEquals(QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES, plan.autoUpdateIntervalMinutes)
            assertNull(plan.pool)
        }
    }

    @Test
    fun applyPlanAcceptsTheMinimumIntervalAndABiggerOne() {
        val minimum = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_GIST,
                autoUpdate = true,
                autoUpdateIntervalText = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES.toString()
            ),
            profiles = emptyList()
        )
        val hourly = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_GIST,
                autoUpdate = true,
                autoUpdateIntervalText = " 60 "
            ),
            profiles = emptyList()
        )

        assertTrue(minimum.valid)
        assertEquals(AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES, minimum.autoUpdateIntervalMinutes)
        assertTrue(hourly.valid)
        assertEquals(60L, hourly.autoUpdateIntervalMinutes)
    }

    @Test
    fun applyPlanFallsBackToTheDailyIntervalWhenAutoUpdateIsOff() {
        val garbage = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_REGEX,
                autoUpdate = false,
                autoUpdateIntervalText = "abc"
            ),
            profiles = emptyList()
        )
        val tooSmall = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_REGEX,
                autoUpdate = false,
                autoUpdateIntervalText = "5"
            ),
            profiles = emptyList()
        )
        val hourly = QuickTileSettingsPlan.plan(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_REGEX,
                autoUpdate = false,
                autoUpdateIntervalText = "60"
            ),
            profiles = emptyList()
        )

        assertTrue(garbage.valid)
        assertEquals(QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES, garbage.autoUpdateIntervalMinutes)
        assertTrue(tooSmall.valid)
        assertEquals(QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES, tooSmall.autoUpdateIntervalMinutes)
        assertTrue(hourly.valid)
        assertEquals(60L, hourly.autoUpdateIntervalMinutes)
    }

    @Test
    fun storedValueIsKeptOnlyForTheRegexModes() {
        assertEquals("RU | DE", QuickTileSettingsPlan.storedValue(QuickTileResolver.MODE_REGEX, " RU | DE "))
        assertEquals("NL", QuickTileSettingsPlan.storedValue(QuickTileResolver.MODE_GIST, "NL"))
        assertEquals("", QuickTileSettingsPlan.storedValue(QuickTileResolver.MODE_LAST_SELECTED, "RU | DE"))
        assertEquals("", QuickTileSettingsPlan.storedValue(QuickTileResolver.MODE_SMART_POOL, "RU | DE"))
        assertEquals("", QuickTileSettingsPlan.storedValue(QuickTileResolver.MODE_BEST_PING, "RU | DE"))
    }

    @Test
    fun defaultFieldsDescribeAnUnconfiguredTile() {
        val fields = QuickTileSettingsPlan.Fields()

        assertEquals(QuickTileResolver.MODE_LAST_SELECTED, fields.mode)
        assertEquals(QuickTileResolver.DEFAULT_INTERVAL, fields.interval)
        assertEquals(QuickTileResolver.DEFAULT_TOLERANCE.toString(), fields.tolerance)
        assertFalse(fields.autoUpdate)
        assertEquals(QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES.toString(), fields.autoUpdateIntervalText)
        assertNull(QuickTileSettingsPlan.plan(fields, emptyList()).pool)
    }
}
