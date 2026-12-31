package com.v2ray.ang.smartpool

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * T6 (отчёт 51): границы одного цикла обновления подписки через ноды SmartPool.
 * Все числа — осознанные пределы, чтобы обновление не «висело» и не съедало батарею (R1/R5).
 */
object SubUpdateLimits {
    /**
     * Таймаут одной попытки через ноду (SOCKS5 + TLS + HTTP/1.1, включая чтение тела).
     * Отчёт 56 (D55-1): 6 000 мс оказалось впритык для подписок 100–300 КБ (на 20 КБ/с это 5–15 с);
     * поднято до 10 000 мс. Общий дедлайн цикла не изменился (120 000 мс), и попытка всё равно
     * обрезается остатком дедлайна (`minOf(timeoutMs, remaining)` в SubUpdateViaNodes).
     */
    const val ATTEMPT_TIMEOUT_MS = 10_000L
    /** Общий дедлайн цикла обновления одной подписки. */
    const val CYCLE_DEADLINE_MS = 120_000L
    /** Сколько нод максимум пробуем перебором в одном цикле (живой пул). */
    const val MAX_NODE_ATTEMPTS = 24
    /** Сколько нод максимум поднимает эфемерный пул. */
    const val MAX_EPHEMERAL_NODES = 16
    /** Дедлайн эфемерного пула (внутри общего дедлайна цикла). */
    const val EPHEMERAL_DEADLINE_MS = 90_000L
    /** Таймаут установления TCP-соединения до порта ноды. */
    const val CONNECT_TIMEOUT_MS = 4_000L
    /** Сколько ждём, пока эфемерное ядро начнёт слушать порты нод. */
    const val EPHEMERAL_START_WAIT_MS = 3_000L
    /** Ожидание ответа SOCKS/HTTP на чтение статус-строки. */
    const val READ_TIMEOUT_MS = 4_000L
}

/** Одна попытка получить подписку (результат уровня каскада или одной ноды). */
data class SubFetchAttempt(
    val status: Int? = null,
    val body: String? = null,
    val error: String? = null,
    val via: String = "",
    val viaRemarks: String? = null,
    val viaPort: Int? = null,
    val nodes: Int = 0,
    /** Заголовки прямого ответа: из них берётся информация аккаунта (трафик/срок/ссылки). */
    val headers: okhttp3.Headers? = null
) {
    /** Уровень «получено»: 2xx и непустое тело (полезность payload проверяет каскад). */
    val accepted: Boolean get() = status != null && status in 200..299 && !body.isNullOrBlank()
}

/**
 * T6-1: чёрный список нод на ОДИН цикл обновления подписки.
 * Живёт только в памяти: переживать перезапуск процесса или другой цикл он не должен
 * («они новые будут для каждого цикла обновления»). Доступ потокобезопасен.
 */
