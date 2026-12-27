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

        assertTrue(AutoGroupMatcher.matchProfile(vless, "^\\[VLESS\\] Moscow #1$"))
        assertFalse(AutoGroupMatcher.matchProfile(vless, "^\\[VMESS\\]"))
        assertFalse(AutoGroupMatcher.matchProfile(vless, "^Moscow"))

        assertTrue(AutoGroupMatcher.matchProfile(vless, "moscow", null))
        assertFalse(AutoGroupMatcher.matchProfile(vless, "berlin", null))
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
    fun testBrokenRegexFallsBackToLiteralSubstring() {
        val broken = "[VLESS"
        assertNull(AutoGroupMatcher.compileFilter(broken))

        val vless = node("Moscow #1", server = "node1.example.com")
        val vmess = node("Moscow #2", server = "node2.example.com", type = EConfigType.VMESS)

        assertTrue(AutoGroupMatcher.matchProfile(vless, broken))
        assertFalse(AutoGroupMatcher.matchProfile(vmess, broken))
        assertEquals(listOf(vless), AutoGroupMatcher.getFilteredRoutingProxies(listOf(vless, vmess), broken))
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
