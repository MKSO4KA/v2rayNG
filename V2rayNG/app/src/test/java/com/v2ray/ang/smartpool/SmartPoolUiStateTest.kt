package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.ui.server.SmartPoolUiState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The pool editor state must never carry the SmartPool group id as a target subscription (SP-1):
 * the group holds pool profiles only, so reading candidates from it gives an empty pool.
 */
class SmartPoolUiStateTest {

    private fun poolProfile(targetSubId: String? = null): ProfileItem =
        ProfileItem.create(EConfigType.SMART_POOL).apply {
            remarks = SmartPoolConstants.SMART_POOL_REMARKS
            subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
            smartPoolTargetSubId = targetSubId
        }

    @Test
    fun poolProfileWithGroupSubscriptionShowsAllGroups() {
        val state = SmartPoolUiState.fromProfileItem(poolProfile(), "sub-1")

        assertEquals("", state.targetSubId)
    }

    @Test
    fun poolProfileWithSavedTargetKeepsThatTarget() {
        val state = SmartPoolUiState.fromProfileItem(poolProfile("sub-a"), "sub-1")

        assertEquals("sub-a", state.targetSubId)
    }

    @Test
    fun toProfileItemNeverWritesPoolGroupId() {
        val state = SmartPoolUiState(targetSubId = SmartPoolConstants.SMART_POOL_GROUP_ID)

        val profile = state.toProfileItem(ProfileItem.create(EConfigType.SMART_POOL))

        assertEquals("", profile.smartPoolTargetSubId)
    }

    @Test
    fun toProfileItemKeepsRealSubscription() {
        val state = SmartPoolUiState(targetSubId = "sub-a")

        val profile = state.toProfileItem(ProfileItem.create(EConfigType.SMART_POOL))

        assertEquals("sub-a", profile.smartPoolTargetSubId)
    }
}
