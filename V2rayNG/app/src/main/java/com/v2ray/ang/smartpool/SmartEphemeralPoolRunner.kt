package com.v2ray.ang.smartpool

import com.v2ray.ang.AngApplication
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.smartpool.crash.SmartPoolQuarantineManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Уровень 3 каскада: скрытый запуск временного инстанса SmartPool (только прокси, без тумблера VPN)
 * для обновления подписки, когда ядро выключено и активной пул-сессии нет.
 *
 * T6-5 (отчёт 51): исправлено главное — попытки идут в порты нод 30001+ через
 * [SubNodeHttpFetcher] с внутренней SOCKS-авторизацией [SmartPoolManager.getPoolAuthCredentials]
 * (раньше — SOCKS без пароля в один порт 30001, D-5) и перебором нод, а не одной. Неудачная нода
 * уходит в ЧС ТЕКУЩЕГО цикла обновления. Ядро поднимается ТОЛЬКО при выключенном основном
 * (`coreActive()==false`) и отсутствии активной пул-сессии; `stopLoop()` — в `finally`.
 */
object SmartEphemeralPoolRunner {
    private val ephemeralMutex = Mutex()

    fun isCoreActive(): Boolean = CoreServiceManager.isRunning()

    /** Сколько нод максимум поднимает эфемерный пул (не 256 — обновлению хватит 16). */
    fun ephemeralLimit(candidatesCount: Int): Int =
        candidatesCount.coerceAtLeast(0).coerceAtMost(SubUpdateLimits.MAX_EPHEMERAL_NODES)

    suspend fun fetchViaEphemeralPool(subUrl: String, prof: MimicryProfile): String? =
        fetchViaEphemeralPool(subUrl, prof, null)

    suspend fun fetchViaEphemeralPool(subUrl: String, prof: MimicryProfile, cycle: SubUpdateCycle?): String? =
        fetchWithDeps(
            subUrl = subUrl,
            prof = prof,
            cycle = cycle,
            // T6 (отчёт 53, D1): состояние ядра, пул-сессия и занятость портов — из
            // SubUpdateProcessState (свой процесс, иначе межпроцессный снимок `:daemon`).
            coreActive = { SubUpdateProcessState.isCoreRunning() },
            candidatesProvider = { SmartPoolManager.getValidPoolCandidates() },
            poolSessionActive = { SubUpdateProcessState.hasPoolSession() },
            portsBusy = { SubUpdateProcessState.portsBusy() }
        )

