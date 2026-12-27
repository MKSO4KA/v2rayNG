package com.v2ray.ang.smartpool.gist

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.SmartPoolConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GistAutoRuleProviderTest {

    private val sampleRulesJson = """
    [
      {
        "remarks": "RU Auto",
        "regex": "^(?=.*{flag:RU}).+$",
        "strategy": "least load",
        "tolerance": 30.0,
        "interval": "1m"
      },
      {
        "remarks": "World Auto",
        "regex": "^(?!.*{flag:RU}).+$",
        "strategy": "Round Robin"
      },
      {
        "remarks": "Random Auto",
        "regex": ".*Node.*",
        "strategy": "random"
      }
    ]
    """.trimIndent()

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

    private fun rule(
        remarks: String,
        regex: String,
        type: String = AutoGroupRule.TYPE_LEAST_PING,
        fromGist: Boolean = false
    ): AutoGroupRule = AutoGroupRule(remarks = remarks, regex = regex, type = type, isFromGist = fromGist)

    @Test
    fun testMapStrategyToType() {
        assertEquals(AutoGroupRule.TYPE_LEAST_LOAD, GistAutoRuleProvider.mapStrategyToType("least load"))
        assertEquals(AutoGroupRule.TYPE_LEAST_LOAD, GistAutoRuleProvider.mapStrategyToType("  Least Load "))
        assertEquals(AutoGroupRule.TYPE_RANDOM, GistAutoRuleProvider.mapStrategyToType("random"))
        assertEquals(AutoGroupRule.TYPE_ROUND_ROBIN, GistAutoRuleProvider.mapStrategyToType("round robin"))
        assertEquals(AutoGroupRule.TYPE_ROUND_ROBIN, GistAutoRuleProvider.mapStrategyToType("round_robin"))
        assertEquals(AutoGroupRule.TYPE_LEAST_PING, GistAutoRuleProvider.mapStrategyToType("lowest_latency"))
        assertEquals(AutoGroupRule.TYPE_LEAST_PING, GistAutoRuleProvider.mapStrategyToType(null))
        assertEquals(AutoGroupRule.TYPE_LEAST_PING, GistAutoRuleProvider.mapStrategyToType("something else"))
    }

    @Test
    fun testParseRulesFromJsonAppliesStrategyDefaultsAndSkipsIncompleteRows() {
        val json = """
        [
          {"remarks": "RU Auto", "regex": "^.*RU.*$", "strategy": "least load", "tolerance": 25.0, "interval": "1m"},
          {"remarks": "World Auto", "regex": "^.*WW.*$", "strategy": "round robin"},
          {"remarks": "   ", "regex": "^.*$"},
          {"remarks": "No Regex", "regex": ""}
        ]
        """.trimIndent()

        val rules = GistAutoRuleProvider.parseRulesFromJson(json)
        assertEquals(2, rules?.size)

        val first = rules!![0]
        assertEquals("RU Auto", first.remarks)
        assertEquals("^.*RU.*$", first.regex)
        assertEquals(AutoGroupRule.TYPE_LEAST_LOAD, first.type)
        assertEquals(25.0, first.tolerance!!, 0.001)
        assertEquals("1m", first.interval)
        assertTrue(first.isFromGist)
        assertTrue(first.id.isNotBlank())

        val second = rules[1]
        assertEquals("World Auto", second.remarks)
        assertEquals(AutoGroupRule.TYPE_ROUND_ROBIN, second.type)
        assertEquals(AutoGroupRule.DEFAULT_TOLERANCE, second.tolerance!!, 0.001)
        assertEquals(AutoGroupRule.DEFAULT_INTERVAL, second.interval)
    }

    @Test
    fun testParseRulesFromJsonRejectsBlankAndBrokenJson() {
        assertNull(GistAutoRuleProvider.parseRulesFromJson(""))
        assertNull(GistAutoRuleProvider.parseRulesFromJson("   "))
        assertNull(GistAutoRuleProvider.parseRulesFromJson("not json at all"))
        assertNull(GistAutoRuleProvider.parseRulesFromJson("[{\"remarks\":\"A\""))

        val emptyArray = GistAutoRuleProvider.parseRulesFromJson("[]")
        assertEquals(0, emptyArray?.size)
    }

    @Test
    fun testFetchAndParseRulesUsesCacheBustedUrlAndReturnsPayload() {
        val seenUrls = mutableListOf<String>()
        val result = GistAutoRuleProvider.fetchAndParseRules("https://gist.example.com/rules.json?raw=1") { url ->
            seenUrls.add(url)
            sampleRulesJson
        }

        assertEquals(1, seenUrls.size)
        assertTrue(seenUrls[0].startsWith("https://gist.example.com/rules.json?raw=1&nocache="))
        assertEquals(3, result.first?.size)
        assertEquals(sampleRulesJson, result.second)
    }

    @Test
    fun testFetchAndParseRulesWithoutUrlOrOnFailure() {
        var calls = 0
        val noUrl = GistAutoRuleProvider.fetchAndParseRules("   ") { calls++; sampleRulesJson }
        assertNull(noUrl.first)
        assertNull(noUrl.second)
        assertEquals(0, calls)

        val fetchFails = GistAutoRuleProvider.fetchAndParseRules("https://gist.example.com/rules.json") { null }
        assertNull(fetchFails.first)
        assertNull(fetchFails.second)

        val broken = GistAutoRuleProvider.fetchAndParseRules("https://gist.example.com/rules.json") { "{not json" }
        assertNull(broken.first)
        assertNull(broken.second)
    }

    @Test
    fun testResolveRulesPrefersFreshGistAndReportsCachePayload() {
        val local = rule("Manual One", "^manual$")
        val resolution = GistAutoRuleProvider.resolveRules(
            localRules = listOf(local, rule("Old Gist", "^old$", fromGist = true)),
            gistUrl = "https://gist.example.com/rules.json",
            cachedJson = """[{"remarks":"Cached","regex":"^cached$"}]"""
        ) { sampleRulesJson }

        assertEquals(4, resolution.rules.size)
        assertEquals(listOf("Manual One", "RU Auto", "World Auto", "Random Auto"), resolution.rules.map { it.remarks })
        assertEquals(sampleRulesJson, resolution.cacheJson)
        assertFalse(resolution.fromCache)
    }

    @Test
    fun testResolveRulesReadsCachedJsonWhenFetchFails() {
        val cachedJson = """[{"remarks":"Cached Auto","regex":"^.*cached.*$","strategy":"random","interval":"45s"}]"""
        val resolution = GistAutoRuleProvider.resolveRules(
            localRules = listOf(rule("Manual One", "^manual$")),
            gistUrl = "https://gist.example.com/rules.json",
            cachedJson = cachedJson
        ) { null }

        assertTrue(resolution.fromCache)
        assertNull(resolution.cacheJson)
        assertEquals(listOf("Manual One", "Cached Auto"), resolution.rules.map { it.remarks })
        assertEquals(AutoGroupRule.TYPE_RANDOM, resolution.rules[1].type)
        assertEquals("45s", resolution.rules[1].interval)
    }

    @Test
    fun testResolveRulesWithoutUrlIgnoresCache() {
        val resolution = GistAutoRuleProvider.resolveRules(
            localRules = listOf(rule("Manual One", "^manual$"), rule("Gist One", "^gist$", fromGist = true)),
            gistUrl = null,
            cachedJson = """[{"remarks":"Cached Auto","regex":"^.*cached.*$"}]"""
        ) { sampleRulesJson }

        assertFalse(resolution.fromCache)
        assertNull(resolution.cacheJson)
        assertEquals(listOf("Manual One"), resolution.rules.map { it.remarks })
    }

    @Test
    fun testResolveRulesWithBrokenCacheGivesNoGistRules() {
        val resolution = GistAutoRuleProvider.resolveRules(
            localRules = emptyList(),
            gistUrl = "https://gist.example.com/rules.json",
            cachedJson = "[{\"remarks\":\"broken"
        ) { null }

        assertTrue(resolution.rules.isEmpty())
        assertFalse(resolution.fromCache)
    }

    @Test
    fun testBuildPoolProfileMapsRuleToSmartPool() {
        val built = GistAutoRuleProvider.buildPoolProfile(
            rule("Random Auto", ".*Node.*", AutoGroupRule.TYPE_RANDOM),
            targetSubId = "sub-a"
        )

        assertEquals(EConfigType.SMART_POOL, built.configType)
        assertEquals("Random Auto", built.remarks)
        assertEquals(SmartPoolConstants.SMART_POOL_GROUP_ID, built.subscriptionId)
        assertEquals(AppConfig.LOOPBACK, built.server)
        assertEquals(SmartPoolConstants.DISPATCHER_PORT.toString(), built.serverPort)
        assertEquals(".*Node.*", built.smartPoolFilterRegex)
        assertEquals(GistAutoRuleProvider.POLICY_RANDOM, built.smartPoolPolicyType)
        assertEquals(AutoGroupRule.DEFAULT_INTERVAL, built.smartPoolInterval)
        assertEquals(AutoGroupRule.DEFAULT_TOLERANCE, built.smartPoolTolerance)
        assertEquals("sub-a", built.smartPoolTargetSubId)

        assertEquals(
            GistAutoRuleProvider.POLICY_ROUND_ROBIN,
            GistAutoRuleProvider.buildPoolProfile(rule("RR", "x", AutoGroupRule.TYPE_ROUND_ROBIN)).smartPoolPolicyType
        )
        assertEquals(
            GistAutoRuleProvider.POLICY_LOWEST_LATENCY,
            GistAutoRuleProvider.buildPoolProfile(rule("LL", "x", AutoGroupRule.TYPE_LEAST_LOAD)).smartPoolPolicyType
        )
    }

    @Test
    fun globalPoolProfileHasBlankTargetSubId() {
        val built = GistAutoRuleProvider.buildPoolProfile(rule("Global QS Target", "RU | DE"), null, "")

        assertEquals(EConfigType.SMART_POOL, built.configType)
        assertEquals("", built.smartPoolTargetSubId)
        assertEquals(SmartPoolConstants.SMART_POOL_GROUP_ID, built.subscriptionId)
    }

    @Test
    fun globalPoolProfileKeepsExistingTarget() {
        val existing = node("Global QS Target", type = EConfigType.SMART_POOL, subId = SmartPoolConstants.SMART_POOL_GROUP_ID).apply {
            smartPoolTargetSubId = "sub-old"
        }

        val built = GistAutoRuleProvider.buildPoolProfile(rule("Global QS Target", "RU | DE"), existing, "")

        assertEquals("sub-old", built.smartPoolTargetSubId)
        assertEquals("RU | DE", built.smartPoolFilterRegex)
    }

    @Test
    fun testPlanPoolProfilesKeepsReusedPoolSettings() {
        val existing = node("RU Auto", type = EConfigType.SMART_POOL, subId = SmartPoolConstants.SMART_POOL_GROUP_ID).apply {
            smartPoolFilterRegex = "^old$"
            smartPoolPortLimit = 128
            smartPoolValidationMethod = "okhttp"
        }
        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("RU Auto", "^.*RU.*$")),
            existingProfiles = listOf("guid-pool-1" to existing),
            candidates = listOf(node("RU Moscow")),
            targetSubId = "sub-a"
        )

        assertEquals(1, planned.size)
        assertEquals("guid-pool-1", planned[0].first)
        assertEquals("^.*RU.*$", planned[0].second.smartPoolFilterRegex)
        assertEquals(128, planned[0].second.smartPoolPortLimit)
        assertEquals("okhttp", planned[0].second.smartPoolValidationMethod)
    }

    @Test
    fun testPlanPoolProfilesDoesNotOverwriteForeignProfiles() {
        val foreignVless = node("RU Auto", server = "foreign.example.com")
        val foreignPool = node("Other Pool", type = EConfigType.SMART_POOL, subId = SmartPoolConstants.SMART_POOL_GROUP_ID)
        val candidates = listOf(node("RU Moscow"), node("DE Berlin"))

        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("RU Auto", "^.*RU.*$")),
            existingProfiles = listOf("guid-vless" to foreignVless, "guid-other-pool" to foreignPool),
            candidates = candidates,
            targetSubId = "sub-a"
        )

        assertEquals(1, planned.size)
        assertEquals("", planned[0].first)
        assertEquals(EConfigType.SMART_POOL, planned[0].second.configType)
        assertTrue(planned.any { it.second.configType == EConfigType.SMART_POOL })
        assertFalse(planned.any { it.first == "guid-vless" })
        assertFalse(planned.any { it.first == "guid-other-pool" })

        assertEquals(EConfigType.VLESS, foreignVless.configType)
        assertEquals("foreign.example.com", foreignVless.server)
        assertNull(foreignVless.smartPoolFilterRegex)
        assertEquals("Other Pool", foreignPool.remarks)
        assertNull(foreignPool.smartPoolFilterRegex)
    }

    @Test
    fun testPlanPoolProfilesSkipsRuleWithoutMatchingCandidate() {
        val candidates = listOf(
            node("RU Moscow"),
            node("Pool Node", type = EConfigType.SMART_POOL, subId = SmartPoolConstants.SMART_POOL_GROUP_ID),
            node("Custom Node", type = EConfigType.CUSTOM)
        )

        val noMatch = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("DE Auto", "^.*DE.*$")),
            existingProfiles = emptyList(),
            candidates = candidates
        )
        assertTrue(noMatch.isEmpty())

        val groupsOnly = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("Pool Node", "^.*Pool Node.*$")),
            existingProfiles = emptyList(),
            candidates = candidates
        )
        assertTrue(groupsOnly.isEmpty())

        val matched = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("RU Auto", ".*RU.*")),
            existingProfiles = emptyList(),
            candidates = candidates,
            targetSubId = "sub-a"
        )
        assertEquals(1, matched.size)
        assertEquals("RU Auto", matched[0].second.remarks)
        assertEquals("sub-a", matched[0].second.smartPoolTargetSubId)
    }

    @Test
    fun testPlanPoolProfilesCollapsesDuplicateRemarks() {
        val planned = GistAutoRuleProvider.planPoolProfiles(
            rules = listOf(rule("RU Auto", "^.*RU.*$"), rule("RU Auto", "^.*Moscow.*$")),
            existingProfiles = emptyList(),
            candidates = listOf(node("RU Moscow"))
        )

        assertEquals(1, planned.size)
        assertEquals("^.*RU.*$", planned[0].second.smartPoolFilterRegex)
    }

    @Test
    fun testFetchBlocklistContent() {
        assertNull(GistAutoRuleProvider.fetchBlocklistContent("") { "[{\"pattern\":\"domain:a.example.com\"}]" })
        assertNull(GistAutoRuleProvider.fetchBlocklistContent("https://gist.example.com/block.json") { "   " })

        val seen = mutableListOf<String>()
        val json = GistAutoRuleProvider.fetchBlocklistContent("https://gist.example.com/block.json") { url ->
            seen.add(url)
            "[{\"pattern\":\"domain:a.example.com\",\"comment\":\"c\"}]"
        }
        assertEquals("[{\"pattern\":\"domain:a.example.com\",\"comment\":\"c\"}]", json)
        assertEquals(1, seen.size)
        assertTrue(seen[0].startsWith("https://gist.example.com/block.json?nocache="))
    }

    @Test
    fun testEntryPointsAreSafeWithoutStorage() {
        assertEquals(0, GistAutoRuleProvider.ensureSmartPoolRulesFor(""))
        assertEquals(0, GistAutoRuleProvider.ensureSmartPoolRulesFor("sub-a"))
        assertFalse(GistAutoRuleProvider.syncBlocklist("sub-a"))
        assertFalse(GistAutoRuleProvider.syncBlocklist(""))
        assertFalse(GistAutoRuleProvider.syncQuickTileGists())
    }

    @Test
    fun testQuickTileRegexForSelectsTheRuleByRemarks() {
        val rules = listOf(rule("RU Auto", "^.*RU.*$"), rule("NL Auto", "^.*NL.*$"))

        assertEquals("^.*NL.*$", GistAutoRuleProvider.quickTileRegexFor(rules, " NL Auto "))
        assertNull(GistAutoRuleProvider.quickTileRegexFor(rules, "Unknown"))
        assertNull(GistAutoRuleProvider.quickTileRegexFor(rules, null))
        assertNull(GistAutoRuleProvider.quickTileRegexFor(rules, "   "))
        assertNull(GistAutoRuleProvider.quickTileRegexFor(emptyList(), "RU Auto"))
        assertNull(GistAutoRuleProvider.quickTileRegexFor(listOf(rule("RU Auto", "   ")), "RU Auto"))
    }
}
