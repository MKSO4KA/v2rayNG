package com.v2ray.ang.smartpool.gist

import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.SmartPoolConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Provenance of the pool profiles the auto rules materialise: which pool a rule owns, which pools
 * a rule must leave alone, and which pools are cleaned up when their rule is gone (decision R1 of
 * the P3 acceptance).
 */
class GistAutoRulePoolProvenanceTest {

    private fun node(
        remarks: String,
        server: String = "node1.example.com",
        port: String = "443",
        type: EConfigType = EConfigType.VLESS,
        subId: String = "sub-a"
    ): ProfileItem = ProfileItem.create(type).apply {
        this.remarks = remarks
        this.server = server
        this.serverPort = port
        this.subscriptionId = subId
    }

    private fun pool(
        remarks: String,
        ruleId: String? = null,
        targetSubId: String? = "sub-a"
    ): ProfileItem = ProfileItem.create(EConfigType.SMART_POOL).apply {
        this.remarks = remarks
        this.subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
        this.smartPoolRuleId = ruleId
        this.smartPoolTargetSubId = targetSubId
    }

    private fun rule(
        id: String = "r1",
        remarks: String = "RU Auto",
        regex: String = "^.*RU.*$",
        type: String = AutoGroupRule.TYPE_LEAST_PING,
        fromGist: Boolean = false
    ): AutoGroupRule = AutoGroupRule(id = id, remarks = remarks, regex = regex, type = type, isFromGist = fromGist)

    @Test
    fun aPoolProfileCarriesTheIdOfTheRuleItWasBuiltFrom() {
        val built = GistAutoRuleProvider.buildPoolProfile(rule(id = "r1"), targetSubId = "sub-a")

        assertEquals("r1", built.smartPoolRuleId)
        assertEquals("sub-a", built.smartPoolTargetSubId)

        val idless = GistAutoRuleProvider.buildPoolProfile(rule(id = ""))
        assertNull(idless.smartPoolRuleId)

        val inherited = GistAutoRuleProvider.buildPoolProfile(rule(id = ""), pool("RU Auto", ruleId = "r9"))
        assertEquals("r9", inherited.smartPoolRuleId)
    }

    @Test
    fun aRuleReusesItsOwnPoolByIdEvenWhenItIsRenamed() {
        val existing = pool("Old name", ruleId = "r1")
        val candidates = listOf(node("RU Moscow"))

        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule(id = "r1", remarks = "New name")),
            existingProfiles = listOf("pool-1" to existing),
            candidates = candidates,
            targetSubId = "sub-a"
        )

        assertEquals(1, planned.size)
        assertEquals("pool-1", planned[0].first)
        assertEquals("New name", planned[0].second.remarks)
        assertEquals("r1", planned[0].second.smartPoolRuleId)
        assertEquals("^.*RU.*$", planned[0].second.smartPoolFilterRegex)
    }

    @Test
    fun aManualPoolWithTheSameRemarksIsNotOverwritten() {
        val manual = pool("RU Auto", ruleId = null)
        val candidates = listOf(node("RU Moscow"))

        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule(id = "r1", remarks = "RU Auto")),
            existingProfiles = listOf("manual-pool" to manual),
            candidates = candidates,
            targetSubId = "sub-a"
        )

        assertTrue(planned.isEmpty())
        assertNull(manual.smartPoolFilterRegex)
        assertNull(manual.smartPoolRuleId)
        assertEquals("RU Auto", manual.remarks)
    }

    @Test
    fun aRuleDoesNotTakeThePoolOfAnotherRule() {
        val other = pool("RU Auto", ruleId = "r-other")

        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule(id = "r1", remarks = "RU Auto")),
            existingProfiles = listOf("other-pool" to other),
            candidates = listOf(node("RU Moscow")),
            targetSubId = "sub-a"
        )

        assertTrue(planned.isEmpty())
        assertEquals("r-other", other.smartPoolRuleId)
        assertNull(other.smartPoolFilterRegex)
    }

    @Test
    fun aRuleWithoutAnIdStillReusesAPoolByRemarks() {
        val legacy = pool("RU Auto", ruleId = null)

        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule(id = "", remarks = "RU Auto")),
            existingProfiles = listOf("legacy-pool" to legacy),
            candidates = listOf(node("RU Moscow")),
            targetSubId = "sub-a"
        )

        assertEquals(1, planned.size)
        assertEquals("legacy-pool", planned[0].first)
        assertNull(planned[0].second.smartPoolRuleId)
    }

    @Test
    fun aNewPoolIsBuiltWithoutAGuidAndWithTheRuleId() {
        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule(id = "r1", remarks = "RU Auto")),
            existingProfiles = emptyList(),
            candidates = listOf(node("RU Moscow")),
            targetSubId = "sub-a"
        )

        assertEquals(1, planned.size)
        assertEquals("", planned[0].first)
        assertEquals("r1", planned[0].second.smartPoolRuleId)
        assertEquals("sub-a", planned[0].second.smartPoolTargetSubId)
        assertEquals(EConfigType.SMART_POOL, planned[0].second.configType)
    }

    @Test
    fun stalePoolsAreTheRulePoolsOfTheSubscriptionWhoseRuleIsGone() {
        val existing = listOf(
            "g1" to pool("RU Auto", ruleId = "r1", targetSubId = "sub-a"),
            "g2" to pool("DE Auto", ruleId = "r2", targetSubId = "sub-a"),
            "g3" to pool("Manual pool", ruleId = null, targetSubId = "sub-a"),
            "g4" to pool("Other sub", ruleId = "r3", targetSubId = "sub-b"),
            "g5" to pool("No target", ruleId = "r4", targetSubId = null)
        )

        assertEquals(
            listOf("g2"),
            GistAutoRuleProvider.stalePoolGuids(listOf(rule(id = "r1")), existing, "sub-a")
        )
        assertEquals(
            listOf("g1", "g2"),
            GistAutoRuleProvider.stalePoolGuids(emptyList(), existing, "sub-a")
        )
        assertTrue(GistAutoRuleProvider.stalePoolGuids(emptyList(), existing, "  ").isEmpty())
    }

    @Test
    fun aGistRuleKeepsItsIdAcrossRefreshesAndALocalRuleKeepsItsOwn() {
        val previous = listOf(
            rule(id = "g1", remarks = "RU Auto", regex = "^.*RU.*$", fromGist = true),
            rule(id = "l1", remarks = "Manual", regex = "^.*Manual.*$")
        )
        val incoming = listOf(
            rule(id = "new-1", remarks = "RU Auto", regex = "^.*RU.*$", fromGist = true),
            rule(id = "new-2", remarks = "DE Auto", regex = "^.*DE.*$", fromGist = true),
            rule(id = "l1", remarks = "Manual", regex = "^.*Manual.*$")
        )

        val stabilized = GistAutoRuleProvider.stabilizeRuleIds(previous, incoming)

        assertEquals(listOf("g1", "new-2", "l1"), stabilized.map { it.id })

        val changedRegex = listOf(
            rule(id = "new-3", remarks = "RU Auto", regex = "^.*RU-new.*$", fromGist = true)
        )
        assertEquals(
            listOf("new-3"),
            GistAutoRuleProvider.stabilizeRuleIds(previous, changedRegex).map { it.id }
        )
    }

    @Test
    fun idsStayStableWhenThereIsNoPreviousGistRule() {
        val incoming = listOf(rule(id = "new-1", remarks = "RU Auto", fromGist = true))

        assertEquals(listOf("new-1"), GistAutoRuleProvider.stabilizeRuleIds(emptyList(), incoming).map { it.id })
    }
}
