package com.v2ray.ang.smartpool.log

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T8-6 (отчёт 58 §3(д), §7): дешёвый скраббер секретов — по тесту на каждое из пяти правил.
 */
class SmartPoolLogRingRedactTest {

    @Test
    fun testUserInfoInUrlIsRedacted() {
        assertEquals(
            "socks5://<redacted>@10.0.0.1:1080",
            SmartPoolLogRing.redact("socks5://alice:secret@10.0.0.1:1080")
        )
        assertEquals(
            "connect vless://<redacted>@host:443 done",
            SmartPoolLogRing.redact("connect vless://user:pwd@host:443 done")
        )
    }

    @Test
    fun testKeyValueSecretsAreRedacted() {
        assertEquals(
            "token=<redacted> uuid=<redacted>",
            SmartPoolLogRing.redact("token=abc123 uuid=550e8400-e29b")
        )
        assertEquals("PASSWORD=<redacted>", SmartPoolLogRing.redact("PASSWORD=hunter2"))
        assertEquals("x key=<redacted> y", SmartPoolLogRing.redact("x key=deadbeef y"))
        assertEquals("secret=<redacted>;", SmartPoolLogRing.redact("secret=s3cr3t;"))
        assertEquals("auth=<redacted>", SmartPoolLogRing.redact("auth=Basic%%%"))
        assertEquals("authorization=<redacted>", SmartPoolLogRing.redact("authorization=zzz"))
    }

    @Test
    fun testBearerTokenIsRedacted() {
        assertEquals("Authorization: Bearer <redacted>", SmartPoolLogRing.redact("Authorization: Bearer abc.def-123"))
        assertEquals("sent Bearer <redacted> end", SmartPoolLogRing.redact("sent bearer xyz end"))
    }

    @Test
    fun testLongBase64LikePathSegmentIsRedacted() {
        assertEquals(
            "GET /<redacted> done",
            SmartPoolLogRing.redact("GET /ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 done")
        )
        // короткий сегмент (меньше 24 символов) не трогаем
        assertEquals("GET /short12 done", SmartPoolLogRing.redact("GET /short12 done"))
    }

    @Test
    fun testSubscriptionUrlIsReplacedWithPlaceholder() {
        assertEquals("see <url> now", SmartPoolLogRing.redact("see https://example.com/sub?token=1 now"))
        assertEquals("<url>", SmartPoolLogRing.redact("http://10.0.0.1:8080/path"))
        assertFalse(SmartPoolLogRing.redact("url https://example.com/x").contains("example.com"))
    }

    @Test
    fun testPlainTextIsNotChanged() {
        val plain = "SmartPool: leader node-3 latencyMs=120 failCount=0"
        assertEquals(plain, SmartPoolLogRing.redact(plain))
        val plain2 = "WARN SmartPool[4123] StatusServer socket error | exc=java.net.SocketException: closed"
        assertEquals(plain2, SmartPoolLogRing.redact(plain2))
        assertEquals("", SmartPoolLogRing.redact(""))
    }

    @Test
    fun testWholeSubscriptionLineLeavesNoSecrets() {
        val line = "fetch https://sub.example.com/link/ABCDEFGHIJKLMNOPQRSTUVWXYZ012345?token=abcdef uuid=11111111"
        val scrubbed = SmartPoolLogRing.redact(line)
        assertFalse(scrubbed.contains("sub.example.com"), scrubbed)
        assertFalse(scrubbed.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), scrubbed)
        assertFalse(scrubbed.contains("abcdef"), scrubbed)
        assertTrue(scrubbed.contains("<url>"), scrubbed)
        assertTrue(scrubbed.contains("uuid=<redacted>"), scrubbed)
    }
}
