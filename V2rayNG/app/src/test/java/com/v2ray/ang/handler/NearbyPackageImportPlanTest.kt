package com.v2ray.ang.handler

import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.MimicryProfile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NearbyPackageImportPlanTest {

    private fun node(
        remarks: String = "node-1",
        server: String = "node1.example.com",
        port: String = "443",
        type: EConfigType = EConfigType.VLESS,
        subId: String = "",
        addedTime: Long = 1_000L,
        configVersion: Int = 4
    ): ProfileItem = ProfileItem(
        configVersion = configVersion,
        configType = type,
        subscriptionId = subId,
        addedTime = addedTime,
        remarks = remarks,
        server = server,
        serverPort = port,
        password = "secret-value"
    )

    private fun subscription(guid: String, remarks: String = "sub-1"): SubscriptionCache = SubscriptionCache(
        guid = guid,
        subscription = SubscriptionItem(remarks = remarks, url = "https://example.com/sub")
    )

    private fun preset(name: String, userAgent: String = "custom-agent"): MimicryProfile =
        MimicryProfile.HAPP_DEFAULT.copy(name = name, userAgent = userAgent)

    private fun packageOf(
        profiles: List<ProfileItem>? = emptyList(),
        subscriptions: List<SubscriptionCache>? = emptyList(),
        settings: Map<String, String>? = emptyMap(),
        mimicryPresets: List<MimicryProfile>? = emptyList()
    ): NearbyPackageDto = NearbyPackageDto(profiles, subscriptions, settings, mimicryPresets)

    /** The local state a device holds right after [plan] was written. */
    private fun snapshotAfter(
        plan: NearbyPackageImportPlan.Plan,
        before: NearbyPackageImportPlan.Snapshot = NearbyPackageImportPlan.Snapshot()
    ): NearbyPackageImportPlan.Snapshot = NearbyPackageImportPlan.Snapshot(
        profiles = before.profiles + plan.profiles,
        subscriptionIds = before.subscriptionIds + plan.subscriptions.map { it.guid },
        settings = before.settings + plan.settings.mapValues { it.value as String? },
        mimicryPresetNames = before.mimicryPresetNames + plan.mimicryPresets.map { it.name }
    )

    @Test
    fun `an empty package plans nothing`() {
        val plan = NearbyPackageImportPlan.plan(packageOf())

        assertTrue(plan.isEmpty)
        assertEquals(0, plan.skippedProfiles)
        assertEquals(0, plan.skippedSubscriptions)
        assertEquals(0, plan.skippedSettings)
        assertEquals(0, plan.skippedMimicryPresets)
        assertEquals(0, plan.reassignedProfiles)
    }

    @Test
    fun `null sections are treated as empty`() {
        val plan = NearbyPackageImportPlan.plan(NearbyPackageDto(null, null, null, null))

        assertTrue(plan.isEmpty)
        assertEquals(0, plan.skippedProfiles)
        assertEquals(0, plan.skippedSubscriptions)
    }

    @Test
    fun `a fresh device takes every section of the package`() {
        val dto = packageOf(
            profiles = listOf(node(), node(remarks = "node-2", server = "node2.example.com")),
            subscriptions = listOf(subscription("sub-guid-1")),
            settings = mapOf("pref_language" to "ru", "pref_qs_tile_mode" to "1"),
            mimicryPresets = listOf(preset("Happ"))
        )

        val plan = NearbyPackageImportPlan.plan(dto)

        assertFalse(plan.isEmpty)
        assertEquals(2, plan.profiles.size)
        assertEquals(1, plan.subscriptions.size)
        assertEquals(mapOf("pref_language" to "ru", "pref_qs_tile_mode" to "1"), plan.settings)
        assertEquals(1, plan.mimicryPresets.size)
        assertEquals(0, plan.skippedProfiles)
        assertEquals(0, plan.skippedSubscriptions)
        assertEquals(0, plan.skippedSettings)
        assertEquals(0, plan.skippedMimicryPresets)
        assertEquals(0, plan.reassignedProfiles)
    }

    @Test
    fun `a second import of the same package adds nothing`() {
        val dto = packageOf(
            profiles = listOf(node(), node(remarks = "node-2", server = "node2.example.com")),
            subscriptions = listOf(subscription("sub-guid-1")),
            settings = mapOf("pref_language" to "ru", "pref_qs_tile_mode" to "1"),
            mimicryPresets = listOf(preset("Happ"))
        )
        val first = NearbyPackageImportPlan.plan(dto)

        val second = NearbyPackageImportPlan.plan(dto, snapshotAfter(first))

        assertTrue(second.isEmpty)
        assertEquals(0, second.profiles.size)
        assertEquals(0, second.subscriptions.size)
        assertEquals(emptyMap<String, String>(), second.settings)
        assertEquals(0, second.mimicryPresets.size)
        assertEquals(2, second.skippedProfiles)
        assertEquals(1, second.skippedSubscriptions)
        assertEquals(2, second.skippedSettings)
        assertEquals(1, second.skippedMimicryPresets)
    }

    @Test
    fun `duplicate profiles inside one package are added once`() {
        val dto = packageOf(
            profiles = listOf(
                node(),
                node(remarks = "same node, another name", addedTime = 2_000L, configVersion = 3),
                node(remarks = "node-2", server = "node2.example.com")
            )
        )

        val plan = NearbyPackageImportPlan.plan(dto)

        assertEquals(2, plan.profiles.size)
        assertEquals(1, plan.skippedProfiles)
        assertEquals(listOf("node-1", "node-2"), plan.profiles.map { it.remarks })
    }

    @Test
    fun `a local connection with another name or subscription is still a duplicate`() {
        val local = node(remarks = "узел", server = "node1.example.com", port = "443", subId = "sub-a", addedTime = 10L)
        val incoming = node(remarks = "node-1", server = "node1.example.com", port = "443", subId = "sub-b", addedTime = 99L)

        val plan = NearbyPackageImportPlan.plan(
            packageOf(profiles = listOf(incoming)),
            NearbyPackageImportPlan.Snapshot(profiles = listOf(local), subscriptionIds = setOf("sub-a", "sub-b"))
        )

        assertTrue(plan.isEmpty)
        assertEquals(1, plan.skippedProfiles)
    }

    @Test
    fun `another server or another protocol is not a duplicate`() {
        val local = node(remarks = "node-1", server = "node1.example.com", port = "443", type = EConfigType.VLESS)
        val otherServer = node(remarks = "node-1", server = "node1.example.com", port = "8443", type = EConfigType.VLESS)
        val otherType = node(remarks = "node-1", server = "node1.example.com", port = "443", type = EConfigType.TROJAN)

        val plan = NearbyPackageImportPlan.plan(
            packageOf(profiles = listOf(otherServer, otherType)),
            NearbyPackageImportPlan.Snapshot(profiles = listOf(local))
        )

        assertEquals(2, plan.profiles.size)
        assertEquals(0, plan.skippedProfiles)
    }

    @Test
    fun `a subscription this device already has is skipped by its guid`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(subscriptions = listOf(subscription("sub-guid-1"), subscription("sub-guid-2"))),
            NearbyPackageImportPlan.Snapshot(subscriptionIds = setOf("sub-guid-1"))
        )

        assertEquals(listOf("sub-guid-2"), plan.subscriptions.map { it.guid })
        assertEquals(1, plan.skippedSubscriptions)
    }

    @Test
    fun `a subscription without a guid cannot be compared and is skipped`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(subscriptions = listOf(subscription(""), subscription("   ")))
        )

        assertTrue(plan.isEmpty)
        assertEquals(2, plan.skippedSubscriptions)
    }

    @Test
    fun `a subscription guid arrives trimmed`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(subscriptions = listOf(subscription(" sub-guid-1 ")))
        )

        assertEquals(listOf("sub-guid-1"), plan.subscriptions.map { it.guid })
    }

    @Test
    fun `a setting this device already has is never overwritten`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(settings = mapOf("pref_language" to "ru", "pref_qs_tile_mode" to "1")),
            NearbyPackageImportPlan.Snapshot(settings = mapOf("pref_language" to "en"))
        )

        assertEquals(mapOf("pref_qs_tile_mode" to "1"), plan.settings)
        assertEquals(1, plan.skippedSettings)
    }

    @Test
    fun `a setting with a blank key is skipped`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(settings = mapOf("" to "value", "pref_language" to "ru"))
        )

        assertEquals(mapOf("pref_language" to "ru"), plan.settings)
        assertEquals(1, plan.skippedSettings)
    }

    @Test
    fun `a mimicry preset whose name is already stored is skipped in any case`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(mimicryPresets = listOf(preset("HAPP"), preset("Fresh"))),
            NearbyPackageImportPlan.Snapshot(mimicryPresetNames = setOf("Happ"))
        )

        assertEquals(listOf("Fresh"), plan.mimicryPresets.map { it.name })
        assertEquals(1, plan.skippedMimicryPresets)
    }

    @Test
    fun `a mimicry preset without a name is skipped`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(mimicryPresets = listOf(preset(""), preset("   ")))
        )

        assertTrue(plan.isEmpty)
        assertEquals(2, plan.skippedMimicryPresets)
    }

    @Test
    fun `a mimicry preset name arrives trimmed`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(mimicryPresets = listOf(preset("  Happ  ", userAgent = "agent")))
        )

        assertEquals(listOf("Happ"), plan.mimicryPresets.map { it.name })
        assertEquals(listOf("agent"), plan.mimicryPresets.map { it.userAgent })
    }

    @Test
    fun `a profile keeps a subscription that is here or arrives with the package`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(
                profiles = listOf(
                    node(remarks = "local-sub", server = "node1.example.com", subId = "sub-local"),
                    node(remarks = "incoming-sub", server = "node2.example.com", subId = "sub-guid-1")
                ),
                subscriptions = listOf(subscription("sub-guid-1"))
            ),
            NearbyPackageImportPlan.Snapshot(subscriptionIds = setOf("sub-local"))
        )

        assertEquals(listOf("sub-local", "sub-guid-1"), plan.profiles.map { it.subscriptionId })
        assertEquals(0, plan.reassignedProfiles)
    }

    @Test
    fun `a profile pointing at an unknown subscription moves to the default group`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(profiles = listOf(node(remarks = "stray", server = "node1.example.com", subId = "sub-of-peer")))
        )

        assertEquals(listOf(""), plan.profiles.map { it.subscriptionId })
        assertEquals(1, plan.reassignedProfiles)
        assertEquals(0, plan.skippedProfiles)
    }

    @Test
    fun `a blank subscription id is left alone and is not a reassignment`() {
        val plan = NearbyPackageImportPlan.plan(
            packageOf(profiles = listOf(node(remarks = "group-less", server = "node1.example.com", subId = "")))
        )

        assertEquals(listOf(""), plan.profiles.map { it.subscriptionId })
        assertEquals(0, plan.reassignedProfiles)
    }

    @Test
    fun `importing a package twice keeps the reassignment stable`() {
        val dto = packageOf(profiles = listOf(node(remarks = "stray", server = "node1.example.com", subId = "sub-of-peer")))
        val first = NearbyPackageImportPlan.plan(dto)

        val second = NearbyPackageImportPlan.plan(dto, snapshotAfter(first))

        assertTrue(second.isEmpty)
        assertEquals(1, second.skippedProfiles)
        assertEquals(0, second.reassignedProfiles)
    }
}
