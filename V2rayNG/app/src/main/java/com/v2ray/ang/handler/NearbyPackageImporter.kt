package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

/**
 * The storage side of Nearby sharing: hands a received [NearbyPackageDto] to
 * [NearbyPackageImportPlan], writes the resulting plan through [MmkvManager], and collects the
 * package this device sends out.
 *
 * Every decision — what is new, what is a duplicate, which profile loses its subscription id —
 * belongs to [NearbyPackageImportPlan]; this object only reads the snapshot and performs the
 * writes, and reports the counts the screen shows once the import is done.
 */
object NearbyPackageImporter {

    /** What an import did to this device. */
    data class Result(
        val addedProfiles: Int,
        val skippedProfiles: Int,
        val reassignedProfiles: Int,
        val addedSubscriptions: Int,
        val skippedSubscriptions: Int,
        val addedSettings: Int,
        val skippedSettings: Int,
        val addedMimicryPresets: Int,
        val skippedMimicryPresets: Int,
    ) {
        val added: Int
            get() = addedProfiles + addedSubscriptions + addedSettings + addedMimicryPresets
        val skipped: Int
            get() = skippedProfiles + skippedSubscriptions + skippedSettings + skippedMimicryPresets
        val isEmpty: Boolean
            get() = added == 0 && skipped == 0
    }

    /**
     * This device as a package, ready for [NearbyPackageCodec.encode], or `null` while storage is
     * not initialised (the device booted into a process that never called
     * [MmkvManager.initialize]).
     *
     * The settings map is empty, as it was in `master`: settings carry device-local switches and
     * no list of safe keys exists, so they are not shipped. Profiles keep the order of the group
     * indexes, subscriptions keep the order of the subscription list.
     */
    fun collect(): NearbyPackageDto? {
        if (!MmkvManager.isInitialized) return null
        return NearbyPackageDto(
            profiles = storedProfiles(),
            subscriptions = MmkvManager.decodeSubscriptions(),
            settings = emptyMap(),
            mimicryPresets = MmkvManager.decodeMimicryPresets()
        )
    }

    /**
     * Applies [dto] without duplicating what this device already has, and returns what was added
     * and what was skipped; `null` while storage is not initialised.
     */
    fun import(dto: NearbyPackageDto): Result? {
        if (!MmkvManager.isInitialized) return null

        val plan = NearbyPackageImportPlan.plan(dto, snapshot(dto))
        plan.subscriptions.forEach { MmkvManager.encodeSubscription(it.guid, it.subscription) }
        plan.profiles.forEach { MmkvManager.encodeServerConfig(Utils.getUuid(), it) }
        plan.settings.forEach { (key, value) -> MmkvManager.encodeSettings(key, value) }
        if (plan.mimicryPresets.isNotEmpty()) {
            MmkvManager.encodeMimicryPresets(MmkvManager.decodeMimicryPresets() + plan.mimicryPresets)
        }

        val result = Result(
            addedProfiles = plan.profiles.size,
            skippedProfiles = plan.skippedProfiles,
            reassignedProfiles = plan.reassignedProfiles,
            addedSubscriptions = plan.subscriptions.size,
            skippedSubscriptions = plan.skippedSubscriptions,
            addedSettings = plan.settings.size,
            skippedSettings = plan.skippedSettings,
            addedMimicryPresets = plan.mimicryPresets.size,
            skippedMimicryPresets = plan.skippedMimicryPresets
        )
        LogUtil.i(
            AppConfig.TAG,
            "Nearby import: +${result.addedProfiles}/-${result.skippedProfiles} profiles, " +
                "+${result.addedSubscriptions}/-${result.skippedSubscriptions} subscriptions, " +
                "+${result.addedSettings}/-${result.skippedSettings} settings, " +
                "+${result.addedMimicryPresets}/-${result.skippedMimicryPresets} presets"
        )
        return result
    }

    private fun snapshot(dto: NearbyPackageDto): NearbyPackageImportPlan.Snapshot =
        NearbyPackageImportPlan.Snapshot(
            profiles = storedProfiles(),
            subscriptionIds = MmkvManager.decodeSubscriptions().mapTo(HashSet()) { it.guid },
            settings = dto.settings.orEmpty().keys.associateWith { MmkvManager.decodeSettingsString(it) },
            mimicryPresetNames = MmkvManager.decodeMimicryPresets().mapTo(HashSet()) { it.name }
        )

    private fun storedProfiles() = MmkvManager.decodeAllServerList().mapNotNull { MmkvManager.decodeServerConfig(it) }
}
