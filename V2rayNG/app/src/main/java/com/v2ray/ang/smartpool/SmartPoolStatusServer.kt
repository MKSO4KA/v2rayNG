package com.v2ray.ang.smartpool

import android.os.Debug
import com.v2ray.ang.smartpool.log.SmartPoolLogRing
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SmartPoolStatusServer(
    private val balancer: SmartPoolBalancer,
    private val recruiter: SmartPoolRecruiter?,
    private val port: Int = SmartPoolConstants.STATUS_PORT,
    private val prober: SmartPoolProber? = null,
    /** T8-4/Q10: не более стольких одновременных `GET /log`, остальные получают 503 `log busy`. */
    private val logConcurrencyLimit: Int = MAX_CONCURRENT_LOG
) {
    companion object {
        const val MAX_CONCURRENT_LOG = 2
        private const val LOG_BUFFER_BYTES = 64 * 1024
    }

    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val activeLogRequests = AtomicInteger(0)

    /** Compact routing-pack summary for `/status`; `null` omits the field (no packs selected). */
    @Volatile
    var routingSummary: Map<String, Any?>? = null

    fun start() {
        if (isRunning.compareAndSet(false, true)) {
            pool.execute { listenLoop() }
        }
    }

    fun stop() {
        if (isRunning.compareAndSet(true, false)) {
            runCatching { serverSocket?.close() }
            pool.shutdownNow()
        }
    }

    private fun listenLoop() {
        try {
            serverSocket = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
            LogUtil.i(SmartPoolConstants.TAG, "SmartPoolStatusServer listening on 127.0.0.1:$port")
            while (isRunning.get()) {
                val client = serverSocket?.accept() ?: break
                pool.execute { handleClient(client) }
            }
        } catch (e: Exception) {
            if (isRunning.get()) {
                LogUtil.w(SmartPoolConstants.TAG, "StatusServer socket error", e)
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 2000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.US_ASCII))
            val reqLine = reader.readLine() ?: return
            val out = client.getOutputStream()
            val path = reqLine.split(" ").getOrNull(1)?.substringBefore('?')?.trimEnd('/')?.ifBlank { "/" }

            when {
                // T8-4 (отчёт 59): текстовый лог файлового кольца — путь на том же порту 29998.
                reqLine.startsWith("GET ") && path == "/log" -> respondLog(out, queryOf(reqLine))
                // T4-4: разовый полный обмер пула (single-flight, 409 при уже идущем обмере).
                reqLine.startsWith("GET ") && path == "/sweep" -> respondSweep(out)
                // T8-5: аддитивный алиас `/stream` — тот же JSON, что `/status`; прежние пути не меняются.
                reqLine.startsWith("GET /status") || reqLine.startsWith("GET / ") || path == "/stream" ->
                    writeJson(out, 200, "OK", buildStatusJson())
                else -> {
                    val notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    out.write(notFound.toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
        }
    }

    private fun writeJson(out: java.io.OutputStream, code: Int, reason: String, json: String) {
        val body = json.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $code $reason\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    /**
     * T8-4/Q10: `GET /log` — текст кольца. Тело не собирается в память: без фильтра отдаём
     * сегменты потоково (буфер 64 КБ) с точным `Content-Length`, с `?level=` — построчно и chunked.
     * CORS-заголовок сюда не ставим: браузеру текстовый лог читать незачем.
     */
    private fun respondLog(out: OutputStream, query: String) {
        if (!tryBeginLog()) {
            writeText(out, 503, "Service Unavailable", "log busy\n")
            return
        }
        try {
            val tail = queryParam(query, "tail")?.trim()?.toIntOrNull()?.coerceIn(1, SmartPoolLogRing.MAX_TAIL_LINES)
            val level = SmartPoolLogRing.parseLevelFilter(queryParam(query, "level"))
            val stats = SmartPoolLogRing.stats()
            val common = "Content-Type: text/plain; charset=utf-8\r\n" +
                    "Cache-Control: no-store\r\n" +
                    "X-Log-Segments: ${stats.segments}\r\n" +
                    "X-Log-Bytes: ${stats.bytes}\r\n" +
                    "X-Log-Dropped: ${stats.dropped}\r\n"

            if (level == null) {
                val length = SmartPoolLogRing.contentLength(tail)
                val header = "HTTP/1.1 200 OK\r\n" + common +
                        "Content-Length: $length\r\n" +
                        "Connection: close\r\n\r\n"
                out.write(header.toByteArray(Charsets.US_ASCII))
                val buffered = BufferedOutputStream(out, LOG_BUFFER_BYTES)
                if (tail != null) {
                    SmartPoolLogRing.readTail(tail, null, buffered)
                } else {
                    SmartPoolLogRing.read(null, buffered)
                }
                buffered.flush()
                out.flush()
                return
            }

            // Фильтр по уровню: размер заранее неизвестен, поэтому chunked и без Content-Length.
            val header = "HTTP/1.1 200 OK\r\n" + common +
                    "Transfer-Encoding: chunked\r\n" +
                    "Connection: close\r\n\r\n"
            out.write(header.toByteArray(Charsets.US_ASCII))
            val chunked = ChunkedOutputStream(out)
            val buffered = BufferedOutputStream(chunked, LOG_BUFFER_BYTES)
            if (tail != null) {
                SmartPoolLogRing.readTail(tail, level, buffered)
            } else {
                SmartPoolLogRing.read(level, buffered)
            }
            buffered.flush()
            chunked.finish()
            out.flush()
        } finally {
            endLog()
        }
    }

    /** T8-4/Q10: счётчик одновременных `/log` (юнит-тест проверяет его напрямую). */
    internal fun tryBeginLog(): Boolean {
        if (activeLogRequests.incrementAndGet() > logConcurrencyLimit) {
            activeLogRequests.decrementAndGet()
            return false
        }
        return true
    }

    internal fun endLog() {
        activeLogRequests.decrementAndGet()
    }

    internal fun activeLogCount(): Int = activeLogRequests.get()

    private fun writeText(out: OutputStream, code: Int, reason: String, text: String) {
        val body = text.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $code $reason\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\n" +
                "Cache-Control: no-store\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun queryOf(reqLine: String): String =
        reqLine.split(" ").getOrNull(1)?.substringAfter('?', "") ?: ""

    private fun queryParam(query: String, name: String): String? {
        if (query.isEmpty()) return null
        for (part in query.split('&')) {
            val eq = part.indexOf('=')
            val key = if (eq >= 0) part.substring(0, eq) else part
            if (key == name) return if (eq >= 0) part.substring(eq + 1) else ""
        }
        return null
    }

    private class ChunkedOutputStream(private val target: OutputStream) : OutputStream() {
        private var finished = false

        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            target.write(Integer.toHexString(len).toByteArray(Charsets.US_ASCII))
            target.write(CRLF)
            target.write(b, off, len)
            target.write(CRLF)
        }

        override fun flush() {
            target.flush()
        }

        fun finish() {
            if (finished) return
            finished = true
            target.write("0\r\n\r\n".toByteArray(Charsets.US_ASCII))
            target.flush()
        }

        private companion object {
            val CRLF = "\r\n".toByteArray(Charsets.US_ASCII)
        }
    }

    private fun respondSweep(out: java.io.OutputStream) {
        val prb = prober
        if (prb == null) {
            writeJson(out, 503, "Service Unavailable", JsonUtil.toJson(mapOf("error" to "prober_unavailable")))
            return
        }
        val result = sweepOnIo(prb)
        if (result.busy) {
            writeJson(out, 409, "Conflict", JsonUtil.toJson(mapOf("busy" to true)))
            return
        }
        writeJson(out, 200, "OK", JsonUtil.toJson(result.toJsonMap()))
    }

    /**
     * D3-2: обмер идёт на многопоточном [kotlinx.coroutines.Dispatchers.IO], а не на однопоточном
     * event loop `runBlocking {}`. `doProbe` блокирующий (сокет), поэтому без диспетчера дочерние
     * `launch` из `fullSweep` выполнялись строго по одному и `Semaphore(SWEEP_CONCURRENCY)` не давал
     * параллельности: 210 нод — 162 314 мс вместо ≤ 52 500 мс (отчёт 38 §4, D3-2).
     */
    fun sweepOnIo(prb: SmartPoolProber): SweepResult =
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            prb.fullSweep(SmartPoolProber.SWEEP_TIMEOUT_MS, SmartPoolProber.SWEEP_CONCURRENCY)
        }

    fun buildStatusJson(): String {
        val leader = balancer.getCurrentLeader()
        val allNodes = balancer.listAll()
        val hotNodes = balancer.getHotNodes()
        val standbys = hotNodes.filter { it.localPort != leader?.localPort }
        val hotPorts = (listOfNotNull(leader) + standbys).map { it.localPort }.toSet()
        val stashList = recruiter?.warmStash?.filter { it.localPort !in hotPorts } ?: emptyList()
        val stashPorts = stashList.map { it.localPort }.toSet()
        val coldNodes = balancer.getColdCandidates().filter { it.localPort !in hotPorts && it.localPort !in stashPorts }


        val javaHeap = try { ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024)).toInt() } catch (_: Throwable) { 0 }
        val nativeHeap = try { (Debug.getNativeHeapAllocatedSize() / (1024 * 1024)).toInt() } catch (_: Throwable) { 0 }


        val data = mutableMapOf<String, Any?>(
            "leader" to leader?.let {
                mapOf(
                    "remarks" to it.profile.remarks,
                    "port" to it.localPort,
                    "latencyMs" to it.latencyMs,
                    "failCount" to it.failCount,
                    "protocol" to it.profile.configType.name.lowercase(),
                    "server" to it.profile.server,
                    "isAvailable" to it.isAvailable(),
                    "lastProbeOk" to it.lastProbeOk
                )
            },
            "standbys" to standbys.map {
                mapOf(
                    "remarks" to it.profile.remarks,
                    "port" to it.localPort,
                    "latencyMs" to it.latencyMs,
                    "failCount" to it.failCount,
                    "protocol" to it.profile.configType.name.lowercase(),
                    "server" to it.profile.server,
                    "isAvailable" to it.isAvailable(),
                    "lastProbeOk" to it.lastProbeOk
                )
            },
            "stash" to stashList.map {
                mapOf(
                    "remarks" to it.profile.remarks,
                    "port" to it.localPort,
                    "latencyMs" to it.latencyMs,
                    "protocol" to it.profile.configType.name.lowercase(),
                    "lastProbeOk" to it.lastProbeOk
                )
            },
            "cold" to coldNodes.map {
                mapOf(
                    "remarks" to it.profile.remarks,
                    "port" to it.localPort,
                    "latencyMs" to it.latencyMs,
                    "failCount" to it.failCount,
                    "protocol" to it.profile.configType.name.lowercase(),
                    "server" to it.profile.server,
                    "isAvailable" to it.isAvailable(),
                    "cooldownRemainingSec" to ((it.cooldownUntil - System.currentTimeMillis()).coerceAtLeast(0L) / 1000),
                    "probed" to (it.probeCount > 0),
                    "probeCount" to it.probeCount,
                    "lastProbeAt" to it.lastProbeAt,
                    "lastProbeOk" to it.lastProbeOk,
                    // T5-2: классификация отказа пробы — после прежних полей, значения прежних не меняются.
                    "lastFailStage" to it.lastFailStage,
                    "lastFailMs" to it.lastFailMs,
                    "lastFailAt" to it.lastFailAt,
                    "lastSocksRep" to it.lastSocksRep,
                    "lastProbeError" to it.lastProbeError
                )
            },
            "recruiter" to mapOf(
                "worstStandbyRTT" to balancer.getWorstStandbyRTT(),
                "stashSize" to stashList.size
            ),
            "pool" to mapOf(
                "total" to allNodes.size,
                "available" to allNodes.count { it.isAvailable() },
                "inCooldown" to allNodes.count { !it.isAvailable() },
                "activeConnections" to balancer.activeConnections.get(),
                "baselineLatencyMs" to balancer.baselineLatencyMs,
                // T15-3 (отчёт 95): раскладка портов и удержанные «старые» ноды — видно, что пул
                // не «настакан» и портов ровно столько, сколько нод (старые ключи не меняются).
                "distinctPorts" to allNodes.map { it.localPort }.distinct().size,
                "stale" to allNodes.count { it.isStale },
                "duplicatePorts" to allNodes.groupBy { it.localPort }.count { it.value.size > 1 }
            ),
            "memory" to mapOf(
                "javaHeapMb" to javaHeap,
                "nativeHeapMb" to nativeHeap
            ),
            // T4-3: «сколько нод реально живых» — отделяет «ещё не мерили» от «мерили, не ответило».
            // T5-2/T5-3/T5-7: в конец секции добавлены failStages/byProtocolFail/byTrait/failMsAvg/testUrls.
            "probe" to SmartPoolProbeStats.summary(allNodes, prober?.publicTestUrls().orEmpty()),
            // T6-9: аддитивная секция последнего цикла обновления подписки (старые ключи не меняются).
            "subUpdate" to SubUpdateCycleRegistry.statusSnapshot()
        )
        routingSummary?.let { data["routing"] = it }
        return JsonUtil.toJson(data)
    }
}
