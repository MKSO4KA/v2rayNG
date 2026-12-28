package com.v2ray.ang.smartpool

import com.tencent.mmkv.MMKV
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.net.InetSocketAddress
import java.net.Socket

/**
 * T6 (отчёт 53): межпроцессный снимок состояния SmartPool для каскада обновления подписки.
 *
 * Ядро и сессия пула живут в процессе `:daemon`, а обновление подписки может триггериться из
 * любого процесса (UI, `:daemon`, `:bg`). Раньше флаги «ядро запущено» и «пул активен» были
 * объектами процесса (`CoreServiceManager.isRunning()`, `SmartPoolManager.getCurrentLeader()`),
 * поэтому в UI-процессе они всегда `false` → уровень 2 каскада не получал нод, а уровень 3
 * поднимал эфемерный пул на уже занятых портах (дефект D1 отчёта 52). `SubUpdateCycleRegistry`
 * был так же in-process → ключ `subUpdate` в `/status` (`:daemon`) не менялся (дефект D2).
 *
 * Здесь — отдельный MULTI_PROCESS MMKV-файл (не `settingsStorage`, существующие форматы не
 * меняются) с тремя JSON-снимками: `pool`, `core`, `cycle`. Пишет владелец состояния, читает
 * любой процесс; снимок протухает по `updatedAt` (TTL), поэтому смерть `:daemon` возвращает
 * прежнее поведение. Токен пул-сессии — случайный UUID процесса, лежит только в приватном
 * MMKV приложения (тот же UID) и никогда не пишется в логи и в `/status`.
 */
interface SubUpdateSharedStore {
    fun read(key: String): String?
    fun write(key: String, value: String)
}

/** Нода живого пула, которую видит другой процесс (транспорт + логи; без адресов серверов). */
data class PoolSharedNode(
    val key: String? = null,
    val localPort: Int = 0,
    val remarks: String? = null,
    val latencyMs: Long = 0L
)

/** Снимок активной пул-сессии (`:daemon`). `token` — только в приватном MMKV, не в логах. */
data class PoolSharedSnapshot(
    val active: Boolean = false,
    val user: String? = null,
    val token: String? = null,
    val leaderPort: Int? = null,
    val leaderRemarks: String? = null,
    val nodes: List<PoolSharedNode>? = null,
    val updatedAt: Long = 0L
)

/** Снимок «ядро запущено» (`:daemon`): какой SOCKS-инбаут слушает обычный профиль. */
data class CoreSharedSnapshot(
    val active: Boolean = false,
    val socksPort: Int = 0,
    val updatedAt: Long = 0L
)

/** Снимок цикла обновления подписки для `subUpdate` в `/status` (без URL/токенов). */
data class CycleSharedSnapshot(
    val cycle: Long = 0L,
    val active: Boolean = false,
    val attempts: Int = 0,
    val blacklist: Int = 0,
    val lastVia: String? = null,
    val lastResultAt: Long = 0L,
    val updatedAt: Long = 0L
)

object SubUpdateSharedState {
    const val STORE_ID = "SMARTPOOL_SUB_UPDATE"
    const val KEY_POOL = "pool"
    const val KEY_CORE = "core"
    const val KEY_CYCLE = "cycle"

    /** Сколько снимок пула/ядра считается живым без обновления (heartbeat — раз в [HEARTBEAT_MS]). */
    const val TTL_MS = 90_000L
    /** Период обновления `updatedAt` владельцем состояния. */
    const val HEARTBEAT_MS = 25_000L
    /** Дольше этого срока «активный» цикл из снимка считается брошенным (дедлайн цикла 120 с). */
    const val CYCLE_ACTIVE_TTL_MS = 150_000L

    private const val TAG = SmartPoolConstants.TAG

    private class MmkvSharedStore : SubUpdateSharedStore {
        private val storage by lazy { MMKV.mmkvWithID(STORE_ID, MMKV.MULTI_PROCESS_MODE) }
        override fun read(key: String): String? = runCatching { storage.decodeString(key) }.getOrNull()
        override fun write(key: String, value: String) {
            runCatching { storage.encode(key, value) }
                .onFailure { LogUtil.w(TAG, "SubUpdate state write failed: ${it.javaClass.simpleName}") }
        }
    }

