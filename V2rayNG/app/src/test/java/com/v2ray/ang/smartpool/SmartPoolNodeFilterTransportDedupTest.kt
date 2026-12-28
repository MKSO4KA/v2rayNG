package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class SmartPoolNodeFilterTransportDedupTest {

    private fun baseNode(): ProfileItem = ProfileItem.create(EConfigType.VLESS).apply {
        server = "edge.example.com"
        serverPort = "443"
        password = "11111111-2222-3333-4444-555555555555"
        security = "reality"
        sni = "edge.example.com"
        publicKey = "pubkey-abc"
        remarks = "Node"
    }

    @Test
    fun testSameEndpointWithDifferentTransportIsNotMerged() {
        val tcp = baseNode().apply {
            network = "tcp"
            remarks = "DE tcp"
        }
        val xhttp = baseNode().apply {
            network = "xhttp"
            path = "/xhttp-path"
            host = "cdn.example.com"
            xhttpMode = "auto"
            remarks = "DE xhttp"
        }

        assertNotEquals(
            SmartPoolNodeFilter.extractPhysicalEndpointKey(tcp),
            SmartPoolNodeFilter.extractPhysicalEndpointKey(xhttp)
        )

        val unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(tcp, xhttp))
        assertEquals(2, unique.size, "T4-7: ноды с разным транспортом больше не склеиваются")
    }

    @Test
    fun testDifferentPathOrHostOrServiceNameIsNotMerged() {
        val ws1 = baseNode().apply { network = "ws"; path = "/one"; host = "a.example.com" }
        val ws2 = baseNode().apply { network = "ws"; path = "/two"; host = "a.example.com" }
        val ws3 = baseNode().apply { network = "ws"; path = "/one"; host = "b.example.com" }
        val grpc1 = baseNode().apply { network = "grpc"; serviceName = "svc-one" }
        val grpc2 = baseNode().apply { network = "grpc"; serviceName = "svc-two" }

        val unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(ws1, ws2, ws3, grpc1, grpc2))
        assertEquals(5, unique.size)
    }

    @Test
    fun testIdenticalNodesStillDeduplicate() {
        val first = baseNode().apply {
            network = "ws"
            path = "/same"
            host = "cdn.example.com"
            remarks = "Node A"
        }
        val second = baseNode().apply {
            network = "ws"
            path = "/same"
            host = "cdn.example.com"
            remarks = "Node B"
        }

        assertEquals(
            SmartPoolNodeFilter.extractPhysicalEndpointKey(first),
            SmartPoolNodeFilter.extractPhysicalEndpointKey(second)
        )
        val unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(first, second))
        assertEquals(1, unique.size, "Полностью одинаковые ноды (включая транспорт) по-прежнему дедуплицируются")
    }
}