class SubUpdateCycle(
    val id: Long,
    val subId: String,
    val startedAtMs: Long = System.currentTimeMillis()
) {
    private val lock = Any()
    private val blacklist = LinkedHashSet<String>()

    /**
     * T6 (отчёт 53): хук изменения цикла. Реестр ставит его при создании цикла и публикует
     * снимок в межпроцессное состояние, чтобы `/status` в `:daemon` видел чужой цикл (D2).
     * У циклов, созданных напрямую в тестах, хук пуст.
     */
    @Volatile
    var onChange: (() -> Unit)? = null

    private fun notifyChanged() {
        runCatching { onChange?.invoke() }
    }

    /** Сколько уровней/нод реально пробовали (для логов и /status). */
    var attempts: Int = 0
        private set
    /** Сколько нод пула было в переборе в этом цикле. */
    var nodeAttempts: Int = 0
    var nodeCandidates: Int = 0
    var lastVia: String? = null
        private set
    var lastFailure: String? = null
        private set
    var lastRemarks: String? = null
        private set
    var lastPort: Int? = null
        private set

    val deadlineAtMs: Long = startedAtMs + SubUpdateLimits.CYCLE_DEADLINE_MS

    fun isBlacklisted(key: String): Boolean = synchronized(lock) { blacklist.contains(key) }

    fun blacklistSize(): Int = synchronized(lock) { blacklist.size }

    fun blacklistSnapshot(): List<String> = synchronized(lock) { blacklist.toList() }

    /** Нода не смогла дать подписку: ключ в ЧС цикла, причина — для лога (без секретов). */
    fun markFailed(key: String, reason: String): Int {
        val size = synchronized(lock) {
            blacklist.add(key)
            lastFailure = reason
            blacklist.size
        }
        notifyChanged()
        return size
    }

    fun recordAttempt() {
        synchronized(lock) { attempts++ }
        notifyChanged()
    }

    fun recordNodeAttempt() {
        synchronized(lock) { nodeAttempts++ }
        notifyChanged()
    }

    fun markSucceeded(via: String, remarks: String? = null, port: Int? = null) {
        synchronized(lock) {
            lastVia = via
            lastRemarks = remarks
            lastPort = port
            lastFailure = null
        }
        notifyChanged()
    }

    /** Меняем ЧС целиком (тесты/внутренние сценарии); после успеха список просто выбрасывается. */
    fun clearBlacklist() {
        synchronized(lock) { blacklist.clear() }
        notifyChanged()
    }

    fun remainingMs(now: Long = System.currentTimeMillis()): Long = deadlineAtMs - now

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = remainingMs(now) <= 0

    fun snapshot(finished: Boolean = false, finishedAtMs: Long? = null): SubUpdateCycleSnapshot = synchronized(lock) {
        SubUpdateCycleSnapshot(
            id = id,
            subId = subId,
            remarks = lastRemarks,
            attempts = attempts,
            nodeAttempts = nodeAttempts,
            nodeCandidates = nodeCandidates,
            blacklistSize = blacklist.size,
            lastVia = lastVia,
            lastFailure = lastFailure,
            startedAtMs = startedAtMs,
            finishedAtMs = finishedAtMs,
            finished = finished
        )
    }
}

/** Снимок цикла для логов и аддитивной секции `subUpdate` в `/status`. */
data class SubUpdateCycleSnapshot(
    val id: Long,
    val subId: String,
    val remarks: String?,
    val attempts: Int,
    val nodeAttempts: Int,
    val nodeCandidates: Int,
    val blacklistSize: Int,
    val lastVia: String?,
    val lastFailure: String?,
    val startedAtMs: Long,
    val finishedAtMs: Long?,
    val finished: Boolean
)

/**
 * Реестр активных циклов. Цикл создаётся на каждое обновление подписки и удаляется по его
 * завершении (успех или исчерпание) — ЧС не переезжает в следующий цикл и не пишется в MMKV.
 */
object SubUpdateCycleRegistry {
    private val seq = AtomicLong(0L)
    private val active = ConcurrentHashMap<String, SubUpdateCycle>()

    @Volatile
    var lastFinished: SubUpdateCycleSnapshot? = null
        private set

    fun start(subId: String): SubUpdateCycle {
        val cycle = SubUpdateCycle(seq.incrementAndGet(), subId)
        cycle.onChange = { publishRunning(cycle) }
        active[subId] = cycle
        publishRunning(cycle)
        return cycle
    }

    fun current(subId: String): SubUpdateCycle? = active[subId]

    /** Снимает цикл с подписки; возвращает true, если он был активен. */
    fun finish(subId: String, cycle: SubUpdateCycle): Boolean {
        val snapshot = cycle.snapshot(finished = true, finishedAtMs = System.currentTimeMillis())
        lastFinished = snapshot
        cycle.onChange = null
        publishFinished(snapshot)
        return active.remove(subId, cycle)
    }

    fun activeCount(): Int = active.size

    /** Только для тестов и чистого старта — сбрасывает активные циклы и последний снимок. */
    fun clear() {
        active.clear()
        lastFinished = null
    }

    /** T6 (отчёт 53): снимок идущего цикла — в межпроцессное состояние для `/status` в `:daemon`. */
    private fun publishRunning(cycle: SubUpdateCycle) {
        val snapshot = cycle.snapshot()
        runCatching {
            SubUpdateSharedState.publishCycle(
                cycle = snapshot.id,
                active = true,
                attempts = snapshot.attempts,
                blacklist = snapshot.blacklistSize,
                lastVia = snapshot.lastVia,
                lastResultAt = 0L
            )
        }
    }