    @Volatile
    private var override: SubUpdateSharedStore? = null
    private val defaultStore: SubUpdateSharedStore by lazy { MmkvSharedStore() }

    /** Сеам для JVM-тестов: MMKV в JVM недоступен, тесты подставляют in-memory хранилище. */
    fun installStore(store: SubUpdateSharedStore?) {
        override = store
    }

    /** Только для тестов: вернуть боевое хранилище и забыть внедрённое. */
    fun reset() {
        override = null
    }

    private fun store(): SubUpdateSharedStore? {
        override?.let { return it }
        // До инициализации MMKV (и в JVM-тестах без сеама) межпроцессного состояния нет.
        if (!MmkvManager.isInitialized) return null
        return defaultStore
    }

    // ---------- кодек (чистые функции, проверяются на JVM) ----------

    fun encodePool(snapshot: PoolSharedSnapshot): String = JsonUtil.toJson(snapshot)

    fun decodePool(json: String?): PoolSharedSnapshot? =
        json?.takeIf { it.isNotBlank() }
            ?.let { runCatching { JsonUtil.fromJson(it, PoolSharedSnapshot::class.java) }.getOrNull() }

    fun encodeCore(snapshot: CoreSharedSnapshot): String = JsonUtil.toJson(snapshot)

    fun decodeCore(json: String?): CoreSharedSnapshot? =
        json?.takeIf { it.isNotBlank() }
            ?.let { runCatching { JsonUtil.fromJson(it, CoreSharedSnapshot::class.java) }.getOrNull() }

    fun encodeCycle(snapshot: CycleSharedSnapshot): String = JsonUtil.toJson(snapshot)

    fun decodeCycle(json: String?): CycleSharedSnapshot? =
        json?.takeIf { it.isNotBlank() }
            ?.let { runCatching { JsonUtil.fromJson(it, CycleSharedSnapshot::class.java) }.getOrNull() }

    // ---------- писатели (вызываются владельцем состояния) ----------

    /** Снимок активной пул-сессии: `startSession`, смена лидера, heartbeat, `stopSession`. */
    fun publishPool(
        user: String,
        token: String,
        leaderPort: Int?,
        leaderRemarks: String?,
        nodes: List<SubUpdateNode>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val snapshot = PoolSharedSnapshot(
            active = true,
            user = user,
            token = token,
            leaderPort = leaderPort,
            leaderRemarks = leaderRemarks,
            nodes = nodes.map { PoolSharedNode(it.key, it.localPort, it.remarks, it.latencyMs) },
            updatedAt = nowMs
        )
        store()?.write(KEY_POOL, encodePool(snapshot))
    }

    /** `stopSession`: снимок гасится, чужие процессы больше не считают пул активным. */
    fun clearPool(nowMs: Long = System.currentTimeMillis()) {
        store()?.write(KEY_POOL, encodePool(PoolSharedSnapshot(active = false, updatedAt = nowMs)))
    }

    /** Снимок «ядро запущено»: `startCoreLoop`/`launchCore`, heartbeat, `stopCoreLoop`. */
    fun publishCore(active: Boolean, socksPort: Int, nowMs: Long = System.currentTimeMillis()) {
        store()?.write(KEY_CORE, encodeCore(CoreSharedSnapshot(active = active, socksPort = socksPort, updatedAt = nowMs)))
    }

    /** Снимок цикла обновления подписки — при каждом изменении цикла и на финише. */
    fun publishCycle(
        cycle: Long,
        active: Boolean,
        attempts: Int,
        blacklist: Int,
        lastVia: String?,
        lastResultAt: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val snapshot = CycleSharedSnapshot(
            cycle = cycle,
            active = active,
            attempts = attempts,
            blacklist = blacklist,
            lastVia = lastVia,
            lastResultAt = lastResultAt,
            updatedAt = nowMs
        )
        store()?.write(KEY_CYCLE, encodeCycle(snapshot))
    }

    // ---------- читатели (любой процесс) ----------

