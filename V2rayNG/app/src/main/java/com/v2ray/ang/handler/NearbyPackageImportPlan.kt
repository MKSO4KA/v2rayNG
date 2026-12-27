package com.v2ray.ang.handler

import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.smartpool.MimicryProfile

/**
 * Decides what a received [NearbyPackageDto] adds to this device and what it has to skip.
 *
 * The decision is pure: the caller hands over the local state it read from storage as a
 * [Snapshot], and the returned [Plan] is written by [NearbyPackageImporter]. That split is what
 * makes "the second import of the same package adds nothing" a JVM test instead of a device run.
 *
 * Identity rules, one per section:
 * - **profiles** — a [ProfileItem] carries no guid of its own (the guid is the storage key,
 *   handed out on write), so the identity is [ProfileItem.duplicateIdentity]: the project-wide
 *   "same connection" identity that ignores remarks, description, subscription, added time and
 *   config version. An entry is a duplicate when that identity matches a local profile or an
 *   earlier entry of the same package;
 * - **subscriptions** — the domain id is [SubscriptionCache.guid], the key subscriptions are
 *   stored under. A guid this device already has is skipped, and so is a blank one: there is
 *   nothing to compare it by, and the master screen would have written a fresh random guid;
 * - **settings** — only a key this device does not have yet is imported. A key that is already
 *   here keeps the local value (`master` wrote every key of the package over the local one);
 * - **mimicry presets** — the identity is the preset name, compared case-insensitively and
 *   trimmed, the same rule [MmkvManager.decodeMimicryPresetsJson] dedupes the stored list by. A
 *   name that is already stored, or blank, is skipped and an existing preset is never overwritten.
 *
 * An imported profile keeps the subscription id it arrived with when that subscription is here
 * already or comes with the same package. A profile pointing at a subscription neither side has
 * would be written into a group index no subscription lists, i.e. it would be invisible, so it is
 * moved to the default group (a blank subscription id) and counted in [Plan.reassignedProfiles].
 */
object NearbyPackageImportPlan {

    /** The local state the decision is made against, read once by the caller. */
    data class Snapshot(
        val profiles: List<ProfileItem> = emptyList(),
        val subscriptionIds: Set<String> = emptySet(),
        /** Local value per key of the incoming package; `null` means the key is absent. */
        val settings: Map<String, String?> = emptyMap(),
        val mimicryPresetNames: Set<String> = emptySet(),
    )

    /** What the import has to write, and how many entries it leaves alone. */
    data class Plan(
        val profiles: List<ProfileItem>,
        val subscriptions: List<SubscriptionCache>,
        val settings: Map<String, String>,
        val mimicryPresets: List<MimicryProfile>,
        val skippedProfiles: Int,
        val skippedSubscriptions: Int,
        val skippedSettings: Int,
        val skippedMimicryPresets: Int,
        val reassignedProfiles: Int,
    ) {
        val isEmpty: Boolean
            get() = profiles.isEmpty() && subscriptions.isEmpty() && settings.isEmpty() && mimicryPresets.isEmpty()
    }

    fun plan(dto: NearbyPackageDto, snapshot: Snapshot = Snapshot()): Plan {
        val subscriptions = planSubscriptions(dto.subscriptions.orEmpty(), snapshot.subscriptionIds)
        val knownSubscriptions = snapshot.subscriptionIds + subscriptions.added.map { it.guid }
        val profiles = planProfiles(dto.profiles.orEmpty(), snapshot.profiles, knownSubscriptions)
        val settings = planSettings(dto.settings.orEmpty(), snapshot.settings)
        val presets = planMimicryPresets(dto.mimicryPresets.orEmpty(), snapshot.mimicryPresetNames)
        return Plan(
            profiles = profiles.added,
            subscriptions = subscriptions.added,
            settings = settings.added,
            mimicryPresets = presets.added,
            skippedProfiles = profiles.skipped,
            skippedSubscriptions = subscriptions.skipped,
            skippedSettings = settings.skipped,
            skippedMimicryPresets = presets.skipped,
            reassignedProfiles = profiles.reassigned,
        )
    }

    private data class Added<T>(val added: List<T>, val skipped: Int)

    private data class PlannedProfiles(val added: List<ProfileItem>, val skipped: Int, val reassigned: Int)

    private data class PlannedSettings(val added: Map<String, String>, val skipped: Int)

    private fun planSubscriptions(incoming: List<SubscriptionCache>, localIds: Set<String>): Added<SubscriptionCache> {
        val seen = localIds.toMutableSet()
        val added = ArrayList<SubscriptionCache>()
        var skipped = 0
        incoming.forEach { subscription ->
            val guid = subscription.guid.trim()
            if (guid.isEmpty() || !seen.add(guid)) {
                skipped++
                return@forEach
            }
            added += if (guid == subscription.guid) subscription else subscription.copy(guid = guid)
        }
        return Added(added, skipped)
    }

    private fun planProfiles(
        incoming: List<ProfileItem>,
        local: List<ProfileItem>,
        knownSubscriptions: Set<String>,
    ): PlannedProfiles {
        val seen = local.mapTo(HashSet()) { it.duplicateIdentity() }
        val added = ArrayList<ProfileItem>()
        var skipped = 0
        var reassigned = 0
        incoming.forEach { profile ->
            if (!seen.add(profile.duplicateIdentity())) {
                skipped++
                return@forEach
            }
            val subscriptionId = profile.subscriptionId
            if (subscriptionId.isNotBlank() && subscriptionId !in knownSubscriptions) {
                reassigned++
                added += profile.copy(subscriptionId = "")
            } else {
                added += profile
            }
        }
        return PlannedProfiles(added, skipped, reassigned)
    }

    private fun planSettings(incoming: Map<String, String?>, local: Map<String, String?>): PlannedSettings {
        val added = linkedMapOf<String, String>()
        var skipped = 0
        incoming.forEach { (key, value) ->
            if (key.isBlank() || value == null || local[key] != null) {
                skipped++
                return@forEach
            }
            added[key] = value
        }
        return PlannedSettings(added, skipped)
    }

    private fun planMimicryPresets(
        incoming: List<MimicryProfile>,
        localNames: Set<String>,
    ): Added<MimicryProfile> {
        val seen = localNames.mapTo(HashSet()) { it.trim().lowercase() }
        val added = ArrayList<MimicryProfile>()
        var skipped = 0
        incoming.forEach { preset ->
            val name = preset.name.trim()
            if (name.isEmpty() || !seen.add(name.lowercase())) {
                skipped++
                return@forEach
            }
            added += preset.copy(name = name)
        }
        return Added(added, skipped)
    }
}
