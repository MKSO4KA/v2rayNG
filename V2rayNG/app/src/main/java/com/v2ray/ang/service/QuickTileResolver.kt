package com.v2ray.ang.service

import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.gist.GistAutoRuleProvider

/**
 * Decides which profile the Quick Settings tile has to start, for every tile mode.
 *
 * The resolver is pure: it never reads settings or profiles by itself, the caller hands over a
 * [Snapshot] read once from storage (and the already measured [Snapshot.bestPingGuid], which
 * depends on the delays of the last ping test). Every branch is therefore covered by a JVM test,
 * which is what `service/AGENTS.md` asks for a deterministic lifecycle decision.
 *
 * Modes: `0` last selected profile (the current selection is kept), `1` Smart Pool profile,
 * `2` server with the best ping, `3` global regex pool, `4` global pool fed by a Gist rule.
 * Modes `3` and `4` route through one [EConfigType.SMART_POOL] profile whose remarks are
 * [GLOBAL_TARGET_REMARKS]; [planGlobalPool] builds and refreshes it from the settings snapshot.
 */
object QuickTileResolver {

    const val MODE_LAST_SELECTED = "0"
    const val MODE_SMART_POOL = "1"
    const val MODE_BEST_PING = "2"
    const val MODE_REGEX = "3"
    const val MODE_GIST = "4"

    /** Identity of the single pool profile the regex and Gist modes start. */
    const val GLOBAL_TARGET_REMARKS = "Global QS Target"

    const val DEFAULT_INTERVAL = "3m"
    const val DEFAULT_TOLERANCE = 50.0

    /**
     * Everything the resolver works on, read once by the caller.
     *
     * [profiles] is the stored profile list as guid to config pairs; [smartPoolGuids] is the
     * Smart Pool group content, which takes precedence for mode `1`.
     */
    data class Snapshot(
        val mode: String = MODE_LAST_SELECTED,
        val value: String = "",
        val targetGuid: String = "",
        val selectedGuid: String? = null,
        val bestPingGuid: String? = null,
        val interval: String = DEFAULT_INTERVAL,
        val toleranceText: String = DEFAULT_TOLERANCE.toString(),
        val smartPoolGuids: List<String> = emptyList(),
        val profiles: List<Pair<String, ProfileItem>> = emptyList()
    )

    fun normalizedInterval(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_INTERVAL

    fun normalizedTolerance(raw: String?): Double =
        raw?.trim()?.toDoubleOrNull() ?: DEFAULT_TOLERANCE

    /**
     * The guid the tile must select, or `null` when the current selection has to stay untouched.
     *
     * `null` is returned for mode `0` (that is its meaning: keep the last selected profile), for
     * mode `2` when no server has a measured delay, for mode `1` when there is no Smart Pool
     * profile at all, and for modes `3`/`4` when neither the global pool nor a best-ping server
     * can be resolved.
     */
    fun resolveTarget(snapshot: Snapshot): String? = when (snapshot.mode.trim()) {
        MODE_SMART_POOL -> resolveSmartPool(snapshot)
        MODE_BEST_PING -> snapshot.bestPingGuid?.takeIf { it.isNotBlank() }
        MODE_REGEX, MODE_GIST -> resolveGlobalPool(snapshot) ?: snapshot.bestPingGuid?.takeIf { it.isNotBlank() }
        else -> null
    }

    /**
     * The global pool profile to write for modes `3`/`4`, or `null` when there is nothing to write:
     * the mode does not use the global pool, the regex is blank, or the stored pool already
     * carries exactly the desired settings.
     *
     * A blank guid in the returned pair means "a new profile" — storage assigns the guid. An
     * existing pool keeps its guid and every field the pool settings do not own (port limit,
     * validation method, description and so on).
     */
    fun planGlobalPool(snapshot: Snapshot): Pair<String, ProfileItem>? {
        val mode = snapshot.mode.trim()
        if (mode != MODE_REGEX && mode != MODE_GIST) return null
        val regex = snapshot.value.trim()
        if (regex.isBlank()) return null

        val desired = GistAutoRuleProvider.buildPoolProfile(globalRule(regex, snapshot))
        val existing = globalPool(snapshot) ?: return "" to desired
        if (existing.second.samePoolSettings(desired)) return null

        existing.second.applyPoolSettings(desired)
        return existing.first to existing.second
    }

    /** [snapshot] with [written] (guid to profile) put in place, so a second resolve sees it. */
    fun withProfile(snapshot: Snapshot, written: Pair<String, ProfileItem>): Snapshot {
        val others = snapshot.profiles.filter { it.first != written.first }
        return snapshot.copy(profiles = others + written)
    }

    private fun resolveSmartPool(snapshot: Snapshot): String? {
        val target = snapshot.targetGuid.trim()
        if (target.isNotEmpty() && snapshot.profiles.firstOrNull { it.first == target }?.second?.configType == EConfigType.SMART_POOL) {
            return target
        }
        snapshot.smartPoolGuids.firstOrNull { it.isNotBlank() }?.let { return it }
        return snapshot.profiles.firstOrNull { it.second.configType == EConfigType.SMART_POOL }?.first
    }

    private fun resolveGlobalPool(snapshot: Snapshot): String? {
        if (snapshot.value.isBlank()) return null
        return globalPool(snapshot)?.first
    }

    private fun globalPool(snapshot: Snapshot): Pair<String, ProfileItem>? =
        snapshot.profiles.firstOrNull {
            it.second.configType == EConfigType.SMART_POOL && it.second.remarks == GLOBAL_TARGET_REMARKS
        }

    private fun globalRule(regex: String, snapshot: Snapshot) = AutoGroupRule(
        remarks = GLOBAL_TARGET_REMARKS,
        regex = regex,
        type = AutoGroupRule.TYPE_LEAST_PING,
        tolerance = normalizedTolerance(snapshot.toleranceText),
        interval = normalizedInterval(snapshot.interval)
    )

    private fun ProfileItem.samePoolSettings(other: ProfileItem): Boolean =
        subscriptionId == other.subscriptionId &&
            server == other.server &&
            serverPort == other.serverPort &&
            smartPoolFilterRegex == other.smartPoolFilterRegex &&
            smartPoolPolicyType == other.smartPoolPolicyType &&
            smartPoolInterval == other.smartPoolInterval &&
            smartPoolTolerance == other.smartPoolTolerance &&
            smartPoolTargetSubId == other.smartPoolTargetSubId &&
            smartPoolRoutingPackIds == other.smartPoolRoutingPackIds

    private fun ProfileItem.applyPoolSettings(other: ProfileItem) {
        subscriptionId = other.subscriptionId
        server = other.server
        serverPort = other.serverPort
        smartPoolFilterRegex = other.smartPoolFilterRegex
        smartPoolPolicyType = other.smartPoolPolicyType
        smartPoolInterval = other.smartPoolInterval
        smartPoolTolerance = other.smartPoolTolerance
        smartPoolTargetSubId = other.smartPoolTargetSubId
        smartPoolRoutingPackIds = other.smartPoolRoutingPackIds
    }
}
