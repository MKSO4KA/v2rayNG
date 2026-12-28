package com.v2ray.ang.smartpool

import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.Locale
import kotlin.math.ceil

class SmartPoolProber(
    private val balancer: SmartPoolBalancer,
    private val probeIntervalMs: Long = 20000L,
    private val toleranceMs: Double = 0.0,
    private val customTestUrls: List<String> = emptyList(),
    private val customBaselineUrl: String? = null,
    private val probeFunc: ((localPort: Int, timeoutMs: Long) -> Long)? = null,
    private val recruiterProvider: (() -> SmartPoolRecruiter?)? = null
) {
    private val triggerChannel = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun triggerEarlyProbe() {
        triggerChannel.trySend(Unit)
    }

    fun doProbe(localPort: Int, timeoutMs: Long = SmartPoolConstants.PROBE_TIMEOUT_MS): Long {
        return probeOutcome(localPort, timeoutMs).rttMs
    }

    /**
     * T5-1: проба с классификацией стадии отказа. Бюджет и число соединений прежние — стадия лишь
     * фиксирует, на каком шаге уже идущая проба оборвалась (новых сокетов/DNS/таймаутов нет).
     */
    fun probeOutcome(localPort: Int, timeoutMs: Long = SmartPoolConstants.PROBE_TIMEOUT_MS): ProbeOutcome {
        probeFunc?.let { fn ->
            val start = System.currentTimeMillis()
            val rtt = fn(localPort, timeoutMs)
            return if (rtt > 0) ProbeOutcome.ok(rtt)
            else ProbeOutcome.fail(ProbeOutcome.STAGE_CUSTOM, System.currentTimeMillis() - start)
        }
        return probeLocalSocksOutcome(localPort, timeoutMs)
    }

    /**
     * T5-7: публичные URL, которыми проба проверяет ноду. Основной — `gstatic/generate_204`;
     * резервный добавляется только когда пул не задал свой список (`customTestUrls` пуст).
     */
    fun publicTestUrls(): List<String> =
        if (customTestUrls.isNotEmpty()) customTestUrls else listOf(
            SmartPoolConstants.TEST_URL_FALLBACK,
            SmartPoolConstants.TEST_URL_RESERVE
        )


    companion object {
        // Окно 59 минут (по 30 сек запаса с обеих сторон часа для стабилизации)
        const val TARGET_COLD_SWEEP_MS = 59 * 60 * 1000L
        // T4-4/T4-5: параметры полного обмера (ручной `/sweep` и однократный initial sweep).
        const val SWEEP_TIMEOUT_MS = 3000L
        const val SWEEP_CONCURRENCY = 12
        const val INITIAL_SWEEP_TIMEOUT_MS = 2500L
        const val INITIAL_SWEEP_CONCURRENCY = 12

        /**
         * D3: остаток бюджета пробы на момент [now]; `<= 0` — время пробы вышло.
         * Один дедлайн на всю пробу вместо отдельного таймаута на каждую блокирующую операцию.
         */
        fun remainingMs(deadline: Long, now: Long): Int =
            (deadline - now).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

        fun calculateAdaptiveBatchSize(coldCount: Int, intervalMs: Long, targetSweepMs: Long = TARGET_COLD_SWEEP_MS): Int {
            if (coldCount <= 0) return 0
            val safeInterval = intervalMs.coerceAtLeast(1000L)
            val totalCycles = (targetSweepMs / safeInterval).coerceAtLeast(1L)
            return ceil(coldCount.toDouble() / totalCycles).toInt().coerceIn(1, 8)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = false
    private val coldSweepIndex = AtomicInteger(0)
    private val sweepInFlight = AtomicBoolean(false)
    private val initialSweepDone = AtomicBoolean(false)

    fun start(initialSweep: Boolean = false) {
        if (running) return
        running = true
        LogUtil.i(SmartPoolConstants.TAG, "SmartPool: prober started (interval: ${probeIntervalMs / 1000}s, tolerance: ${toleranceMs}ms)")
        scope.launch {
            probeDirectBaseline()
            fastArrivalRace()
            probeActiveRing()
            if (initialSweep) {
                // T4-5: однократный полный обмер после старта пула, в фоне, ring-цикл не задерживается.
                scope.launch { runInitialSweepOnce() }
            }
            probeLoop()
        }
    }


    suspend fun fastArrivalRace() {
        val candidates = balancer.listAll().filter { it.isAvailable() }.take(18)
        if (candidates.isEmpty()) return
        val finishedCount = java.util.concurrent.atomic.AtomicInteger(0)
        coroutineScope {
            candidates.forEach { target ->
                launch {
                    val outcome = probeOutcome(target.localPort, 1500L)
                    target.markProbeOutcome(outcome)
                    val rtt = outcome.rttMs
                    if (rtt > 0) {
                        target.latencyMs = rtt
                        target.failCount = 0
                        target.lastSuccessTime = System.currentTimeMillis()
                        SmartPoolStorage.recordSuccess(target.hash, rtt)
                        val current = finishedCount.incrementAndGet()
                        if (current == 1) {
                            balancer.setEarlyLeader(target)
                            LogUtil.i(SmartPoolConstants.TAG, "⚡ [FastStart] Первый ответивший Лидер: '${target.profile.remarks}' (${rtt}ms, порт: ${target.localPort})")
                        } else if (balancer.getStandbyCount() < SmartPoolConstants.STANDBY_CAPACITY) {
                            balancer.addEarlyStandby(target)
                            LogUtil.i(SmartPoolConstants.TAG, "⚡ [FastStart] Добавлен в Standby #$current: '${target.profile.remarks}' (${rtt}ms, порт: ${target.localPort})")
                        } else {
                            recruiterProvider?.invoke()?.warmStash?.offer(target)
                        }
                    }
                }
            }
        }
        val alive = candidates.filter { it.latencyMs > 0 }
        if (alive.isNotEmpty()) {
            balancer.rebalanceTopTier(alive, toleranceMs)
        }
    }



    fun stop() {
        running = false
    }

    private suspend fun probeLoop() {
        while (scope.isActive && running) {
            kotlinx.coroutines.withTimeoutOrNull(probeIntervalMs) {
                triggerChannel.receive()
            }
            runCatching { probeDirectBaseline() }
            runCatching { probeActiveRing() }
            runCatching { sweepColdCandidatesFairly() }
        }
    }


    fun probeDirectBaseline() {
        val targets = listOfNotNull(
            customBaselineUrl?.takeIf { it.isNotBlank() },
            SmartPoolConstants.BASELINE_TEST_URL,
            "https://www.gstatic.com/generate_204",
            "https://cp.cloudflare.com/generate_204"
        ).distinct()
        for (baselineTarget in targets) {
            val start = System.currentTimeMillis()
            try {
                val conn = URL(baselineTarget).openConnection() as? java.net.HttpURLConnection
                if (conn != null) {
                    conn.connectTimeout = 2500
                    conn.readTimeout = 2500
                    conn.instanceFollowRedirects = true
                    val code = conn.responseCode
                    conn.disconnect()
                    if (code in 200..399) {
                        val baseline = System.currentTimeMillis() - start
                        balancer.baselineLatencyMs = baseline
                        LogUtil.i(SmartPoolConstants.TAG, "SmartPool: direct network baseline = ${baseline}ms (via $baselineTarget)")
                        return
                    }
                }
            } catch (_: Exception) {}
        }
        balancer.baselineLatencyMs = 0L
    }

    fun calibrateOnce() {
        scope.launch {
            probeDirectBaseline()
            fastArrivalRace()
            probeActiveRing()
        }
    }



    suspend fun probeActiveRing() {
        val hotNodes = balancer.getHotNodes()
        val warmNodes = recruiterProvider?.invoke()?.drainAllWarmNodes().orEmpty()
        val candidateRing = (hotNodes + warmNodes).distinctBy { it.localPort }
        if (candidateRing.isEmpty()) return

        val alive = java.util.concurrent.CopyOnWriteArrayList<SmartNodeState>()
        coroutineScope {
            for (node in candidateRing) {
                launch {
                    val outcome = probeOutcome(node.localPort)
                    node.markProbeOutcome(outcome)
                    val rtt = outcome.rttMs
                    node.latencyMs = rtt
                    if (rtt > 0) {
                        node.failCount = 0
                        node.lastSuccessTime = System.currentTimeMillis()
                        SmartPoolStorage.recordSuccess(node.hash, rtt)
                        alive.add(node)
                    } else if (node.localPort == balancer.getCurrentLeader()?.localPort) {
                        balancer.penalize(node)
                    }
                }
            }
        }
        if (alive.isNotEmpty()) {
            balancer.rebalanceTopTier(alive.toList(), toleranceMs)
            val leader = balancer.getCurrentLeader()
            LogUtil.i(SmartPoolConstants.TAG, "SmartPool: Active Ring calibrated, ${alive.size} alive. Leader: '${leader?.profile?.remarks}' (${leader?.latencyMs}ms)")
        }
    }

    fun probeHotGroup() {
        scope.launch { probeActiveRing() }
    }

    fun isSweepInFlight(): Boolean = sweepInFlight.get()

    /**
     * T4-4: полный обмер всех нод пула через ядро (127.0.0.1:3000X).
     *
     * Ничего не меняет в политике лидера/стендби/ринга: только `markProbe`, а при успехе — `latencyMs`,
     * `failCount`, `lastSuccessTime` и история. При неудачной пробе прежняя `latencyMs` сохраняется,
     * чтобы обмер не «обнулял» живую ноду и не ломал стендби (см. отчёт 34, §5).
     * Single-flight: повторный вызов во время работы возвращает результат с `busy = true`.
     */
    suspend fun fullSweep(timeoutMs: Long = SWEEP_TIMEOUT_MS, concurrency: Int = SWEEP_CONCURRENCY): SweepResult {
        if (!sweepInFlight.compareAndSet(false, true)) {
            return SweepResult(busy = true)
        }
        val start = System.currentTimeMillis()
        try {
            val nodes = balancer.listAll()
            if (nodes.isEmpty()) {
                return SweepResult(elapsedMs = System.currentTimeMillis() - start)
            }
            val semaphore = Semaphore(concurrency.coerceIn(1, 32))
            coroutineScope {
                nodes.forEach { node ->
                    launch {
                        semaphore.withPermit {
                            val outcome = runCatching { probeOutcome(node.localPort, timeoutMs) }
                                .getOrElse {
                                    ProbeOutcome.fail(
                                        ProbeOutcome.STAGE_IO,
                                        0L,
                                        errorClass = it.javaClass.simpleName
                                    )
                                }
                            node.markProbeOutcome(outcome)
                            val rtt = outcome.rttMs
                            if (rtt > 0) {
                                node.latencyMs = rtt
                                node.failCount = 0
                                node.lastSuccessTime = System.currentTimeMillis()
                                SmartPoolStorage.recordSuccess(node.hash, rtt)
                            }
                        }
                    }
                }
            }
            val alive = nodes.count { it.probeCount > 0 && it.lastProbeOk }
            val dead = nodes.count { it.probeCount > 0 && !it.lastProbeOk }
            val unprobed = nodes.count { it.probeCount == 0 }
            val result = SweepResult(
                elapsedMs = System.currentTimeMillis() - start,
                total = nodes.size,
                alive = alive,
                dead = dead,
                unprobed = unprobed,
                aliveRatio = SmartPoolProbeStats.ratio(alive, nodes.size),
                byProtocol = SmartPoolProbeStats.groupBy(nodes) { SmartPoolProbeStats.protocolKey(it) },
                byNetwork = SmartPoolProbeStats.groupBy(nodes) { SmartPoolProbeStats.networkKey(it) },
                deadByProtocol = SmartPoolProbeStats.deadByProtocol(nodes),
                failStages = SmartPoolProbeStats.failStages(nodes),
                byProtocolFail = SmartPoolProbeStats.failStagesByProtocol(nodes),
                byTrait = SmartPoolProbeStats.traitBuckets(nodes),
                failMsAvg = SmartPoolProbeStats.failMsAvg(nodes),
                testUrls = publicTestUrls()
            )
            val perProtocol = result.byProtocol.entries.joinToString(",") { "${it.key}:${it.value["alive"]}/${it.value["total"]}" }
            // T5-9: одна строка на обмер; к прежнему формату дописаны стадии отказа и top-признак.
            val stagesTop = result.failStages.entries.sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
            ).take(3).joinToString(",") { "${it.key}:${it.value}" }
            val traitTop = result.byTrait.entries.firstOrNull()?.let { (key, v) ->
                "$key=${v["alive"]}/${v["total"]}"
            } ?: "-"
            LogUtil.i(
                SmartPoolConstants.TAG,
                ("📊 [Sweep] total=${result.total} alive=${result.alive} dead=${result.dead} unprobed=${result.unprobed} " +
                        "aliveRatio=${result.aliveRatio} elapsedMs=${result.elapsedMs} byProtocol=$perProtocol " +
                        "failStages=${stagesTop.ifEmpty { "-" }} byTraitTop=$traitTop").take(400)
            )
            return result
        } finally {
            sweepInFlight.set(false)
        }
    }

    /** T4-5: однократный полный обмер после старта сессии; общий single-flight с ручным `/sweep`. */
    private suspend fun runInitialSweepOnce() {
        if (!initialSweepDone.compareAndSet(false, true)) return
        val result = runCatching { fullSweep(INITIAL_SWEEP_TIMEOUT_MS, INITIAL_SWEEP_CONCURRENCY) }
            .onFailure { LogUtil.w(SmartPoolConstants.TAG, "📊 [Sweep] initial sweep failed: ${it.javaClass.simpleName}", it) }
            .getOrNull() ?: return
        if (result.busy) {
            LogUtil.i(SmartPoolConstants.TAG, "📊 [Sweep] initial sweep skipped: another sweep is in flight")
        }
    }



    private suspend fun sweepColdCandidatesFairly() {
        val coldCandidates = balancer.getColdCandidates()
        if (coldCandidates.isEmpty()) return

        val now = System.currentTimeMillis()
        val availableCold = coldCandidates.filter { now >= it.cooldownUntil }
        if (availableCold.isEmpty()) return

        val batchSize = calculateAdaptiveBatchSize(availableCold.size, probeIntervalMs)
        val targets = mutableListOf<SmartNodeState>()
        for (i in 0 until batchSize) {
            val idx = (coldSweepIndex.getAndIncrement() % availableCold.size).coerceAtLeast(0)
            targets.add(availableCold[idx])
        }

        coroutineScope {
            targets.distinctBy { it.localPort }.forEach { target ->
                launch {
                    val outcome = probeOutcome(target.localPort)
                    target.markProbeOutcome(outcome)
                    val rtt = outcome.rttMs
                    target.latencyMs = rtt
                    if (rtt > 0) {
                        target.failCount = 0

                        target.lastSuccessTime = System.currentTimeMillis()
                        SmartPoolStorage.recordSuccess(target.hash, rtt)
                        if (balancer.replaceOrUpgradeStandby(target, toleranceMs)) {
                            LogUtil.i(SmartPoolConstants.TAG, "🔄 [ColdSweep] Добавлен/обновлен Standby: '${target.profile.remarks}' (${target.latencyMs}ms)")
                        } else if (balancer.needsReplenishment()) {
                            balancer.fillStandbys(listOf(target))
                        }
                    }
                }
            }
        }
    }

    fun probeLocalSocks(localPort: Int, timeoutMs: Long = SmartPoolConstants.PROBE_TIMEOUT_MS): Long {
        return probeLocalSocksOutcome(localPort, timeoutMs).rttMs
    }

    internal fun probeLocalSocksOutcome(localPort: Int, timeoutMs: Long = SmartPoolConstants.PROBE_TIMEOUT_MS): ProbeOutcome {
        val candidateUrls = publicTestUrls()
        val (authUser, authPass) = SmartPoolManager.getPoolAuthCredentials()
        val safeTimeout = timeoutMs.coerceIn(50L, SmartPoolConstants.PROBE_TIMEOUT_MS).toInt()

        if (candidateUrls.size == 1) {
            return probeSingleUrl(candidateUrls[0], localPort, safeTimeout, authUser, authPass)
        }

        // D3: несколько тестовых URL идут параллельно, но общий бюджет пробы всё равно один safeTimeout.
        val probeStart = System.currentTimeMillis()
        val deadline = probeStart + safeTimeout
        val executor = java.util.concurrent.Executors.newFixedThreadPool(candidateUrls.size.coerceAtMost(4))
        val completion = java.util.concurrent.ExecutorCompletionService<ProbeOutcome>(executor)
        val failed = java.util.concurrent.CopyOnWriteArrayList<ProbeOutcome>()
        try {
            candidateUrls.forEach { url ->
                completion.submit {
                    probeSingleUrl(url, localPort, safeTimeout, authUser, authPass)
                }
            }
            var received = 0
            while (received < candidateUrls.size) {
                val remaining = remainingMs(deadline, System.currentTimeMillis())
                if (remaining <= 0) break
                val future = completion.poll(remaining.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS) ?: break
                received++
                val res = runCatching { future.get() }.getOrNull() ?: continue
                if (res.ok) {
                    return res
                }
                failed.add(res)
            }
        } finally {
            executor.shutdownNow()
        }
        // Ни один URL не ответил: наружу идёт самая «глубокая» стадия — докуда проба успела дойти.
        return failed.fold<ProbeOutcome, ProbeOutcome?>(null) { acc, o ->
            if (acc == null || ProbeOutcome.stageRank(o.stage) > ProbeOutcome.stageRank(acc.stage)) o else acc
        } ?: ProbeOutcome.fail(ProbeOutcome.STAGE_BUDGET, System.currentTimeMillis() - probeStart)
    }

    private fun probeSingleUrl(probeUrl: String, localPort: Int, safeTimeout: Int, authUser: String, authPass: String): ProbeOutcome {
        val start = System.currentTimeMillis()
        // D3: дедлайн на всю пробу. Раньше safeTimeout ставился один раз, а блокирующих чтений
        // в пробе несколько (приветствие SOCKS, ответ на auth, ответ на CONNECT, TLS handshake,
        // readLine ответа) — каждое могло съесть свой safeTimeout, и проба длилась ~6–8 × лимита.
        val deadline = start + safeTimeout
        // T5-1: стадия — точка, где проба стоит сейчас. Любая из прежних точек выхода `-1` теперь
        // называет себя; класс исключения пишется без message (в message бывают хост/порт).
        var stage = ProbeOutcome.STAGE_CONNECT
        fun failed(at: String, socksRep: Int? = null, errorClass: String? = null): ProbeOutcome =
            ProbeOutcome.fail(at, System.currentTimeMillis() - start, socksRep, errorClass)
        try {
            val urlObj = URL(probeUrl)
            val isHttps = urlObj.protocol.equals("https", ignoreCase = true)
            val targetHost = urlObj.host
            val targetPort = if (urlObj.port > 0) urlObj.port else if (isHttps) 443 else 80

            java.net.Socket().use { s ->
                val connectTimeout = remainingMs(deadline, System.currentTimeMillis())
                if (connectTimeout <= 0) return failed(ProbeOutcome.STAGE_BUDGET)
                s.connect(InetSocketAddress("127.0.0.1", localPort), connectTimeout)
                s.tcpNoDelay = true
                // D3: перед каждой блокирующей операцией сокет получает только остаток бюджета пробы.
                fun arm(sslSock: javax.net.ssl.SSLSocket? = null): Boolean {
                    val remaining = remainingMs(deadline, System.currentTimeMillis())
                    if (remaining <= 0) return false
                    s.soTimeout = remaining
                    sslSock?.soTimeout = remaining
                    return true
                }
                val cin = java.io.DataInputStream(s.getInputStream())
                val cout = s.getOutputStream()

                if (!arm()) return failed(ProbeOutcome.STAGE_BUDGET)
                stage = ProbeOutcome.STAGE_SOCKS_GREETING
                cout.write(byteArrayOf(0x05, 0x01, 0x02))
                cout.flush()
                val gResp = ByteArray(2)
                cin.readFully(gResp)
                if (gResp[0] != 0x05.toByte() || gResp[1] != 0x02.toByte()) return failed(ProbeOutcome.STAGE_SOCKS_GREETING)

                stage = ProbeOutcome.STAGE_SOCKS_AUTH
                val uBytes = authUser.toByteArray(Charsets.UTF_8)
                val pBytes = authPass.toByteArray(Charsets.UTF_8)
                val aBuf = ByteArray(3 + uBytes.size + pBytes.size)
                aBuf[0] = 0x01
                aBuf[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, aBuf, 2, uBytes.size)
                aBuf[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, aBuf, 3 + uBytes.size, pBytes.size)
                if (!arm()) return failed(ProbeOutcome.STAGE_BUDGET)
                cout.write(aBuf)
                cout.flush()
                val aResp = ByteArray(2)
                cin.readFully(aResp)
                if (aResp[0] != 0x01.toByte() || aResp[1] != 0x00.toByte()) return failed(ProbeOutcome.STAGE_SOCKS_AUTH)

                stage = ProbeOutcome.STAGE_SOCKS_CONNECT
                val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
                val reqBuf = ByteArray(4 + 1 + hostBytes.size + 2)
                reqBuf[0] = 0x05; reqBuf[1] = 0x01; reqBuf[2] = 0x00; reqBuf[3] = 0x03
                reqBuf[4] = hostBytes.size.toByte()
                System.arraycopy(hostBytes, 0, reqBuf, 5, hostBytes.size)
                reqBuf[reqBuf.size - 2] = (targetPort shr 8).toByte()
                reqBuf[reqBuf.size - 1] = (targetPort and 0xFF).toByte()
                if (!arm()) return failed(ProbeOutcome.STAGE_BUDGET)
                cout.write(reqBuf)
                cout.flush()

                val connResp = ByteArray(4)
                cin.readFully(connResp)
                if (connResp[1] != 0x00.toByte()) {
                    return failed(ProbeOutcome.STAGE_SOCKS_CONNECT, socksRep = connResp[1].toInt() and 0xFF)
                }
                val atyp = connResp[3].toInt() and 0xFF
                val skipLen = when (atyp) { 0x01 -> 4; 0x04 -> 16; 0x03 -> cin.readByte().toInt() and 0xFF; else -> 4 }
                if (!arm()) return failed(ProbeOutcome.STAGE_BUDGET)
                // T5-5: `skipBytes` имеет право пропустить меньше запрошенного — остаток адреса/порта
                // попадал в TLS-handshake/строку статуса и живая нода становилась «мёртвой».
                cin.readFully(ByteArray(skipLen + 2))

                stage = if (isHttps) ProbeOutcome.STAGE_TLS else ProbeOutcome.STAGE_HTTP_STATUS
                val transportSocket = if (isHttps) {
                    if (!arm()) return failed(ProbeOutcome.STAGE_BUDGET)
                    val sslFactory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
                    val sslSock = sslFactory.createSocket(s, targetHost, targetPort, true) as javax.net.ssl.SSLSocket
                    if (!arm(sslSock)) return failed(ProbeOutcome.STAGE_BUDGET)
                    sslSock.startHandshake()
                    sslSock
                } else s

                stage = ProbeOutcome.STAGE_HTTP_STATUS
                if (!arm(transportSocket as? javax.net.ssl.SSLSocket)) return failed(ProbeOutcome.STAGE_BUDGET)
                val writer = java.io.OutputStreamWriter(transportSocket.getOutputStream(), Charsets.US_ASCII)
                val reader = java.io.BufferedReader(java.io.InputStreamReader(transportSocket.getInputStream(), Charsets.US_ASCII))
                val path = if (urlObj.file.isNullOrBlank()) "/" else urlObj.file
                writer.write("GET $path HTTP/1.1\r\nHost: $targetHost\r\nConnection: close\r\nUser-Agent: Mozilla/5.0\r\n\r\n")
                writer.flush()

                val statusLine = reader.readLine() ?: return failed(ProbeOutcome.STAGE_NO_STATUS)
                val parts = statusLine.split(" ")
                val statusCode = if (parts.size >= 2) parts[1].toIntOrNull() ?: -1 else -1
                if (statusCode in 200..399) {
                    return ProbeOutcome.ok(System.currentTimeMillis() - start)
                }
                return failed(ProbeOutcome.STAGE_HTTP_STATUS)
            }
        } catch (t: Throwable) {
            // Таймаут ожидания — это исчерпанный бюджет пробы, а не ответ ноды; остальные исключения
            // остаются на той стадии, где случились (например, SSLHandshakeException -> `tls`).
            val at = if (t is java.net.SocketTimeoutException) ProbeOutcome.STAGE_BUDGET else stage
            return failed(at, errorClass = t.javaClass.simpleName)
        }
    }
}

/**
 * T5-1: результат одной пробы ноды — время ответа и стадия отказа.
 *
 * Словарь стадий (латиница, попадает в `/status.probe.failStages` и `/sweep.failStages`):
 * `ok`, `connect` (не удалось подключиться к localhost-порту пула), `socks_greeting`, `socks_auth`,
 * `socks_connect` (+ `socksRep` 1…8 — код ответа SOCKS5 CONNECT), `tls`, `http_status`, `no_status`,
 * `budget` (вышло время пробы), `io`, `custom` (проба подменена в тестах), `unknown`.
 *
 * Стадия — это **точка** отказа, а не его причина: сброс соединения нодой и сброс ядром выглядит
 * одинаково (`no_status`), а `socksRep` 0x04 может прийти и от ядра, и от ноды.
 */
data class ProbeOutcome(
    val rttMs: Long,
    val stage: String,
    val socksRep: Int? = null,
    val errorClass: String? = null,
    val failMs: Long = 0
) {
    val ok: Boolean get() = rttMs > 0

    companion object {
        const val STAGE_OK = "ok"
        const val STAGE_CONNECT = "connect"
        const val STAGE_SOCKS_GREETING = "socks_greeting"
        const val STAGE_SOCKS_AUTH = "socks_auth"
        const val STAGE_SOCKS_CONNECT = "socks_connect"
        const val STAGE_TLS = "tls"
        const val STAGE_HTTP_STATUS = "http_status"
        const val STAGE_NO_STATUS = "no_status"
        const val STAGE_BUDGET = "budget"
        const val STAGE_IO = "io"
        const val STAGE_CUSTOM = "custom"
        const val STAGE_UNKNOWN = "unknown"

        fun ok(rttMs: Long): ProbeOutcome = ProbeOutcome(rttMs, STAGE_OK)

        fun fail(stage: String, failMs: Long, socksRep: Int? = null, errorClass: String? = null): ProbeOutcome =
            ProbeOutcome(-1L, stage, socksRep, errorClass, failMs)

        /** Чем больше число, тем дальше проба успела дойти (нужно при выборе стадии из нескольких URL). */
        fun stageRank(stage: String): Int = when (stage) {
            STAGE_OK -> 9
            STAGE_HTTP_STATUS -> 8
            STAGE_NO_STATUS -> 7
            STAGE_TLS -> 6
            STAGE_SOCKS_CONNECT -> 5
            STAGE_SOCKS_AUTH -> 4
            STAGE_SOCKS_GREETING -> 3
            STAGE_CONNECT, STAGE_IO -> 2
            STAGE_CUSTOM, STAGE_UNKNOWN -> 1
            else -> 0
        }
    }
}

/** T4-4: результат полного обмера пула (`GET /sweep` и однократный initial sweep). */
data class SweepResult(
    val elapsedMs: Long = 0,
    val total: Int = 0,
    val alive: Int = 0,
    val dead: Int = 0,
    val unprobed: Int = 0,
    val aliveRatio: Double = 0.0,
    val byProtocol: Map<String, Map<String, Any>> = emptyMap(),
    val byNetwork: Map<String, Map<String, Any>> = emptyMap(),
    val deadByProtocol: Map<String, Int> = emptyMap(),
    // T5-2: стадии отказа и признаковые корзины (новые ключи — после прежних девяти).
    val failStages: Map<String, Int> = emptyMap(),
    val byProtocolFail: Map<String, Map<String, Int>> = emptyMap(),
    val byTrait: Map<String, Map<String, Any>> = emptyMap(),
    val failMsAvg: Int = 0,
    // T5-7: публичные URL, которыми шла проба (без секретов).
    val testUrls: List<String> = emptyList(),
    val busy: Boolean = false
) {
    fun toJsonMap(): Map<String, Any?> = linkedMapOf(
        "elapsedMs" to elapsedMs,
        "total" to total,
        "alive" to alive,
        "dead" to dead,
        "unprobed" to unprobed,
        "aliveRatio" to aliveRatio,
        "byProtocol" to byProtocol,
        "byNetwork" to byNetwork,
        "deadByProtocol" to deadByProtocol,
        "failStages" to failStages,
        "byProtocolFail" to byProtocolFail,
        "byTrait" to byTrait,
        "failMsAvg" to failMsAvg,
        "testUrls" to testUrls
    )
}

/** T4-3/T4-4: общие счётчики «сколько живых» по состоянию нод (без сети, чистая функция). */
object SmartPoolProbeStats {

    fun ratio(alive: Int, total: Int): Double =
        if (total <= 0) 0.0 else kotlin.math.round(alive.toDouble() / total * 100.0) / 100.0

    fun protocolKey(node: SmartNodeState): String = node.profile.configType.name.lowercase(Locale.ROOT)

    fun networkKey(node: SmartNodeState): String =
        node.profile.network?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: "tcp"

    fun groupBy(nodes: List<SmartNodeState>, keyOf: (SmartNodeState) -> String): Map<String, Map<String, Any>> {
        val out = sortedMapOf<String, Map<String, Any>>()
        nodes.groupBy(keyOf).forEach { (key, group) ->
            out[key] = bucketCounts(group)
        }
        return out
    }

    private fun bucketCounts(group: List<SmartNodeState>): Map<String, Any> {
        val total = group.size
        val probed = group.count { it.probeCount > 0 }
        val alive = group.count { it.probeCount > 0 && it.lastProbeOk }
        return linkedMapOf(
            "total" to total,
            "probed" to probed,
            "alive" to alive,
            "dead" to (probed - alive),
            "unprobed" to (total - probed),
            "aliveRatio" to ratio(alive, total)
        )
    }

    fun deadByProtocol(nodes: List<SmartNodeState>): Map<String, Int> {
        val out = sortedMapOf<String, Int>()
        nodes.groupBy { protocolKey(it) }.forEach { (key, group) ->
            out[key] = group.count { it.probeCount > 0 && !it.lastProbeOk }
        }
        return out
    }

    // --- T5-3: признаки ноды, по которым «упавшая» сравнивается с «живой» ---------------------------

    private fun norm(value: String?): String =
        value?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: "none"

    /**
     * Признаки одной ноды как ключи корзин. Значения — только из ограниченного набора (протокол,
     * транспорт, имя TLS-режима, alpn/fp/obfs/flow) и `yes/no`; адресов хостов, UUID/паролей и
     * прочих секретов здесь нет.
     */
    fun traitKeys(node: SmartNodeState): List<String> {
        val p = node.profile
        return listOf(
            "protocol:" + protocolKey(node),
            "network:" + networkKey(node),
            "security:" + norm(p.security),
            "flow:" + norm(p.flow),
            "obfs:" + norm(p.obfs),
            "headerType:" + norm(p.headerType),
            "xhttpMode:" + norm(p.xhttpMode ?: p.mode),
            "alpn:" + norm(p.alpn),
            "fp:" + norm(p.fingerPrint),
            "extra:" + if (!p.xhttpExtra.isNullOrBlank()) "yes" else "no",
            "insecure:" + (p.insecure == true).toString(),
            "sni:" + if (!p.sni.isNullOrBlank()) "yes" else "no",
            "pbk:" + if (!p.publicKey.isNullOrBlank()) "yes" else "no"
        )
    }

    /**
     * T5-3: корзины «признак → {total, probed, alive, dead, unprobed, aliveRatio}». Чистая функция:
     * видно системное отличие упавших нод от живых (`security:tls` против `security:reality`).
     * Ограничение размера ответа: только корзины с `total >= minTotal` и top-[limit] по `total`.
     */
    fun traitBuckets(
        nodes: List<SmartNodeState>,
        minTotal: Int = 3,
        limit: Int = 20
    ): Map<String, Map<String, Any>> {
        val acc = HashMap<String, MutableList<SmartNodeState>>()
        nodes.forEach { node ->
            traitKeys(node).forEach { key -> acc.getOrPut(key) { mutableListOf() }.add(node) }
        }
        val top = acc.entries
            .filter { it.value.size >= minTotal }
            .sortedWith(compareByDescending<Map.Entry<String, MutableList<SmartNodeState>>> { it.value.size }.thenBy { it.key })
            .take(limit)
        val out = linkedMapOf<String, Map<String, Any>>()
        top.forEach { (key, group) -> out[key] = bucketCounts(group) }
        return out
    }

    // --- T5-2: стадии отказа пробы ------------------------------------------------------------------

    /** Стадии отказа по уже собранным пробам: сумма значений = `dead` (`probed && !lastProbeOk`). */
    fun failStages(nodes: List<SmartNodeState>): Map<String, Int> {
        val out = sortedMapOf<String, Int>()
        nodes.filter { it.probeCount > 0 && !it.lastProbeOk }
            .groupingBy { it.lastFailStage ?: ProbeOutcome.STAGE_UNKNOWN }
            .eachCount()
            .forEach { (key, count) -> out[key] = count }
        return out
    }

    /** Стадии отказа в разрезе протокола: `{"vless":{"socks_connect":3,"tls":1}}`. */
    fun failStagesByProtocol(nodes: List<SmartNodeState>): Map<String, Map<String, Int>> {
        val out = sortedMapOf<String, Map<String, Int>>()
        nodes.filter { it.probeCount > 0 && !it.lastProbeOk }
            .groupBy { protocolKey(it) }
            .forEach { (proto, group) ->
                val stages = sortedMapOf<String, Int>()
                group.groupingBy { it.lastFailStage ?: ProbeOutcome.STAGE_UNKNOWN }
                    .eachCount()
                    .forEach { (stage, count) -> stages[stage] = count }
                out[proto] = stages
            }
        return out
    }

    /** Среднее время до отказа (целое, мс) по мёртвым нодам; 0 — если отказов не было. */
    fun failMsAvg(nodes: List<SmartNodeState>): Int {
        val fails = nodes.filter { it.probeCount > 0 && !it.lastProbeOk && it.lastFailMs > 0 }
        if (fails.isEmpty()) return 0
        return (fails.sumOf { it.lastFailMs } / fails.size).toInt()
    }

    fun summary(nodes: List<SmartNodeState>, testUrls: List<String> = emptyList()): Map<String, Any?> {
        val total = nodes.size
        val probed = nodes.count { it.probeCount > 0 }
        val alive = nodes.count { it.probeCount > 0 && it.lastProbeOk }
        return linkedMapOf(
            "total" to total,
            "probed" to probed,
            "unprobed" to (total - probed),
            "alive" to alive,
            "dead" to (probed - alive),
            "aliveRatio" to ratio(alive, total),
            "byProtocol" to groupBy(nodes) { protocolKey(it) },
            "byNetwork" to groupBy(nodes) { networkKey(it) },
            // T5-2/T5-3/T5-7: новые ключи — после прежних, значения прежних ключей не меняются.
            "failStages" to failStages(nodes),
            "byProtocolFail" to failStagesByProtocol(nodes),
            "byTrait" to traitBuckets(nodes),
            "failMsAvg" to failMsAvg(nodes),
            "testUrls" to testUrls
        )
    }
}
