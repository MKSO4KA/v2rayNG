package com.v2ray.ang.smartpool

import android.os.Debug
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class SmartPoolStatusServer(
    private val balancer: SmartPoolBalancer,
    private val recruiter: SmartPoolRecruiter?,
    private val port: Int = SmartPoolConstants.STATUS_PORT,
    private val prober: SmartPoolProber? = null
) {
    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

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
                // T4-4: разовый полный обмер пула (single-flight, 409 при уже идущем обмере).
                reqLine.startsWith("GET ") && path == "/sweep" -> respondSweep(out)
                reqLine.startsWith("GET /status") || reqLine.startsWith("GET / ") -> writeJson(out, 200, "OK", buildStatusJson())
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
                "baselineLatencyMs" to balancer.baselineLatencyMs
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
