package com.v2ray.ang.fmt

import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.net.URI
import java.util.Base64

/**
 * U1-9 (upstream 4c76cc53): share-link query pairs must be split on the first '=' only,
 * and pairs without '=' must be skipped instead of throwing.
 *
 * T12-8 (upstream ecfc3891 + b6f19bbc): a `v2rayn://` entry this app cannot represent is skipped
 * on its own instead of dropping the whole batch, entries without IndexId are all kept, and the
 * imported profile belongs to the subscription that imported it.
 */
class V2rayNFmtTest {

    @Test
    fun queryValueKeepsUnencodedEqualsSigns() {
        val params = V2rayNFmt.getQueryParam(
            URI("vless://id@example.com:443?type=ws&path=/ws?ed=2048&ech=AEX+/AEE==&security=tls")
        )

        assertEquals("/ws?ed=2048", params["path"])
        assertEquals("AEX+/AEE==", params["ech"])
        assertEquals("tls", params["security"])
    }

    @Test
    fun pairsWithoutValueAreSkipped() {
        val params = V2rayNFmt.getQueryParam(URI("vless://id@example.com:443?security=tls&&flag&type=ws&"))

        assertEquals(mapOf("security" to "tls", "type" to "ws"), params)
        assertFalse(params.containsKey("flag"))
    }

    @Test
    fun vlessLinkWithTrailingAmpersandIsParsed() {
        val profile = VlessFmt.parse("vless://id@example.com:443?security=tls&type=ws&path=%2Fws&#name")

        assertNotNull(profile)
        assertEquals("tls", profile!!.security)
        assertEquals("ws", profile.network)
        assertEquals("/ws", profile.path)
        assertEquals("name", profile.remarks)
    }

    /** Builds a line in the format v2rayN exports: base64url JSON without padding. */
    private fun shareLine(json: String): String =
        "v2rayn://item/" + Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

    private fun node(type: Int, remarks: String, indexId: String? = null): String {
        val id = indexId?.let { "\"IndexId\":\"$it\"," }.orEmpty()
        return shareLine(
            """{$id"ConfigType":$type,"ConfigVersion":4,"Remarks":"$remarks",""" +
                """"Address":"example.com","Port":443,"Password":"secret"}"""
        )
    }

    @Test
    fun unsupportedConfigTypeSkipsOnlyThatEntry() {
        val profiles = V2rayNFmt.parse(
            listOf(
                node(7, "hy2"),
                node(8, "tuic"),
                node(11, "anytls"),
                node(13, "custom"),
                node(6, "trojan"),
            ),
            "sub",
        )

        assertEquals(listOf("hy2", "trojan"), profiles.map { it.remarks })
        assertEquals(listOf(EConfigType.HYSTERIA2, EConfigType.TROJAN), profiles.map { it.configType })
    }

    @Test
    fun entriesWithoutIndexIdAreAllKept() {
        val profiles = V2rayNFmt.parse(
            listOf(node(5, "vless"), node(6, "trojan"), node(7, "hy2")),
            "sub",
        )

        assertEquals(listOf("vless", "trojan", "hy2"), profiles.map { it.remarks })
    }

    @Test
    fun duplicateIndexIdKeepsFirstEntry() {
        val profiles = V2rayNFmt.parse(
            listOf(node(5, "first", "same"), node(6, "second", "same")),
            "sub",
        )

        assertEquals(listOf("first"), profiles.map { it.remarks })
    }

    @Test
    fun importedProfilesBelongToTheImportingSubscription() {
        val profiles = V2rayNFmt.parse(listOf(node(6, "trojan")), "sub-42")

        assertEquals("sub-42", profiles.single().subscriptionId)
    }
}
