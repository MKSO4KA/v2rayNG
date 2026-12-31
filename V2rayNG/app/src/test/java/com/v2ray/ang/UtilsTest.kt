package com.v2ray.ang

import com.v2ray.ang.util.Utils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class UtilsTest {

    @Test
    fun test_parseInt() {
        assertEquals(Utils.parseInt("1234"), 1234)
    }

    @Test
    fun test_base64_decode_strips_whitespace_and_newlines() {
        val encoded = Utils.encode("hello world")
        val dirty = encoded.chunked(4).joinToString("\n  ")

        assertEquals("hello world", Utils.decode(dirty))
        assertEquals("hello world", Utils.decode("aGVs bG8g\td29ybGQ="))
    }

    @Test
    fun test_base64_decode_without_padding() {
        assertEquals("hello", Utils.decode("aGVsbG8"))
        assertEquals("hello world", Utils.decode("aGVsbG8gd29ybGQ"))
        assertEquals("hello", Utils.tryDecodeBase64("aGVsbG8"))
    }

    @Test
    fun test_base64_decode_url_safe() {
        val text = "???>"
        val urlSafe = java.util.Base64.getUrlEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

        assertTrue(urlSafe.contains('_') || urlSafe.contains('-'))
        assertEquals(text, Utils.decode(urlSafe))
        assertEquals(text, Utils.decode(urlSafe.trimEnd('=')))
    }

    @Test
    fun test_base64_decode_invalid_input() {
        assertEquals("", Utils.decode(null))
        assertEquals("", Utils.decode(""))
        assertEquals("", Utils.decode("!!!not-base64!!!"))
        assertEquals("", Utils.decode("a"))
        assertNull(Utils.tryDecodeBase64(""))
        assertNull(Utils.tryDecodeBase64("!!!not-base64!!!"))
    }

    @Test
    fun test_decode_urlSafeBatchWithoutPadding() {
        val text = (1..20).joinToString("\n") { i ->
            "trojan://password@192.0.2.$i:443?allowInsecure=1&peer=example.com#$i"
        } + "\n"
        val encoded = kotlin.io.encoding.Base64.UrlSafe
            .withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT)
            .encode(text.encodeToByteArray())
        assertTrue(encoded.contains('-') || encoded.contains('_'))
        assertFalse(encoded.contains('+'))
        assertFalse(encoded.contains('/'))
        assertEquals(text, Utils.decode(encoded))
    }

    @Test
    fun test_decode_standardAlphabet() {
        val text = "aes-256-gcm:s3cret+pass/word"
        val encoded = Utils.encode(text, removePadding = true)
        assertEquals(text, Utils.decode(encoded))
        assertEquals(text, Utils.decode(Utils.encode(text, removePadding = false)))
    }

    @Test
    fun test_decode_withWhitespaceBomAndExtraPadding() {
        val text = "https://9.234456.xyz/abc.html"
        val encoded = "aHR0cHM6Ly85LjIzNDQ1Ni54eXovYWJjLmh0bWw="
        assertEquals(text, Utils.decode(encoded))
        assertEquals(text, Utils.decode("\uFEFF  aHR0cHM6Ly85\r\nLjIzNDQ1Ni54eXovYWJjLmh0bWw=  "))
        assertEquals(text, Utils.decode("${encoded}=="))
    }

    @Test
    fun test_decode_invalidInputReturnsEmpty() {
        assertEquals("", Utils.decode("trojan://password@hyphen-host.example/path"))
        assertEquals("", Utils.decode("abc+def-ghi_jkl/"))
        assertEquals("", Utils.decode(null))
        assertEquals("", Utils.decode(""))
        assertEquals("", Utils.decode("   \r\n  "))
    }

    @Test
    fun test_isIpAddress() {
        assertFalse(Utils.isIpAddress("114.113.112.266"))
        assertFalse(Utils.isIpAddress("666.666.666.666"))
        assertFalse(Utils.isIpAddress("256.0.0.0"))
        assertFalse(Utils.isIpAddress("::ffff:127.0.0.0.1"))
        assertFalse(Utils.isIpAddress("baidu.com"))
        assertFalse(Utils.isIpAddress(""))

        assertTrue(Utils.isIpAddress("127.0.0.1"))
        assertTrue(Utils.isIpAddress("127.0.0.1:80"))
        assertTrue(Utils.isIpAddress("0.0.0.0/0"))
        assertTrue(Utils.isIpAddress("::1"))
        assertTrue(Utils.isIpAddress("[::1]:80"))
        assertTrue(Utils.isIpAddress("2605:2700:0:3::4713:93e3"))
        assertTrue(Utils.isIpAddress("[2605:2700:0:3::4713:93e3]:80"))
        assertTrue(Utils.isIpAddress("::ffff:192.168.173.22"))
        assertTrue(Utils.isIpAddress("[::ffff:192.168.173.22]:80"))
        assertTrue(Utils.isIpAddress("1::"))
        assertTrue(Utils.isIpAddress("::"))
        assertTrue(Utils.isIpAddress("::/0"))
        assertTrue(Utils.isIpAddress("10.24.56.0/24"))
        assertTrue(Utils.isIpAddress("2001:4321::1"))
        assertTrue(Utils.isIpAddress("240e:1234:abcd:12::6666"))
        assertTrue(Utils.isIpAddress("240e:1234:abcd:12::/64"))
    }

    @Test
    fun test_IsIpInCidr() {
        assertTrue(Utils.isIpInCidr("192.168.1.1", "192.168.1.0/24"))
        assertTrue(Utils.isIpInCidr("192.168.1.254", "192.168.1.0/24"))
        assertFalse(Utils.isIpInCidr("192.168.2.1", "192.168.1.0/24"))

        assertTrue(Utils.isIpInCidr("10.0.0.0", "10.0.0.0/8"))
        assertTrue(Utils.isIpInCidr("10.255.255.255", "10.0.0.0/8"))
        assertFalse(Utils.isIpInCidr("11.0.0.0", "10.0.0.0/8"))

        assertFalse(Utils.isIpInCidr("invalid-ip", "192.168.1.0/24"))
        assertFalse(Utils.isIpInCidr("192.168.1.1", "invalid-cidr"))
    }

}