    /** Свежий снимок пула; `null` — пула нет либо снимок протух (`:daemon` умер). */
    fun poolSnapshot(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = TTL_MS): PoolSharedSnapshot? {
        val snapshot = decodePool(store()?.read(KEY_POOL)) ?: return null
        if (snapshot.active != true) return null
        if (nowMs - snapshot.updatedAt > ttlMs) return null
        return snapshot
    }

    /** Активная пул-сессия по снимку: `active=true` и снимок свежий. */
    fun isPoolSessionActive(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = TTL_MS): Boolean =
        poolSnapshot(nowMs, ttlMs) != null

    /** Кандидаты уровня 2 каскада из снимка (порядок сохранён писателем). */
    fun poolNodes(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = TTL_MS): List<SubUpdateNode> =
        poolSnapshot(nowMs, ttlMs)?.nodes.orEmpty().map {
            SubUpdateNode(
                key = it.key.orEmpty(),
                remarks = it.remarks.orEmpty(),
                localPort = it.localPort,
                latencyMs = it.latencyMs
            )
        }

    /** Внутренние креды пул-сессии из снимка (user + случайный токен сессии). */
    fun poolAuth(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = TTL_MS): Pair<String, String>? {
        val snapshot = poolSnapshot(nowMs, ttlMs) ?: return null
        val user = snapshot.user.orEmpty()
        val token = snapshot.token.orEmpty()
        if (user.isBlank() || token.isBlank()) return null
        return user to token
    }

    /** Ядро запущено по снимку (свежесть по `updatedAt`). */
    fun isCoreRunning(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = TTL_MS): Boolean {
        val snapshot = decodeCore(store()?.read(KEY_CORE)) ?: return false
        if (snapshot.active != true) return false
        return nowMs - snapshot.updatedAt <= ttlMs
    }

    /** Секция `subUpdate` для `/status` из снимка цикла (та же форма, что в реестре). */
    fun sharedCycleStatus(nowMs: Long = System.currentTimeMillis()): Map<String, Any?>? {
        val snapshot = decodeCycle(store()?.read(KEY_CYCLE)) ?: return null
        val stillActive = snapshot.active == true && nowMs - snapshot.updatedAt <= CYCLE_ACTIVE_TTL_MS
        return linkedMapOf(
            "cycle" to snapshot.cycle,
            "active" to stillActive,
            "attempts" to snapshot.attempts,
            "blacklist" to snapshot.blacklist,
            "lastVia" to (snapshot.lastVia ?: "none").ifBlank { "none" },
            "lastResultAt" to snapshot.lastResultAt
        )
    }
}

/**
 * T6 (отчёт 53): состояние для каскада обновления подписки — «своё» из памяти процесса,
 * иначе межпроцессный снимок. Каскад спрашивает только этот объект, поэтому одинаково
 * работает в UI-процессе, `:daemon` и `:bg`. Все проверки внедряемы — JVM-тесты подменяют
 * локальные источники и хранилище.
 */
object SubUpdateProcessState {

    private val defaultLocalCoreRunning: () -> Boolean = {
        runCatching { CoreServiceManager.isRunning() }.getOrDefault(false)
    }
    private val defaultLocalHasPoolSession: () -> Boolean = {
        runCatching { SmartPoolManager.getCurrentLeader() != null }.getOrDefault(false)
    }
    private val defaultLocalPoolCandidates: () -> List<SubUpdateNode> = {
        runCatching { SmartPoolManager.getPoolUpdateCandidates() }.getOrElse { emptyList() }
    }
    private val defaultLocalPoolAuth: () -> Pair<String, String>? = {
        runCatching { SmartPoolManager.getPoolAuthCredentials() }.getOrNull()
    }

