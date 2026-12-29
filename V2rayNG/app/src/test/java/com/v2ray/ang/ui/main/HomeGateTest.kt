package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Gate and SmartPool selector of the start screen (T11-8). Pure JVM: no MMKV,
 * no Compose, no Android at runtime.
 */
class HomeGateTest {

    private fun profile(guid: String, remarks: String, type: EConfigType) =
        StoredProfile(guid, ProfileItem(configType = type, remarks = remarks))

    @Test
    fun `flag off never shows the start screen`() {
        assertFalse(shouldShowHome(homeScreenEnabled = false, hasOverlay = false, isRunning = false))
        assertFalse(shouldShowHome(homeScreenEnabled = false, hasOverlay = false, isRunning = true))
        assertFalse(shouldShowHome(homeScreenEnabled = false, hasOverlay = true, isRunning = false))
    }

    @Test
    fun `flag on shows the start screen in both service states`() {
        assertTrue(shouldShowHome(homeScreenEnabled = true, hasOverlay = false, isRunning = false))
        assertTrue(shouldShowHome(homeScreenEnabled = true, hasOverlay = false, isRunning = true))
    }

    @Test
    fun `open overlay keeps the regular screen`() {
        assertFalse(shouldShowHome(homeScreenEnabled = true, hasOverlay = true, isRunning = false))
        assertFalse(shouldShowHome(homeScreenEnabled = true, hasOverlay = true, isRunning = true))
    }

    @Test
    fun `selector keeps only SmartPool profiles and their order`() {
        val options = smartPoolOptions(
            listOf(
                profile("guid-vless", "Overseas Auto", EConfigType.VLESS),
                profile("guid-pool-1", "Overseas Pool", EConfigType.SMART_POOL),
                profile("guid-vmess", "import sub", EConfigType.VMESS),
                profile("guid-pool-2", "Local Pool", EConfigType.SMART_POOL),
            )
        )
        assertEquals(
            listOf(
                SmartPoolOption("guid-pool-1", "Overseas Pool"),
                SmartPoolOption("guid-pool-2", "Local Pool"),
            ),
            options
        )
        assertEquals(EConfigType.SMART_POOL.value, EConfigType.SMART_POOL.value)
    }

    @Test
    fun `selector is addressed by guid not by position`() {
        val options = smartPoolOptions(
            listOf(
                profile("first", "A", EConfigType.SMART_POOL),
                profile("second", "B", EConfigType.SMART_POOL),
            )
        )
        assertEquals("first", options[0].guid)
        assertEquals("second", options[1].guid)
        assertEquals(options.map { it.guid }.distinct().size, options.size)
    }

    @Test
    fun `empty or foreign profiles show the placeholder`() {
        assertTrue(isSmartPoolPlaceholderVisible(smartPoolOptions(emptyList())))
        assertTrue(
            isSmartPoolPlaceholderVisible(
                smartPoolOptions(listOf(profile("guid-vless", "Overseas Auto", EConfigType.VLESS)))
            )
        )
        assertFalse(
            isSmartPoolPlaceholderVisible(
                smartPoolOptions(listOf(profile("guid-pool", "Pool", EConfigType.SMART_POOL)))
            )
        )
    }
}
