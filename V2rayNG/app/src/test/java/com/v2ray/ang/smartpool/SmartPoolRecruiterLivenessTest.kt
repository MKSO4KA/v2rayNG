package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * D4-остаток (отчёт 39): cutoff-проба рекрутёра — это отбор в тёплый пул, а не проверка liveness.
 * Короткий cutoff (`worstStandby + tolerance` ≈ 150…500 мс) больше не переводит ноду в
 * `lastProbeOk = false`; счётчики пробы обновляет только успешный ответ, а семантика тёплого пула
 * (`в warmStash только rtt ≤ cutoff`, `respondedCount`/удвоение cutoff) не меняется.
 */
class SmartPoolRecruiterLivenessTest {

    private fun createNode(index: Int, name: String = "Node-$index"): ProfileItem {
        return ProfileItem.create(EConfigType.VLESS).apply {
            server = "10.6.0.$index"
            serverPort = "443"
            remarks = name
        }
    }

    /**
     * Пул из 12 нод: лидер 30001 и 8 стендби 30002…30009 с задержками 60…130 мс.
     * worstStandby = 130 → cutoff = 130 + 30 = 160 мс; холодные — 30010…30012.
     */
    private fun balancerWithStandbys(): SmartPoolBalancer {
        val balancer = SmartPoolBalancer((1..12).map { createNode(it) })
        val byPort = balancer.listAll().associateBy { it.localPort }
        val leader = byPort.getValue(30001)
        leader.latencyMs = 50L
        balancer.setEarlyLeader(leader)
        for (port in 30002..30009) {
            val standby = byPort.getValue(port)
            standby.latencyMs = 60L + (port - 30002) * 10L // 60…130
            balancer.addEarlyStandby(standby)
        }
        assertEquals(8, balancer.getStandbyCount())
        assertEquals(130L, balancer.getWorstStandbyRTT())
        return balancer
    }

    @Test
    fun testCutoffTimeoutDoesNotFlipLastProbeOk() = runBlocking {
        val balancer = balancerWithStandbys()
        val byPort = balancer.listAll().associateBy { it.localPort }

        // Честные пробы до рекрутёра: 30010 — жив (240 мс), 30011 — «мерили, не ответило», 30012 — не мерили.
        val honestAlive = byPort.getValue(30010)
        honestAlive.markProbe(240L)
        honestAlive.latencyMs = 240L
        val honestDead = byPort.getValue(30011)
        honestDead.markProbe(-1L)
        val neverProbed = byPort.getValue(30012)

        val before = SmartPoolProbeStats.summary(balancer.listAll())
        assertEquals(1, (before["alive"] as Number).toInt())
        assertEquals(1, (before["dead"] as Number).toInt())
        assertEquals(10, (before["unprobed"] as Number).toInt())

        // Рекрутёр: cutoff 160 мс, а проба на этом таймауте не отвечает (как медленная нода в проде).
        val recruiter = SmartPoolRecruiter(balancer, toleranceMs = 30.0) { _, _ -> -1L }
        recruiter.runColdRecruitPass()

        // Живая нода остаётся живой: cutoff-таймаут не пишет lastProbeOk=false и не крутит счётчики.
        assertTrue(honestAlive.lastProbeOk, "cutoff-таймаут не должен переводить живую ноду в lastProbeOk=false")
        assertEquals(1, honestAlive.probeCount, "cutoff-таймаут не должен увеличивать probeCount")
        assertEquals(240L, honestAlive.latencyMs)

        // «Мерили, не ответило» и «не мерили» не перезаписываются cutoff-таймаутом.
        assertFalse(honestDead.lastProbeOk)
        assertEquals(1, honestDead.probeCount)
        assertEquals(-1L, honestDead.latencyMs)
        assertEquals(0, neverProbed.probeCount)
        assertFalse(neverProbed.lastProbeOk)
        assertEquals(0L, neverProbed.lastProbeAt)

        // Метрика «сколько живых» не проседает от cutoff-таймаута: как было, так и осталось.
        val after = SmartPoolProbeStats.summary(balancer.listAll())
        assertEquals(before["alive"], after["alive"])
        assertEquals(before["dead"], after["dead"])
        assertEquals(before["unprobed"], after["unprobed"])
        assertEquals(before["aliveRatio"], after["aliveRatio"])
        assertTrue(recruiter.warmStash.isEmpty(), "при cutoff-таймауте в тёплый пул никто не попадает")
    }

    @Test
    fun testSlowLiveNodeStaysAliveButOutOfWarmStashFastNodeEnters() = runBlocking {
        val balancer = balancerWithStandbys()
        val slowPort = 30010
        val fastPort = 30011
        // 400 мс — живая, но медленнее cutoff (160 мс) и медленнее maxAllowedRTT (130 − 30 = 100);
        // 70 мс — быстрее cutoff и в пределах толерантности.
        val recruiter = SmartPoolRecruiter(balancer, toleranceMs = 30.0) { port, _ ->
            when (port) {
                slowPort -> 400L
                fastPort -> 70L
                else -> -1L
            }
        }
        recruiter.runColdRecruitPass()

        val slow = balancer.listAll().first { it.localPort == slowPort }
        assertTrue(slow.lastProbeOk, "ответившая (пусть и медленно) нода жива")
        assertEquals(1, slow.probeCount)
        assertEquals(400L, slow.latencyMs)
        assertFalse(recruiter.warmStash.any { it.localPort == slowPort }, "медленнее cutoff — не в тёплый пул")
        assertEquals(8, balancer.getStandbyCount(), "политика стендби не изменилась")

        val fast = balancer.listAll().first { it.localPort == fastPort }
        assertTrue(fast.lastProbeOk)
        assertEquals(1, fast.probeCount)
        assertEquals(70L, fast.latencyMs)
        assertTrue(recruiter.warmStash.any { it.localPort == fastPort }, "быстрее cutoff — в тёплом пуле, как раньше")
    }
}
