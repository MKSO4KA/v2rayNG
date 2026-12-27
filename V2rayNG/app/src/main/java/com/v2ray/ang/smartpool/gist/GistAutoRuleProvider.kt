package com.v2ray.ang.smartpool.gist

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AngApplication
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.gist.GistBlacklistItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.service.QuickTileResolver
import com.v2ray.ang.smartpool.AutoGroupMatcher
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.SmartPoolManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

/**
 * Auto rules coming from a Gist, ported by behaviour from the master branch `GistRuleProvider`.
 *
 * In clean-core a rule becomes an [EConfigType.SMART_POOL] profile, exactly like
 * [GistSyncManager.syncRulesToSmartPool] does for the global Gist rules, so both paths share one
 * pool representation and the balancer treats every auto group the same way.
 *
 * Network access is a parameter ([fetch]) so the parsing, the cache handling and the rule to
 * profile mapping are all testable on the JVM without a real Gist.
 */
object GistAutoRuleProvider {

    private const val TAG = SmartPoolConstants.TAG

    /**
     * Values stored in `ProfileItem.smartPoolPolicyType`; they match the policy list of the
     * SmartPool screen (`lowest_latency`, `random`, `round_robin`).
     */
    const val POLICY_LOWEST_LATENCY = "lowest_latency"
    const val POLICY_RANDOM = "random"
    const val POLICY_ROUND_ROBIN = "round_robin"

    /** Shape of one rule inside the Gist rules JSON. Unknown fields are ignored by Gson. */
    data class GistRuleDto(
        val remarks: String? = null,
        val regex: String? = null,
        val strategy: String? = null,
        val tolerance: Double? = null,
        val interval: String? = null,
        val routingPacks: List<String>? = null
    )

    /** Outcome of [resolveRules]: the rules to materialise plus a fresh Gist payload, if any. */
    data class RuleResolution(
        val rules: List<AutoGroupRule> = emptyList(),
        val cacheJson: String? = null,
        val fromCache: Boolean = false
    )

    /** Master numbering: `least load` → 1, `random` → 2, `round robin` → 3, everything else → 0. */
    fun mapStrategyToType(strategy: String?): String = when (strategy?.trim()?.lowercase()) {
        "least load", "least_load", "lowest_load" -> AutoGroupRule.TYPE_LEAST_LOAD
        "random" -> AutoGroupRule.TYPE_RANDOM
        "round robin", "round_robin" -> AutoGroupRule.TYPE_ROUND_ROBIN
        else -> AutoGroupRule.TYPE_LEAST_PING
    }

    /** Rule type to the SmartPool policy name. clean-core has no separate least-load policy. */
    fun policyTypeFor(type: String?): String = when (type?.trim()) {
        AutoGroupRule.TYPE_RANDOM -> POLICY_RANDOM
        AutoGroupRule.TYPE_ROUND_ROBIN -> POLICY_ROUND_ROBIN
        else -> POLICY_LOWEST_LATENCY
    }

    fun cacheBusterUrl(url: String): String {
        val separator = if (url.contains("?")) "&" else "?"
        return "$url${separator}nocache=${System.currentTimeMillis()}"
    }

    internal fun fetchGistContent(url: String): String? = runCatching {
        GistSyncManager.fetchUrlContent(url)
    }.onFailure {
        LogUtil.e(TAG, "[GistAutoRule] Failed to fetch Gist content", it)
    }.getOrNull()

    /**
     * Parses the Gist rules JSON into rules. Returns `null` for blank or broken JSON, mirroring
     * master, so callers can tell "no rules" from "could not parse".
     */
    fun parseRulesFromJson(json: String): List<AutoGroupRule>? {
        if (json.isBlank()) return null
        val dtos = runCatching { JsonUtil.fromJson(json, Array<GistRuleDto>::class.java) }
            .onFailure { LogUtil.e(TAG, "[GistAutoRule] Failed to parse rules JSON", it) }
            .getOrNull() ?: return null
        return dtos.mapNotNull { dto ->
            val remarks = dto.remarks?.trim().orEmpty()
            val regex = dto.regex?.trim().orEmpty()
            if (remarks.isBlank() || regex.isBlank()) return@mapNotNull null
            AutoGroupRule(
                id = Utils.getUuid(),
                remarks = remarks,
                regex = regex,
                type = mapStrategyToType(dto.strategy),
                tolerance = dto.tolerance ?: AutoGroupRule.DEFAULT_TOLERANCE,
                interval = dto.interval?.takeIf { it.isNotBlank() } ?: AutoGroupRule.DEFAULT_INTERVAL,
                isFromGist = true,
                routingPackIds = dto.routingPacks
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    ?.takeIf { it.isNotEmpty() }
                    ?.joinToString(",")
            )
        }
    }

