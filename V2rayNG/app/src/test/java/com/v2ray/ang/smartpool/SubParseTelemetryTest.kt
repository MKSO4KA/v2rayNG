package com.v2ray.ang.smartpool

import com.v2ray.ang.handler.AngConfigBatchImporter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

/**
 * D1 (отчёт 37): телеметрия парсера на штатном пути обновления подписки.
 * Строка `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` — только счётчики, без адресов/UUID.
 */
class SubParseTelemetryTest {

    private fun captureStdout(block: () -> Unit): String {
        val original = System.out
        val buffer = ByteArrayOutputStream()
        System.setOut(PrintStream(buffer, true, "UTF-8"))
        try {
            block()
        } finally {
            System.setOut(original)
        }
        return buffer.toString("UTF-8")
    }

    /** `LogUtil.w` с исключением пишет в stderr — для проверки предупреждений ловим оба потока. */
    private fun captureOutput(block: () -> Unit): String {
        val originalOut = System.out
        val originalErr = System.err
        val buffer = ByteArrayOutputStream()
        val stream = PrintStream(buffer, true, "UTF-8")
        System.setOut(stream)
        System.setErr(stream)
        try {
            block()
        } finally {
            System.setOut(originalOut)
            System.setErr(originalErr)
        }
        return buffer.toString("UTF-8")
    }

    @Test
    fun testSchemeOfRecognisesSupportedSchemesOnly() {
        assertEquals("vless", SubParseTelemetry.schemeOf("vless://uuid@example.com:443#a"))
        assertEquals("vless", SubParseTelemetry.schemeOf("  VLESS://uuid@example.com:443"))
        assertEquals("vmess", SubParseTelemetry.schemeOf("vmess://abc"))
        assertEquals("trojan", SubParseTelemetry.schemeOf("trojan://pwd@example.com:443"))
        assertEquals("ss", SubParseTelemetry.schemeOf("ss://abc@example.com:8388"))
        assertEquals("hysteria2", SubParseTelemetry.schemeOf("hysteria2://pwd@example.com:443"))
        assertEquals("hysteria2", SubParseTelemetry.schemeOf("hy2://pwd@example.com:443"))
        assertEquals("wireguard", SubParseTelemetry.schemeOf("wireguard://key@example.com:51820"))
        assertEquals("socks", SubParseTelemetry.schemeOf("socks://user:pass@example.com:1080"))
        assertEquals("socks", SubParseTelemetry.schemeOf("socks5://user:pass@example.com:1080"))
        assertNull(SubParseTelemetry.schemeOf("#announce: test anchor"))
        assertNull(SubParseTelemetry.schemeOf(""))
        assertNull(SubParseTelemetry.schemeOf("   "))
        assertNull(SubParseTelemetry.schemeOf("http://example.com/sub.txt"))
        assertNull(SubParseTelemetry.schemeOf("not a uri"))
    }

    @Test
    fun testFormatPrintsOnlyCountersAndSchemes() {
        val counters = SubParseTelemetry.Counters(
            lines = 236,
            uri = 234,
            parsed = 234,
            schemes = linkedMapOf("vless" to 186, "hysteria2" to 33, "ss" to 15)
        )
        assertEquals(
            "📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,hysteria2:33,ss:15",
            SubParseTelemetry.format(counters)
        )
        assertEquals(0, counters.failed)
        // failed никогда не отрицательный
        assertEquals(0, SubParseTelemetry.Counters(lines = 1, uri = 0, parsed = 2).failed)
    }

    @Test
    fun testBuilderCountsNonEmptyLinesUriAndSchemes() {
        val builder = SubParseTelemetry.Builder()
        assertEquals("vless", builder.acceptLine("vless://uuid@example.com:443#a"))
        builder.acceptParsed("vless")
        assertEquals("vless", builder.acceptLine("  vless://broken  "))
        assertNull(builder.acceptLine("#announce: test anchor"))
        assertNull(builder.acceptLine("   "))
        assertNull(builder.acceptLine(null))
        val forced = builder.acceptLine("v2rayn://share-link", "v2rayn")
        assertEquals("v2rayn", forced)
        builder.acceptParsed("v2rayn", 1)

        val counters = builder.build()
        assertEquals(4, counters.lines, "непустые строки, включая комментарий; пустые не считаются")
        assertEquals(3, counters.uri, "URI-строки поддерживаемых схем (vless ×2 + v2rayn)")
        assertEquals(2, counters.parsed)
        assertEquals(1, counters.failed)
        assertEquals(1, counters.schemes["vless"])
        assertEquals(1, counters.schemes["v2rayn"])
    }

