package com.v2ray.ang.ui.subscription

import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.smartpool.AutoGroupMatcher

/**
 * Presentation rules of the auto-group rules editor: the form a rule is edited in, what makes a
 * draft invalid, how a draft maps back to [AutoGroupRule] and which proxies its filter matches now.
 *
 * Everything here is a plain function, so every branch (blank input, invalid regex, invalid
 * tolerance, editing by rule id) is covered by JVM tests without a device.
 */
object AutoGroupRulesPlan {

    /** The four strategies of a rule, in the master numbering and in the order the picker shows them. */
    val TYPE_OPTIONS: List<String> = listOf(
        AutoGroupRule.TYPE_LEAST_PING,
        AutoGroupRule.TYPE_LEAST_LOAD,
        AutoGroupRule.TYPE_RANDOM,
        AutoGroupRule.TYPE_ROUND_ROBIN
    )

    /** One rule as the editor form holds it: every field is text until the rule is saved. */
    data class Draft(
        val remarks: String = "",
        val regex: String = "",
        val type: String = AutoGroupRule.TYPE_LEAST_PING,
        val interval: String = "",
        val tolerance: String = AutoGroupRule.DEFAULT_TOLERANCE.toString()
    )

    /** What is wrong with a draft; every flag is shown next to the field it belongs to. */
    data class Errors(
        val remarks: Boolean = false,
        val regex: Boolean = false,
        val regexInvalid: Boolean = false,
        val tolerance: Boolean = false
    ) {
        val hasAny: Boolean get() = remarks || regex || regexInvalid || tolerance
    }

    /** The proxies a filter matches right now; [regexInvalid] means the pattern does not compile. */
    data class Preview(
        val nodes: List<ProfileItem> = emptyList(),
        val regexInvalid: Boolean = false
    )

    /** The form of a stored rule; an unknown strategy falls back to the default one. */
    fun draftOf(rule: AutoGroupRule): Draft = Draft(
        remarks = rule.remarks,
        regex = rule.regex,
        type = rule.type.takeIf { it in TYPE_OPTIONS } ?: AutoGroupRule.TYPE_LEAST_PING,
        interval = rule.interval.orEmpty(),
        tolerance = (rule.tolerance ?: AutoGroupRule.DEFAULT_TOLERANCE).toString()
    )

    /**
     * A rule needs a name and a regex that compiles: [com.v2ray.ang.smartpool.AutoGroupMatcher]
     * compiles the pattern the same way the balancer will, so a pattern it cannot compile would
     * match nothing sensible. Tolerance is optional, but a typed value has to be a number.
     */
    fun errorsOf(draft: Draft): Errors {
        val remarks = draft.remarks.trim()
        val regex = draft.regex.trim()
        val tolerance = draft.tolerance.trim()
        return Errors(
            remarks = remarks.isEmpty(),
            regex = regex.isEmpty(),
            regexInvalid = regex.isNotEmpty() && AutoGroupMatcher.compileFilter(regex) == null,
            tolerance = tolerance.isNotEmpty() && tolerance.toDoubleOrNull() == null
        )
    }

    /**
     * Maps a draft onto the rule to store. [id] is the domain identifier of the rule: the id of
     * the rule being edited, or a fresh one for a new rule. [existing] keeps the Gist origin of an
     * edited rule, as master kept the rule object it mutated in place.
     */
    fun toRule(draft: Draft, id: String, existing: AutoGroupRule? = null): AutoGroupRule {
        val interval = draft.interval.trim()
        return AutoGroupRule(
            id = id,
            remarks = draft.remarks.trim(),
            regex = draft.regex.trim(),
            type = draft.type.takeIf { it in TYPE_OPTIONS } ?: AutoGroupRule.TYPE_LEAST_PING,
            tolerance = draft.tolerance.trim().toDoubleOrNull() ?: AutoGroupRule.DEFAULT_TOLERANCE,
            interval = interval.ifEmpty { null },
            isFromGist = existing?.isFromGist ?: false
        )
    }

    /** Replaces the rule with the same id in place, or appends the rule when its id is new. */
    fun upsert(rules: List<AutoGroupRule>, rule: AutoGroupRule): List<AutoGroupRule> {
        val index = rules.indexOfFirst { it.id == rule.id }
        if (index < 0) return rules + rule
        return rules.toMutableList().also { it[index] = rule }
    }

    /** Drops the rule with [ruleId]; a list that has no such rule comes back unchanged. */
    fun remove(rules: List<AutoGroupRule>, ruleId: String): List<AutoGroupRule> =
        rules.filterNot { it.id == ruleId }

    /** The screen addresses a rule by its id, never by its position in the list. */
    fun findById(rules: List<AutoGroupRule>, ruleId: String): AutoGroupRule? =
        rules.firstOrNull { it.id == ruleId }

    /** Every stored rule needs an id, because the editor and the pool profile are keyed by it. */
    fun withIds(rules: List<AutoGroupRule>, newId: () -> String): List<AutoGroupRule> =
        rules.map { if (it.id.isBlank()) it.copy(id = newId()) else it }

    /**
     * The proxies the draft filter matches, through the same matcher the balancer uses
     * ([AutoGroupMatcher.getFilteredRoutingProxies]): a blank filter matches every candidate, and
     * Smart Pool and CUSTOM profiles are never candidates, as in master's live preview.
     * A pattern that does not compile is reported through [Preview.regexInvalid] and matches
     * nothing, the same way master's editor said "Invalid Regex" instead of matching by substring.
     */
    fun preview(candidates: List<ProfileItem>, regex: String): Preview {
        val pattern = regex.trim()
        if (pattern.isNotEmpty() && AutoGroupMatcher.compileFilter(pattern) == null) {
            return Preview(regexInvalid = true)
        }
        return Preview(nodes = AutoGroupMatcher.getFilteredRoutingProxies(candidates, pattern))
    }
}
