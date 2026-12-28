package com.v2ray.ang.smartpool

import com.v2ray.ang.core.CoreOutboundProtocolBuilder
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/**
 * T5-4: подозреваемый из отчёта 47 §3.4-2 — `toOutboundVmess` пишет `settings.security`
 * из `profileItem.method`.
 *
 * URI-ветка (`scy`, по умолчанию `auto`) даёт корректный `security: "auto"`.
 * JSON-ветка берёт `method` из `users[0].encryption` с дефолтом `"none"` (v2ray-конвенция),
 * поэтому в outbound уезжает `security: "none"` — это фиксируется тестом как известный остаток
 * вне T5 (в текущем срезе владельца vmess = 0; поведение конвертера в T5 не меняется).
 */
class SmartNodeVmessOutboundTest {

    private fun vmessProfile(method: String?): ProfileItem =
        ProfileItem.create(EConfigType.VMESS).apply {
            remarks = "vm"
            server = "198.51.100.11"
            serverPort = "443"
            password = "11111111-2222-3333-4444-555555555555"
            this.method = method
            security = "tls"
        }

    @Test
    fun testUriVmessKeepsAutoSecurityInOutbound() {
        val bean = CoreOutboundProtocolBuilder.toOutboundVmess(vmessProfile("auto"))
        assertNotNull(bean)
        assertEquals("auto", bean?.settings?.security)
        assertEquals("198.51.100.11", bean?.settings?.address?.toString())
        assertEquals(443, bean?.settings?.port)
    }

    @Test
    fun testJsonBranchVmessWithEncryptionNoneProducesSecurityNone() {
        val jsonPayload = """
        {
          "outbounds": [
            {
              "protocol": "vmess",
              "tag": "🇳🇱 VM",
              "settings": {
                "vnext": [
                  {
                    "address": "vm.example.com",
                    "port": 443,
                    "users": [
                      { "id": "11111111-2222-3333-4444-555555555555" }
                    ]
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val nodes = SmartSubFetcher.parseNodesFromPayload(jsonPayload)
        assertEquals(1, nodes.size)
        assertEquals(EConfigType.VMESS, nodes[0].configType)
        assertEquals("none", nodes[0].method, "JSON-ветка подставляет v2ray-дефолт encryption = none")

        val bean = CoreOutboundProtocolBuilder.toOutboundVmess(nodes[0])
        assertNotNull(bean)
        assertEquals(
            "none", bean?.settings?.security,
            "известный остаток вне T5: сервер ждёт auto/aes-128-gcm, а не none"
        )
    }
}