    @Test
    fun testBatchImporterTelemetryOnSubscriptionLines() {
        val vless = "vless://11111111-1111-1111-1111-111111111111@a.example.com:443?type=tcp&security=tls#DE%20Node"
        val vless2 = "vless://22222222-2222-2222-2222-222222222222@b.example.com:443?type=tcp&security=tls#NL%20Node"
        val hy2 = "hysteria2://secret@c.example.com:8443?sni=c.example.com#FI%20Node"
        val broken = "vless://this-is-not-a-valid-uri"
        val lines = listOf("#profile-title: demo", vless, vless2, hy2, broken)

        val (profiles, counters) = AngConfigBatchImporter.parseBatchLines(lines, "sub") { line ->
            AngConfigBatchImporter.parseConfig(line, "sub", null)
        }

        assertEquals(3, profiles.size, "битая строка не обнуляет подписку")
        assertEquals(5, counters.lines)
        assertEquals(4, counters.uri)
        assertEquals(3, counters.parsed)
        assertEquals(1, counters.failed)
        assertEquals(2, counters.schemes["vless"])
        assertEquals(1, counters.schemes["hysteria2"])

        val line = SubParseTelemetry.format(counters)
        assertTrue(line.startsWith("📋 [Sub] lines=5 uri=4 parsed=3 failed=1 schemes="), line)
        assertFalse(line.contains("example.com"), "в телеметрии не должно быть адресов: $line")
        assertFalse(line.contains("11111111"), "в телеметрии не должно быть UUID: $line")
        assertFalse(line.contains("secret"), "в телеметрии не должно быть паролей: $line")
    }

    @Test
    fun testParseExceptionIsCountedAsFailedAndLoggedWithoutSecrets() {
        val lines = listOf(
            "vless://11111111-1111-1111-1111-111111111111@a.example.com:443?type=tcp&security=tls#DE%20Node",
            "trojan://secret-password@b.example.com:443#NL%20Node"
        )
        var profiles = emptyList<com.v2ray.ang.dto.entities.ProfileItem>()
        var counters = SubParseTelemetry.Counters()
        val out = captureOutput {
            val parsed = AngConfigBatchImporter.parseBatchLines(lines, "sub") { line ->
                if (line.startsWith("trojan://")) throw IllegalStateException("boom")
                AngConfigBatchImporter.parseConfig(line, "sub", null)
            }
            profiles = parsed.first
            counters = parsed.second
        }

        assertEquals(1, profiles.size)
        assertEquals(2, counters.uri)
        assertEquals(1, counters.parsed)
        assertEquals(1, counters.failed)
        assertTrue(out.contains("📋 [Sub] parse error IllegalStateException on trojan line"), out)
        assertFalse(out.contains("secret-password"), "в лог не должен попадать пароль: $out")
        assertFalse(out.contains("example.com"), "в лог не должен попадать адрес: $out")
    }

    @Test
    fun testSmartSubFetcherPayloadLogsSingleTelemetryLine() {
        val vless = "vless://11111111-1111-1111-1111-111111111111@a.example.com:443?type=tcp&security=tls#DE%20Node"
        val broken = "vless://this-is-not-a-valid-uri"
        val payload = listOf(vless, broken).joinToString("\n")

        var nodes = emptyList<com.v2ray.ang.dto.entities.ProfileItem>()
        val out = captureStdout {
            nodes = SmartSubFetcher.parseNodesFromPayload(payload)
        }
        assertEquals(1, nodes.size)
        val telemetryLines = out.lines().filter { it.contains("[Sub] lines=") }
        assertEquals(1, telemetryLines.size, "одна строка телеметрии на разобранный payload:\n$out")
        assertTrue(telemetryLines[0].contains("lines=2 uri=2 parsed=1 failed=1"), telemetryLines[0])

        // logTelemetry = false — строка не пишется (так фолбэк не дублирует телеметрию)
        val silent = captureStdout {
            nodes = SmartSubFetcher.parseNodesFromPayload(payload, logTelemetry = false)
        }
        assertEquals(1, nodes.size)
        assertFalse(silent.contains("[Sub] lines="), "при logTelemetry=false строки быть не должно:\n$silent")
    }
}
