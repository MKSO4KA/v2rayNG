package com.v2ray.ang.smartpool

import com.v2ray.ang.util.LogUtil

/**
 * T6-3: перестроенный каскад получения подписки (только для подписки, `subId != null`;
 * Gist-вызовы идут отдельным legacy-путём без перебора).
 *
 * Порядок уровней (решение оркестратора Q2):
 *  1. direct — оригинальным IP устройства; принимается только `2xx` + разбираемый payload
 *     (404/403 и «200, но 0 нод» — отказ уровня, а не успех);
 *  2. ноды активного пула (перебор портов 30001+ по варианту B);
 *  2b. если ядро запущено обычным (не-пул) профилем — одна попытка через SOCKS-инбаут 10808,
 *      второй ядро поверх работающего не поднимаем;
 *  3. эфемерный пул — ТОЛЬКО когда ядро не запущено (`isCoreRunning()==false`).
 *
 * Все три уровня внедряются лямбдами: JVM-тесты проверяют порядок, ЧС и границы без сокетов.
 */
class SubUpdateCascade(
    private val directFetcher: (String, MimicryProfile) -> SubFetchAttempt,
    private val profileFetcher: (String, MimicryProfile) -> SubFetchAttempt,
    private val poolNodesFetcher: (String, MimicryProfile, SubUpdateCycle) -> SubFetchAttempt,
    private val ephemeralFetcher: (String, MimicryProfile, SubUpdateCycle) -> SubFetchAttempt,
    private val isCoreRunning: () -> Boolean,
    private val hasPoolSession: () -> Boolean,
    private val isUsablePayload: (String) -> Boolean = { SmartSubFetcher.isUsableSubscriptionPayload(it) },
    private val log: (String) -> Unit = { LogUtil.i(SmartPoolConstants.TAG, it) },
    private val warn: (String) -> Unit = { LogUtil.w(SmartPoolConstants.TAG, it) }
) {

    fun run(url: String, prof: MimicryProfile, cycle: SubUpdateCycle): SubFetchAttempt {
        // Уровень 1: прямой запрос.
        cycle.recordAttempt()
        val direct = runCatching { directFetcher(url, prof) }.getOrElse {
            SubFetchAttempt(error = it.javaClass.simpleName)
        }
        if (accept(direct)) {
            cycle.markSucceeded(VIA_DIRECT)
            log("✅ [SubUpdate] Получено напрямую (direct), цикл #${cycle.id}")
            return direct.copy(via = VIA_DIRECT, nodes = nodeCount(direct.body))
        }
        warn(
            "↩️ [SubUpdate] Прямой ответ отклонён: code=${direct.status ?: direct.error ?: "err"} " +
                "nodes=${nodeCount(direct.body)} → пробую через ноды пула"
        )

        // Уровень 2: ноды активного пула.
        val pool = runCatching { poolNodesFetcher(url, prof, cycle) }.getOrNull()
        if (pool != null && accept(pool)) return finishSuccess(cycle, pool, pool.via.ifBlank { SubUpdateViaNodes.VIA_POOL })

        // Уровень 2b: ядро запущено обычным профилем — одна попытка через его SOCKS-инбаут.
        if (isCoreRunning() && !hasPoolSession()) {
            val viaProfile = runCatching { profileFetcher(url, prof) }.getOrNull()
            if (viaProfile != null && accept(viaProfile)) {
                cycle.markSucceeded(VIA_PROFILE)
                log(
                    "✅ [SubUpdate] Получено через профиль (SOCKS 127.0.0.1:${SmartPoolConstants.DISPATCHER_PORT}): " +
                        "статус ${viaProfile.status}, узлов ${nodeCount(viaProfile.body)}"
                )
                return finishSuccess(cycle, viaProfile.copy(via = VIA_PROFILE), VIA_PROFILE)
            }
        }

        // Уровень 3: эфемерный пул — только при выключенном ядре и без активной пул-сессии.
        // T6 (отчёт 53, дефект D1): в UI-процессе ядро/пул живут в `:daemon`, поэтому оба флага
        // приходят из межпроцессного снимка; при живой пул-сессии второе ядро на занятых портах
        // 30001+ не поднимается.
        if (!isCoreRunning() && !hasPoolSession()) {
            val ephemeral = runCatching { ephemeralFetcher(url, prof, cycle) }.getOrNull()
            if (ephemeral != null && accept(ephemeral)) {
                return finishSuccess(cycle, ephemeral.copy(via = VIA_EPHEMERAL), ephemeral.via.ifBlank { VIA_EPHEMERAL })
            }
        }

        warn(
            "❌ [SubUpdate] Все рабочие ноды перебраны (${cycle.nodeAttempts} из ${cycle.nodeCandidates}, " +
                "ЧС ${cycle.blacklistSize()}), обновление не получено"
        )
        return SubFetchAttempt(status = pool?.status, error = "exhausted")
    }

    private fun finishSuccess(cycle: SubUpdateCycle, attempt: SubFetchAttempt, via: String): SubFetchAttempt {
        val blacklisted = cycle.blacklistSize()
        if (blacklisted > 0) {
            log("♻️ [SubUpdate] ЧС цикла #${cycle.id} сброшена после успеха (было $blacklisted нод)")
        }
        if (attempt.via.isBlank()) cycle.markSucceeded(via, attempt.viaRemarks, attempt.viaPort)
        return attempt.copy(nodes = nodeCount(attempt.body))
    }

    private fun accept(attempt: SubFetchAttempt): Boolean =
        attempt.accepted && isUsablePayload(attempt.body.orEmpty())

    private fun nodeCount(body: String?): Int {
        if (body.isNullOrBlank()) return 0
        return runCatching { SmartSubFetcher.parseNodesFromPayload(body, logTelemetry = false).size }.getOrDefault(0)
    }

    companion object {
        const val VIA_DIRECT = "direct"
        const val VIA_POOL = SubUpdateViaNodes.VIA_POOL
        const val VIA_PROFILE = "profile"
        const val VIA_EPHEMERAL = "ephemeral"
    }
}
