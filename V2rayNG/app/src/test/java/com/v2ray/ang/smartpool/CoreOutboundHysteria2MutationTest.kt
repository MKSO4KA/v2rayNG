package com.v2ray.ang.smartpool

import com.v2ray.ang.core.CoreOutboundProtocolBuilder
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * T5-4 (Q4): `toOutboundHysteria2` раньше писал `network = "hysteria"` и `alpn = "h3"` прямо
 * в `ProfileItem` — объект живёт в `SmartNodeState.profile` и в кэше профилей.
 *
 * Решение оркестратора: чинить минимально — работать с локальной копией значений, сам outbound
 * JSON не меняется (hy2 всегда `hysteria` + `h3`), `ProfileItem` остаётся нетронутым.
 */
class CoreOutboundHysteria2MutationTest {

    private fun hy2Profile(alpn: String? = null): ProfileItem =
        ProfileItem.create(EConfigType.HYSTERIA2).apply {
            remarks = "NL hy2"
            server = "198.51.100.31"
            serverPort = "8443"
            password = "hy2-secret"
            security = "tls"
            this.alpn = alpn
        }

    @Test
    fun testOutboundTextIsHysteriaWithH3Alpn() {
        val bean = CoreOutboundProtocolBuilder.toOutboundHysteria2(hy2Profile())
        assertNotNull(bean)
        assertEquals("hysteria", bean?.streamSettings?.network)
        assertEquals(listOf("h3"), bean?.streamSettings?.tlsSettings?.alpn)
        assertEquals(2, bean?.streamSettings?.hysteriaSettings?.version)
        assertEquals("hy2-secret", bean?.streamSettings?.hysteriaSettings?.auth)
        assertEquals(8443, bean?.settings?.port)
        assertEquals("198.51.100.31", bean?.settings?.address?.toString())
    }

    @Test
    fun testProfileItemIsNotMutatedByConversion() {
        val profile = hy2Profile()
        assertNull(profile.network)
        assertNull(profile.alpn)

        CoreOutboundProtocolBuilder.toOutboundHysteria2(profile)

        assertNull(profile.network, "network больше не пишется в ProfileItem")
        assertNull(profile.alpn, "alpn больше не пишется в ProfileItem")
    }

    @Test
    fun testDeclaredAlpnIsNotOverwrittenInProfile() {
        val profile = hy2Profile(alpn = "h3,h2")
        CoreOutboundProtocolBuilder.toOutboundHysteria2(profile)

        assertEquals("h3,h2", profile.alpn, "объявленный в ссылке alpn сохраняется в профиле")
        // Outbound-JSON при этом прежний: hy2 уходит с h3 (поведение конвертера T5 не меняет)
        val bean = CoreOutboundProtocolBuilder.toOutboundHysteria2(profile)
        assertEquals(listOf("h3"), bean?.streamSettings?.tlsSettings?.alpn)
    }

    @Test
    fun testParsedHysteriaNetworkSurvivesConversion() {
        val parsed = com.v2ray.ang.fmt.Hysteria2Fmt.parse(
            "hysteria2://hy2-secret@hy.example.com:8443?sni=hy.example.com&alpn=h3,h2#NL-1"
        )
        assertEquals("hysteria", parsed.network)
        assertEquals("h3,h2", parsed.alpn)

        CoreOutboundProtocolBuilder.toOutboundHysteria2(parsed)

        assertEquals("hysteria", parsed.network)
        assertEquals("h3,h2", parsed.alpn)
    }
}
