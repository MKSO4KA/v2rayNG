package com.v2ray.ang.smartpool

import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class SmartSubFetcherTelemetryTest {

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

    @Test
    fun testTelemetryLineCountsLinesUriParsedFailedAndSchemes() {
        val validVless = "vless://11111111-1111-1111-1111-111111111111@example.com:443?type=tcp&security=tls&sni=example.com#DE%20Node"
        val brokenVless = "vless://this-is-not-a-valid-uri"
        val payload = listOf(validVless, brokenVless, "#announce: test anchor").joinToString("\n")

        var nodes = emptyList<com.v2ray.ang.dto.entities.ProfileItem>()
        val out = captureStdout {
            nodes = SmartSubFetcher.parseNodesFromPayload(payload)
        }

        // T4-6: одна битая строка не обнуляет подписку
        assertEquals(1, nodes.size)
        assertEquals(EConfigType.VLESS, nodes[0].configType)
        assertEquals("DE Node", nodes[0].remarks)

        val telemetry = out.lines().firstOrNull { it.contains("[Sub] lines=") }
        assertTrue(telemetry != null, "Ожидалась строка телеметрии `📋 [Sub] lines=…`, вывод: $out")
        val line = telemetry!!
        assertTrue(line.contains("lines=3"), line)
        assertTrue(line.contains("uri=2"), line)
        assertTrue(line.contains("parsed=1"), line)
        assertTrue(line.contains("failed=1"), line)
        assertTrue(line.contains("schemes=vless:1"), line)
    }

    @Test
    fun testTelemetryCountsSeveralSchemesAndZeroFailures() {
        val vless = "vless://11111111-1111-1111-1111-111111111111@a.example.com:443?type=tcp&security=tls#DE%20Node"
        val vless2 = "vless://22222222-2222-2222-2222-222222222222@b.example.com:443?type=tcp&security=tls#NL%20Node"
        val hy2 = "hysteria2://secret@c.example.com:8443?sni=c.example.com#FI%20Node"
        val payload = listOf(vless, vless2, hy2).joinToString("\n")

        var nodes = emptyList<com.v2ray.ang.dto.entities.ProfileItem>()
        val out = captureStdout {
            nodes = SmartSubFetcher.parseNodesFromPayload(payload)
        }

        assertEquals(3, nodes.size)
        assertTrue(nodes.any { it.configType == EConfigType.HYSTERIA2 })
        val line = out.lines().first { it.contains("[Sub] lines=") }
        assertTrue(line.contains("lines=3"), line)
        assertTrue(line.contains("uri=3"), line)
        assertTrue(line.contains("parsed=3"), line)
        assertTrue(line.contains("failed=0"), line)
        assertTrue(line.contains("vless:2"), line)
        assertTrue(line.contains("hysteria2:1"), line)
    }

    @Test
    fun testFilterTelemetryLogsInvalidAndDedupCounts() {
        val valid1 = com.v2ray.ang.dto.entities.ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.9.0.1"
            serverPort = "443"
            password = "uuid-1"
            remarks = "Node-1"
        }
        val valid1Duplicate = com.v2ray.ang.dto.entities.ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.9.0.1"
            serverPort = "443"
            password = "uuid-1"
            remarks = "Node-1 copy"
        }
        val invalid = com.v2ray.ang.dto.entities.ProfileItem.create(EConfigType.VLESS).apply {
            server = "localhost"
            serverPort = "443"
            remarks = "Dummy"
        }

        var unique = emptyList<com.v2ray.ang.dto.entities.ProfileItem>()
        val out = captureStdout {
            unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(valid1, valid1Duplicate, invalid))
        }

        assertEquals(1, unique.size)
        assertFalse(unique.any { it.server == "localhost" })
        val line = out.lines().firstOrNull { it.contains("[Filter] invalid=") }
        assertTrue(line != null, "Ожидалась строка `SmartPool: [Filter] invalid=A dedup=X->Y`, вывод: $out")
        assertTrue(line!!.contains("invalid=1"), line)
        assertTrue(line.contains("dedup=2->1"), line)
    }
}
