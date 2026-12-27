package com.v2ray.ang.dto

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.MimicryProfile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NearbyPackageDtoTest {

    private val gson = Gson()

    private fun samplePackage(): NearbyPackageDto = NearbyPackageDto(
        profiles = listOf(
            ProfileItem(
                configType = EConfigType.VLESS,
                remarks = "node-1",
                server = "example.com",
                serverPort = "443"
            )
        ),
        subscriptions = listOf(
            SubscriptionCache(
                guid = "sub-guid-1",
                subscription = SubscriptionItem(remarks = "sub-1", url = "https://example.com/sub")
            )
        ),
        settings = mapOf("pref_qs_tile_mode" to "1", "pref_language" to "ru"),
        mimicryPresets = listOf(MimicryProfile.HAPP_DEFAULT.copy(userAgent = "custom-agent"))
    )

    @Test
    fun test_json_roundtrip() {
        val original = samplePackage()

        val json = gson.toJson(original)
        val restored = gson.fromJson(json, NearbyPackageDto::class.java)

        assertNotNull(restored)
        assertEquals(1, restored.profiles?.size)
        assertEquals("node-1", restored.profiles?.first()?.remarks)
        assertEquals(EConfigType.VLESS, restored.profiles?.first()?.configType)
        assertEquals("sub-guid-1", restored.subscriptions?.first()?.guid)
        assertEquals("https://example.com/sub", restored.subscriptions?.first()?.subscription?.url)
        assertEquals("1", restored.settings?.get("pref_qs_tile_mode"))
        assertEquals(1, restored.mimicryPresets?.size)
        assertEquals("custom-agent", restored.mimicryPresets?.first()?.userAgent)
    }

    @Test
    fun test_empty_package_serialization() {
        val empty = NearbyPackageDto(
            profiles = emptyList(),
            subscriptions = emptyList(),
            settings = emptyMap(),
            mimicryPresets = emptyList()
        )

        val json = gson.toJson(empty)
        val restored = gson.fromJson(json, NearbyPackageDto::class.java)

        assertTrue(restored.profiles.isNullOrEmpty())
        assertTrue(restored.subscriptions.isNullOrEmpty())
        assertTrue(restored.settings.isNullOrEmpty())
        assertTrue(restored.mimicryPresets.isNullOrEmpty())
    }

    @Test
    fun test_partial_package_keeps_nulls() {
        val json = """{"settings":{"pref_qs_tile_mode":"2"}}"""
        val restored = gson.fromJson(json, NearbyPackageDto::class.java)

        assertNull(restored.profiles)
        assertNull(restored.subscriptions)
        assertNull(restored.mimicryPresets)
        assertNotNull(restored.settings)
        assertEquals("2", restored.settings?.get("pref_qs_tile_mode"))
    }

    @Test
    fun test_generic_list_roundtrip() {
        val packages = listOf(samplePackage(), samplePackage())
        val type = object : TypeToken<List<NearbyPackageDto>>() {}.type

        val json = gson.toJson(packages)
        val restored: List<NearbyPackageDto> = gson.fromJson(json, type)

        assertEquals(2, restored.size)
        assertEquals("node-1", restored.last().profiles?.first()?.remarks)
    }

    @Test
    fun test_package_has_no_rulesets_field() {
        val json = gson.toJson(samplePackage())

        assertTrue(json.contains("profiles"))
        assertTrue(json.contains("subscriptions"))
        assertTrue(json.contains("mimicryPresets"))
        assertFalse(json.contains("rulesets"), "в clean-core нет типа RulesetItem — поле не переносим")
    }
}
