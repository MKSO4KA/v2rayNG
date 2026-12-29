package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T9: the "Allow connections from the LAN" switch is the existing `PREF_PROXY_SHARING` key
 * (as in 2dust), it is off when unset, and changing it must trigger the service restart that
 * rebuilds the core config with the new listen address.
 */
class AllowLanPrefDefaultTest {

    @Test
    fun sharingPreferenceIsOffWhenUnset() {
        assertEquals("pref_proxy_sharing_enabled", AppConfig.PREF_PROXY_SHARING)
        // no MMKV in JVM: an unset key must read as "off", never as "open to LAN"
        assertEquals(false, MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING))
        assertEquals(false, MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING, false))
        assertEquals(AppConfig.LOOPBACK, com.v2ray.ang.core.CoreConfigInboundBuilder.lanListenHost())
    }

    @Test
    fun sharingChangeRequestsServiceRestart() {
        SettingsChangeManager.consumeRestartService()

        SettingsChangeManager.notifySettingChanged(AppConfig.PREF_PROXY_SHARING)

        assertTrue(
            SettingsChangeManager.consumeRestartService(),
            "the switch must not be UI-only: the service has to restart and rebuild the config"
        )
    }
}
