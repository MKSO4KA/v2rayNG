package com.v2ray.ang.core

import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.dto.entities.ProfileItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A WireGuard profile without a remote DNS must still produce a list of separate addresses:
 * the default `WIREGUARD_LOCAL_REMOTE_DNS` is one comma-separated string, and handing it to the
 * core as a single element makes it panic on start (ParseAddr).
 */
class CoreOutboundWireguardEmptyDnsTest {

    private fun wireguardProfile(remoteDNS: String?): ProfileItem =
        ProfileItem.create(EConfigType.WIREGUARD).apply {
            remarks = "wg"
            server = "192.0.2.10"
            serverPort = "51820"
            publicKey = "public-key"
            secretKey = "secret-key"
            remoteDNS?.let { this.remoteDNS = it }
        }

    private fun build(remoteDNS: String?) =
        CoreOutboundProtocolBuilder.toOutboundWireguard(wireguardProfile(remoteDNS))

    private val defaultIpv4Dns = listOf("1.1.1.1", "1.0.0.1")

    @Test
    fun nullRemoteDnsFallsBackToSeparateDefaultAddresses() {
        val settings = build(null)?.settings
        assertNotNull(settings)
        assertEquals(defaultIpv4Dns, settings?.remoteDNS)
    }

    @Test
    fun blankRemoteDnsFallsBackToSeparateDefaultAddresses() {
        assertEquals(defaultIpv4Dns, build(" , ,")?.settings?.remoteDNS)
        assertEquals(defaultIpv4Dns, build("")?.settings?.remoteDNS)
    }

    @Test
    fun everyDefaultDnsEntryHoldsASingleAddress() {
        val remotes = build(null)?.settings?.remoteDNS.orEmpty()
        assertTrue(remotes.isNotEmpty())
        assertTrue(remotes.none { it.contains(",") }, "expected one address per entry, got $remotes")
    }

    @Test
    fun explicitRemoteDnsIsTrimmedAndSplit() {
        assertEquals(
            listOf("9.9.9.9", "8.8.8.8"),
            build(" 9.9.9.9 , 8.8.8.8 ")?.settings?.remoteDNS
        )
    }

    @Test
    fun ipv6OnlyRemoteDnsFallsBackToDefaultIpv4Entries() {
        assertEquals(
            defaultIpv4Dns,
            build("2606:4700:4700::1111")?.settings?.remoteDNS
        )
    }

    @Test
    fun localRemoteDnsIsKeptAsIs() {
        assertEquals(listOf("local"), build("local")?.settings?.remoteDNS)
    }
}
