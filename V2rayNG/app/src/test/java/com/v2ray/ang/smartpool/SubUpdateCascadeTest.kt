package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T6-3 / T6-4 / T6-7: порядок уровней каскада, ЧС цикла и её сброс, негативный случай
 * «перебраны все — обновление не получено». Без сокетов: все уровни внедряются лямбдами.
 */
class SubUpdateCascadeTest {

    private val goodPayload = "vless://uuid@1.2.3.4:443?type=tcp#Node-1"
    private val logs = mutableListOf<String>()

    private fun cascade(
        direct: (String, MimicryProfile) -> SubFetchAttempt = { _, _ -> SubFetchAttempt(status = 404, body = "404 not found") },
        profile: (String, MimicryProfile) -> SubFetchAttempt = { _, _ -> SubFetchAttempt(error = "profile_off") },
        pool: (String, MimicryProfile, SubUpdateCycle) -> SubFetchAttempt = { _, _, _ -> SubFetchAttempt(error = "no_pool") },
        ephemeral: (String, MimicryProfile, SubUpdateCycle) -> SubFetchAttempt = { _, _, _ -> SubFetchAttempt(error = "ephemeral_none") },
        coreRunning: Boolean = false,
        poolSession: Boolean = false,
        usable: (String) -> Boolean = { it.contains("vless://") }
    ) = SubUpdateCascade(
        directFetcher = direct,
        profileFetcher = profile,
        poolNodesFetcher = pool,
        ephemeralFetcher = ephemeral,
        isCoreRunning = { coreRunning },
        hasPoolSession = { poolSession },
        isUsablePayload = usable,
        log = { logs.add(it) },
        warn = { logs.add(it) }
    )

