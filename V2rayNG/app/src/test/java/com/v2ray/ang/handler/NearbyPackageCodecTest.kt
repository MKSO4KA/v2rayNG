package com.v2ray.ang.handler

import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.MimicryProfile
import com.v2ray.ang.util.GzipUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NearbyPackageCodecTest {

    private fun profile(
        remarks: String = "node-1",
        server: String = "node1.example.com",
        type: EConfigType = EConfigType.VLESS
    ): ProfileItem = ProfileItem(
        configType = type,
        remarks = remarks,
        server = server,
        serverPort = "443",
        password = "secret-value",
        sni = "node1.example.com"
    )

    private fun subscription(guid: String = "sub-guid-1"): SubscriptionCache = SubscriptionCache(
        guid = guid,
        subscription = SubscriptionItem(remarks = "sub-1", url = "https://example.com/sub")
    )

    private fun packageWithEverything(): NearbyPackageDto = NearbyPackageDto(
        profiles = listOf(
            profile(),
            profile(remarks = "node-2", server = "node2.example.com", type = EConfigType.VMESS)
        ),
        subscriptions = listOf(subscription()),
        settings = mapOf("pref_qs_tile_mode" to "1", "pref_language" to "ru"),
        mimicryPresets = listOf(MimicryProfile.HAPP_DEFAULT.copy(name = "Happ", userAgent = "custom-agent"))
    )

    private fun payload(json: String): ByteArray = GzipUtil.compress(json.toByteArray(Charsets.UTF_8))

    @Test
    fun test_encode_decode_roundtrip() {
        val original = packageWithEverything()

        val decoded = NearbyPackageCodec.decode(NearbyPackageCodec.encode(original))

        assertNotNull(decoded)
        assertEquals(0, decoded!!.droppedProfiles)
        val dto = decoded.dto
        assertEquals(2, dto.profiles?.size)
        assertEquals("node-1", dto.profiles?.first()?.remarks)
        assertEquals("secret-value", dto.profiles?.first()?.password)
        assertEquals(EConfigType.VMESS, dto.profiles?.last()?.configType)
        assertEquals("sub-guid-1", dto.subscriptions?.first()?.guid)
        assertEquals("https://example.com/sub", dto.subscriptions?.first()?.subscription?.url)
        assertEquals("1", dto.settings?.get("pref_qs_tile_mode"))
        assertEquals("custom-agent", dto.mimicryPresets?.first()?.userAgent)
    }

    @Test
    fun test_encode_output_is_gzip_of_json() {
        val bytes = NearbyPackageCodec.encode(packageWithEverything())

        assertNotNull(bytes)
        val json = String(GzipUtil.decompress(bytes!!), Charsets.UTF_8)
        assertTrue(json.startsWith("{"))
        assertTrue(json.contains("\"profiles\""))
        assertTrue(json.contains("\"node1.example.com\""))
    }

    @Test
    fun test_roundtrip_keeps_typed_and_non_latin_values() {
        val node = ProfileItem(
            configType = EConfigType.VLESS,
            remarks = "узел — Франкфурт",
            server = "node1.example.com",
            serverPort = "443",
            insecure = true,
            kcpMtu = 1400,
            smartPoolTolerance = 25.5
        )

        val decoded = NearbyPackageCodec.decodeJson(
            NearbyPackageCodec.encodeJson(
                NearbyPackageDto(listOf(node), null, null, null)
            )
        )

        val restored = decoded?.dto?.profiles?.first()
        assertEquals("узел — Франкфурт", restored?.remarks)
        assertEquals(true, restored?.insecure)
        assertEquals(1400, restored?.kcpMtu)
        assertEquals(25.5, restored?.smartPoolTolerance)
    }

    @Test
    fun test_empty_package_roundtrip() {
        val empty = NearbyPackageDto(emptyList(), emptyList(), emptyMap(), emptyList())

        val decoded = NearbyPackageCodec.decode(NearbyPackageCodec.encode(empty))

        assertNotNull(decoded)
        assertTrue(decoded!!.dto.profiles.isNullOrEmpty())
        assertTrue(decoded.dto.subscriptions.isNullOrEmpty())
        assertTrue(decoded.dto.settings.isNullOrEmpty())
        assertTrue(decoded.dto.mimicryPresets.isNullOrEmpty())
    }

    @Test
    fun test_package_with_null_sections_roundtrip() {
        val empty = NearbyPackageDto(null, null, null, null)

        val decoded = NearbyPackageCodec.decode(NearbyPackageCodec.encode(empty))

        assertNotNull(decoded)
        assertNull(decoded!!.dto.profiles)
        assertNull(decoded.dto.subscriptions)
        assertNull(decoded.dto.settings)
        assertNull(decoded.dto.mimicryPresets)
    }

    @Test
    fun test_decode_rejects_missing_and_empty_payload() {
        assertNull(NearbyPackageCodec.decode(null))
        assertNull(NearbyPackageCodec.decode(ByteArray(0)))
    }

    @Test
    fun test_decode_rejects_plain_text_payload() {
        assertNull(NearbyPackageCodec.decode("not a gzip payload".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun test_decode_rejects_truncated_payload() {
        val bytes = NearbyPackageCodec.encode(packageWithEverything())!!

        assertNull(NearbyPackageCodec.decode(bytes.copyOf(bytes.size / 2)))
    }

    @Test
    fun test_decode_rejects_gzip_of_invalid_json() {
        assertNull(NearbyPackageCodec.decode(payload("{\"profiles\": [")))
    }

    @Test
    fun test_decode_rejects_json_that_is_not_an_object() {
        assertNull(NearbyPackageCodec.decode(payload("[1, 2, 3]")))
        assertNull(NearbyPackageCodec.decode(payload("\"text\"")))
    }

    @Test
    fun test_decode_json_rejects_blank_input() {
        assertNull(NearbyPackageCodec.decodeJson(null))
        assertNull(NearbyPackageCodec.decodeJson(""))
        assertNull(NearbyPackageCodec.decodeJson("   "))
    }

    @Test
    fun test_decode_json_ignores_a_legacy_rulesets_section() {
        val legacy = """
        {
          "profiles": [],
          "subscriptions": [],
          "rulesets": [{"remarks": "legacy", "url": "https://example.com/ruleset"}],
          "settings": {"pref_language": "ru"},
          "mimicryPresets": []
        }
        """.trimIndent()

        val decoded = NearbyPackageCodec.decodeJson(legacy)

        assertNotNull(decoded)
        assertEquals(0, decoded!!.droppedProfiles)
        assertEquals("ru", decoded.dto.settings?.get("pref_language"))
        assertTrue(decoded.dto.profiles.isNullOrEmpty())
    }

    @Test
    fun test_decode_drops_a_profile_with_an_unknown_config_type() {
        val json = """
        {
          "profiles": [
            {"configType": "VLESS", "remarks": "known", "server": "known.example.com", "serverPort": "443"},
            {"configType": "TUIC", "remarks": "unknown", "server": "unknown.example.com", "serverPort": "443"},
            {"configType": "SMART_POOL", "remarks": "pool", "server": "", "serverPort": ""}
          ]
        }
        """.trimIndent()

        val decoded = NearbyPackageCodec.decode(payload(json))

        assertNotNull(decoded)
        assertEquals(1, decoded!!.droppedProfiles)
        assertEquals(2, decoded.dto.profiles?.size)
        assertEquals(listOf("known", "pool"), decoded.dto.profiles?.map { it.remarks })
        assertEquals(listOf(EConfigType.VLESS, EConfigType.SMART_POOL), decoded.dto.profiles?.map { it.configType })
    }

    @Test
    fun test_decode_drops_a_profile_without_a_usable_config_type() {
        val json = """
        {
          "profiles": [
            {"remarks": "no type"},
            {"configType": 5, "remarks": "numeric type"},
            {"configType": null, "remarks": "null type"},
            "not an object",
            {"configType": "TROJAN", "remarks": "kept", "server": "trojan.example.com", "serverPort": "443"}
          ]
        }
        """.trimIndent()

        val decoded = NearbyPackageCodec.decode(payload(json))

        assertNotNull(decoded)
        assertEquals(4, decoded!!.droppedProfiles)
        assertEquals(listOf("kept"), decoded.dto.profiles?.map { it.remarks })
    }

    @Test
    fun test_decode_accepts_a_config_type_in_another_case_and_rewrites_it() {
        val json = """
        {"profiles": [{"configType": "vless", "remarks": "lower", "server": "lower.example.com", "serverPort": "443"}]}
        """.trimIndent()

        val decoded = NearbyPackageCodec.decode(payload(json))

        assertNotNull(decoded)
        assertEquals(0, decoded!!.droppedProfiles)
        assertEquals(EConfigType.VLESS, decoded.dto.profiles?.first()?.configType)
    }

    @Test
    fun test_decode_keeps_an_empty_profile_list_when_every_entry_is_dropped() {
        val json = """
        {"profiles": [{"configType": "TUIC"}], "settings": {"pref_language": "en"}}
        """.trimIndent()

        val decoded = NearbyPackageCodec.decode(payload(json))

        assertNotNull(decoded)
        assertEquals(1, decoded!!.droppedProfiles)
        assertTrue(decoded.dto.profiles.isNullOrEmpty())
        assertEquals("en", decoded.dto.settings?.get("pref_language"))
    }

    @Test
    fun test_decode_keeps_a_package_without_a_profiles_section() {
        val decoded = NearbyPackageCodec.decode(payload("""{"settings": {"pref_language": "ru"}}"""))

        assertNotNull(decoded)
        assertEquals(0, decoded!!.droppedProfiles)
        assertNull(decoded.dto.profiles)
        assertEquals("ru", decoded.dto.settings?.get("pref_language"))
    }
}
