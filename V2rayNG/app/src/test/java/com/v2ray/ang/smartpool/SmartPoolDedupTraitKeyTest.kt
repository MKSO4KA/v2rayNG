package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T5-6: ключ дедупа дополнен признаками (`security`, `flow`, `alpn`, `fp`, `obfs`, `obfs-password`,
 * `xhttpMode`, `headerType`, `shortId`, `spiderX`, `extra`). По срезу отчёта 47 это возвращает
 * в пул 11 нод из 234 (4,7 %), которые раньше склеивались как «дубли», различаясь признаком.
 *
 * `obfs-password` и `extra` входят в ключ только хэшем — открытым текстом их в ключе нет.
 * `insecure` в ключ не входит: `null` и `false` — одно и то же значение.
 */
class SmartPoolDedupTraitKeyTest {

    private fun baseNode(): ProfileItem = ProfileItem.create(EConfigType.VLESS).apply {
        server = "edge.example.com"
        serverPort = "443"
        password = "11111111-2222-3333-4444-555555555555"
        security = "reality"
        sni = "edge.example.com"
        publicKey = "pubkey-abc"
        network = "xhttp"
        path = "/x"
        host = "cdn.example.com"
        remarks = "Node"
    }

    private fun key(profile: ProfileItem) = SmartPoolNodeFilter.extractPhysicalEndpointKey(profile)

    @Test
    fun testEveryNewTraitSeparatesNodesWithSameEndpoint() {
        val base = baseNode()
        val variants: List<Pair<String, ProfileItem>> = listOf(
            "security" to baseNode().apply { security = "tls" },
            "flow" to baseNode().apply { flow = "xtls-rprx-vision" },
            "alpn" to baseNode().apply { alpn = "h2" },
            "fp" to baseNode().apply { fingerPrint = "firefox" },
            "obfs" to baseNode().apply { obfs = "salamander" },
            "obfsPassword" to baseNode().apply { obfs = "salamander"; obfsPassword = "pass-one" },
            "xhttpMode" to baseNode().apply { xhttpMode = "packet-up" },
            "headerType" to baseNode().apply { headerType = "http" },
            "shortId" to baseNode().apply { shortId = "1234abcd" },
            "spiderX" to baseNode().apply { spiderX = "/spx-one" },
            "xhttpExtra" to baseNode().apply { xhttpExtra = "{\"scMaxEachPostBytes\":1000000}" }
        )

        variants.forEach { (trait, variant) ->
            assertNotEquals(key(base), key(variant), "признак '$trait' должен разделять ноды")
            val unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(baseNode(), variant))
            assertEquals(2, unique.size, "признак '$trait': обе ноды должны остаться в пуле")
        }
    }

    @Test
    fun testIdenticalNodesAreStillMergedAndRemarksFromAutoGroupWin() {
        val auto = baseNode().apply { remarks = "⚡ Авто-балансировщик" }
        val named = baseNode().apply { remarks = "🇩🇪 Германия #1" }

        assertEquals(key(auto), key(named))
        val unique = SmartPoolNodeFilter.filterAndDeduplicate(listOf(auto, named))
        assertEquals(1, unique.size)
        assertEquals("🇩🇪 Германия #1", unique[0].remarks)
    }

    @Test
    fun testInsecureIsNotPartOfTheKeyBecauseNullAndFalseAreTheSame() {
        val withoutFlag = baseNode().apply { insecure = null }
        val withFalse = baseNode().apply { insecure = false }

        assertEquals(key(withoutFlag), key(withFalse))
        assertEquals(1, SmartPoolNodeFilter.filterAndDeduplicate(listOf(withoutFlag, withFalse)).size)
    }

    @Test
    fun testSecretsAreHashedAndNeverAppearInPlaintextInTheKey() {
        val withSecret = baseNode().apply {
            obfs = "salamander"
            obfsPassword = "very-secret-obfs-password"
            xhttpExtra = "{\"token\":\"very-secret-extra\"}"
        }
        val k = key(withSecret)
        assertFalse(k.contains("very-secret-obfs-password"), "obfs-password только хэшем")
        assertFalse(k.contains("very-secret-extra"), "extra только хэшем")
        assertTrue(k.contains("#obp="), "хэш obfs-password в ключе есть")

        // Хэш стабилен: тот же пароль -> тот же ключ
        val sameSecret = baseNode().apply {
            obfs = "salamander"
            obfsPassword = "very-secret-obfs-password"
            xhttpExtra = "{\"token\":\"very-secret-extra\"}"
        }
        assertEquals(k, key(sameSecret))
    }

    @Test
    fun testNodeWithoutNewTraitsProducesEmptyTraitSegmentsSoOldNodesStillDedupe() {
        val plain = ProfileItem.create(EConfigType.VLESS).apply {
            server = "plain.example.com"
            serverPort = "443"
            password = "uuid-plain"
            remarks = "plain"
        }
        val k = key(plain)
        assertTrue(k.endsWith("#sec=#fl=#al=#fp=#ob=#obp=#xm=#ht=#sid=#spx=#ex="), "у ноды без признаков сегменты пустые: $k")
        assertEquals(1, SmartPoolNodeFilter.filterAndDeduplicate(listOf(plain, plain.copy(remarks = "plain 2"))).size)
    }
}
