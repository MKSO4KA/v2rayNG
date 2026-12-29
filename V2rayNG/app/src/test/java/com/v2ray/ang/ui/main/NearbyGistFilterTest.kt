package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The "Share Gist configs" toggle of the Nearby screen (T11-б). Pure JVM: no MMKV, no Compose.
 */
class NearbyGistFilterTest {

    @Test
    fun `every gist setting of this build is a gist key`() {
        assertTrue(NearbyGistFilter.isGistKey(AppConfig.PREF_GIST_RULES_URL))
        assertTrue(NearbyGistFilter.isGistKey(AppConfig.PREF_GIST_POOL_URL))
        assertTrue(NearbyGistFilter.isGistKey(AppConfig.PREF_GIST_BLACKLIST_URL))
        assertTrue(NearbyGistFilter.isGistKey(AppConfig.PREF_QS_TILE_GIST_URL))
        assertTrue(NearbyGistFilter.isGistKey(AppConfig.PREF_GIST_AUTO_SYNC_ENABLED))
        assertFalse(NearbyGistFilter.isGistKey(AppConfig.PREF_LANGUAGE))
        assertFalse(NearbyGistFilter.isGistKey("pref_gist_rules_url_something_else"))
    }

    @Test
    fun `toggle off ships no gist key at all`() {
        val local = mapOf(
            AppConfig.PREF_GIST_RULES_URL to "https://gist.example/rules",
            AppConfig.PREF_GIST_POOL_URL to "https://gist.example/pool",
        )
        assertEquals(emptyMap<String, String>(), NearbyGistFilter.outgoingSettings(local, includeGist = false))
    }

    @Test
    fun `toggle on ships the gist keys and only them`() {
        val local = mapOf(
            AppConfig.PREF_GIST_RULES_URL to "https://gist.example/rules",
            AppConfig.PREF_GIST_POOL_URL to "https://gist.example/pool",
            AppConfig.PREF_GIST_BLACKLIST_URL to null,
            AppConfig.PREF_LANGUAGE to "ru",
        )
        assertEquals(
            mapOf(
                AppConfig.PREF_GIST_RULES_URL to "https://gist.example/rules",
                AppConfig.PREF_GIST_POOL_URL to "https://gist.example/pool",
            ),
            NearbyGistFilter.outgoingSettings(local, includeGist = true)
        )
    }

    @Test
    fun `blank gist values are not shipped`() {
        val local = mapOf(
            AppConfig.PREF_GIST_RULES_URL to "",
            AppConfig.PREF_GIST_POOL_URL to "   ",
            AppConfig.PREF_QS_TILE_GIST_URL to "https://gist.example/qs",
        )
        assertEquals(
            mapOf(AppConfig.PREF_QS_TILE_GIST_URL to "https://gist.example/qs"),
            NearbyGistFilter.outgoingSettings(local, includeGist = true)
        )
    }

    @Test
    fun `filterSettings drops gist keys when off and keeps everything when on`() {
        val settings = mapOf(
            "pref_language" to "ru",
            AppConfig.PREF_GIST_RULES_URL to "https://gist.example/rules",
            AppConfig.PREF_GIST_AUTO_SYNC_ENABLED to "true",
        )
        assertEquals(
            mapOf("pref_language" to "ru"),
            NearbyGistFilter.filterSettings(settings, includeGist = false)
        )
        assertEquals(settings, NearbyGistFilter.filterSettings(settings, includeGist = true))
    }

    @Test
    fun `a local map with no gist values gives an empty package section`() {
        val local = mapOf(AppConfig.PREF_LANGUAGE to "ru", AppConfig.PREF_MODE to "0")
        assertEquals(emptyMap<String, String>(), NearbyGistFilter.outgoingSettings(local, includeGist = true))
        assertEquals(emptyMap<String, String>(), NearbyGistFilter.outgoingSettings(emptyMap(), true))
    }

    @Test
    fun `a device without storage reads empty gist settings instead of throwing`() {
        val local = NearbyGistFilter.loadLocalGistSettings()
        assertEquals(NearbyGistFilter.GIST_SETTING_KEYS.size, local.size)
        assertEquals(
            NearbyGistFilter.GIST_SETTING_KEYS.toSet(),
            local.keys
        )
        assertEquals(emptyMap<String, String>(), NearbyGistFilter.outgoingSettings(local, includeGist = true))
    }
}
