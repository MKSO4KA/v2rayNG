package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T6 (отчёт 53, дефект D2): `subUpdate` в `/status` процесса `:daemon` видит цикл, который
 * исполнялся в другом процессе (UI/`:bg`), через межпроцессный снимок. Форма секции и
 * остальные ключи `/status` не меняются.
 */
class SmartPoolStatusSubUpdateSnapshotTest {

    private val store = InMemorySubUpdateStore()

    @AfterEach
    fun tearDown() {
        SubUpdateSharedState.reset()
        SubUpdateProcessState.reset()
        SubUpdateCycleRegistry.clear()
    }

    private fun createNode(index: Int): ProfileItem = ProfileItem.create(EConfigType.VLESS).apply {
        server = "10.2.0.$index"
        serverPort = "443"
        remarks = "Node-$index"
    }

    @Suppress("UNCHECKED_CAST")
    private fun statusMap(): Map<String, Any?> {
        val balancer = SmartPoolBalancer(listOf(createNode(1), createNode(2)))
        val json = SmartPoolStatusServer(balancer, null).buildStatusJson()
        val map = JsonUtil.fromJson(json, Map::class.java)
        assertNotNull(map, "/status должен быть валидным JSON")
        return map as Map<String, Any?>
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testSubUpdateComesFromSharedSnapshotWhenCycleRanInAnotherProcess() {
        SubUpdateSharedState.installStore(store)
        SubUpdateCycleRegistry.clear()
        val finishedAt = System.currentTimeMillis()
        // Цикл исполнился в UI-процессе и опубликовал снимок; в `:daemon` реестр пуст.
        SubUpdateSharedState.publishCycle(
            cycle = 7L,
            active = false,
            attempts = 5,
            blacklist = 3,
            lastVia = "pool",
            lastResultAt = finishedAt
        )

        val map = statusMap()

        // Старые ключи /status на месте.
        listOf("leader", "standbys", "stash", "cold", "recruiter", "pool", "memory", "probe", "subUpdate").forEach { key ->
            assertTrue(map.containsKey(key), "/status должен сохранять ключ '$key'")
        }
        val subUpdate = map["subUpdate"] as Map<String, Any?>
        assertEquals(
            setOf("cycle", "active", "attempts", "blacklist", "lastVia", "lastResultAt"),
            subUpdate.keys,
            "форма секции subUpdate не меняется"
        )
        assertEquals(7L, (subUpdate["cycle"] as Number).toLong())
        assertEquals(false, subUpdate["active"])
        assertEquals(5, (subUpdate["attempts"] as Number).toInt())
        assertEquals(3, (subUpdate["blacklist"] as Number).toInt())
        assertEquals("pool", subUpdate["lastVia"])
        assertEquals(finishedAt, (subUpdate["lastResultAt"] as Number).toLong())
    }

    @Test
    fun testRunningCycleFromAnotherProcessIsActive() {
        SubUpdateSharedState.installStore(store)
        SubUpdateCycleRegistry.clear()
        SubUpdateSharedState.publishCycle(cycle = 8L, active = true, attempts = 2, blacklist = 1, lastVia = null, lastResultAt = 0L)

        val subUpdate = SubUpdateCycleRegistry.statusSnapshot()
        assertEquals(8L, (subUpdate["cycle"] as Number).toLong())
        assertEquals(true, subUpdate["active"])
        assertEquals(2, (subUpdate["attempts"] as Number).toInt())
        assertEquals(1, (subUpdate["blacklist"] as Number).toInt())
        assertEquals("none", subUpdate["lastVia"])
    }

    @Test
    fun testLocalFinishedCycleIsPublishedAndWinsWhenNewer() {
        SubUpdateSharedState.installStore(store)
        SubUpdateCycleRegistry.clear()
        // Старый чужой цикл в снимке.
        SubUpdateSharedState.publishCycle(
            cycle = 2L,
            active = false,
            attempts = 1,
            blacklist = 0,
            lastVia = "direct",
            lastResultAt = System.currentTimeMillis() - 60_000
        )

        val cycle = SubUpdateCycleRegistry.start("sub-1")
        cycle.recordAttempt()
        cycle.markFailed("hash-1", "timeout")
        val running = SubUpdateCycleRegistry.statusSnapshot()
        assertEquals(true, running["active"], "идущий цикл этого процесса приоритетнее снимка")
        assertEquals(1, (running["attempts"] as Number).toInt())

        SubUpdateCycleRegistry.finish("sub-1", cycle)
        val finished = SubUpdateCycleRegistry.statusSnapshot()
        assertEquals(false, finished["active"])
        assertEquals(1, (finished["blacklist"] as Number).toInt())
        assertTrue((finished["lastResultAt"] as Number).toLong() > 0L, "после финиша видно время результата")

        // Финиш опубликован в общее состояние — его увидит `:daemon`.
        val shared = SubUpdateSharedState.sharedCycleStatus()
        assertNotNull(shared)
        assertEquals((finished["cycle"] as Number).toLong(), (shared!!["cycle"] as Number).toLong())
        assertEquals(1, (shared["blacklist"] as Number).toInt())
        assertTrue((shared["lastResultAt"] as Number).toLong() > 0L)
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun testNewerSharedCycleWinsOverStaleLocalLastFinished() {
        SubUpdateSharedState.installStore(store)
        SubUpdateCycleRegistry.clear()
        val localCycle = SubUpdateCycleRegistry.start("sub-old")
        SubUpdateCycleRegistry.finish("sub-old", localCycle)

        val newerAt = System.currentTimeMillis() + 1_000
        SubUpdateSharedState.publishCycle(
            cycle = 99L,
            active = false,
            attempts = 4,
            blacklist = 2,
            lastVia = "pool",
            lastResultAt = newerAt
        )

        val subUpdate = statusMap()["subUpdate"] as Map<String, Any?>
        assertEquals(99L, (subUpdate["cycle"] as Number).toLong(), "более свежий чужой цикл виден в /status")
        assertEquals(4, (subUpdate["attempts"] as Number).toInt())
        assertEquals(newerAt, (subUpdate["lastResultAt"] as Number).toLong())
    }
}
