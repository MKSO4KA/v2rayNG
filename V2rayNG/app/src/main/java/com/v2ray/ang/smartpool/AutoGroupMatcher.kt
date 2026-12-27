package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType

/**
 * Pure (JVM-testable) auto-group rule matching, ported by behaviour from the master branch
 * `handler/AutoOutboundBuilder.kt`.
 *
 * In clean-core an auto group is an [EConfigType.SMART_POOL] profile with `smartPoolFilterRegex`,
 * so the master's policy-group config type has no counterpart here and is not introduced.
 *
 * Node selection reuses [SmartPoolNodeFilter] (validity, deduplication) and [SmartRegexMatcher]
 * (regex compilation), so the UI preview and the balancer always pick the same nodes.
 */
object AutoGroupMatcher {

    private const val GENERIC_FLAG_SHORTHAND = "{flag}"
    private const val FLAG_EMOJI_RANGE = "[\\uD83C\\uDDE6-\\uD83C\\uDDFF]{2}"

    /**
     * Replaces the human-friendly shorthands with their unicode equivalents:
     * `{flag}` becomes any regional-indicator pair, `{flag:XX}` a concrete country flag.
     *
     * `{flag:XX}` keeps the country synonyms that [SmartRegexMatcher] already understands
     * (flag emoji, "Russia"/"Россия"/"RU", ...) instead of master's emoji-only replacement,
     * so the Gist rules that rely on those synonyms keep matching.
     */
    fun expandFlagShorthands(regex: String): String {
        val withGenericFlag = regex.replace(GENERIC_FLAG_SHORTHAND, FLAG_EMOJI_RANGE)
        return SmartRegexMatcher.expandFlagMacros(withGenericFlag)
    }

    /** The haystack an auto-group rule matches against: `"[TYPE] remarks"`. */
    fun profileHaystack(profile: ProfileItem): String = "[${profile.configType.name}] ${profile.remarks}"

    /**
     * A profile may be matched by an auto group: it is a real proxy node with a routable endpoint.
     * SmartPool groups and CUSTOM configs are never routed through the balancer, which is what
     * `SmartPoolManager.getValidPoolCandidates` used to exclude before this predicate existed.
     */
    fun isValidForAutoGroup(profile: ProfileItem?): Boolean {
        if (profile == null) return false
        if (profile.configType == EConfigType.SMART_POOL || profile.configType == EConfigType.CUSTOM) return false
        return SmartPoolNodeFilter.isValidProxyNode(profile)
    }

    /** Compiles an auto-group filter: flag shorthands expanded, then [SmartRegexMatcher] normalization. */
    fun compileFilter(filter: String?): Regex? {
        if (filter.isNullOrBlank()) return null
        return SmartRegexMatcher.compileSafe(expandFlagShorthands(filter))
    }

    /**
     * Master-compatible matcher: [processedRegex] is the shorthand-expanded pattern and [regex] its
     * compiled form.
     *
     * A profile matches when the pattern matches either the `"[TYPE] remarks"` haystack or the bare
     * [ProfileItem.remarks]; the check is additive, so rules without anchors behave as before while
     * anchored rules such as `^🇩🇪`, `^Russia` or `^(?=.*{flag:RU})…$` start working.
     *
     * A `null` [regex] means the pattern did not compile: the filter is treated as not set, every
     * profile matches (the broken pattern is reported once by [SmartRegexMatcher.compileSafe]).
     */
    fun matchProfile(profile: ProfileItem, processedRegex: String, regex: Regex?): Boolean {
        if (regex == null) return true
        return regex.containsMatchIn(profileHaystack(profile)) || regex.containsMatchIn(profile.remarks)
    }

    /** Blank filter and a pattern that does not compile both match every profile. */
    fun matchProfile(profile: ProfileItem, filter: String?): Boolean {
        if (filter.isNullOrBlank()) return true
        val processed = expandFlagShorthands(filter)
        return matchProfile(profile, processed, SmartRegexMatcher.compileSafe(processed))
    }

    /**
     * The filtered, deduplicated list of profiles an auto group would use, in the exact form it
     * feeds the balancer: valid proxy nodes, optionally scoped to [targetSubId], then matched by
     * [filter] against `"[TYPE] remarks"` or `remarks`, and deduplicated by physical endpoint.
     *
     * Pure counterpart of the Mmkv-bound `SmartPoolManager.getValidPoolCandidates`.
     */
    fun getFilteredRoutingProxies(
        profiles: List<ProfileItem>,
        filter: String? = null,
        targetSubId: String? = null
    ): List<ProfileItem> {
        val candidates = profiles
            .filter { isValidForAutoGroup(it) }
            .filter { targetSubId.isNullOrBlank() || it.subscriptionId == targetSubId }
        val matched = if (filter.isNullOrBlank()) {
            candidates
        } else {
            val processed = expandFlagShorthands(filter)
            val regex = SmartRegexMatcher.compileSafe(processed)
            candidates.filter { matchProfile(it, processed, regex) }
        }
        return SmartPoolNodeFilter.filterAndDeduplicate(matched, null)
    }
}