    /**
     * Fetches the rules and returns them together with the raw payload to cache.
     * `null to null` when the URL is blank, the fetch fails or the payload does not parse.
     */
    fun fetchAndParseRules(
        url: String,
        fetch: (String) -> String? = ::fetchGistContent
    ): Pair<List<AutoGroupRule>?, String?> {
        if (url.isBlank()) return null to null
        val json = runCatching { fetch(cacheBusterUrl(url)) }.getOrNull()
        if (json.isNullOrBlank()) return null to null
        val rules = parseRulesFromJson(json) ?: return null to null
        return rules to json
    }

    /**
     * Collects the rules of a subscription: local (hand-made) rules plus the Gist ones, either
     * freshly fetched or, when the fetch fails, taken from the cached `lastGistRulesJson`.
     * A blank Gist URL means "no Gist rules at all", cache included — same as master.
     */
    fun resolveRules(
        localRules: List<AutoGroupRule>,
        gistUrl: String?,
        cachedJson: String?,
        fetch: (String) -> String? = ::fetchGistContent
    ): RuleResolution {
        val local = localRules.filter { !it.isFromGist }
        val url = gistUrl?.trim().orEmpty()
        if (url.isBlank()) return RuleResolution(rules = local)

        val (fetched, json) = fetchAndParseRules(url, fetch)
        if (fetched != null && json != null) {
            return RuleResolution(rules = local + fetched, cacheJson = json)
        }
        val cached = parseRulesFromJson(cachedJson.orEmpty()).orEmpty()
        return RuleResolution(rules = local + cached, fromCache = cached.isNotEmpty())
    }

    /**
     * Builds (or updates) the [EConfigType.SMART_POOL] profile of a rule. A pool profile created
     * here lives in the SmartPool group, targets [targetSubId] and routes through the dispatcher.
     */
    fun buildPoolProfile(
        rule: AutoGroupRule,
        base: ProfileItem? = null,
        targetSubId: String = ""
    ): ProfileItem {
        val profile = base ?: ProfileItem.create(EConfigType.SMART_POOL)
        profile.remarks = rule.remarks
        profile.subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
        profile.server = AppConfig.LOOPBACK
        profile.serverPort = SmartPoolConstants.DISPATCHER_PORT.toString()
        profile.smartPoolFilterRegex = rule.regex
        profile.smartPoolPolicyType = policyTypeFor(rule.type)
        profile.smartPoolInterval = rule.interval?.takeIf { it.isNotBlank() } ?: AutoGroupRule.DEFAULT_INTERVAL
        profile.smartPoolTolerance = rule.tolerance ?: AutoGroupRule.DEFAULT_TOLERANCE
        // Always written: a blank value means "all groups" and must override an inherited scope,
        // while a pool that is rebuilt without a scope keeps the one it already carries.
        profile.smartPoolTargetSubId = targetSubId.ifBlank { base?.smartPoolTargetSubId.orEmpty() }
        profile.smartPoolRuleId = rule.id.trim().ifEmpty { base?.smartPoolRuleId }
        // Only a rule that names packs replaces the choice; otherwise the pool keeps what it has.
        rule.routingPackIds?.trim()?.takeIf { it.isNotBlank() }?.let { profile.smartPoolRoutingPackIds = it }
        return profile
    }

