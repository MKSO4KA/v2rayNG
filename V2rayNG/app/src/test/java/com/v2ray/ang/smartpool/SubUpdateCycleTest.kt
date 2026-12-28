package com.v2ray.ang.smartpool

import com.v2ray.ang.handler.AngSubscriptionUpdater
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * T6-1 / T6-6: чёрный список нод на цикл обновления подписки (только память), регистр циклов
 * и единый вход цикла для всех триггеров, включая ручное обновление.
 */
class SubUpdateCycleTest {

    @AfterEach
    fun tearDown() {
        SubUpdateCycleRegistry.clear()
    }

    @Test
    fun testNewCycleStartsWithEmptyBlacklist() {
        val cycle = SubUpdateCycleRegistry.start("sub-1")
        assertEquals(0, cycle.attempts)
        assertEquals(0, cycle.blacklistSize())
        assertFalse(cycle.isBlacklisted("hash-a"))
        assertNull(SubUpdateCycleRegistry.lastFinished)
        assertEquals(cycle, SubUpdateCycleRegistry.current("sub-1"))
    }

    @Test
    fun testMarkFailedAddsKeyAndIsBlacklisted() {
        val cycle = SubUpdateCycleRegistry.start("sub-1")
        val size = cycle.markFailed("hash-a", "status=404")
        assertEquals(1, size)
        assertTrue(cycle.isBlacklisted("hash-a"))
        assertFalse(cycle.isBlacklisted("hash-b"))
        assertEquals("status=404", cycle.lastFailure)
        cycle.markFailed("hash-a", "timeout")
        assertEquals(1, cycle.blacklistSize(), "повторный провал той же ноды не дублирует ключ")
    }

    @Test
    fun testFinishRemovesCycleAndResetsBlacklistForNextRun() {
        val first = SubUpdateCycleRegistry.start("sub-1")
        first.markFailed("hash-a", "refused")
        first.markSucceeded("pool", "Node-1", 30001)
        assertTrue(SubUpdateCycleRegistry.finish("sub-1", first))

        assertNull(SubUpdateCycleRegistry.current("sub-1"))
        assertEquals(0, SubUpdateCycleRegistry.activeCount())
        val finished = SubUpdateCycleRegistry.lastFinished
        assertNotNull(finished)
        assertEquals("pool", finished!!.lastVia)
        assertTrue(finished.finished)

        val second = SubUpdateCycleRegistry.start("sub-1")
        assertNotEquals(first.id, second.id, "новый цикл — новый id")
        assertEquals(0, second.blacklistSize(), "ЧС не переезжает в следующий цикл")
        assertFalse(second.isBlacklisted("hash-a"))
    }

    @Test
    fun testTwoSubscriptionsHaveIndependentCycles() {
        val a = SubUpdateCycleRegistry.start("sub-a")
        val b = SubUpdateCycleRegistry.start("sub-b")
        a.markFailed("hash-a", "status=403")
        assertTrue(a.isBlacklisted("hash-a"))
        assertFalse(b.isBlacklisted("hash-a"), "ЧС одного subId не влияет на другой")
        assertEquals(2, SubUpdateCycleRegistry.activeCount())
        SubUpdateCycleRegistry.finish("sub-a", a)
        assertEquals(b, SubUpdateCycleRegistry.current("sub-b"))
    }

    @Test
    fun testConcurrentMarkFailedDoesNotLoseEntries() {
        val cycle = SubUpdateCycleRegistry.start("sub-1")
        val threads = 4
        val perThread = 50
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(1)
        try {
            repeat(threads) { t ->
                pool.submit {
                    latch.await(5, TimeUnit.SECONDS)
                    repeat(perThread) { i -> cycle.markFailed("h-$t-$i", "status=404") }
                }
            }
            latch.countDown()
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals(threads * perThread, cycle.blacklistSize())
        assertTrue(cycle.isBlacklisted("h-3-49"))
    }

    @Test
    fun testRunWithCycleWrapsRunAndCleansUpOnBothOutcomes() {
        // Ручное обновление (как и остальные триггеры) идёт через updateConfigViaSub → runWithCycle.
        var seenInside: SubUpdateCycle? = null
        val result = AngSubscriptionUpdater.runWithCycle("guid-manual", "import sub") { cycle ->
            seenInside = cycle
            cycle.markFailed("hash-x", "status=404")
            assertEquals(cycle, SubUpdateCycleRegistry.current("guid-manual"))
            42
        }
        assertEquals(42, result)
        assertNotNull(seenInside)
        assertEquals(1, seenInside!!.blacklistSize())
        assertNull(SubUpdateCycleRegistry.current("guid-manual"), "после цикла запись удалена")

        // Исключение внутри блока тоже снимает цикл (finally) и не оставляет ЧС.
        runCatching {
            AngSubscriptionUpdater.runWithCycle("guid-manual", "import sub") { cycle ->
                cycle.markFailed("hash-y", "timeout")
                throw IllegalStateException("boom")
            }
        }
        assertNull(SubUpdateCycleRegistry.current("guid-manual"))
        val third = AngSubscriptionUpdater.runWithCycle("guid-manual", "import sub") { it }
        assertTrue(third.blacklistSize() == 0, "третий цикл начинается с пустой ЧС")
        assertTrue(third.id > seenInside!!.id)
    }

    @Test
    fun testStatusSnapshotIsAdditiveAndReflectsLastCycle() {
        val cycle = SubUpdateCycleRegistry.start("sub-1")
        cycle.markFailed("hash-a", "status=404")
        cycle.markSucceeded("pool", "Node-1", 30001)
        SubUpdateCycleRegistry.finish("sub-1", cycle)

        val snapshot = SubUpdateCycleRegistry.statusSnapshot()
        assertEquals(cycle.id, snap(snapshot["cycle"]))
        assertEquals(1, snap(snapshot["blacklist"]))
        assertEquals("pool", snapshot["lastVia"])
        assertEquals(false, snapshot["active"])
        assertTrue((snapshot["lastResultAt"] as Long) > 0L)
    }

    @Test
    fun testCycleDeadlineIsBoundedByLimits() {
        val started = 1_000_000L
        val cycle = SubUpdateCycle(1L, "sub-1", startedAtMs = started)
        assertEquals(started + SubUpdateLimits.CYCLE_DEADLINE_MS, cycle.deadlineAtMs)
        assertFalse(cycle.isExpired(started + 1_000))
        assertTrue(cycle.isExpired(started + SubUpdateLimits.CYCLE_DEADLINE_MS))
        assertEquals(SubUpdateLimits.MAX_NODE_ATTEMPTS, 24)
        assertEquals(SubUpdateLimits.MAX_EPHEMERAL_NODES, 16)
        // Отчёт 56 (D55-1): таймаут попытки поднят 6 000 → 10 000 мс, дедлайн цикла прежний 120 000 мс.
        assertEquals(SubUpdateLimits.ATTEMPT_TIMEOUT_MS, 10_000L)
        assertEquals(SubUpdateLimits.CYCLE_DEADLINE_MS, 120_000L)
    }

    private fun snap(value: Any?): Long = (value as Number).toLong()
}
