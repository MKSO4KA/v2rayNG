package com.v2ray.ang.ui.compose

import android.view.KeyEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pure mapping of remote key codes to intents (T11-2). JUnit 5, no Android at runtime:
 * only compile-time int constants of [KeyEvent] are used.
 */
class DpadKeyMapperTest {

    @Test
    fun `dpad arrows map to directions`() {
        assertEquals(DpadIntent.Up, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(DpadIntent.Down, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(DpadIntent.Left, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(DpadIntent.Right, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_RIGHT))
    }

    @Test
    fun `raw key codes 19 to 23 are the documented ones`() {
        assertEquals(19, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(20, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(21, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(22, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(23, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(DpadIntent.Up, dpadKeyToIntent(19))
        assertEquals(DpadIntent.Down, dpadKeyToIntent(20))
        assertEquals(DpadIntent.Left, dpadKeyToIntent(21))
        assertEquals(DpadIntent.Right, dpadKeyToIntent(22))
        assertEquals(DpadIntent.Ok, dpadKeyToIntent(23))
    }

    @Test
    fun `center and enter mean OK on a list element`() {
        assertEquals(DpadIntent.Ok, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(DpadIntent.Ok, dpadKeyToIntent(KeyEvent.KEYCODE_ENTER))
        assertEquals(DpadIntent.Ok, dpadKeyToIntent(KeyEvent.KEYCODE_NUMPAD_ENTER))
    }

    @Test
    fun `OK on the VPN toggle surface means toggle`() {
        assertEquals(DpadIntent.Toggle, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_CENTER, isToggleSurface = true))
        assertEquals(DpadIntent.Toggle, dpadKeyToIntent(KeyEvent.KEYCODE_ENTER, isToggleSurface = true))
        assertEquals(DpadIntent.Ok, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_CENTER, isToggleSurface = false))
    }

    @Test
    fun `arrows stay arrows on the toggle surface`() {
        assertEquals(DpadIntent.Down, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_DOWN, isToggleSurface = true))
        assertEquals(DpadIntent.Up, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_UP, isToggleSurface = true))
        assertEquals(DpadIntent.Left, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_LEFT, isToggleSurface = true))
        assertEquals(DpadIntent.Right, dpadKeyToIntent(KeyEvent.KEYCODE_DPAD_RIGHT, isToggleSurface = true))
    }

    @Test
    fun `back maps to back`() {
        assertEquals(DpadIntent.Back, dpadKeyToIntent(KeyEvent.KEYCODE_BACK))
        assertEquals(DpadIntent.Back, dpadKeyToIntent(KeyEvent.KEYCODE_BUTTON_B))
    }

    @Test
    fun `foreign and missing keys map to none`() {
        assertEquals(DpadIntent.None, dpadKeyToIntent(null))
        assertEquals(DpadIntent.None, dpadKeyToIntent(KeyEvent.KEYCODE_HOME))
        assertEquals(DpadIntent.None, dpadKeyToIntent(KeyEvent.KEYCODE_POWER))
        assertEquals(DpadIntent.None, dpadKeyToIntent(KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(DpadIntent.None, dpadKeyToIntent(KeyEvent.KEYCODE_A))
        assertEquals(DpadIntent.None, dpadKeyToIntent(-1))
    }

    @Test
    fun `none surface never turns a foreign key into an action`() {
        assertEquals(DpadIntent.None, dpadKeyToIntent(KeyEvent.KEYCODE_MENU, isToggleSurface = true))
        assertEquals(DpadIntent.None, dpadKeyToIntent(null, isToggleSurface = true))
    }
}