    /**
     * Реализация с внедряемыми проверками: JVM-тесты подменяют [coreActive]/[candidatesProvider]
     * и проверяют ранние выходы без запуска ядра и без Android.
     */
    internal suspend fun fetchWithDeps(
        subUrl: String,
        prof: MimicryProfile,
        cycle: SubUpdateCycle?,
        coreActive: () -> Boolean,
        candidatesProvider: () -> List<ProfileItem>,
        poolSessionActive: () -> Boolean = {
            runCatching { SmartPoolManager.getCurrentLeader() != null }.getOrDefault(false)
        },
        portsBusy: () -> Boolean = { false }
    ): String? {
        if (coreActive()) return null
        if (poolSessionActive()) {
            LogUtil.d(SmartPoolConstants.TAG, "↩️ [EphemeralPool] Пул уже активен — скрытое ядро не поднимаем")
            return null
        }
        // Дешёвая страховка от D1: порты 10807/10808/30001 заняты — пул/ядро уже слушают,
        // второе ядро подняло бы конфликт портов и socks_auth на чужих инбаунах.
        if (portsBusy()) {
            LogUtil.w(SmartPoolConstants.TAG, "↩️ [EphemeralPool] Порты пула/диспетчера заняты — скрытое ядро не поднимаем")
            return null
        }

        return ephemeralMutex.withLock {
            if (coreActive()) return@withLock null

            val rawCandidates = candidatesProvider()
            val limit = ephemeralLimit(rawCandidates.size)
            if (limit <= 0) {
                LogUtil.d(SmartPoolConstants.TAG, "⚠️ [EphemeralPool] Нет доступных кандидатов для временного пула")
                return@withLock null
            }
            // Тот же порядок, что и в buildMultiInboundConfig: порт = BASE_POOL_PORT + индекс.
            val ordered = SmartPoolNodeFilter.filterAndDeduplicate(rawCandidates)
                .filterNot { SmartPoolQuarantineManager.isQuarantined(it) }
                .take(limit)
            if (ordered.isEmpty()) {
                LogUtil.d(SmartPoolConstants.TAG, "⚠️ [EphemeralPool] Нет доступных кандидатов для временного пула")
                return@withLock null
            }

            val activeCycle = cycle ?: SubUpdateCycle(0L, "ephemeral")
            val deadline = minOf(
                System.currentTimeMillis() + SubUpdateLimits.EPHEMERAL_DEADLINE_MS,
                activeCycle.deadlineAtMs
            )

            LogUtil.i(
                SmartPoolConstants.TAG,
                "⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (${ordered.size} нод)..."
            )
            var controller: CoreController? = null
            try {
                val context = AngApplication.application
                CoreNativeManager.initCoreEnv(context)
                val dummyHandler = object : CoreCallbackHandler {
                    override fun startup(): Long = 0
                    override fun shutdown(): Long = 0
                    override fun onEmitStatus(l: Long, s: String?): Long = 0
                }
                val ctrl = CoreNativeManager.newCoreController(dummyHandler)
                controller = ctrl

                val config = SmartPoolConfigBuilder.buildMultiInboundConfig(context, ordered, limit)
                val configJson = JsonUtil.toJson(config)
                if (configJson.isNullOrBlank()) {
                    LogUtil.w(SmartPoolConstants.TAG, "❌ [EphemeralPool] Конфиг временного ядра пуст")
                    return@withLock null
                }

                ctrl.startLoop(configJson, 0)
                if (!ctrl.isRunning) {
                    LogUtil.w(
                        SmartPoolConstants.TAG,
                        "❌ [EphemeralPool] Не удалось запустить временное ядро (порт 10807/30001+ занят?)"
                    )
                    return@withLock null
                }

                if (!waitForPort(SmartPoolConstants.BASE_POOL_PORT, SubUpdateLimits.EPHEMERAL_START_WAIT_MS, deadline)) {
                    LogUtil.w(
                        SmartPoolConstants.TAG,
                        "❌ [EphemeralPool] Временное ядро не открыло порт ${SmartPoolConstants.BASE_POOL_PORT} " +
                            "за ${SubUpdateLimits.EPHEMERAL_START_WAIT_MS} мс"
                    )
                    return@withLock null
                }

                val auth = SmartPoolManager.getPoolAuthCredentials()
                val nodes = ordered.mapIndexed { index, node ->
                    SubUpdateNode(
                        key = SmartNodeHasher.computeNodeHash(node),
                        remarks = node.remarks.orEmpty(),
                        localPort = SmartPoolConstants.BASE_POOL_PORT + index
                    )
                }
                val attempt = SubUpdateViaNodes.fetch(
                    url = subUrl,
                    profile = prof,
                    cycle = activeCycle,
                    candidates = nodes,
                    auth = auth,
                    timeoutMs = SubUpdateLimits.ATTEMPT_TIMEOUT_MS,
                    deadlineAtMs = deadline
                )
                if (attempt.accepted) return@withLock attempt.body
                LogUtil.w(SmartPoolConstants.TAG, "❌ [EphemeralPool] Через скрытый пул подписку получить не удалось")
                null
            } catch (e: Exception) {
                LogUtil.e(SmartPoolConstants.TAG, "❌ [EphemeralPool] Ошибка загрузки через скрытый пул: ${e.javaClass.simpleName}")
                null
            } finally {
                runCatching { controller?.stopLoop() }
                LogUtil.i(SmartPoolConstants.TAG, "⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты")
            }
        }
    }

    /** Ждёт, пока временное ядро начнёт слушать порт ноды: TCP-connect раз в 100 мс до дедлайна. */
    private fun waitForPort(port: Int, waitMs: Long, deadline: Long): Boolean {
        val until = minOf(System.currentTimeMillis() + waitMs, deadline)
        while (System.currentTimeMillis() < until) {
            val ok = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", port), 200)
                    true
                }
            }.getOrDefault(false)
            if (ok) return true
            runCatching { Thread.sleep(100) }
        }
        return false
    }
}
