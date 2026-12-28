package com.v2ray.ang.smartpool

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T6 (отчёт 53): межпроцессный снимок состояния SmartPool — сериализация, TTL/протухание,
 * `active=false`, отсутствие токена/URL в снимке цикла и приоритет локального состояния.
 * Без MMKV и без сети: хранилище и проверки состояния внедряются.
 */
class SubUpdateSharedStateTest {

    private val store = InMemorySubUpdateStore()

    @AfterEach
    fun tearDown() {
        SubUpdateSharedState.reset()
        SubUpdateProcessState.reset()
        SubUpdateCycleRegistry.clear()
    }

    private fun installStore() {
        SubUpdateSharedState.installStore(store)
    }

    private fun nodes() = listOf(
        SubUpdateNode("hash-1", "Node-1", 30001, 50),
        SubUpdateNode("hash-2", "Node-2", 30002, 80)
    )

    @Test
    fun testPoolSnapshotRoundTrip() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-1", 30001, "Leader", nodes(), nowMs = now)

        val snapshot = SubUpdateSharedState.poolSnapshot(nowMs = now)
        assertNotNull(snapshot)
        assertEquals(true, snapshot!!.active)
        assertEquals("ang_internal_pool", snapshot.user)
        assertEquals("token-1", snapshot.token)
        assertEquals(30001, snapshot.leaderPort)
        assertEquals("Leader", snapshot.leaderRemarks)
        assertEquals(2, snapshot.nodes!!.size)
        assertEquals(now, snapshot.updatedAt)

