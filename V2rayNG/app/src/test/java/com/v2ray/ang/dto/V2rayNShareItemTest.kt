package com.v2ray.ang.dto

import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T12-4: v2rayN share links carry mux in `MuxExtraObj.Xray` (upstream `679d634b`).
 */
class V2rayNShareItemTest {

    private fun parse(json: String) =
        requireNotNull(JsonUtil.fromJson(json, V2rayNShareItem::class.java)?.toProfileItem())

    @Test
    fun muxExtraUsesRenamedXrayPoolFields() {
        val profile = parse(
            """{"ConfigType":5,"ConfigVersion":4,"Remarks":"vless","Address":"example.com",""" +
                """"Port":443,"Password":"uuid","MuxExtraObj":{"Xray":{"Enabled":true,""" +
                """"MaxInnerConns":16,"XudpMaxInnerConns":32,"XudpProxyUDP443":"allow",""" +
                """"MaxReuseTimes":64,"XudpMaxReuseTimes":128}}}"""
        )

        assertTrue(profile.muxEnabled == true)
        assertEquals(16, profile.muxMaxInnerConns)
        assertEquals(32, profile.muxXudpMaxInnerConns)
        assertEquals("allow", profile.muxXudpProxyUDP443)
        assertEquals(64, profile.muxMaxReuseTimes)
        assertEquals(128, profile.muxXudpMaxReuseTimes)
    }

    @Test
    fun shareItemWithoutMuxLeavesMuxFieldsUnset() {
        val profile = parse(
            """{"ConfigType":1,"ConfigVersion":4,"Remarks":"vmess","Address":"example.com",""" +
                """"Port":443,"Password":"uuid"}"""
        )

        assertNull(profile.muxEnabled)
        assertNull(profile.muxMaxInnerConns)
        assertNull(profile.muxXudpMaxInnerConns)
        assertNull(profile.muxXudpProxyUDP443)
        assertNull(profile.muxMaxReuseTimes)
        assertNull(profile.muxXudpMaxReuseTimes)
    }
}