    /**
     * Maps [rules] onto the profiles to write, without touching anything already stored.
     *
     * A pool profile belongs to a rule by its provenance marker
     * [ProfileItem.smartPoolRuleId]: the rule reuses the pool that carries its own id, so a renamed
     * rule renames its pool instead of leaving an orphan. A pool created by hand, by the global
     * Gist sync or by another rule has no such marker, and a rule never takes it over — the rule
     * is skipped and logged instead, because two pool profiles with the same remarks would be
     * collapsed by [SmartPoolManager.reconcileSmartPoolProfiles] and one of them lost. A rule
     * without an id has no provenance to claim and keeps the earlier remarks matching.
     *
     * Profiles of any other type are never returned and never modified, and a rule that matches no
     * candidate node produces no pool at all, as in master.
     */
    fun planPoolProfiles(
        rules: List<AutoGroupRule>,
        existingProfiles: List<Pair<String, ProfileItem>>,
        candidates: List<ProfileItem>,
        targetSubId: String = ""
    ): List<Pair<String, ProfileItem>> {
        if (rules.isEmpty()) return emptyList()
        val existingPools = existingProfiles.filter { it.second.configType == EConfigType.SMART_POOL }
        val validCandidates = candidates.filter { AutoGroupMatcher.isValidForAutoGroup(it) }
        val planned = mutableListOf<Pair<String, ProfileItem>>()
        val plannedRemarks = mutableSetOf<String>()

        for (rule in rules) {
            if (rule.remarks.isBlank() || rule.regex.isBlank()) continue
            if (!plannedRemarks.add(rule.remarks)) continue
            if (validCandidates.none { AutoGroupMatcher.matchProfile(it, rule.regex) }) continue

            val ruleId = rule.id.trim()
            val owned = if (ruleId.isEmpty()) null else existingPools.firstOrNull { it.second.smartPoolRuleId == ruleId }
            val byRemarks = existingPools.firstOrNull { it.second.remarks == rule.remarks }
            val reusable = owned ?: when {
                ruleId.isEmpty() -> byRemarks?.takeIf { it.second.smartPoolRuleId.isNullOrBlank() }
                else -> null
            }
            if (byRemarks != null && byRemarks.first != reusable?.first.orEmpty()) {
                LogUtil.w(
                    TAG,
                    "[GistAutoRule] Rule '${rule.remarks}' skipped: remarks already used by a pool that is not its own"
                )
                continue
            }
            planned.add(reusable?.first.orEmpty() to buildPoolProfile(rule, reusable?.second, targetSubId))
        }
        return planned
    }

    /**
     * Pool profiles created by the auto rules of [targetSubId] whose rule is gone: the provenance
     * marker [ProfileItem.smartPoolRuleId] is set, the pool is scoped to [targetSubId], and no
     * rule of [rules] carries that id any more. Pools created by hand or by any other source carry
     * no marker, and pools of another subscription carry another [ProfileItem.smartPoolTargetSubId],
     * so the cleanup never reaches them.
     */
    fun stalePoolGuids(
        rules: List<AutoGroupRule>,
        existingProfiles: List<Pair<String, ProfileItem>>,
        targetSubId: String = ""
    ): List<String> {
        if (targetSubId.isBlank()) return emptyList()
        val keptRuleIds = rules.map { it.id.trim() }.filter { it.isNotEmpty() }.toSet()
        return existingProfiles
            .filter { (guid, profile) ->
                guid.isNotBlank() &&
                    profile.configType == EConfigType.SMART_POOL &&
                    !profile.smartPoolRuleId.isNullOrBlank() &&
                    profile.smartPoolRuleId !in keptRuleIds &&
                    profile.smartPoolTargetSubId == targetSubId
            }
            .map { it.first }
    }

    /**
     * Keeps the ids of the Gist rules that were already stored, matched by remarks and regex, so a
     * refreshed Gist payload does not change the domain id of an unchanged rule: the pool profile
     * of a rule is addressed by that id, and a local rule keeps the id it was stored with.
     */
    fun stabilizeRuleIds(previous: List<AutoGroupRule>, incoming: List<AutoGroupRule>): List<AutoGroupRule> {
        val previousGist = previous.filter { it.isFromGist && it.id.isNotBlank() }
        if (previousGist.isEmpty()) return incoming
        return incoming.map { rule ->
            if (!rule.isFromGist) return@map rule
            val kept = previousGist.firstOrNull { it.remarks == rule.remarks && it.regex == rule.regex }?.id
            if (kept != null) rule.copy(id = kept) else rule
        }
    }

