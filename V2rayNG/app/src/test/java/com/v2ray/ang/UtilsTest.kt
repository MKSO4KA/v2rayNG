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
