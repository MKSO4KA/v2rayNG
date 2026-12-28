package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * U1-8 (upstream fe332510): certificate pin request must keep SNI, validate the port
 * and fall back to the server hostname as SNI. No network: the dial-address resolver is injected.
 */
class CertificateFingerprintTest {

    private fun hysteria2(
        server: String? = "example.com",
        port: String? = "443",
        sni: String? = null,
    ): ProfileItem = ProfileItem.create(EConfigType.HYSTERIA2).apply {
        this.server = server
        this.serverPort = port
        this.sni = sni
    }

    @Test
    fun hysteria2RequestKeepsSniAndPort() {
        val profile = hysteria2(port = "8443", sni = "sni.example.org")

        val request = CertificateFingerprintManager.buildRequest(profile) { it }

        assertNotNull(request)
        assertEquals("example.com", request!!.address)
        assertEquals(8443, request.port)
        assertEquals("sni.example.org", request.serverName)
        assertEquals(5000L, request.timeoutMs)
    }

    @Test
    fun blankPortUsesDefaultPort() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(port = "")) { it }

        assertNotNull(request)
        assertEquals(AppConfig.DEFAULT_PORT, request!!.port)
    }

    @Test
    fun nullPortUsesDefaultPort() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(port = null)) { it }

        assertNotNull(request)
        assertEquals(AppConfig.DEFAULT_PORT, request!!.port)
    }

    @Test
    fun invalidPortDropsTheRequest() {
        for (port in listOf("not-a-port", "0", "-1", "65536", "70000")) {
            assertNull(
                CertificateFingerprintManager.buildRequest(hysteria2(port = port)) { it },
                "port=$port must not produce a request"
            )
        }
    }

    @Test
    fun blankSniFallsBackToServerHostname() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(sni = "  ")) { it }

        assertEquals("example.com", request?.serverName)
    }

    @Test
    fun ipSniFallsBackToServerHostname() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(sni = "1.1.1.1")) { it }

        assertEquals("example.com", request?.serverName)
    }

    @Test
    fun ipServerWithoutSniHasNoServerName() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(server = "1.1.1.1")) { it }

        assertEquals("1.1.1.1", request?.address)
        assertNull(request?.serverName)
    }

    @Test
    fun sniIsTrimmed() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(sni = "  sni.example.org  ")) { it }

        assertEquals("sni.example.org", request?.serverName)
    }

    @Test
    fun dialAddressIsResolvedThroughInjectedResolver() {
        val request = CertificateFingerprintManager.buildRequest(hysteria2(server = " example.com ")) {
            "203.0.113.10"
        }

        assertEquals("203.0.113.10", request?.address)
        assertEquals("example.com", request?.serverName)
    }

    @Test
    fun nonTlsNonHysteria2ProfileIsNotFetchable() {
        val profile = ProfileItem.create(EConfigType.VMESS).apply {
            server = "example.com"
            serverPort = "443"
        }

        assertNull(CertificateFingerprintManager.buildRequest(profile) { it })
    }

    @Test
    fun tlsProfileIsFetchable() {
        val profile = ProfileItem.create(EConfigType.VLESS).apply {
            server = "example.com"
            serverPort = "443"
            security = AppConfig.TLS
        }

        val request = CertificateFingerprintManager.buildRequest(profile) { it }

        assertNotNull(request)
        assertEquals(443, request!!.port)
    }

    @Test
    fun blankServerDropsTheRequest() {
        assertNull(CertificateFingerprintManager.buildRequest(hysteria2(server = "   ")) { it })
        assertNull(CertificateFingerprintManager.buildRequest(hysteria2(server = null)) { it })
    }
}
