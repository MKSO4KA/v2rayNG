package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.NearbyPackageImportPlan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class NearbySharingStateTest {

    private fun profile(
        remarks: String = "node-1",
        server: String = "node1.example.com",
        subscriptionId: String = "",
    ): ProfileItem = ProfileItem(
        configType = EConfigType.VLESS,
        remarks = remarks,
        server = server,
        serverPort = "443",
        subscriptionId = subscriptionId,
    )

    @Test
    fun aPairingTokenIsTheFirstSixCharactersOfTheUuidInUpperCase() {
        val uuid = UUID.fromString("3f2504e0-4f89-11d3-9a0c-0305e82c3301")

        assertEquals("3F2504", NearbyPairingToken.fromUuid(uuid))
    }

    @Test
    fun aGeneratedPairingTokenIsSixUpperCaseHexCharacters() {
        val token = NearbyPairingToken.generate()

        assertEquals(NearbyPairingToken.LENGTH, token.length)
        assertTrue(token.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun differentUuidsGiveDifferentTokens() {
        val first = UUID.fromString("3f2504e0-4f89-11d3-9a0c-0305e82c3301")
        val second = UUID.fromString("9c1d3a70-0000-4000-8000-000000000000")

        assertFalse(NearbyPairingToken.fromUuid(first) == NearbyPairingToken.fromUuid(second))
    }

    @Test
    fun aPayloadFitsUpToTheNearbyByteLimitAndNeverWhenEmpty() {
        assertTrue(NearbySharingProtocol.fitsPayload(1))
        assertTrue(NearbySharingProtocol.fitsPayload(NearbySharingProtocol.BYTES_PAYLOAD_MAX))
        assertFalse(NearbySharingProtocol.fitsPayload(NearbySharingProtocol.BYTES_PAYLOAD_MAX + 1))
        assertFalse(NearbySharingProtocol.fitsPayload(0))
        assertEquals(32 * 1024, NearbySharingProtocol.BYTES_PAYLOAD_MAX)
    }

    @Test
    fun aPackageCarriesSomethingOnlyWithProfilesSubscriptionsOrPresets() {
        assertFalse(NearbyPackageDto(emptyList(), emptyList(), emptyMap(), emptyList()).carriesAnything())
        assertFalse(NearbyPackageDto(null, null, null, null).carriesAnything())
        assertFalse(NearbyPackageDto(emptyList(), emptyList(), mapOf("pref_language" to "ru"), emptyList()).carriesAnything())
        assertTrue(NearbyPackageDto(listOf(profile()), null, null, null).carriesAnything())
        assertTrue(
            NearbyPackageDto(
                null,
                listOf(SubscriptionCache(guid = "sub-guid-1", subscription = SubscriptionItem(remarks = "sub-1", url = "https://example.com/sub"))),
                null,
                null
            ).carriesAnything()
        )
    }

    @Test
    fun thePreviewCountsWhatThePlanAddsAndWhatItSkips() {
        val dto = NearbyPackageDto(
            profiles = listOf(
                profile(),
                profile(remarks = "node-2", server = "node2.example.com")
            ),
            subscriptions = null,
            settings = mapOf("pref_language" to "ru", "pref_mode" to "vpn"),
            mimicryPresets = null
        )
        val snapshot = NearbyPackageImportPlan.Snapshot(
            profiles = listOf(profile()),
            settings = mapOf("pref_language" to "en", "pref_mode" to null)
        )

        val preview = NearbyImportPreview.of(NearbyPackageImportPlan.plan(dto, snapshot), unreadableProfiles = 1)

        assertEquals(1, preview.addedProfiles)
        assertEquals(1, preview.skippedProfiles)
        assertEquals(1, preview.addedSettings)
        assertEquals(1, preview.skippedSettings)
        assertEquals(2, preview.added)
        assertEquals(2, preview.skipped)
        assertEquals(0, preview.reassignedProfiles)
        assertEquals(1, preview.unreadableProfiles)
    }

    @Test
    fun thePreviewCountsProfilesThatMoveToTheDefaultGroup() {
        val dto = NearbyPackageDto(
            profiles = listOf(profile(subscriptionId = "unknown-subscription")),
            subscriptions = null,
            settings = null,
            mimicryPresets = null
        )

        val preview = NearbyImportPreview.of(NearbyPackageImportPlan.plan(dto))

        assertEquals(1, preview.addedProfiles)
        assertEquals(1, preview.reassignedProfiles)
        assertEquals(0, preview.skipped)
    }

    @Test
    fun thePreviewOfAnEmptyPackageIsZeroEverywhere() {
        val preview = NearbyImportPreview.of(
            NearbyPackageImportPlan.plan(NearbyPackageDto(emptyList(), emptyList(), emptyMap(), emptyList()))
        )

        assertEquals(0, preview.added)
        assertEquals(0, preview.skipped)
        assertEquals(0, preview.reassignedProfiles)
        assertEquals(0, preview.unreadableProfiles)
    }
}