    @Volatile
    var localCoreRunning: () -> Boolean = defaultLocalCoreRunning
    @Volatile
    var localHasPoolSession: () -> Boolean = defaultLocalHasPoolSession
    @Volatile
    var localPoolCandidates: () -> List<SubUpdateNode> = defaultLocalPoolCandidates
    @Volatile
    var localPoolAuth: () -> Pair<String, String>? = defaultLocalPoolAuth
    @Volatile
    var now: () -> Long = { System.currentTimeMillis() }
    @Volatile
    var isPortListening: (Int) -> Boolean = { port ->
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), PORT_PROBE_TIMEOUT_MS)
                true
            }
        }.getOrDefault(false)
    }

    /** Порты, занятость которых запрещает поднимать эфемерный пул. */
    val ephemeralPorts: List<Int> = listOf(
        com.v2ray.ang.core.CoreDirectSocks.PORT,
        SmartPoolConstants.DISPATCHER_PORT,
        SmartPoolConstants.BASE_POOL_PORT
    )

    private const val PORT_PROBE_TIMEOUT_MS = 150

    /** Только для тестов: вернуть боевые источники состояния процесса. */
    fun reset() {
        localCoreRunning = defaultLocalCoreRunning
        localHasPoolSession = defaultLocalHasPoolSession
        localPoolCandidates = defaultLocalPoolCandidates
        localPoolAuth = defaultLocalPoolAuth
        now = { System.currentTimeMillis() }
        isPortListening = { port ->
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), PORT_PROBE_TIMEOUT_MS)
                    true
                }
            }.getOrDefault(false)
        }
    }

    fun isCoreRunning(): Boolean =
        runCatching { localCoreRunning() }.getOrDefault(false) || SubUpdateSharedState.isCoreRunning(now())

    fun hasPoolSession(): Boolean =
        runCatching { localHasPoolSession() }.getOrDefault(false) || SubUpdateSharedState.isPoolSessionActive(now())

    fun poolCandidates(limit: Int = SubUpdateLimits.MAX_NODE_ATTEMPTS): List<SubUpdateNode> {
        val local = runCatching { localPoolCandidates() }.getOrElse { emptyList() }
        if (local.isNotEmpty()) return local.take(limit)
        return SubUpdateSharedState.poolNodes(now()).take(limit)
    }

    /** Креды живого пула: свои, если пул в этом процессе, иначе из снимка `:daemon`. */
    fun poolAuth(): Pair<String, String>? {
        if (runCatching { localHasPoolSession() }.getOrDefault(false)) {
            runCatching { localPoolAuth() }.getOrNull()?.let { return it }
        }
        return SubUpdateSharedState.poolAuth(now())
    }

    /** Страховка уровня 3: занятый порт 10807/10808/30001 значит, что пул/ядро уже работают. */
    fun portsBusy(): Boolean = ephemeralPorts.any { port -> runCatching { isPortListening(port) }.getOrDefault(false) }

    /** Эфемерный пул допустим только при выключенном ядре, без сессии пула и со свободными портами. */
    fun ephemeralAllowed(): Boolean = !isCoreRunning() && !hasPoolSession() && !portsBusy()
}

/**
 * Такт `updatedAt` для снимков: один поток на владельца состояния. `:daemon` держит снимок
 * свежим, пока сессия/ядро живы; после смерти процесса снимок протухает за [TTL_MS].
 */
internal class SubUpdateHeartbeat(
    private val intervalMs: Long = SubUpdateSharedState.HEARTBEAT_MS,
    private val action: () -> Unit
) {
    private var thread: Thread? = null

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        val t = Thread({
            while (running) {
                runCatching { action() }
                runCatching { Thread.sleep(intervalMs) }
            }
        }, "SmartSubUpdateHeartbeat")
        t.isDaemon = true
        thread = t
        t.start()
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }
}

/** Точка входа для `CoreServiceManager`: держит снимок ядра свежим, пока ядро запущено. */
internal object CoreSharedStatePublisher {
    private val heartbeat = SubUpdateHeartbeat {
        SubUpdateSharedState.publishCore(
            active = runCatching { CoreServiceManager.isRunning() }.getOrDefault(false),
            socksPort = runCatching { SettingsManager.getSocksPort() }.getOrDefault(SmartPoolConstants.DISPATCHER_PORT)
        )
    }

    fun onCoreStarted() {
        runCatching {
            SubUpdateSharedState.publishCore(active = true, socksPort = SettingsManager.getSocksPort())
        }
        if (MmkvManager.isInitialized) heartbeat.start()
    }

    fun onCoreStopped() {
        runCatching { SubUpdateSharedState.publishCore(active = false, socksPort = 0) }
        heartbeat.stop()
    }
}
