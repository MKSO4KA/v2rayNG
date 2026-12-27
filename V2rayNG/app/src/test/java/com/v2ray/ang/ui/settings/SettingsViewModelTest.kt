package com.v2ray.ang.ui.settings

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.service.QuickTileAutoUpdatePolicy
import com.v2ray.ang.service.QuickTileResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mockConstruction
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class SettingsViewModelTest {
    @Test
    fun vpnSettingsVisibilityFollowsActivityAvailability() = runBlocking(Dispatchers.IO) {
        val packageManager = mock<PackageManager>()
        val application = mock<Application>()
        whenever(application.packageManager).thenReturn(packageManager)
        var activity: ComponentName? = null

        mockConstruction(Intent::class.java) { intent, context ->
            assertEquals(listOf(Settings.ACTION_VPN_SETTINGS), context.arguments())
            whenever(intent.resolveActivity(packageManager)).thenAnswer { activity }
        }.use {
            val viewModel = SettingsViewModel(application)
            assertFalse(viewModel.systemVpnSettingsAvailable.value)
            viewModel.refreshSystemVpnSettingsAvailability()
            assertFalse(viewModel.systemVpnSettingsAvailable.value)

            activity = mock<ComponentName>()
            viewModel.refreshSystemVpnSettingsAvailability()
            assertTrue(viewModel.systemVpnSettingsAvailable.value)

            activity = null
            viewModel.refreshSystemVpnSettingsAvailability()
            assertFalse(viewModel.systemVpnSettingsAvailable.value)
        }
    }

    @Test
    fun quickTileAutoUpdateIntervalTextStartsFromTheStoredIntervalAndTracksEdits() {
        val viewModel = SettingsViewModel(mock<Application>())

        assertEquals(
            QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES.toString(),
            viewModel.quickTileAutoUpdateIntervalText.value
        )
        viewModel.onQuickTileAutoUpdateIntervalChanged("30")
        assertEquals("30", viewModel.quickTileAutoUpdateIntervalText.value)
        viewModel.onQuickTileAutoUpdateIntervalChanged("")
        assertEquals("", viewModel.quickTileAutoUpdateIntervalText.value)
    }

    @Test
    fun planQuickTileSettingsPlansTheGlobalPoolWithoutAnInitializedStorage() {
        val viewModel = SettingsViewModel(mock<Application>())

        val plan = viewModel.planQuickTileSettings(
            QuickTileSettingsPlan.Fields(mode = QuickTileResolver.MODE_REGEX, value = " RU | DE ")
        )

        assertTrue(plan.valid)
        assertNotNull(plan.pool)
        assertEquals(EConfigType.SMART_POOL, plan.pool!!.second.configType)
        assertEquals(QuickTileResolver.GLOBAL_TARGET_REMARKS, plan.pool!!.second.remarks)
        assertEquals("RU | DE", plan.pool!!.second.smartPoolFilterRegex)
    }

    @Test
    fun planQuickTileSettingsLeavesThePoolAloneForTheOtherModes() {
        val viewModel = SettingsViewModel(mock<Application>())

        listOf(
            QuickTileResolver.MODE_LAST_SELECTED,
            QuickTileResolver.MODE_SMART_POOL,
            QuickTileResolver.MODE_BEST_PING
        ).forEach { mode ->
            val plan = viewModel.planQuickTileSettings(
                QuickTileSettingsPlan.Fields(mode = mode, value = "RU | DE")
            )
            assertTrue(plan.valid)
            assertNull(plan.pool)
        }
        assertNull(
            viewModel.planQuickTileSettings(
                QuickTileSettingsPlan.Fields(mode = QuickTileResolver.MODE_GIST, value = "  ")
            ).pool
        )
    }

    @Test
    fun applyQuickTileSettingsRejectsAnUnschedulableAutoUpdateInterval() {
        val viewModel = SettingsViewModel(mock<Application>())

        val result = viewModel.applyQuickTileSettings(
            QuickTileSettingsPlan.Fields(
                mode = QuickTileResolver.MODE_GIST,
                value = "RU",
                autoUpdate = true,
                autoUpdateIntervalText = "5"
            )
        )

        assertEquals(QuickTileApplyResult.INVALID_AUTO_UPDATE_INTERVAL, result)
        assertEquals(
            QuickTileApplyResult.INVALID_AUTO_UPDATE_INTERVAL,
            viewModel.quickTileApplyResult.value
        )
        viewModel.consumeQuickTileApplyResult()
        assertNull(viewModel.quickTileApplyResult.value)
    }
}
