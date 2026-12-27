package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Scope of the candidate lookup of a SmartPool profile (SP-1): the SmartPool group id is never a
 * subscription to read candidates from, and pool profiles are never candidates themselves.
 */
class SmartPoolCandidateScopeTest {

    private fun node(remarks: String, server: String, subId: String = "sub-a"): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            this.remarks = remarks
            this.server = server
            serverPort = "443"
            password = "pwd-$server"
            subscriptionId = subId
        }

    @Test
    fun testPoolGroupIdIsNotASubscriptionScope() {
        assertNull(SmartPoolManager.normalizeTargetSubId(SmartPoolConstants.SMART_POOL_GROUP_ID))
        assertEquals("sub-1", SmartPoolManager.normalizeTargetSubId("sub-1"))
        assertNull(SmartPoolManager.normalizeTargetSubId(""))
        assertNull(SmartPoolManager.normalizeTargetSubId("   "))
        assertNull(SmartPoolManager.normalizeTargetSubId(null))
    }

    @Test
    fun testCandidatesFromPoolGroupMembersAreExcluded() {
        val nodes = (1..5).map { node("Node $it", "node$it.example.com") }
        val pool = ProfileItem.create(EConfigType.SMART_POOL).apply {
            remarks = SmartPoolConstants.SMART_POOL_REMARKS
            server = "127.0.0.1"
            serverPort = SmartPoolConstants.DISPATCHER_PORT.toString()
            subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
        }

        val candidates = AutoGroupMatcher.getFilteredRoutingProxies(nodes + pool, null, null)

        assertEquals(5, candidates.size)
        assertFalse(candidates.any { it.configType == EConfigType.SMART_POOL })
        assertTrue(candidates.all { it.subscriptionId == "sub-a" })
    }
}
