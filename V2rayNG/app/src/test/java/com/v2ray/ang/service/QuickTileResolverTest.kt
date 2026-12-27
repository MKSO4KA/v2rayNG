package com.v2ray.ang.service

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.gist.GistAutoRuleProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuickTileResolverTest {

    private fun pool(remarks: String, regex: String? = null) =
        ProfileItem.create(EConfigType.SMART_POOL).apply {
            this.remarks = remarks
            smartPoolFilterRegex = regex
        }

    private fun node(remarks: String) = ProfileItem.create(EConfigType.VLESS).apply {
        this.remarks = remarks
        server = "node.example.com"
        serverPort = "443"
    }

    private fun globalPool() = pool(QuickTileResolver.GLOBAL_TARGET_REMARKS, "RU | DE")

    @Test
    fun mode0KeepsTheCurrentSelection() {
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_LAST_SELECTED,
            selectedGuid = "guid-selected",
            bestPingGuid = "guid-fast",
            profiles = listOf("guid-selected" to node("selected"), "guid-fast" to node("fast"))
        )

        assertNull(QuickTileResolver.resolveTarget(snapshot))
        assertNull(QuickTileResolver.resolveTarget(snapshot.copy(selectedGuid = null, bestPingGuid = null)))
    }

    @Test
    fun mode1UsesTheConfiguredSmartPoolTarget() {
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_SMART_POOL,
            targetGuid = "guid-target",
            smartPoolGuids = listOf("guid-other", "guid-target"),
            profiles = listOf(
                "guid-other" to pool("other"),
                "guid-target" to pool("target")
            )
        )

        assertEquals("guid-target", QuickTileResolver.resolveTarget(snapshot))
    }

    @Test
    fun mode1FallsBackToSmartPoolGroupThenToAnyPoolThenNothing() {
        val foreign = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_SMART_POOL,
            targetGuid = "guid-node",
            smartPoolGuids = listOf("guid-pool"),
            profiles = listOf("guid-node" to node("node"), "guid-pool" to pool("pool"))
        )
        assertEquals("guid-pool", QuickTileResolver.resolveTarget(foreign))

        val noGroup = foreign.copy(smartPoolGuids = emptyList())
        assertEquals("guid-pool", QuickTileResolver.resolveTarget(noGroup))

        val noPool = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_SMART_POOL,
            profiles = listOf("guid-node" to node("node"))
        )
        assertNull(QuickTileResolver.resolveTarget(noPool))

        assertNull(QuickTileResolver.resolveTarget(QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_SMART_POOL)))
    }

    @Test
    fun mode1IgnoresABlankTargetGuid() {
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_SMART_POOL,
            targetGuid = "   ",
            smartPoolGuids = listOf("guid-pool"),
            profiles = listOf("guid-pool" to pool("pool"))
        )

        assertEquals("guid-pool", QuickTileResolver.resolveTarget(snapshot))
    }

    @Test
    fun mode2UsesBestPingOrNothing() {
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_BEST_PING,
            bestPingGuid = "guid-fast",
            smartPoolGuids = listOf("guid-pool"),
            profiles = listOf("guid-pool" to pool("pool"), "guid-fast" to node("fast"))
        )

        assertEquals("guid-fast", QuickTileResolver.resolveTarget(snapshot))
        assertNull(QuickTileResolver.resolveTarget(snapshot.copy(bestPingGuid = null)))
        assertNull(QuickTileResolver.resolveTarget(snapshot.copy(bestPingGuid = "  ")))
    }

    @Test
    fun mode3AndMode4TargetTheGlobalPool() {
        listOf(QuickTileResolver.MODE_REGEX, QuickTileResolver.MODE_GIST).forEach { mode ->
            val snapshot = QuickTileResolver.Snapshot(
                mode = mode,
                value = "RU | DE",
                bestPingGuid = "guid-fast",
                profiles = listOf(
                    "guid-node" to node("node"),
                    "guid-global" to globalPool(),
                    "guid-fast" to node("fast")
                )
            )

            assertEquals("guid-global", QuickTileResolver.resolveTarget(snapshot), "mode $mode")
        }
    }

    @Test
    fun mode3AndMode4FallBackToBestPingWithoutPoolOrRegex() {
        val withPool = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_REGEX,
            value = "RU | DE",
            bestPingGuid = "guid-fast",
            profiles = listOf("guid-global" to globalPool(), "guid-fast" to node("fast"))
        )
        assertEquals("guid-fast", QuickTileResolver.resolveTarget(withPool.copy(mode = QuickTileResolver.MODE_GIST, value = "  ")))

        val withoutPool = withPool.copy(profiles = listOf("guid-fast" to node("fast")))
        assertEquals("guid-fast", QuickTileResolver.resolveTarget(withoutPool))

        assertNull(QuickTileResolver.resolveTarget(withoutPool.copy(bestPingGuid = null)))
        assertNull(QuickTileResolver.resolveTarget(QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_REGEX)))
    }

    @Test
    fun mode3IgnoresAForeignProfileNamedLikeTheGlobalPool() {
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_REGEX,
            value = "RU",
            bestPingGuid = "guid-fast",
            profiles = listOf(
                "guid-foreign" to node(QuickTileResolver.GLOBAL_TARGET_REMARKS),
                "guid-fast" to node("fast")
            )
        )

        assertEquals("guid-fast", QuickTileResolver.resolveTarget(snapshot))
    }

    @Test
    fun planGlobalPoolSkipsModesItDoesNotOwnAndBlankRegex() {
        val base = QuickTileResolver.Snapshot(value = "RU")
        listOf(
            QuickTileResolver.MODE_LAST_SELECTED,
            QuickTileResolver.MODE_SMART_POOL,
            QuickTileResolver.MODE_BEST_PING,
            "unknown"
        ).forEach { mode ->
            assertNull(QuickTileResolver.planGlobalPool(base.copy(mode = mode)), "mode $mode")
        }

        assertNull(QuickTileResolver.planGlobalPool(base.copy(mode = QuickTileResolver.MODE_REGEX, value = "")))
        assertNull(QuickTileResolver.planGlobalPool(base.copy(mode = QuickTileResolver.MODE_GIST, value = "   ")))
    }

    @Test
    fun planGlobalPoolCreatesANewPoolFromTheSettingsSnapshot() {
        val planned = QuickTileResolver.planGlobalPool(
            QuickTileResolver.Snapshot(
                mode = QuickTileResolver.MODE_REGEX,
                value = "  RU | DE  "
            )
        )

        assertNotNull(planned)
        assertEquals("", planned!!.first)
        val profile = planned.second
        assertEquals(QuickTileResolver.GLOBAL_TARGET_REMARKS, profile.remarks)
        assertEquals(EConfigType.SMART_POOL, profile.configType)
        assertEquals(SmartPoolConstants.SMART_POOL_GROUP_ID, profile.subscriptionId)
        assertEquals(AppConfig.LOOPBACK, profile.server)
        assertEquals(SmartPoolConstants.DISPATCHER_PORT.toString(), profile.serverPort)
        assertEquals("RU | DE", profile.smartPoolFilterRegex)
        assertEquals(GistAutoRuleProvider.POLICY_LOWEST_LATENCY, profile.smartPoolPolicyType)
        assertEquals(QuickTileResolver.DEFAULT_INTERVAL, profile.smartPoolInterval)
        assertEquals(QuickTileResolver.DEFAULT_TOLERANCE, profile.smartPoolTolerance)
        assertEquals("", profile.smartPoolTargetSubId)
    }

    @Test
    fun planGlobalPoolNormalizesIntervalAndTolerance() {
        val mode = QuickTileResolver.MODE_GIST
        val blankInterval = QuickTileResolver.planGlobalPool(
            QuickTileResolver.Snapshot(mode = mode, value = "RU", interval = "  ", toleranceText = "not a number")
        )
        assertEquals(QuickTileResolver.DEFAULT_INTERVAL, blankInterval!!.second.smartPoolInterval)
        assertEquals(QuickTileResolver.DEFAULT_TOLERANCE, blankInterval.second.smartPoolTolerance)

        val configured = QuickTileResolver.planGlobalPool(
            QuickTileResolver.Snapshot(mode = mode, value = "RU", interval = " 5m ", toleranceText = " 25.5 ")
        )
        assertEquals("5m", configured!!.second.smartPoolInterval)
        assertEquals(25.5, configured.second.smartPoolTolerance)
    }

    @Test
    fun planGlobalPoolWritesNothingWhenTheStoredPoolAlreadyMatches() {
        val stored = QuickTileResolver.planGlobalPool(
            QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_REGEX, value = "RU | DE")
        )!!.second
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_REGEX,
            value = "RU | DE",
            profiles = listOf("guid-global" to stored)
        )

        assertNull(QuickTileResolver.planGlobalPool(snapshot))

        val otherInterval = snapshot.copy(interval = "10m")
        val replanned = QuickTileResolver.planGlobalPool(otherInterval)
        assertNotNull(replanned)
        assertEquals("guid-global", replanned!!.first)
        assertEquals("10m", replanned.second.smartPoolInterval)
    }

    @Test
    fun planGlobalPoolRewritesTheStoredPoolKeepingItsGuidAndOtherSettings() {
        val existing = globalPool().apply {
            smartPoolInterval = "1m"
            smartPoolTolerance = 10.0
            smartPoolPortLimit = 64
            smartPoolValidationMethod = "http"
            description = "hand-made"
            smartPoolTargetSubId = "sub-old"
        }
        val snapshot = QuickTileResolver.Snapshot(
            mode = QuickTileResolver.MODE_GIST,
            value = "NL",
            interval = "5m",
            toleranceText = "25.0",
            profiles = listOf("guid-global" to existing)
        )

        val planned = QuickTileResolver.planGlobalPool(snapshot)

        assertNotNull(planned)
        assertEquals("guid-global", planned!!.first)
        val profile = planned.second
        assertEquals("NL", profile.smartPoolFilterRegex)
        assertEquals("5m", profile.smartPoolInterval)
        assertEquals(25.0, profile.smartPoolTolerance)
        assertEquals("", profile.smartPoolTargetSubId)
        assertEquals(64, profile.smartPoolPortLimit)
        assertEquals("http", profile.smartPoolValidationMethod)
        assertEquals("hand-made", profile.description)
        assertEquals(QuickTileResolver.GLOBAL_TARGET_REMARKS, profile.remarks)
    }

    @Test
    fun planGlobalPoolWritesBlankTargetSubId() {
        val planned = QuickTileResolver.planGlobalPool(
            QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_REGEX, value = "RU | DE")
        )

        assertNotNull(planned)
        assertEquals("", planned!!.second.smartPoolTargetSubId)
        assertEquals(SmartPoolConstants.SMART_POOL_GROUP_ID, planned.second.subscriptionId)
    }

    @Test
    fun withProfileMakesANewlyWrittenPoolVisibleToTheResolve() {
        val snapshot = QuickTileResolver.Snapshot(mode = QuickTileResolver.MODE_REGEX, value = "RU")
        val planned = QuickTileResolver.planGlobalPool(snapshot)!!
        val written = QuickTileResolver.withProfile(snapshot, "guid-new" to planned.second)

        assertEquals("guid-new", QuickTileResolver.resolveTarget(written))
        assertEquals(1, written.profiles.size)

        val replaced = QuickTileResolver.withProfile(written, "guid-new" to pool("replacement"))
        assertEquals(1, replaced.profiles.size)
        assertTrue(replaced.profiles.any { it.second.remarks == "replacement" })
    }
}