    private fun publishFinished(snapshot: SubUpdateCycleSnapshot) {
        runCatching {
            SubUpdateSharedState.publishCycle(
                cycle = snapshot.id,
                active = false,
                attempts = snapshot.attempts,
                blacklist = snapshot.blacklistSize,
                lastVia = snapshot.lastVia,
                lastResultAt = snapshot.finishedAtMs ?: 0L
            )
        }
    }

    /** Локальный снимок реестра этого процесса (идущий цикл приоритетнее последнего). */
    private fun localStatus(activeCycle: SubUpdateCycle?, snap: SubUpdateCycleSnapshot?): Map<String, Any?> =
        linkedMapOf(
            "cycle" to (snap?.id ?: 0L),
            "active" to (activeCycle != null),
            "attempts" to (activeCycle?.attempts ?: snap?.attempts ?: 0),
            "blacklist" to (activeCycle?.blacklistSize() ?: snap?.blacklistSize ?: 0),
            "lastVia" to (snap?.lastVia ?: "none").ifBlank { "none" },
            "lastResultAt" to (snap?.finishedAtMs ?: 0L)
        )

    /** Снимок из общего состояния новее локального? (сначала по времени финиша, затем по номеру цикла) */
    private fun sharedIsNewer(shared: Map<String, Any?>, local: Map<String, Any?>): Boolean {
        val sharedAt = (shared["lastResultAt"] as? Number)?.toLong() ?: 0L
        val localAt = (local["lastResultAt"] as? Number)?.toLong() ?: 0L
        if (sharedAt != localAt) return sharedAt > localAt
        val sharedCycle = (shared["cycle"] as? Number)?.toLong() ?: 0L
        val localCycle = (local["cycle"] as? Number)?.toLong() ?: 0L
        return sharedCycle > localCycle
    }

    /**
     * Аддитивная секция `subUpdate` для `/status` (старые ключи не меняются).
     *
     * T6 (отчёт 53, дефект D2): `/status` отдаёт процесс `:daemon`, а цикл может исполняться в
     * другом процессе (UI, `:bg`) — тогда берётся свежий снимок из [SubUpdateSharedState].
     * Идущий цикл этого процесса всегда приоритетнее; из завершённых побеждает более новый.
     */
    fun statusSnapshot(): Map<String, Any?> {
        val activeCycle = active.values.firstOrNull()
        val snap = lastFinished ?: activeCycle?.snapshot()
        val local = localStatus(activeCycle, snap)
        if (activeCycle != null) return local
        val shared = SubUpdateSharedState.sharedCycleStatus()
        if (snap == null) return shared ?: local
        if (shared != null && sharedIsNewer(shared, local)) return shared
        return local
    }
}

/**
 * Кандидат на обновление подписки через ноду пула (только то, что нужно транспорту и логам;
 * ключ ЧС — хэш ноды, как и в [SmartNodeState.hash]).
 */
data class SubUpdateNode(
    val key: String,
    val remarks: String,
    val localPort: Int,
    val latencyMs: Long = 0L
)

/**
 * T6-4: порядок перебора нод. Чистая функция без Android: лидер → стендби → живые → холодные,
 * без дублей по порту, без уже чёрных нод, не больше [limit] попыток.
 */
object SubUpdateCandidates {

    fun plan(
        leader: SubUpdateNode?,
        hot: List<SubUpdateNode>,
        alive: List<SubUpdateNode>,
        cold: List<SubUpdateNode> = emptyList(),
        isBlacklisted: (String) -> Boolean = { false },
        limit: Int = SubUpdateLimits.MAX_NODE_ATTEMPTS
    ): List<SubUpdateNode> {
        if (limit <= 0) return emptyList()
        val result = ArrayList<SubUpdateNode>(limit)
        val seenPorts = HashSet<Int>()

        fun add(node: SubUpdateNode?) {
            if (node == null || result.size >= limit) return
            if (!seenPorts.add(node.localPort)) return
            if (isBlacklisted(node.key)) return
            result.add(node)
        }

        add(leader)
        hot.sortedBy { it.latencyMs }.forEach(::add)
        alive.sortedBy { it.latencyMs }.forEach(::add)
        cold.forEach(::add)
        return result
    }
}
