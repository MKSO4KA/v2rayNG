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
    fun `tv build shows the start screen without the flag`() {
        assertTrue(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = false,
                tvBuild = true,
            )
        )
        assertTrue(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = true,
                tvBuild = true,
            )
        )
    }

    @Test
    fun `open overlay keeps the regular screen in the tv build too`() {
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = true,
                isRunning = false,
                tvBuild = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = true,
                isRunning = true,
                tvBuild = true,
            )
        )
    }

    @Test
    fun `tvBuild defaults to off so the regular build keeps its flag`() {
        assertFalse(shouldShowHome(homeScreenEnabled = false, hasOverlay = false, isRunning = false))
        assertTrue(shouldShowHome(homeScreenEnabled = true, hasOverlay = false, isRunning = false))
    }

    @Test
    fun `open app hides the start screen in the tv build`() {
        // Defect D1: the TV build kept the start screen no matter what "Open app" did.
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = false,
                tvBuild = true,
                openMainList = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = true,
                tvBuild = true,
                openMainList = true,
            )
        )
        assertTrue(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = false,
                tvBuild = true,
                openMainList = false,
            )
        )
    }

    @Test
    fun `open app hides the start screen when the flag is on`() {
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = false,
                isRunning = false,
                openMainList = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = false,
                isRunning = true,
                openMainList = true,
            )
        )
        assertTrue(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = false,
                isRunning = false,
                openMainList = false,
            )
        )
    }

    @Test
    fun `open app wins over an overlay in both builds`() {
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = true,
                isRunning = false,
                openMainList = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = false,
                isRunning = false,
                tvBuild = false,
                openMainList = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = true,
                isRunning = false,
                tvBuild = true,
                openMainList = true,
            )
        )
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = false,
                tvBuild = true,
                openMainList = true,
            )
        )
    }

    @Test
    fun `open app defaults to off and the regular build without the flag stays on the main screen`() {
        assertFalse(
            shouldShowHome(
                homeScreenEnabled = false,
                hasOverlay = false,
                isRunning = false,
                tvBuild = false,
                openMainList = false,
            )
        )
        assertTrue(
            shouldShowHome(
                homeScreenEnabled = true,
                hasOverlay = false,
                isRunning = false,
                tvBuild = false,
                openMainList = false,
            )
        )
        assertTrue(
            shouldShowHome(homeScreenEnabled = true, hasOverlay = false, isRunning = false)
        )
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

    @Test
    fun `pools of the gist group and hand made pools show up together`() {
        // decodeAllServerList walks the default list, every group and every subscription;
        // a Gist pool lives in the group SMART_POOL_GROUP_ID, a hand made one in the default
        // list — the selector offers both, addressed by guid only.
        val options = smartPoolOptions(
            listOf(
                profile("guid-gist-pool", "Gist Pool", EConfigType.SMART_POOL),
                profile("guid-common-pool", "Pool from common list", EConfigType.SMART_POOL),
            )
        )
        assertEquals(
            listOf(
                SmartPoolOption("guid-gist-pool", "Gist Pool"),
                SmartPoolOption("guid-common-pool", "Pool from common list"),
            ),
            options
        )
    }

    @Test
    fun `a guid seen in two lists is one entry`() {
        val options = smartPoolOptions(
            listOf(
                profile("guid-pool", "Overseas Pool", EConfigType.SMART_POOL),
                profile("guid-pool", "Overseas Pool", EConfigType.SMART_POOL),
                profile("guid-other", "Local Pool", EConfigType.SMART_POOL),
                profile("guid-other", "Local Pool", EConfigType.SMART_POOL),
            )
        )
        assertEquals(
            listOf(
                SmartPoolOption("guid-pool", "Overseas Pool"),
                SmartPoolOption("guid-other", "Local Pool"),
            ),
            options
        )
        assertEquals(options.map { it.guid }.distinct().size, options.size)
    }

    @Test
    fun `a pool without remarks gets a readable label instead of an empty row`() {
        assertEquals("Gist Pool", smartPoolLabel("Gist Pool", "abcd1234"))
        assertEquals("SmartPool abcd", smartPoolLabel("", "abcd1234"))
        assertEquals("SmartPool wxyz", smartPoolLabel("   ", "wxyz9876"))
        val options = smartPoolOptions(listOf(profile("abcd1234", "", EConfigType.SMART_POOL)))
        assertEquals(listOf(SmartPoolOption("abcd1234", "SmartPool abcd")), options)
        assertFalse(isSmartPoolPlaceholderVisible(options))
    }

    @Test
    fun `a list with no pools at all is empty`() {
        val options = smartPoolOptions(emptyList())
        assertTrue(options.isEmpty())
        assertTrue(isSmartPoolPlaceholderVisible(options))
    }

    // --- report 84: the drawer entry back to the start screen -------------------------------

    @Test
    fun `the start screen entry is offered only when the start screen can be shown`() {
        // TV build: the start screen is the gate of the build, the entry is always offered.
        assertTrue(shouldOfferHomeScreenReturn(tvBuild = true, homeScreenEnabled = true))
        assertTrue(shouldOfferHomeScreenReturn(tvBuild = true, homeScreenEnabled = false))
        // Regular build: only with the "Start screen for the remote" flag on.
        assertTrue(shouldOfferHomeScreenReturn(tvBuild = false, homeScreenEnabled = true))
        assertFalse(shouldOfferHomeScreenReturn(tvBuild = false, homeScreenEnabled = false))
    }

    @Test
    fun `the offered entry matches the gate of the start screen`() {
        // The entry is offered exactly when shouldShowHome can show the start screen at all:
        // with the flag off in the regular build there is no screen to return to (report 84).
        val cases = listOf(
            false to false, false to true, true to false, true to true,
        )
        cases.forEach { (tvBuild, flag) ->
            val offered = shouldOfferHomeScreenReturn(tvBuild = tvBuild, homeScreenEnabled = flag)
            val homeAvailable = shouldShowHome(
                homeScreenEnabled = flag,
                hasOverlay = false,
                isRunning = false,
                tvBuild = tvBuild,
                openMainList = false,
            )
            assertEquals(homeAvailable, offered, "tvBuild=$tvBuild flag=$flag")
        }
    }
}
