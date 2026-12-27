package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.JsonUtil
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionMimicryTest {

    @Test
    fun testHappDefaultPresetValues() {
        val happ = MimicryProfile.HAPP_DEFAULT
        assertEquals("v2raytun/android", happ.userAgent)
        assertEquals("POCO 24069PC21G", happ.model)
        assertEquals("D663268B1803E487", happ.hwid)
        assertEquals("Android", happ.os)
        assertEquals("Android 16", happ.osVer)
        assertEquals("5.25.82", happ.appVer)
        assertEquals("gzip", happ.encoding)
        assertEquals("", happ.locale)
        assertEquals("", happ.lang)
    }

    @Test
    fun testApplyMimicryProfileOnlyAddsNonBlankHeaders() {
        val happ = MimicryProfile.HAPP_DEFAULT
        val req = Request.Builder()
            .url("https://example.com/sub")
            .let { SmartSubFetcher.applyMimicryProfile(it, happ) }
            .build()

        assertEquals("v2raytun/android", req.header("User-Agent"))
        assertEquals("POCO 24069PC21G", req.header("X-Device-Model"))
        assertEquals("D663268B1803E487", req.header("X-HWID"))
        assertEquals("Android", req.header("X-Device-OS"))
        assertEquals("Android 16", req.header("X-Ver-OS"))
        assertEquals("5.25.82", req.header("X-App-Version"))
        assertEquals("gzip", req.header("Accept-Encoding"))
        assertNull(req.header("X-Device-Locale"))
        assertNull(req.header("Accept-Language"))
    }

    @Test
    fun testSubscriptionItemMimicryProfileConversion() {
        val sub = SubscriptionItem(remarks = "Target")
        sub.applyMimicryProfile(MimicryProfile.HAPP_DEFAULT)
        val profile = sub.toMimicryProfile()
        assertEquals(MimicryProfile.HAPP_DEFAULT.model, profile.model)
        assertEquals(MimicryProfile.HAPP_DEFAULT.hwid, profile.hwid)
    }

    @Test
    fun testMimicryPresetsRoundTrip() {
        val presets = listOf(
            MimicryProfile.HAPP_DEFAULT.copy(name = "Happ"),
            MimicryProfile(
                userAgent = "ua/1.0",
                model = "Pixel 9",
                hwid = "ABC123",
                os = "Android",
                osVer = "Android 15",
                appVer = "1.2.3",
                encoding = "gzip",
                locale = "ru-RU",
                lang = "ru",
                name = "Custom"
            )
        )

        val json = MmkvManager.encodeMimicryPresetsJson(presets)
        val restored = MmkvManager.decodeMimicryPresetsJson(json)

        assertEquals(2, restored.size)
        assertEquals("Happ", restored[0].name)
        assertEquals(MimicryProfile.HAPP_DEFAULT.userAgent, restored[0].userAgent)
        assertEquals("Custom", restored[1].name)
        assertEquals("Pixel 9", restored[1].model)
        assertEquals(presets, restored.toList())
    }

    @Test
    fun testMimicryPresetsEmptyAndBlankJson() {
        assertTrue(MmkvManager.decodeMimicryPresetsJson(null).isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("   ").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("[]").isEmpty())
        assertEquals("[]", MmkvManager.encodeMimicryPresetsJson(emptyList()))
    }

    @Test
    fun testMimicryPresetsBrokenJsonIsSafe() {
        assertTrue(MmkvManager.decodeMimicryPresetsJson("not json").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("[{").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("{\"name\":\"single\"}").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("[null]").isEmpty())
        assertTrue(MmkvManager.decodeMimicryPresetsJson("[\"text\"]").isEmpty())
    }

    @Test
    fun testMimicryPresetsNormalizesMasterLegacyShape() {
        val legacy = """[{"name":"Legacy","userAgent":"v2raytun/android","model":"POCO","hwid":null,"os":null,"osVer":null,"appVer":null,"encoding":null,"locale":null,"lang":null}]"""

        val restored = MmkvManager.decodeMimicryPresetsJson(legacy)

        assertEquals(1, restored.size)
        val preset = restored[0]
        assertEquals("Legacy", preset.name)
        assertEquals("v2raytun/android", preset.userAgent)
        assertEquals("POCO", preset.model)
        assertEquals("", preset.hwid)
        assertEquals("Android", preset.os)
        assertEquals("", preset.osVer)
        assertEquals("", preset.appVer)
        assertEquals("gzip", preset.encoding)
        assertEquals("", preset.locale)
        assertEquals("", preset.lang)
    }

    @Test
    fun testMimicryPresetsDecodeDropsUnnamedAndDuplicates() {
        val json = """[{"name":"","userAgent":"a"},{"name":"Dup","userAgent":"first"},{"name":"dup","userAgent":"second"}]"""

        val restored = MmkvManager.decodeMimicryPresetsJson(json)

        assertEquals(1, restored.size)
        assertEquals("Dup", restored[0].name)
        assertEquals("first", restored[0].userAgent)
    }

    @Test
    fun testMimicryPresetsUpsertAndRemove() {
        var presets: List<MimicryProfile> = emptyList()
        presets = MimicryPresets.upsert(presets, MimicryProfile(name = "  First ", userAgent = "ua-1"))
        assertEquals(listOf("First"), presets.map { it.name })

        presets = MimicryPresets.upsert(presets, MimicryProfile(name = "first", userAgent = "ua-2"))
        assertEquals(1, presets.size)
        assertEquals("first", presets[0].name)
        assertEquals("ua-2", presets[0].userAgent)

        presets = MimicryPresets.upsert(presets, MimicryProfile(name = "   ", userAgent = "ua-3"))
        assertEquals(1, presets.size)

        presets = MimicryPresets.upsert(presets, MimicryProfile(name = "Second", userAgent = "ua-4"))
        assertEquals(listOf("first", "Second"), presets.map { it.name })

        val removed = MimicryPresets.remove(presets, "FIRST")
        assertEquals(listOf("Second"), removed.map { it.name })
        assertFalse(removed.any { it.name == "first" })
        assertEquals(2, MimicryPresets.remove(presets, "  ").size)
    }

    @Test
    fun testMimicryPresetsLabelFallsBackToUserAgent() {
        assertEquals("Happ", MimicryPresets.label(MimicryProfile(name = "Happ", userAgent = "ua")))
        assertEquals("ua", MimicryPresets.label(MimicryProfile(userAgent = "ua", model = "m")))
        assertEquals("m", MimicryPresets.label(MimicryProfile(userAgent = " ", model = "m")))
    }
}
