package com.v2ray.ang.util

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class GzipUtilTest {

    @Test
    fun test_compress_decompress_roundtrip() {
        val original = """{"profiles":[{"remarks":"node-1","server":"example.com"}],"settings":{"a":"b"}}"""
            .toByteArray(Charsets.UTF_8)

        val compressed = GzipUtil.compress(original)
        val restored = GzipUtil.decompress(compressed)

        assertArrayEquals(original, restored)
        assertEquals(String(original, Charsets.UTF_8), String(restored, Charsets.UTF_8))
    }

    @Test
    fun test_compress_shrinks_repetitive_payload() {
        val original = """{"profiles":[{"remarks":"node-1","server":"example.com"}]}"""
            .repeat(20)
            .toByteArray(Charsets.UTF_8)

        val compressed = GzipUtil.compress(original)
        val restored = GzipUtil.decompress(compressed)

        assertTrue(compressed.size < original.size, "gzip должен сжимать повторяющийся JSON")
        assertArrayEquals(original, restored)
    }

    @Test
    fun test_compress_empty_array() {
        val compressed = GzipUtil.compress(ByteArray(0))

        assertNotNull(compressed)
        assertTrue(compressed.isNotEmpty(), "заголовок gzip остаётся даже для пустого входа")
        assertArrayEquals(ByteArray(0), GzipUtil.decompress(compressed))
    }

    @Test
    fun test_roundtrip_utf8_text() {
        val original = "Пакет Nearby: сервер, подписка, пресет мимикрии".toByteArray(Charsets.UTF_8)

        val restored = GzipUtil.decompress(GzipUtil.compress(original))

        assertEquals("Пакет Nearby: сервер, подписка, пресет мимикрии", String(restored, Charsets.UTF_8))
    }

    @Test
    fun test_decompress_invalid_data_throws() {
        val garbage = ByteArray(16) { 0x7F }

        assertThrows(IOException::class.java) { GzipUtil.decompress(garbage) }
    }
}
