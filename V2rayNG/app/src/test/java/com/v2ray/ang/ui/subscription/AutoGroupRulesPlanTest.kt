package com.v2ray.ang.ui.subscription

import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoGroupRulesPlanTest {

    private fun node(
        remarks: String,
        server: String,
        port: String = "443",
        type: EConfigType = EConfigType.VLESS,
        subId: String = "sub-a"
    ): ProfileItem = ProfileItem.create(type).apply {
        this.remarks = remarks
        this.server = server
        this.serverPort = port
        this.subscriptionId = subId
    }

    private fun rule(
        id: String = "r1",
        remarks: String = "RU Auto",
        regex: String = "^.*RU.*$",
        type: String = AutoGroupRule.TYPE_LEAST_PING,
        tolerance: Double? = 25.0,
        interval: String? = "1m",
        fromGist: Boolean = false
    ): AutoGroupRule = AutoGroupRule(
        id = id,
        remarks = remarks,
        regex = regex,
        type = type,
        tolerance = tolerance,
        interval = interval,
        isFromGist = fromGist
    )

    @Test
    fun anEmptyDraftNeedsARemarksAndARegex() {
        val errors = AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft())

        assertTrue(errors.remarks)
        assertTrue(errors.regex)
        assertFalse(errors.regexInvalid)
        assertFalse(errors.tolerance)
        assertTrue(errors.hasAny)

        val blank = AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft(remarks = "   ", regex = "  "))
        assertTrue(blank.remarks)
        assertTrue(blank.regex)
    }

    @Test
    fun aFlagShorthandRegexIsValidAndABrokenOneIsNot() {
        val flag = AutoGroupRulesPlan.errorsOf(
            AutoGroupRulesPlan.Draft(remarks = "RU Auto", regex = "^(?=.*{flag:RU}).+$")
        )
        assertFalse(flag.hasAny)

        val broken = AutoGroupRulesPlan.errorsOf(
            AutoGroupRulesPlan.Draft(remarks = "RU Auto", regex = "[VLESS")
        )
        assertFalse(broken.regex)
        assertTrue(broken.regexInvalid)
        assertTrue(broken.hasAny)
    }

    @Test
    fun aTypedToleranceHasToBeANumberWhileABlankOneIsTheDefault() {
        assertTrue(
            AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft(remarks = "A", regex = "x", tolerance = "abc")).tolerance
        )
        assertFalse(
            AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft(remarks = "A", regex = "x", tolerance = "")).tolerance
        )
        assertFalse(
            AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft(remarks = "A", regex = "x", tolerance = "30.5")).tolerance
        )
    }

    @Test
    fun aDraftMapsToARuleWithTrimmedFieldsAndDefaults() {
        val mapped = AutoGroupRulesPlan.toRule(
            AutoGroupRulesPlan.Draft(
                remarks = "  RU Auto  ",
                regex = "  ^.*RU.*$  ",
                type = AutoGroupRule.TYPE_RANDOM,
                interval = " 1m ",
                tolerance = " 30.5 "
            ),
            id = "r1"
        )

        assertEquals("r1", mapped.id)
        assertEquals("RU Auto", mapped.remarks)
        assertEquals("^.*RU.*$", mapped.regex)
        assertEquals(AutoGroupRule.TYPE_RANDOM, mapped.type)
        assertEquals(30.5, mapped.tolerance!!, 0.001)
        assertEquals("1m", mapped.interval)
        assertFalse(mapped.isFromGist)

        val bare = AutoGroupRulesPlan.toRule(
            AutoGroupRulesPlan.Draft(remarks = "A", regex = "x", tolerance = ""),
            id = "r2"
        )
        assertEquals(AutoGroupRule.DEFAULT_TOLERANCE, bare.tolerance!!, 0.001)
        assertNull(bare.interval)
        assertEquals(AutoGroupRule.TYPE_LEAST_PING, bare.type)
    }

    @Test
    fun editingARuleFromGistKeepsItsOrigin() {
        val existing = rule(id = "g1", fromGist = true)

        val mapped = AutoGroupRulesPlan.toRule(
            AutoGroupRulesPlan.Draft(remarks = "RU Auto", regex = "^RU$"),
            id = "g1",
            existing = existing
        )

        assertTrue(mapped.isFromGist)
        assertEquals("g1", mapped.id)
    }

    @Test
    fun aStoredRuleRoundTripsThroughItsDraft() {
        val stored = rule(type = AutoGroupRule.TYPE_ROUND_ROBIN, tolerance = 12.5, interval = "45s")

        val draft = AutoGroupRulesPlan.draftOf(stored)

        assertEquals("RU Auto", draft.remarks)
        assertEquals("^.*RU.*$", draft.regex)
        assertEquals(AutoGroupRule.TYPE_ROUND_ROBIN, draft.type)
        assertEquals("45s", draft.interval)
        assertEquals("12.5", draft.tolerance)
        assertFalse(AutoGroupRulesPlan.errorsOf(draft).hasAny)
        assertEquals(stored, AutoGroupRulesPlan.toRule(draft, stored.id, stored))
    }

    @Test
    fun aRuleWithAnUnknownStrategyFallsBackToTheDefaultOne() {
        val draft = AutoGroupRulesPlan.draftOf(rule(type = "9"))

        assertEquals(AutoGroupRule.TYPE_LEAST_PING, draft.type)
        assertEquals(
            AutoGroupRule.TYPE_LEAST_PING,
            AutoGroupRulesPlan.toRule(AutoGroupRulesPlan.Draft(remarks = "A", regex = "x", type = "9"), "r1").type
        )
    }

    @Test
    fun upsertReplacesTheRuleWithTheSameIdAndAppendsANewOne() {
        val first = rule(id = "r1", remarks = "First")
        val second = rule(id = "r2", remarks = "Second")
        val rules = listOf(first, second)

        val edited = AutoGroupRulesPlan.upsert(rules, second.copy(remarks = "Second edited"))
        assertEquals(2, edited.size)
        assertEquals("First", edited[0].remarks)
        assertEquals("Second edited", edited[1].remarks)
        assertEquals("r1", edited[0].id)
        assertEquals("r2", edited[1].id)

        val added = AutoGroupRulesPlan.upsert(rules, rule(id = "r3", remarks = "Third"))
        assertEquals(listOf("r1", "r2", "r3"), added.map { it.id })
    }

    @Test
    fun removeDropsTheRuleWithTheGivenIdAndLeavesAnUnknownIdAlone() {
        val rules = listOf(rule(id = "r1"), rule(id = "r2"))

        assertEquals(listOf("r2"), AutoGroupRulesPlan.remove(rules, "r1").map { it.id })
        assertEquals(2, AutoGroupRulesPlan.remove(rules, "r-unknown").size)
    }

    @Test
    fun aRuleIsResolvedByItsDomainId() {
        val rules = listOf(rule(id = "r1", remarks = "First"), rule(id = "r2", remarks = "Second"))

        assertEquals("Second", AutoGroupRulesPlan.findById(rules, "r2")?.remarks)
        assertNull(AutoGroupRulesPlan.findById(rules, "r-unknown"))
    }

    @Test
    fun onlyRulesWithoutAnIdGetAFreshOne() {
        var generated = 0
        val rules = listOf(rule(id = ""), rule(id = "r2"))

        val normalized = AutoGroupRulesPlan.withIds(rules) { "gen-${++generated}" }

        assertEquals(listOf("gen-1", "r2"), normalized.map { it.id })
        assertEquals(1, generated)
    }

    @Test
    fun thePreviewMatchesProxiesThroughTheAutoGroupMatcher() {
        val ru = node("RU Moscow", server = "ru.example.com")
        val de = node("DE Berlin", server = "de.example.com")
        val pool = node("Pool node", server = "pool.example.com", type = EConfigType.SMART_POOL)
        val custom = node("Custom node", server = "custom.example.com", type = EConfigType.CUSTOM)
        val candidates = listOf(ru, de, pool, custom)

        assertEquals(listOf(ru), AutoGroupRulesPlan.preview(candidates, "RU").nodes)
        assertEquals(listOf(ru, de), AutoGroupRulesPlan.preview(candidates, "").nodes)
        assertEquals(listOf(ru, de), AutoGroupRulesPlan.preview(candidates, "   ").nodes)
        assertEquals(listOf(de), AutoGroupRulesPlan.preview(candidates, "^\\[VMESS\\]|^.*DE.*$").nodes)
    }

    @Test
    fun aBrokenRegexReportsItselfAndMatchesNothing() {
        val candidates = listOf(node("RU Moscow", server = "ru.example.com"))

        val preview = AutoGroupRulesPlan.preview(candidates, "[VLESS")

        assertTrue(preview.regexInvalid)
        assertTrue(preview.nodes.isEmpty())
    }
}
