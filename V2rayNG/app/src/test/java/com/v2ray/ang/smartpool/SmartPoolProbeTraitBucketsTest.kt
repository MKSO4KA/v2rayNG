package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T5-3: чистая функция корзин «признак → alive/dead» — сравнивает упавшую ноду с живой
 * без сети и без Android. Ограничение размера: только корзины с `total >= 3` и top-20.
 */
class SmartPoolProbeTraitBucketsTest {

    private fun node(
        index: Int,
        security: String? = null,
        network: String? = "tcp",
        obfs: String? = null,
        alpn: String? = null,
        xhttpExtra: String? = null,
        insecure: Boolean? = null
    ): SmartNodeState {
        val profile = ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.6.0.$index"
            serverPort = "443"
            remarks = "Node-$index"
            this.security = security
            this.network = network
            this.obfs = obfs
            this.alpn = alpn
            this.xhttpExtra = xhttpExtra
            this.insecure = insecure
        }
        return SmartNodeState(profile, localPort = 30000 + index)
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testBucketsSeparateSecurityAndCountAliveRatio() {
        val nodes = listOf(
            node(1, security = "reality").apply { markProbeOutcome(ProbeOutcome.ok(80L)) },
            node(2, security = "reality").apply { markProbeOutcome(ProbeOutcome.ok(90L)) },
            node(3, security = "reality").apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_TLS, 1000L)) },
            node(4, security = "tls").apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_TLS, 1000L)) },
            node(5, security = "tls").apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_SOCKS_CONNECT, 1500L, socksRep = 5)) },
            node(6, security = "tls").apply { markProbeOutcome(ProbeOutcome.fail(ProbeOutcome.STAGE_BUDGET, 2500L)) }
        )

        val buckets = SmartPoolProbeStats.traitBuckets(nodes)
        val reality = buckets.getValue("security:reality") as Map<String, Any>
        assertEquals(3, (reality["total"] as Number).toInt())
        assertEquals(2, (reality["alive"] as Number).toInt())
        assertEquals(1, (reality["dead"] as Number).toInt())
        assertEquals(0.67, (reality["aliveRatio"] as Number).toDouble(), 1e-9)

        val tls = buckets.getValue("security:tls") as Map<String, Any>
        assertEquals(3, (tls["total"] as Number).toInt())
        assertEquals(0, (tls["alive"] as Number).toInt())
        assertEquals(0.0, (tls["aliveRatio"] as Number).toDouble(), 1e-9)

        // Корзина «протокол» у всех одна: 6 нод, 2 живых
        val vless = buckets.getValue("protocol:vless") as Map<String, Any>
        assertEquals(6, (vless["total"] as Number).toInt())
        assertEquals(2, (vless["alive"] as Number).toInt())
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testBucketsWithFewerThanThreeNodesAreDropped() {
        val nodes = listOf(
            node(1, security = "tls"),
            node(2, security = "tls"),
            node(3, security = "tls"),
            // obfs только у двух нод -> корзина obfs:salamander не должна попасть в ответ
            node(4, security = "tls", obfs = "salamander"),
            node(5, security = "tls", obfs = "salamander")
        )

        val buckets = SmartPoolProbeStats.traitBuckets(nodes)
        assertTrue(buckets.containsKey("security:tls"))
        assertFalse(buckets.containsKey("obfs:salamander"), "корзины с total < 3 отбрасываются")
        assertTrue(buckets.keys.all { (buckets.getValue(it)["total"] as Number).toInt() >= 3 })
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testBucketOrderIsByTotalAndLimitCapsTheAnswer() {
        val nodes = mutableListOf<SmartNodeState>()
        var idx = 0
        listOf("a" to 5, "b" to 4, "c" to 3).forEach { (value, count) ->
            repeat(count) { nodes.add(node(++idx, alpn = value)) }
        }

        val all = SmartPoolProbeStats.traitBuckets(nodes, minTotal = 3, limit = 50)
        assertEquals(5, (all.getValue("alpn:a")["total"] as Number).toInt())
        assertEquals(4, (all.getValue("alpn:b")["total"] as Number).toInt())
        assertEquals(3, (all.getValue("alpn:c")["total"] as Number).toInt())
        val sizes = all.values.map { (it["total"] as Number).toInt() }
        assertEquals(sizes.sortedDescending(), sizes, "крупные корзины идут первыми")

        val capped = SmartPoolProbeStats.traitBuckets(nodes, minTotal = 3, limit = 2)
        assertEquals(2, capped.size, "limit ограничивает размер ответа /status")
    }

    @Test
    fun testTraitKeysNeverCarrySecretsAndCoverTheExpectedTraits() {
        val state = node(
            1,
            security = "reality",
            network = "xhttp",
            alpn = "h2,http/1.1",
            xhttpExtra = "{\"secret\":\"top-secret-extra\"}",
            insecure = true
        ).apply { profile.obfs = "salamander"; profile.obfsPassword = "top-secret-obfs-pass"; profile.sni = "s.example.com" }
        state.markProbeOutcome(ProbeOutcome.ok(50L))

        val keys = SmartPoolProbeStats.traitKeys(state)
        assertTrue(keys.any { it == "security:reality" })
        assertTrue(keys.any { it == "network:xhttp" })
        assertTrue(keys.any { it == "alpn:h2,http/1.1" })
        assertTrue(keys.any { it == "obfs:salamander" })
        assertTrue(keys.any { it == "extra:yes" })
        assertTrue(keys.any { it == "insecure:true" })
        assertTrue(keys.any { it == "sni:yes" })
        assertTrue(keys.any { it == "pbk:no" })
        assertTrue(keys.any { it == "protocol:vless" })
        assertTrue(keys.any { it == "flow:none" })
        assertTrue(keys.any { it == "fp:none" })
        assertTrue(keys.any { it == "xhttpMode:none" })

        // Ни значений `extra`/`obfs-password`, ни адреса сервера в признаках быть не должно
        val joined = keys.joinToString("|")
        assertFalse(joined.contains("top-secret"), "секреты в признаки не попадают")
        assertFalse(joined.contains("10.6.0.1"), "адрес ноды в признаки не попадает")
    }
}