    /** Fetches a blocklist Gist payload; `null` when the URL is blank or the fetch gives nothing. */
    fun fetchBlocklistContent(
        url: String,
        fetch: (String) -> String? = ::fetchGistContent
    ): String? {
        if (url.isBlank()) return null
        return runCatching { fetch(cacheBusterUrl(url)) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Refreshes the cached blocklist of a subscription. The payload is validated against the
     * shared [GistBlacklistItem] schema that [GistSyncManager.parseBlacklistJson] uses and then
     * stored verbatim in `SubscriptionItem.lastBlocklistJson`.
     *
     * @return true when a new payload replaced the cache.
     */
    fun syncBlocklist(
        subId: String,
        fetch: (String) -> String? = ::fetchGistContent
    ): Boolean {
        if (subId.isBlank() || !MmkvManager.isInitialized) return false
        val subItem = MmkvManager.decodeSubscription(subId) ?: return false
        val url = subItem.blocklistGistUrl?.trim().orEmpty()
        if (url.isBlank()) return false

        val json = fetchBlocklistContent(url, fetch) ?: return false
        val parsed = JsonUtil.fromJsonSafe(json, Array<GistBlacklistItem>::class.java) ?: return false
        if (subItem.lastBlocklistJson == json) return false

        subItem.lastBlocklistJson = json
        MmkvManager.encodeSubscription(subId, subItem)
        LogUtil.i(TAG, "[GistAutoRule] Blocklist cached for subscription: ${parsed.size} patterns")
        return true
    }

    /**
     * Ensures the [EConfigType.SMART_POOL] profiles of the auto rules of a subscription: resolves
     * the rules (local + Gist, cache as fallback), stores them back into the subscription and
     * writes the pools they map to. Pools created earlier by the rules of this subscription whose
     * rule is gone are removed ([stalePoolGuids]); pools created by hand are never touched.
     *
     * Safe with a blank/sub-unknown id, without a Gist URL, without a cache and with broken JSON:
     * nothing is written and 0 is returned. An empty rule set cleans up the pools of the removed
     * rules only when the resolution is trustworthy (no Gist configured, a fresh payload or a
     * parsed cache), so a failed fetch cannot wipe the pools of a subscription.
     *
     * @return the number of pool profiles written.
     */
    fun ensureSmartPoolRulesFor(
        subId: String,
        fetch: (String) -> String? = ::fetchGistContent
    ): Int {
        if (subId.isBlank() || !MmkvManager.isInitialized) return 0
        val subItem = MmkvManager.decodeSubscription(subId) ?: return 0

        val resolution = resolveRules(
            localRules = subItem.autoGroupRules,
            gistUrl = subItem.autoGroupGistUrl,
            cachedJson = subItem.lastGistRulesJson,
            fetch = fetch
        )
        val rules = stabilizeRuleIds(subItem.autoGroupRules, resolution.rules)
        val gistConfigured = !subItem.autoGroupGistUrl.isNullOrBlank()
        val resolvedTrustworthy = !gistConfigured || resolution.cacheJson != null || resolution.fromCache
        if (rules.isEmpty() && !resolvedTrustworthy) return 0

        var changed = false
        if (resolution.cacheJson != null && resolution.cacheJson != subItem.lastGistRulesJson) {
            subItem.lastGistRulesJson = resolution.cacheJson
            changed = true
        }
        if (subItem.autoGroupRules != rules) {
            subItem.autoGroupRules = rules.toMutableList()
            changed = true
        }
        if (changed) MmkvManager.encodeSubscription(subId, subItem)

        SmartPoolManager.ensureSmartPoolGroup()

        val candidates = MmkvManager.decodeServerList(subId)
            .mapNotNull { guid -> MmkvManager.decodeServerConfig(guid) }
        val existingProfiles = MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)
            .mapNotNull { guid -> MmkvManager.decodeServerConfig(guid)?.let { guid to it } }

        val planned = planPoolProfiles(rules, existingProfiles, candidates, subId)
        planned.forEach { (guid, profile) -> MmkvManager.encodeServerConfig(guid, profile) }

        val stale = stalePoolGuids(rules, existingProfiles, subId)
        stale.forEach { MmkvManager.removeServer(it) }
        LogUtil.i(
            TAG,
            "[GistAutoRule] SmartPool profiles ensured from auto rules: ${planned.size}, stale removed: ${stale.size}"
        )
        return planned.size
    }

    /**
     * The regex the Quick Tile has to use for the rule selected in the tile settings: the rule
     * whose remarks are [savedRemarks], or `null` when there is no such rule or it has no regex.
     */
    fun quickTileRegexFor(rules: List<AutoGroupRule>, savedRemarks: String?): String? {
        val remarks = savedRemarks?.trim().orEmpty()
        if (remarks.isEmpty()) return null
        return rules.firstOrNull { it.remarks == remarks }?.regex?.takeIf { it.isNotBlank() }
    }

    /**
     * Refreshes the Quick Tile Gist data: the regex of the selected rule (mode `4` only) and the
     * cached blocklist payload (`PREF_QS_TILE_BLOCKLIST_JSON`), both read through [fetch]. After
     * a change the global Quick Tile pool is rewritten from the new settings and a running daemon
     * is asked to restart, so the new filter is used without a manual action.
     *
     * Safe without a Gist URL, without a selected rule and with broken JSON: nothing is written
     * and `false` is returned.
     *
     * @return true when a stored setting changed.
     */
    fun syncQuickTileGists(fetch: (String) -> String? = ::fetchGistContent): Boolean {
        if (!MmkvManager.isInitialized) return false

        val mode = MmkvManager.decodeSettingsString(
            AppConfig.PREF_QS_TILE_MODE,
            QuickTileResolver.MODE_LAST_SELECTED
        ).orEmpty()
        val rulesUrl = MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_GIST_URL, "").orEmpty()
        val blocklistUrl = MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_BLOCKLIST_URL, "").orEmpty()