        assertTrue(SubUpdateSharedState.isPoolSessionActive(nowMs = now))
        assertEquals(listOf(30001, 30002), SubUpdateSharedState.poolNodes(nowMs = now).map { it.localPort })
        assertEquals("hash-1" to "Node-1", SubUpdateSharedState.poolNodes(nowMs = now).first().let { it.key to it.remarks })
        assertEquals("ang_internal_pool" to "token-1", SubUpdateSharedState.poolAuth(nowMs = now))
    }

    @Test
    fun testPoolSnapshotExpiresByTtlWhenDaemonIsDead() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-1", 30001, "Leader", nodes(), nowMs = now)

        // Ровно на границе TTL снимок ещё жив, на миллисекунду позже — уже нет.
        assertTrue(SubUpdateSharedState.isPoolSessionActive(nowMs = now + SubUpdateSharedState.TTL_MS))
        assertFalse(SubUpdateSharedState.isPoolSessionActive(nowMs = now + SubUpdateSharedState.TTL_MS + 1))
        assertNull(SubUpdateSharedState.poolSnapshot(nowMs = now + SubUpdateSharedState.TTL_MS + 1))
        assertNull(SubUpdateSharedState.poolAuth(nowMs = now + SubUpdateSharedState.TTL_MS + 1))
        assertTrue(SubUpdateSharedState.poolNodes(nowMs = now + SubUpdateSharedState.TTL_MS + 1).isEmpty())
    }

    @Test
    fun testStopSessionClearsPoolSnapshot() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-1", 30001, "Leader", nodes(), nowMs = now)
        assertTrue(SubUpdateSharedState.isPoolSessionActive(nowMs = now))

        SubUpdateSharedState.clearPool(nowMs = now + 10)
        assertFalse(SubUpdateSharedState.isPoolSessionActive(nowMs = now + 10), "после stopSession снимок гаснет")
        val raw = SubUpdateSharedState.decodePool(store.read(SubUpdateSharedState.KEY_POOL))
        assertEquals(false, raw?.active)
        assertNull(raw?.token, "в погашенном снимке токена нет")
    }

    @Test
    fun testCoreSnapshotRoundTripAndTtl() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishCore(active = true, socksPort = 10808, nowMs = now)

        assertTrue(SubUpdateSharedState.isCoreRunning(nowMs = now))
        assertTrue(SubUpdateSharedState.isCoreRunning(nowMs = now + SubUpdateSharedState.TTL_MS))
        assertFalse(SubUpdateSharedState.isCoreRunning(nowMs = now + SubUpdateSharedState.TTL_MS + 1))

        SubUpdateSharedState.publishCore(active = false, socksPort = 0, nowMs = now + SubUpdateSharedState.TTL_MS + 5)
        assertFalse(SubUpdateSharedState.isCoreRunning(nowMs = now + SubUpdateSharedState.TTL_MS + 5))
    }

    @Test
    fun testCycleSnapshotKeepsStatusShapeAndCarriesNoToken() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishCycle(
            cycle = 3L,
            active = false,
            attempts = 5,
            blacklist = 2,
            lastVia = "pool",
            lastResultAt = now,
            nowMs = now
        )

        val status = SubUpdateSharedState.sharedCycleStatus(nowMs = now)
        assertNotNull(status)
        assertEquals(6, status!!.size, "ровно прежние ключи subUpdate: $status")
        assertEquals(3L, status["cycle"])
        assertEquals(false, status["active"])
        assertEquals(5, status["attempts"])
        assertEquals(2, status["blacklist"])
        assertEquals("pool", status["lastVia"])
        assertEquals(now, status["lastResultAt"])

        val json = store.read(SubUpdateSharedState.KEY_CYCLE).orEmpty()
        listOf("token", "uuid", "http", "subUrl", "url").forEach { secret ->
            assertFalse(json.contains(secret), "в снимке цикла не должно быть '$secret': $json")
        }
    }

    @Test
    fun testActiveCycleExpiresItsActiveFlag() {
        installStore()
        val now = 1_700_000_000_000L
        SubUpdateSharedState.publishCycle(cycle = 4L, active = true, attempts = 1, blacklist = 0, lastVia = null, lastResultAt = 0L, nowMs = now)

        assertEquals(true, SubUpdateSharedState.sharedCycleStatus(nowMs = now)!!["active"])
        assertEquals("none", SubUpdateSharedState.sharedCycleStatus(nowMs = now)!!["lastVia"])

        // Брошенный цикл (процесс убит) перестаёт считаться активным, но счётчики остаются.
        val stale = SubUpdateSharedState.sharedCycleStatus(nowMs = now + SubUpdateSharedState.CYCLE_ACTIVE_TTL_MS + 1)!!
        assertEquals(false, stale["active"])
        assertEquals(4L, stale["cycle"])
        assertEquals(1, stale["attempts"])
    }

    @Test
    fun testBrokenOrMissingJsonIsTreatedAsNoState() {
        installStore()
        store.write(SubUpdateSharedState.KEY_POOL, "not a json")
        store.write(SubUpdateSharedState.KEY_CORE, "")
        store.write(SubUpdateSharedState.KEY_CYCLE, "{]")

        assertNull(SubUpdateSharedState.decodePool("not a json"))
        assertNull(SubUpdateSharedState.decodePool(null))
        assertFalse(SubUpdateSharedState.isPoolSessionActive())
        assertFalse(SubUpdateSharedState.isCoreRunning())
        assertNull(SubUpdateSharedState.sharedCycleStatus())

        // Пустой объект (нет active=true) — тоже «состояния нет».
        store.write(SubUpdateSharedState.KEY_POOL, "{}")
        assertNull(SubUpdateSharedState.poolSnapshot())
    }

    @Test
    fun testWithoutStoreAndMmkvNothingIsWritten() {
        // MMKV не инициализирован (JVM-тест) и сеам не установлен — писатели молча ничего не делают.
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-1", 30001, "Leader", nodes(), nowMs = 1L)
        assertFalse(SubUpdateSharedState.isPoolSessionActive(nowMs = 1L))
        assertFalse(SubUpdateProcessState.hasPoolSession())
    }

    @Test
    fun testUiProcessSeesPoolAndCoreFromSnapshot() {
        installStore()
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-1", 30001, "Leader", nodes())
        SubUpdateSharedState.publishCore(active = true, socksPort = 10808)

        // UI-процесс: ни ядра, ни балансировщика в этом процессе нет.
        SubUpdateProcessState.localCoreRunning = { false }
        SubUpdateProcessState.localHasPoolSession = { false }
        SubUpdateProcessState.localPoolCandidates = { emptyList() }
        SubUpdateProcessState.localPoolAuth = { null }
        SubUpdateProcessState.isPortListening = { false }

        assertTrue(SubUpdateProcessState.isCoreRunning())
        assertTrue(SubUpdateProcessState.hasPoolSession())
        assertEquals(listOf(30001, 30002), SubUpdateProcessState.poolCandidates().map { it.localPort })
        assertEquals("ang_internal_pool" to "token-1", SubUpdateProcessState.poolAuth())
        assertFalse(SubUpdateProcessState.ephemeralAllowed(), "при живой пул-сессии эфемерный пул запрещён")
    }

    @Test
    fun testLocalProcessStateWinsOverSnapshot() {
        installStore()
        SubUpdateSharedState.publishPool("ang_internal_pool", "token-from-snapshot", 30001, "Old leader", nodes())
        SubUpdateProcessState.localHasPoolSession = { true }
        SubUpdateProcessState.localPoolCandidates = { listOf(SubUpdateNode("h-local", "Local", 30005, 10)) }
        SubUpdateProcessState.localPoolAuth = { "ang_internal_pool" to "token-local" }

        assertEquals(listOf(30005), SubUpdateProcessState.poolCandidates().map { it.localPort })
        assertEquals("ang_internal_pool" to "token-local", SubUpdateProcessState.poolAuth())
    }

    @Test
    fun testBusyPortsBlockEphemeralEvenWithoutPoolSnapshot() {
        installStore()
        SubUpdateProcessState.localCoreRunning = { false }
        SubUpdateProcessState.localHasPoolSession = { false }
        SubUpdateProcessState.isPortListening = { port -> port == SmartPoolConstants.BASE_POOL_PORT }

        assertFalse(SubUpdateProcessState.isCoreRunning())
        assertFalse(SubUpdateProcessState.hasPoolSession())
        assertTrue(SubUpdateProcessState.portsBusy())
        assertFalse(SubUpdateProcessState.ephemeralAllowed(), "занятый 30001 — эфемерный пул не поднимаем")
    }

    @Test
    fun testEphemeralAllowedWhenNothingIsRunning() {
        installStore()
        SubUpdateProcessState.localCoreRunning = { false }
        SubUpdateProcessState.localHasPoolSession = { false }
        SubUpdateProcessState.isPortListening = { false }

        assertFalse(SubUpdateProcessState.portsBusy())
        assertTrue(SubUpdateProcessState.ephemeralAllowed(), "без ядра, пула и занятых портов — прежнее поведение")
    }
}
