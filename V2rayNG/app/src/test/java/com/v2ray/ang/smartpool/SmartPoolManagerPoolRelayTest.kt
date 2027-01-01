package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T15-D1 (отчёт 97): обновление подписки из UI-процесса, где пула нет (`balancer == null`),
 * должно уходить в процесс службы, а живой пул в процессе службы пересылать запрос обратно не
 * должен (иначе сообщение зациклилось бы).
 *
 * Роль broadcast'а в JVM-тестах играет подменяемый колбэк [SmartPoolManager.poolUpdateRelay];
 * Android-отправитель (`MessageHelper.sendMsg2Service`) в тестах не вызывается.
 */
class SmartPoolManagerPoolRelayTest {

    private fun node(i: Int): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.${i / 250}.${i % 250}.1"
            serverPort = "443"
            password = "pwd-$i"
            remarks = "Node-$i"
        }

    private fun poolProfile(): ProfileItem =
        ProfileItem.create(EConfigType.SMART_POOL).apply {
            remarks = "Pool relay test"
            subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
            smartPoolTargetSubId = SmartPoolConstants.SMART_POOL_GROUP_ID
            smartPoolFilterRegex = ""
            smartPoolPortLimit = 8
        }

    private fun startTestSession(candidates: List<ProfileItem>): SmartPoolBalancer =
        SmartPoolManager.startSession(
            candidates = candidates,
            profile = poolProfile(),
            probeFunc = { _, _ -> -1L },
            enableDispatcher = false,
            autoStart = false
        )

    /** Подменяет relay на время теста и возвращает записанные вызовы. */
    private fun withRecordingRelay(block: (recorded: MutableList<List<ProfileItem>>) -> Unit) {
        val saved = SmartPoolManager.poolUpdateRelay
        val recorded = mutableListOf<List<ProfileItem>>()
        SmartPoolManager.poolUpdateRelay = { candidates -> recorded.add(candidates) }
        try {
            block(recorded)
        } finally {
            SmartPoolManager.poolUpdateRelay = saved
        }
    }

    @Test
    fun testDefaultRelayIsConfigured() {
        assertNotNull(SmartPoolManager.poolUpdateRelay, "По умолчанию пересылка должна быть настроена")
    }

    @Test
    fun testUpdateOutsideTheServiceProcessIsRelayedAndReturnsFalse() {
        SmartPoolManager.stop()
        withRecordingRelay { recorded ->
            val candidates = listOf(node(1), node(2))
            assertNull(SmartPoolManager.getPoolConfigProfiles(), "Вне процесса службы пула в этом процессе нет")

            assertFalse(SmartPoolManager.applyPoolUpdate(candidates), "Без живого пула состав не применяется")

            assertEquals(1, recorded.size, "Запрос уходит в процесс службы ровно один раз")
            assertEquals(candidates, recorded[0], "В службу пересылаются те же кандидаты")
        }
    }

    @Test
    fun testEmptyCandidatesAreNeitherAppliedNorRelayed() {
        SmartPoolManager.stop()
        withRecordingRelay { recorded ->
            assertFalse(SmartPoolManager.applyPoolUpdate(emptyList()))
            assertTrue(recorded.isEmpty(), "Пустой состав пересылать нечего")
            assertNull(SmartPoolManager.getPoolConfigProfiles())
        }
    }

    @Test
    fun testLivePoolNeverRelaysToTheService() {
        withRecordingRelay { recorded ->
            try {
                val initial = (1..4).map { node(it) }
                startTestSession(initial)

                // Та же раскладка (fast path) — пересылки нет.
                assertFalse(SmartPoolManager.applyPoolUpdate(initial))
                // Состав изменился — применяется на месте, пересылки тоже нет.
                assertTrue(SmartPoolManager.applyPoolUpdate((1..3).map { node(it) } + node(9)))
                assertEquals(4, SmartPoolManager.getPoolConfigProfiles()?.size)

                assertTrue(recorded.isEmpty(), "Живой пул обрабатывает обновление в своём процессе")
            } finally {
                SmartPoolManager.stop()
            }
        }
    }

    @Test
    fun testFailureOfTheRelayDoesNotBreakTheCaller() {
        SmartPoolManager.stop()
        val saved = SmartPoolManager.poolUpdateRelay
        SmartPoolManager.poolUpdateRelay = { throw IllegalStateException("broadcast failed") }
        try {
            assertFalse(
                SmartPoolManager.applyPoolUpdate(listOf(node(1))),
                "Сбой пересылки не должен превращаться в исключение у вызывающего"
            )
        } finally {
            SmartPoolManager.poolUpdateRelay = saved
        }
    }
}
