package com.v2ray.ang.fmt

import com.v2ray.ang.AppConfig
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Ported from upstream `37f3b516` (custom outbound JSON format coverage). */
class CustomOutboundFmtTest {

    @Test
    fun parseCustomOutboundJson() {
        val json = """
            {
                "tag": "my-outbound-tag",
                "protocol": "freedom",
                "settings": {}
            }
        """.trimIndent()

        val result = CustomOutboundFmt.parse(json)
        val profile = result.first
        val rawOutbound = result.second

        assertNotNull(profile)
        assertEquals(EConfigType.CUSTOM_OUTBOUND, profile.configType)
        assertEquals("my-outbound-tag", profile.remarks)
        assertTrue(rawOutbound.contains(""""tag": "${AppConfig.TAG_PROXY}""""))
    }

    @Test
    fun parseEmptyOutboundJson() {
        val json = "{}"
        val result = CustomOutboundFmt.parse(json)
        val profile = result.first
        val rawOutbound = result.second

        assertNotNull(profile)
        assertEquals(EConfigType.CUSTOM_OUTBOUND, profile.configType)
        assertNotNull(profile.remarks)
        assertTrue(rawOutbound.contains(""""tag": "${AppConfig.TAG_PROXY}""""))
    }
}