    @Test
    fun testDirectSuccessStopsCascade() {
        var poolCalled = false
        var ephemeralCalled = false
        val cycle = SubUpdateCycle(1L, "sub-1")
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(status = 200, body = goodPayload) },
            pool = { _, _, _ -> poolCalled = true; SubFetchAttempt(error = "no_pool") },
            ephemeral = { _, _, _ -> ephemeralCalled = true; SubFetchAttempt(error = "none") }
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertTrue(result.accepted)
        assertEquals(goodPayload, result.body)
        assertEquals("direct", result.via)
        assertEquals("direct", cycle.lastVia)
        assertFalse(poolCalled, "успех direct не должен запускать перебор нод")
        assertFalse(ephemeralCalled)
        assertEquals(0, cycle.blacklistSize())
    }

    @Test
    fun testDirect404GoesToPoolNodesAndFirstSuccessStops() {
        var ephemeralCalled = false
        val cycle = SubUpdateCycle(2L, "sub-1")
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(status = 404, body = "not found 19 bytes") },
            pool = { _, _, _ ->
                SubFetchAttempt(status = 200, body = goodPayload, via = "pool", viaRemarks = "Leader", viaPort = 30001)
            },
            ephemeral = { _, _, _ -> ephemeralCalled = true; SubFetchAttempt(error = "none") }
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertTrue(result.accepted)
        assertEquals("pool", result.via)
        assertEquals("Leader", result.viaRemarks)
        val rejectedLog = logs.firstOrNull { it.contains("Прямой ответ отклонён") }
        assertTrue(rejectedLog != null, "отказ уровня 1 обязан попасть в лог")
        assertTrue(rejectedLog!!.contains("code=404"), "в логе видно, почему отклонено: $rejectedLog")
        assertFalse(ephemeralCalled, "успех на ноде пула не запускает эфемерный пул")
    }

    @Test
    fun testDirect200WithoutNodesIsRejectedAndPoolIsTried() {
        var poolCalled = false
        val cycle = SubUpdateCycle(3L, "sub-1")
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(status = 200, body = "ok") },
            pool = { _, _, _ ->
                poolCalled = true
                SubFetchAttempt(status = 200, body = goodPayload, via = "pool", viaRemarks = "Node-2", viaPort = 30002)
            }
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertTrue(poolCalled, "200 без единой ноды — не успех, идём в перебор")
        assertTrue(result.accepted)
        assertTrue(logs.any { it.contains("nodes=0") }, "в логе отказа видно nodes=0")
    }

    @Test
    fun testEphemeralUsedWhenCoreIsOff() {
        var ephemeralCalled = false
        val cycle = SubUpdateCycle(4L, "sub-1")
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(error = "refused") },
            pool = { _, _, _ -> SubFetchAttempt(error = "no_pool") },
            ephemeral = { _, _, _ ->
                ephemeralCalled = true
                SubFetchAttempt(status = 200, body = goodPayload, via = "ephemeral", viaRemarks = "Cold-1", viaPort = 30001)
            }
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertTrue(ephemeralCalled)
        assertTrue(result.accepted)
        assertEquals("ephemeral", result.via)
    }

    @Test
    fun testEphemeralNotStartedWhenCoreIsRunning() {
        var ephemeralCalled = false
        var profileCalled = false
        val cycle = SubUpdateCycle(5L, "sub-1")
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(status = 403, body = "forbidden") },
            profile = { _, _ -> profileCalled = true; SubFetchAttempt(status = 200, body = goodPayload, via = "profile") },
            ephemeral = { _, _, _ -> ephemeralCalled = true; SubFetchAttempt(error = "none") },
            coreRunning = true,
            poolSession = false
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertTrue(profileCalled, "ядро с обычным профилем — одна попытка через SOCKS 10808")
        assertFalse(ephemeralCalled, "второе ядро поверх работающего не поднимаем")
        assertTrue(result.accepted)
        assertEquals("profile", result.via)
    }

    @Test
    fun testAllLevelsFailGivesEmptyResultAndNegativeLog() {
        val cycle = SubUpdateCycle(6L, "sub-1")
        cycle.nodeCandidates = 3
        cycle.nodeAttempts = 3
        val result = cascade(
            direct = { _, _ -> SubFetchAttempt(status = 404, body = "404") },
            pool = { _, _, _ -> SubFetchAttempt(error = "pool_exhausted") },
            ephemeral = { _, _, _ -> SubFetchAttempt(error = "ephemeral_none") },
            coreRunning = false
        ).run("http://sub.example/x", MimicryProfile(), cycle)

        assertFalse(result.accepted)
        assertNull(result.body)
        val negative = logs.lastOrNull { it.contains("Все рабочие ноды перебраны") }
        assertTrue(negative != null, "негативный случай обязан быть в логе: $logs")
        assertTrue(negative!!.contains("3 из 3") && negative.contains("ЧС 0"), "в логе есть счётчики: $negative")
    }

    @Test
    fun testNodeWalkerBlacklistsDeadNodeAndSecondNodeSucceeds() {
        val cycle = SubUpdateCycle(7L, "sub-1")
        val tried = mutableListOf<Int>()
        val nodes = listOf(
            SubUpdateNode("hash-1", "Node-1", 30001, 50),
            SubUpdateNode("hash-2", "Node-2", 30002, 80)
        )
        val walkerLogs = mutableListOf<String>()

        val attempt = SubUpdateViaNodes.fetch(
            url = "http://sub.example/x",
            profile = MimicryProfile(),
            cycle = cycle,
            candidates = nodes,
            auth = "ang_internal_pool" to "token",
            getter = { _, _, port, _, _ ->
                tried += port
                if (port == 30001) SubHttpResponse(null, null, SubNodeHttpFetcher.ERR_TIMEOUT)
                else SubHttpResponse(200, goodPayload, null)
            },
            isUsablePayload = { it.contains("vless://") },
            log = { walkerLogs.add(it) },
            warn = { walkerLogs.add(it) }
        )

        assertTrue(attempt.accepted)
        assertEquals(30002, attempt.viaPort)
        assertEquals("Node-2", attempt.viaRemarks)
        assertEquals(listOf(30001, 30002), tried)
        assertTrue(cycle.isBlacklisted("hash-1"), "мёртвая нода — в ЧС цикла")
        assertFalse(cycle.isBlacklisted("hash-2"))
        assertTrue(cycle.lastVia == "pool")
        assertTrue(walkerLogs.any { it.contains("в ЧС цикла: timeout") }, "каждая неудачная нода логируется: $walkerLogs")
        assertTrue(walkerLogs.any { it.contains("Получено через ноду 'Node-2'") }, "успех логируется: $walkerLogs")
        assertEquals(2, cycle.nodeAttempts)
        assertEquals(2, cycle.nodeCandidates)
    }

    @Test
    fun testWalkerSkipsBlacklistedNodeOnSameCycle() {
        val cycle = SubUpdateCycle(8L, "sub-1")
        cycle.markFailed("hash-1", "status=404")
        val tried = mutableListOf<Int>()
        val nodes = listOf(
            SubUpdateNode("hash-1", "Node-1", 30001, 50),
            SubUpdateNode("hash-2", "Node-2", 30002, 80)
        )
        val attempt = SubUpdateViaNodes.fetch(
            url = "http://sub.example/x",
            profile = MimicryProfile(),
            cycle = cycle,
            candidates = nodes,
            auth = null,
            getter = { _, _, port, _, _ ->
                tried += port
                SubHttpResponse(404, "nope", null)
            },
            isUsablePayload = { it.contains("vless://") },
            log = {},
            warn = {}
        )
        assertFalse(attempt.accepted)
        assertEquals(listOf(30002), tried, "нода из ЧС этого цикла повторно не пробуется")
        assertTrue(cycle.isBlacklisted("hash-2"))
    }

    @Test
    fun testWalkerRespectsMaxNodeAttempts() {
        val cycle = SubUpdateCycle(9L, "sub-1")
        val nodes = (0 until 40).map { SubUpdateNode("h-$it", "Node-$it", 30001 + it, it.toLong()) }
        var calls = 0
        val attempt = SubUpdateViaNodes.fetch(
            url = "http://sub.example/x",
            profile = MimicryProfile(),
            cycle = cycle,
            candidates = nodes,
            auth = null,
            getter = { _, _, _, _, _ ->
                calls++
                SubHttpResponse(404, "nope", null)
            },
            isUsablePayload = { it.contains("vless://") },
            log = {},
            warn = {}
        )
        assertFalse(attempt.accepted)
        assertEquals(SubUpdateLimits.MAX_NODE_ATTEMPTS, calls, "не больше MAX_NODE_ATTEMPTS попыток за цикл")
        assertEquals(SubUpdateLimits.MAX_NODE_ATTEMPTS, cycle.blacklistSize())
    }

    @Test
    fun testWalkerStopsAtCycleDeadline() {
        val started = System.currentTimeMillis() - SubUpdateLimits.CYCLE_DEADLINE_MS - 1
        val cycle = SubUpdateCycle(10L, "sub-1", startedAtMs = started)
        var calls = 0
        val nodes = listOf(SubUpdateNode("h-1", "Node-1", 30001, 10), SubUpdateNode("h-2", "Node-2", 30002, 20))
        val attempt = SubUpdateViaNodes.fetch(
            url = "http://sub.example/x",
            profile = MimicryProfile(),
            cycle = cycle,
            candidates = nodes,
            auth = null,
            getter = { _, _, _, _, _ -> calls++; SubHttpResponse(200, goodPayload, null) },
            isUsablePayload = { it.contains("vless://") },
            log = {},
            warn = {},
            now = { System.currentTimeMillis() }
        )
        assertFalse(attempt.accepted)
        assertEquals(0, calls, "просроченный дедлайн цикла не делает новых попыток")
    }

    @Test
    fun testBlacklistResetAfterSuccessAndNewCycleStartsEmpty() {
        SubUpdateCycleRegistry.clear()
        val cycle = SubUpdateCycleRegistry.start("sub-1")
        val nodes = listOf(
            SubUpdateNode("hash-1", "Node-1", 30001, 50),
            SubUpdateNode("hash-2", "Node-2", 30002, 80)
        )
        val cascadeLogs = mutableListOf<String>()
        var firstPort = -1
        val cascade = SubUpdateCascade(
            directFetcher = { _, _ -> SubFetchAttempt(status = 404, body = "404") },
            profileFetcher = { _, _ -> SubFetchAttempt(error = "profile_off") },
            poolNodesFetcher = { url, prof, c ->
                SubUpdateViaNodes.fetch(
                    url = url,
                    profile = prof,
                    cycle = c,
                    candidates = nodes,
                    auth = null,
                    getter = { _, _, port, _, _ ->
                        if (firstPort < 0) firstPort = port
                        if (port == 30001) SubHttpResponse(404, "nope", null) else SubHttpResponse(200, goodPayload, null)
                    },
                    isUsablePayload = { it.contains("vless://") },
                    log = { cascadeLogs.add(it) },
                    warn = { cascadeLogs.add(it) }
                )
            },
            ephemeralFetcher = { _, _, _ -> SubFetchAttempt(error = "none") },
            isCoreRunning = { false },
            hasPoolSession = { true },
            isUsablePayload = { it.contains("vless://") },
            log = { cascadeLogs.add(it) },
            warn = { cascadeLogs.add(it) }
        )

        val result = cascade.run("http://sub.example/x", MimicryProfile(), cycle)
        assertTrue(result.accepted)
        assertEquals(30001, firstPort, "перебор начался с лидера")
        assertEquals(30002, result.viaPort, "подписка получена со второй ноды")
        assertEquals(1, cycle.blacklistSize(), "в ЧС одна мёртвая нода")
        assertTrue(cascadeLogs.any { it.contains("ЧС цикла #${cycle.id} сброшена после успеха (было 1 нод)") }, "сброс ЧС виден в логе: $cascadeLogs")

        // Цикл завершён (как в AngSubscriptionUpdater) — следующий цикл начинается с пустой ЧС.
        SubUpdateCycleRegistry.finish("sub-1", cycle)
        val next = SubUpdateCycleRegistry.start("sub-1")
        assertEquals(0, next.blacklistSize())
        assertFalse(next.isBlacklisted("hash-1"))
        assertTrue(next.id > cycle.id)
        SubUpdateCycleRegistry.clear()
    }

    @Test
    fun testUsablePayloadAcceptsOnlyParseableSubscription() {
        assertTrue(SmartSubFetcher.isUsableSubscriptionPayload(goodPayload))
        assertFalse(SmartSubFetcher.isUsableSubscriptionPayload("404 not found"))
        assertFalse(SmartSubFetcher.isUsableSubscriptionPayload("ok"))
        assertFalse(SmartSubFetcher.isUsableSubscriptionPayload(""))
    }
}
