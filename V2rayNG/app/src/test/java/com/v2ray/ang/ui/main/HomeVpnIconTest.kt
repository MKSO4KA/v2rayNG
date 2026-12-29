package com.v2ray.ang.ui.main

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Icon of the VPN toggle of the start screen (T11, owner: cloud when off, shield when on).
 * Pure JVM: no Compose, no Android at runtime.
 */
class HomeVpnIconTest {

    @Test
    fun `service off shows the cloud`() {
        assertEquals(HomeVpnIcon.CLOUD, homeVpnIcon(isRunning = false))
    }

    @Test
    fun `service on shows the shield`() {
        assertEquals(HomeVpnIcon.SHIELD, homeVpnIcon(isRunning = true))
    }

    @Test
    fun `the two service states never share an icon`() {
        val states = listOf(false, true).map { homeVpnIcon(it) }
        assertEquals(listOf(HomeVpnIcon.CLOUD, HomeVpnIcon.SHIELD), states)
        assertEquals(states.size, states.distinct().size)
        assertEquals(HomeVpnIcon.entries.size, states.distinct().size)
    }
}