        var changed = false

        if (mode.trim() == QuickTileResolver.MODE_GIST && rulesUrl.isNotBlank()) {
            val (rules, _) = fetchAndParseRules(rulesUrl, fetch)
            val regex = rules?.let {
                quickTileRegexFor(it, MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_RULE_REMARKS, ""))
            }
            if (regex != null && regex != MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_VAL, "")) {
                if (MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_VAL, regex)) changed = true
            }
        }

        if (blocklistUrl.isNotBlank()) {
            val json = fetchBlocklistContent(blocklistUrl, fetch)
            if (!json.isNullOrBlank() &&
                json != MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_BLOCKLIST_JSON, "")
            ) {
                if (MmkvManager.encodeSettings(AppConfig.PREF_QS_TILE_BLOCKLIST_JSON, json)) changed = true
            }
        }

        if (!changed) return false

        val poolWritten = refreshQuickTileGlobalPool()
        LogUtil.i(TAG, "[GistAutoRule] Quick Tile gist data updated, global pool refreshed=$poolWritten")
        LauncherManager.restartService(AngApplication.application)
        return true
    }

    /**
     * Writes the global Quick Tile pool from the stored tile settings when
     * [QuickTileResolver.planGlobalPool] says it has to be written.
     */
    private fun refreshQuickTileGlobalPool(): Boolean {
        val snapshot = QuickTileResolver.Snapshot(
            mode = MmkvManager.decodeSettingsString(
                AppConfig.PREF_QS_TILE_MODE,
                QuickTileResolver.MODE_LAST_SELECTED
            ).orEmpty(),
            value = MmkvManager.decodeSettingsString(AppConfig.PREF_QS_TILE_VAL, "").orEmpty(),
            interval = MmkvManager.decodeSettingsString(
                AppConfig.PREF_QS_TILE_INTERVAL,
                QuickTileResolver.DEFAULT_INTERVAL
            ).orEmpty(),
            toleranceText = MmkvManager.decodeSettingsString(
                AppConfig.PREF_QS_TILE_TOLERANCE,
                QuickTileResolver.DEFAULT_TOLERANCE.toString()
            ).orEmpty(),
            profiles = MmkvManager.decodeAllServerList().mapNotNull { guid ->
                MmkvManager.decodeServerConfig(guid)?.let { guid to it }
            }
        )
        val planned = QuickTileResolver.planGlobalPool(snapshot) ?: return false
        MmkvManager.encodeServerConfig(planned.first, planned.second)
        return true
    }
}
