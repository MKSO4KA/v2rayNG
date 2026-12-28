package com.v2ray.ang.smartpool

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmartEphemeralPoolRunnerTest {

    @Test
    fun testRunnerObjectAvailability() {
        assertNotNull(SmartEphemeralPoolRunner)
    }

    @Test
    fun testCoreActiveReturnsNullWithoutStartingAnything() {
        // Ядро уже запущено: скрытый пул не поднимается, второй ядро поверх работающего не создаём.
        val result = runBlocking {
            SmartEphemeralPoolRunner.fetchWithDeps(
                subUrl = "http://sub.example/x",
                prof = MimicryProfile(),
                cycle = SubUpdateCycle(1L, "sub-1"),
                coreActive = { true },
                candidatesProvider = { error("кандидаты не должны запрашиваться при активном ядре") }
            )
        }
        assertNull(result)
    }

    @Test
    fun testEmptyCandidatesReturnsNull() {
        val result = runBlocking {
            SmartEphemeralPoolRunner.fetchWithDeps(
                subUrl = "http://sub.example/x",
                prof = MimicryProfile(),
                cycle = SubUpdateCycle(2L, "sub-1"),
                coreActive = { false },
                candidatesProvider = { emptyList() },
                poolSessionActive = { false }
            )
        }
        assertNull(result)
    }

    @Test
    fun testActivePoolSessionPreventsEphemeralStart() {
        val result = runBlocking {
            SmartEphemeralPoolRunner.fetchWithDeps(
                subUrl = "http://sub.example/x",
                prof = MimicryProfile(),
                cycle = SubUpdateCycle(3L, "sub-1"),
                coreActive = { false },
                candidatesProvider = { error("кандидаты не должны запрашиваться при активной пул-сессии") },
                poolSessionActive = { true }
            )
        }
        assertNull(result)
    }

    @Test
    fun testBusyPoolPortsPreventEphemeralStart() {
        // D1 (отчёт 53): порты 10807/10808/30001 заняты — пул/ядро уже слушают, второе ядро не поднимаем.
        val result = runBlocking {
            SmartEphemeralPoolRunner.fetchWithDeps(
                subUrl = "http://sub.example/x",
                prof = MimicryProfile(),
                cycle = SubUpdateCycle(4L, "sub-1"),
                coreActive = { false },
                candidatesProvider = { error("кандидаты не должны запрашиваться при занятых портах") },
                poolSessionActive = { false },
                portsBusy = { true }
            )
        }
        assertNull(result)
    }

    @Test
    fun testEphemeralLimitIsBoundedBySixteenNodes() {
        assertEquals(0, SmartEphemeralPoolRunner.ephemeralLimit(0))
        assertEquals(1, SmartEphemeralPoolRunner.ephemeralLimit(1))
        assertEquals(SubUpdateLimits.MAX_EPHEMERAL_NODES, SmartEphemeralPoolRunner.ephemeralLimit(16))
        assertEquals(SubUpdateLimits.MAX_EPHEMERAL_NODES, SmartEphemeralPoolRunner.ephemeralLimit(234))
        assertTrue(SubUpdateLimits.MAX_EPHEMERAL_NODES <= 16)
    }
}
