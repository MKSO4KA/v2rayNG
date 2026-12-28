package com.v2ray.ang.smartpool

import com.v2ray.ang.core.CoreOutboundTlsBuilder
import com.v2ray.ang.dto.StreamSettingsBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * T5-4: подозреваемый из отчёта 47 §3.4-1 — `allowInsecure` жёстко `false`
 * (`CoreOutboundTlsBuilder.populateTlsSettings`, сознательный HotFix).
 *
 * Решение оркестратора Q3: в T5 не трогаем. Тест фиксирует текущее поведение: нода с
 * `insecure=1` получит `allowInsecure=false` (и упадёт на самоподписанном сертификате), а
 * `pcs`/`pinnedCA256` проходит отдельным полем и не страдает.
 */
class CoreOutboundAllowInsecureTest {

    private fun profile(insecure: Boolean?, security: String, pinned: String? = null): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "tls-node"
            server = "198.51.100.21"
            serverPort = "443"
            password = "11111111-2222-3333-4444-555555555555"
            this.security = security
            this.insecure = insecure
            sni = "node.example.com"
            this.pinnedCA256 = pinned
        }

    @Test
    fun testInsecureNodeGetsAllowInsecureFalseBecauseOfHotFix() {
        val stream = StreamSettingsBean()
        CoreOutboundTlsBuilder.populateTlsSettings(stream, profile(insecure = true, security = "tls"), null)

        val tls = stream.tlsSettings
        assertNotNull(tls)
        assertFalse(tls!!.allowInsecure, "HotFix: allowInsecure всегда false")
        assertNull(stream.realitySettings)
        assertEquals("node.example.com", tls.serverName)
        assertEquals("tls", stream.security)
    }

    @Test
    fun testPinnedCertIsStillPassedThrough() {
        val stream = StreamSettingsBean()
        CoreOutboundTlsBuilder.populateTlsSettings(
            stream, profile(insecure = true, security = "tls", pinned = "sha256/abcd"), null
        )

        val tls = stream.tlsSettings
        assertNotNull(tls)
        assertFalse(tls!!.allowInsecure, "HotFix не трогает pcs: сертификат проверяется пином")
        assertEquals("sha256/abcd", tls.pinnedPeerCertSha256)
    }

    @Test
    fun testRealityNodeAlsoHasAllowInsecureFalse() {
        val stream = StreamSettingsBean()
        CoreOutboundTlsBuilder.populateTlsSettings(stream, profile(insecure = true, security = "reality"), null)

        val reality = stream.realitySettings
        assertNotNull(reality)
        assertFalse(reality!!.allowInsecure)
        assertNull(stream.tlsSettings)
        assertEquals("reality", stream.security)
    }
}
