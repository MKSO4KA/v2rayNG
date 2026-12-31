package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T15-2 / T15-5 (отчёт 95): пересборка конфига ядра запрашивается только при реальном изменении
 * состава пула, а тёплый пул (`warmStash`) после обновления не держит ссылок на вытесненные ноды.
 *
 * `CoreServiceManager` в JVM-тестах недоступен, поэтому его роль играет подменяемый колбэк
 * [SmartPoolManager.coreConfigReloader]; `probeFunc` — заглушка, реальных проб нет.
 */
class SmartPoolManagerPoolReloadTest {

    private fun node(i: Int): ProfileItem =
        ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.${i / 250}.${i % 250}.1"
            serverPort = "443"
            password = "pwd-$i"
            remarks = "Node-$i"
        }

    private fun poolProfile(): ProfileItem =
        ProfileItem.create(EConfigType.SMART_POOL).apply {
            remarks = "Pool reload test"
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

    @Test
    fun testReloadIsRequestedOnlyWhenCompositionChanged() {
        val initial = (1..4).map { node(it) }
        val reloads = mutableListOf<Int>()
        SmartPoolManager.coreConfigReloader = {
            reloads.add(SmartPoolManager.getPoolConfigProfiles()?.size ?: -1)
            true
        }
        try {
            startTestSession(initial)

            // Тот же состав — fast path: перезагрузки нет.
            assertFalse(SmartPoolManager.applyPoolUpdate(initial))
            assertTrue(reloads.isEmpty(), "При неизменном составе конфиг ядра не пересобирается")

            // Состав изменился: перезагрузка запрашивается один раз, уже по новому списку нод.
            val updated = (1..3).map { node(it) } + node(9)
            assertTrue(SmartPoolManager.applyPoolUpdate(updated))
            assertEquals(1, reloads.size)
            assertEquals(4, reloads[0])
            assertEquals(
                updated.map { it.remarks },
                SmartPoolManager.getPoolConfigProfiles()?.map { it.remarks },
                "Конфиг строится по актуальному списку нод пула (порты позиционные)"
            )
        } finally {
            SmartPoolManager.coreConfigReloader = null
            SmartPoolManager.stop()
        }
    }

    @Test
    fun testPoolChangeWithoutCoreDoesNotThrow() {
        SmartPoolManager.coreConfigReloader = null
        try {
            startTestSession((1..2).map { node(it) })
            assertTrue(SmartPoolManager.applyPoolUpdate(listOf(node(1), node(7))))
            assertEquals(2, SmartPoolManager.getPoolConfigProfiles()?.size)
        } finally {
            SmartPoolManager.stop()
        }
    }

    @Test
    fun testEmptyCandidatesNeverTouchThePool() {
        SmartPoolManager.coreConfigReloader = null
        try {
            startTestSession((1..2).map { node(it) })
            assertFalse(SmartPoolManager.applyPoolUpdate(emptyList()))
            assertEquals(2, SmartPoolManager.getPoolConfigProfiles()?.size)
        } finally {
            SmartPoolManager.stop()
        }
    }

    @Test
    fun testPoolUpdateClearsWarmStashAndLeavesNoEvictedNodeThere() {
        SmartPoolManager.coreConfigReloader = null
        try {
            startTestSession((1..4).map { node(it) })
            val recruiter = SmartPoolManager.recruiter
            assertNotNull(recruiter)
            // Ссылка на ноду, которую обновление вытеснит (Node-1 есть в подписке по другому адресу).
            val evictedRef = SmartNodeState(node(1), localPort = SmartPoolConstants.BASE_POOL_PORT, latencyMs = 90L)
            recruiter!!.warmStash.offer(evictedRef)
            assertEquals(1, recruiter.warmStash.size)

            // Подписка полностью сменила состав: старые ноды вытеснены, тёплый пул сброшен.
            SmartPoolManager.applyPoolUpdate((101..104).map { node(it) })

            assertTrue(recruiter.warmStash.isEmpty(), "После обновления warmStash не держит вытесненные ноды")
            val currentHashes = SmartPoolManager.getPoolConfigProfiles()
                ?.map { SmartNodeHasher.computeNodeHash(it) }?.toSet().orEmpty()
            assertFalse(evictedRef.hash in currentHashes)
            assertTrue(recruiter.warmStash.none { it.hash == evictedRef.hash })

            // Внеочередной набор (triggerRecruitment) ничего не возвращает из вытесненных: пробы дают -1.
            kotlinx.coroutines.runBlocking { recruiter.runRecruitmentCycle(isCritical = true) }
            assertTrue(recruiter.warmStash.isEmpty())
        } finally {
            SmartPoolManager.stop()
        }
    }
}
