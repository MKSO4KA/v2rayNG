package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * SP-1: an empty candidate set is a valid (if broken) session state — starting it must not throw
 * and must leave both the hot and the cold pool empty. The WARN of `startSession` is what makes
 * the emptiness visible on a device.
 */
class SmartPoolManagerEmptyPoolTest {

    private fun poolProfile(): ProfileItem =
        ProfileItem.create(EConfigType.SMART_POOL).apply {
            remarks = "Empty pool test"
            subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
            smartPoolTargetSubId = SmartPoolConstants.SMART_POOL_GROUP_ID
            smartPoolFilterRegex = ""
        }

    @Test
    fun testStartSessionWithEmptyCandidatesDoesNotThrow() {
        try {
            val balancer = SmartPoolManager.startSession(
                candidates = emptyList(),
                profile = poolProfile(),
                enableDispatcher = false,
                autoStart = false
            )

            assertTrue(balancer.listAll().isEmpty())
            assertTrue(balancer.getHotNodes().isEmpty())
            assertTrue(balancer.getColdCandidates().isEmpty())
        } finally {
            SmartPoolManager.stop()
        }
    }
}
