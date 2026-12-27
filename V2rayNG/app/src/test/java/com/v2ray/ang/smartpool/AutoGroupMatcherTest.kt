package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoGroupMatcherTest {

    private fun node(
        remarks: String,
        server: String = "node1.example.com",
        port: String = "443",
        type: EConfigType = EConfigType.VLESS,
        subId: String = "sub-a"
    ): ProfileItem = ProfileItem.create(type).apply {
        this.remarks = remarks
        this.server = server
        this.serverPort = port
        this.subscriptionId = subId
    }

    @Test
    fun testExpandGenericFlagShorthand() {
        assertEquals("^x [\\uD83C\\uDDE6-\\uD83C\\uDDFF]{2}$", AutoGroupMatcher.expandFlagShorthands("^x {flag}$"))

        assertTrue(AutoGroupMatcher.matchProfile(node("🇷🇺 Moscow"), "{flag}"))
        assertTrue(AutoGroupMatcher.matchProfile(node("🇩🇪 Germany #1"), "{flag}"))
        assertFalse(AutoGroupMatcher.matchProfile(node("Germany #1"), "{flag}"))
    }

    @Test
    fun testExpandSpecificFlagShorthand() {
        val ru = AutoGroupMatcher.expandFlagShorthands("{flag:RU}")
        assertTrue(ru.contains("🇷🇺"))
        assertTrue(ru.contains("Russia"))

        val de = AutoGroupMatcher.expandFlagShorthands("{flag:de}")
        assertTrue(de.contains("🇩🇪"))

        assertTrue(AutoGroupMatcher.matchProfile(node("🇷🇺 Moscow"), "{flag:RU}"))
        assertTrue(AutoGroupMatcher.matchProfile(node("Russia Fast"), "{flag:ru}"))
        assertFalse(AutoGroupMatcher.matchProfile(node("🇩🇪 Germany #1"), "{flag:RU}"))
    }

    @Test
    fun testMatchProfileUsesTypeAndRemarksHaystack() {
        val vless = node("Moscow #1")

        // Regression guard: rules written for the "[TYPE] remarks" haystack keep matching
        assertTrue(AutoGroupMatcher.matchProfile(vless, "^\\[VLESS\\] Moscow #1$"))
        assertFalse(AutoGroupMatcher.matchProfile(vless, "^\\[VMESS\\]"))

        // The same unanchored rule also matches through the haystack (regex is case-sensitive)
        assertTrue(AutoGroupMatcher.matchProfile(vless, "Moscow"))
        assertTrue(AutoGroupMatcher.matchProfile(vless, "(?i)moscow"))
        assertFalse(AutoGroupMatcher.matchProfile(vless, "berlin"))
    }

    @Test
    fun testAnchoredRuleMatchesRemarks() {
        val ru = node("🇷🇺 Moscow #1", server = "node1.example.com")
        val de = node("🇩🇪 Germany #1", server = "node2.example.com")
        val plainDe = node("Germany #3", server = "node3.example.com")
        val russia = node("Russia Fast", server = "node4.example.com")

        // F4: an anchored pattern used to fail because the haystack starts with "[VLESS] "
        assertTrue(AutoGroupMatcher.matchProfile(de, "^🇩🇪"))
        assertFalse(AutoGroupMatcher.matchProfile(de, "^Germany"))
        assertTrue(AutoGroupMatcher.matchProfile(plainDe, "^Germany"))
        assertTrue(AutoGroupMatcher.matchProfile(russia, "^Russia"))
        assertFalse(AutoGroupMatcher.matchProfile(de, "^🇷🇺"))
        assertTrue(AutoGroupMatcher.matchProfile(ru, "^🇷🇺"))

        // The haystack variant of the same anchored rule is still matched
        assertTrue(AutoGroupMatcher.matchProfile(de, "^\\[VLESS\\] 🇩🇪 Germany #1$"))
        assertFalse(AutoGroupMatcher.matchProfile(de, "^\\[VMESS\\]"))

        assertEquals(
            listOf(de),
            AutoGroupMatcher.getFilteredRoutingProxies(listOf(ru, de, plainDe, russia), "^🇩🇪")
        )
    }

    @Test
    fun testEmptyFilterMatchesEveryValidNode() {
        val de = node("🇩🇪 Germany #1", server = "node1.example.com")
        val ru = node("🇷🇺 Moscow #1", server = "node2.example.com")
        val nodes = listOf(de, ru)

        assertNull(AutoGroupMatcher.compileFilter("   "))
        assertEquals(nodes, AutoGroupMatcher.getFilteredRoutingProxies(nodes, null))
        assertEquals(nodes, AutoGroupMatcher.getFilteredRoutingProxies(nodes, ""))
        assertEquals(nodes, AutoGroupMatcher.getFilteredRoutingProxies(nodes, "   "))
        assertTrue(AutoGroupMatcher.matchProfile(de, null))
        assertTrue(AutoGroupMatcher.matchProfile(de, ""))
    }

    @Test
    fun testBrokenRegexFallsBackToAllCandidates() {
        val broken = "DE["
        assertNull(AutoGroupMatcher.compileFilter(broken))
        assertNull(AutoGroupMatcher.compileFilter("[VLESS"))

        val vless = node("Moscow #1", server = "node1.example.com")
        val vmess = node("Moscow #2", server = "node2.example.com", type = EConfigType.VMESS)

        // F4: an unusable pattern means "filter not set", never a silently empty pool
        assertTrue(AutoGroupMatcher.matchProfile(vless, broken))
        assertTrue(AutoGroupMatcher.matchProfile(vmess, broken))
        assertTrue(AutoGroupMatcher.matchProfile(vless, "DE[", null))
        assertEquals(
            listOf(vless, vmess),
            AutoGroupMatcher.getFilteredRoutingProxies(listOf(vless, vmess), broken)
        )
        assertEquals(
            listOf(vless, vmess),
            AutoGroupMatcher.getFilteredRoutingProxies(listOf(vless, vmess), "[VLESS")
        )
    }

    private val ruRbAutoRule =
        "^(?=.*{flag:RU})(?!.*(?i)(?:ост[а-я\\.]*|left|remain|expire|day|\\d+[dд])).+$"

    private val overseasAutoRule =
        "^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\\.]*|left|remain|expire|day|\\d+[dд]|\\(ai\\)|\\bai\\b)).+$"

    @Test
    fun testOwnerRuRbAutoRule() {
        val ruFlag = node("🇷🇺 Moscow #1", server = "node1.example.com")
        val ruText = node("Russia Premium 1", server = "node2.example.com")
        val ruLeft = node("🇷🇺 Russia 5d left", server = "node3.example.com")
        val ruOst = node("🇷🇺 Москва осталось 3 дня", server = "node4.example.com")
        val de = node("🇩🇪 Germany #1", server = "node5.example.com")

        assertTrue(AutoGroupMatcher.matchProfile(ruFlag, ruRbAutoRule))
        assertTrue(AutoGroupMatcher.matchProfile(ruText, ruRbAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(ruLeft, ruRbAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(ruOst, ruRbAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(de, ruRbAutoRule))

        assertEquals(
            listOf(ruFlag, ruText),
            AutoGroupMatcher.getFilteredRoutingProxies(
                listOf(ruFlag, ruText, ruLeft, ruOst, de),
                ruRbAutoRule
            )
        )
    }

    @Test
    fun testOwnerOverseasAutoRule() {
        val de = node("🇩🇪 Germany #1", server = "node1.example.com")
        val nl = node("Netherlands #2", server = "node2.example.com")
        val aiNode = node("🇫🇮 Finland (ai)", server = "node3.example.com")
        val ruFlag = node("🇷🇺 Moscow #1", server = "node4.example.com")
        val ruText = node("Russia Fast TCP", server = "node5.example.com")
        val ruBracket = node("[RU] Premium Server", server = "node6.example.com")

        assertTrue(AutoGroupMatcher.matchProfile(de, overseasAutoRule))
        assertTrue(AutoGroupMatcher.matchProfile(nl, overseasAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(aiNode, overseasAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(ruFlag, overseasAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(ruText, overseasAutoRule))
        assertFalse(AutoGroupMatcher.matchProfile(ruBracket, overseasAutoRule))
    }

    @Test
    fun testIsValidForAutoGroupExcludesGroupsAndCustomConfigs() {
        assertFalse(AutoGroupMatcher.isValidForAutoGroup(null))
        assertFalse(AutoGroupMatcher.isValidForAutoGroup(node("⚡ Smart Pool", type = EConfigType.SMART_POOL)))
        assertFalse(AutoGroupMatcher.isValidForAutoGroup(node("My custom config", type = EConfigType.CUSTOM)))
        assertFalse(AutoGroupMatcher.isValidForAutoGroup(node("Local node", server = "127.0.0.1")))
        assertFalse(AutoGroupMatcher.isValidForAutoGroup(node("No port", port = "")))
        assertTrue(AutoGroupMatcher.isValidForAutoGroup(node("🇩🇪 Germany #1")))
    }

    @Test
    fun testGetFilteredRoutingProxiesScopedByTargetSubId() {
        val a1 = node("🇩🇪 Germany #1", server = "a1.example.com", subId = "sub-a")
        val a2 = node("🇳🇱 Netherlands #1", server = "a2.example.com", subId = "sub-a")
        val b1 = node("🇩🇪 Germany #2", server = "b1.example.com", subId = "sub-b")
        val all = listOf(a1, a2, b1)

        assertEquals(listOf(a1, a2), AutoGroupMatcher.getFilteredRoutingProxies(all, null, "sub-a"))
        assertEquals(listOf(b1), AutoGroupMatcher.getFilteredRoutingProxies(all, null, "sub-b"))
        assertEquals(all, AutoGroupMatcher.getFilteredRoutingProxies(all, null, null))
        assertEquals(all, AutoGroupMatcher.getFilteredRoutingProxies(all, null, "   "))
        assertEquals(listOf(a1), AutoGroupMatcher.getFilteredRoutingProxies(all, "{flag:DE}", "sub-a"))
    }

    @Test
    fun testGetFilteredRoutingProxiesDeduplicatesByEndpoint() {
        val autoNamed = node("Auto / Балансировщик", server = "dup.example.com")
        val realNode = node("🇩🇪 Германия 1", server = "dup.example.com")
        val ruNode = node("🇷🇺 Москва 1", server = "ru.example.com")
        val nodes = listOf(autoNamed, realNode, ruNode)

        val unfiltered = AutoGroupMatcher.getFilteredRoutingProxies(nodes, null)
        assertEquals(2, unfiltered.size)
        assertEquals("🇩🇪 Германия 1", unfiltered[0].remarks)
        assertEquals("🇷🇺 Москва 1", unfiltered[1].remarks)

        val deOnly = AutoGroupMatcher.getFilteredRoutingProxies(nodes, "{flag:DE}")
        assertEquals(1, deOnly.size)
        assertEquals("🇩🇪 Германия 1", deOnly[0].remarks)
    }
}
