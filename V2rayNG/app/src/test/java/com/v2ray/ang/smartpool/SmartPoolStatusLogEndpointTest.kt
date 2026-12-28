package com.v2ray.ang.smartpool

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.smartpool.log.SmartPoolLogRing
import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * T8-4/T8-5/T8-7/T8-10 (отчёт 58 §4, §7): `GET /log` на реальном `SmartPoolStatusServer` (loopback,
 * свободный порт), `?tail=`/`?level=`, `503 log busy`, алиас `/stream` и неизменность `/status`|`/sweep`.
 *
 * Кольцо засевается ПОСЛЕ подъёма сервера: сам `SmartPoolBalancer` и `SmartPoolStatusServer` пишут
 * INFO тега `SmartPool`, и хук `LogUtil` честно кладёт эти строки в кольцо.
 */
class SmartPoolStatusLogEndpointTest {

    @TempDir
    lateinit var dir: File

    private var server: SmartPoolStatusServer? = null

    @BeforeEach
    fun setUp() {
        SmartPoolLogRing.reset()
    }

    @AfterEach
    fun tearDown() {
        server?.stop()
        server = null
        SmartPoolLogRing.reset()
    }

    private fun createNode(index: Int): ProfileItem = ProfileItem.create(EConfigType.VLESS).apply {
        server = "10.7.0.$index"
        serverPort = "443"
        remarks = "Node-$index"
    }

    private fun startServer(logLimit: Int = SmartPoolStatusServer.MAX_CONCURRENT_LOG): Int {
        val balancer = SmartPoolBalancer(listOf(createNode(1), createNode(2)))
        val freePort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val srv = SmartPoolStatusServer(
            balancer,
            null,
            port = freePort,
            prober = null,
            logConcurrencyLimit = logLimit
        )
        srv.start()
        server = srv
        waitForPort(freePort)
        return freePort
    }

    private fun initRing(pid: Int = 7): Boolean =
        SmartPoolLogRing.init(dir, segmentBytes = 64 * 1024L, segmentCount = 3, flushIntervalMs = 5L, pid = pid)

    /** Четыре строки-маркера: WARN, ERROR, INFO тега SmartPool и WARN чужого тега. */
    private fun seedRing() {
        assertTrue(initRing())
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "warn-one")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "SmartPool", "error-one")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_INFO, "SmartPool", "info-one")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "OtherTag", "warn-two")
        assertTrue(SmartPoolLogRing.flushAndWait())
    }

    private fun ringText(level: Int? = null, tail: Int? = null): String {
        val out = ByteArrayOutputStream()
        if (tail != null) SmartPoolLogRing.readTail(tail, level, out) else SmartPoolLogRing.read(level, out)
        return out.toString("UTF-8")
    }

    private data class Resp(val status: String, val headers: Map<String, String>, val rawBody: ByteArray) {
        val body: String
            get() {
                val decoded = if (headers["transfer-encoding"]?.contains("chunked") == true) dechunk() else rawBody
                return String(decoded, Charsets.UTF_8)
            }

        private fun dechunk(): ByteArray {
            val out = ByteArrayOutputStream()
            var pos = 0
            while (pos < rawBody.size) {
                var lineEnd = pos
                while (lineEnd + 1 < rawBody.size &&
                    !(rawBody[lineEnd] == '\r'.code.toByte() && rawBody[lineEnd + 1] == '\n'.code.toByte())
                ) lineEnd++
                if (lineEnd + 1 >= rawBody.size) break
                val size = String(rawBody, pos, lineEnd - pos, Charsets.US_ASCII).trim().toIntOrNull(16) ?: break
                if (size == 0) break
                val start = lineEnd + 2
                out.write(rawBody, start, size)
                pos = start + size + 2
            }
            return out.toByteArray()
        }
    }

    private fun http(port: Int, path: String): Resp {
        Socket().use { socket ->
            socket.soTimeout = 15000
            socket.connect(InetSocketAddress("127.0.0.1", port), 2000)
            val out = socket.getOutputStream()
            out.write("GET $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            val raw = socket.getInputStream().readBytes()
            val (headEnd, bodyStart) = indexOfHeaderEnd(raw)
            val head = String(raw, 0, headEnd, Charsets.US_ASCII)
            val lines = head.split("\r\n")
            val headers = lines.drop(1).mapNotNull {
                val idx = it.indexOf(':')
                if (idx <= 0) null else it.substring(0, idx).trim().lowercase() to it.substring(idx + 1).trim()
            }.toMap()
            return Resp(lines.first(), headers, raw.copyOfRange(bodyStart, raw.size))
        }
    }

    private fun indexOfHeaderEnd(raw: ByteArray): Pair<Int, Int> {
        for (i in 0 until raw.size - 3) {
            if (raw[i] == '\r'.code.toByte() && raw[i + 1] == '\n'.code.toByte() &&
                raw[i + 2] == '\r'.code.toByte() && raw[i + 3] == '\n'.code.toByte()
            ) return Pair(i, i + 4)
        }
        return Pair(raw.size, raw.size)
    }

    private fun waitForPort(port: Int) {
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                return
            } catch (_: Exception) {
                Thread.sleep(20L)
            }
        }
        throw AssertionError("сервер не поднялся на 127.0.0.1:$port")
    }

    private fun linesOf(text: String): List<String> =
        if (text.isEmpty()) emptyList() else text.trimEnd('\n').split('\n')

    @Suppress("UNCHECKED_CAST")
    private fun jsonWithoutMemory(body: String): Map<String, Any?> =
        (JsonUtil.fromJson(body, Map::class.java) as Map<String, Any?>).filterKeys { it != "memory" }

    @Test
    fun testGetLogReturnsPlainTextWithAllLinesOldestToNewest() {
        val port = startServer()
        seedRing()
        val expected = ringText()

        val resp = http(port, "/log")
        assertEquals("HTTP/1.1 200 OK", resp.status)
        assertEquals("text/plain; charset=utf-8", resp.headers["content-type"])
        assertEquals("close", resp.headers["connection"])
        assertEquals("no-store", resp.headers["cache-control"])
        assertNotNull(resp.headers["content-length"], "без фильтра Content-Length обязателен")
        assertEquals("1", resp.headers["x-log-segments"])
        assertTrue((resp.headers["x-log-bytes"]?.toLong() ?: 0L) > 0L)
        assertEquals("0", resp.headers["x-log-dropped"])
        assertFalse(resp.headers.containsKey("access-control-allow-origin"), "CORS на /log не нужен")

        assertEquals(expected, resp.body, "тело /log = кольцо oldest → newest")
        assertEquals(expected.toByteArray(Charsets.UTF_8).size.toLong(), resp.headers["content-length"]?.toLong())

        val lines = linesOf(resp.body)
        assertTrue(lines.size >= 4, "в кольце четыре засеянные строки и, возможно, строки старта сервера: $lines")
        val tail = lines.takeLast(4)
        assertTrue(tail[0].endsWith("warn-one"), tail[0])
        assertTrue(tail[1].endsWith("error-one"), tail[1])
        assertTrue(tail[2].endsWith("info-one"), tail[2])
        assertTrue(tail[3].endsWith("warn-two"), tail[3])
        assertTrue(tail[0].contains(" WARN SmartPool[7] "), tail[0])
        assertTrue(tail[1].contains(" ERROR SmartPool[7] "), tail[1])
        assertTrue(tail[2].contains(" INFO SmartPool[7] "), tail[2])
    }

    @Test
    fun testTailReturnsExactLastLines() {
        val port = startServer()
        seedRing()

        val resp = http(port, "/log?tail=2")
        assertEquals("HTTP/1.1 200 OK", resp.status)
        assertEquals("text/plain; charset=utf-8", resp.headers["content-type"])
        assertNotNull(resp.headers["content-length"])
        val lines = linesOf(resp.body)
        assertEquals(2, lines.size, resp.body)
        assertTrue(lines[0].endsWith("info-one"), lines[0])
        assertTrue(lines[1].endsWith("warn-two"), lines[1])
        assertEquals(resp.body.toByteArray(Charsets.UTF_8).size.toLong(), resp.headers["content-length"]?.toLong())
        assertEquals(ringText(tail = 2), resp.body)
    }

    @Test
    fun testLevelFilterIsChunkedAndKeepsOnlyMatchingLevels() {
        val port = startServer()
        seedRing()

        val errors = http(port, "/log?level=error")
        assertEquals("HTTP/1.1 200 OK", errors.status)
        assertTrue(errors.headers["transfer-encoding"]?.contains("chunked") == true, "фильтр отдаётся chunked")
        assertFalse(errors.headers.containsKey("content-length"), "chunked без Content-Length")
        val errorLines = linesOf(errors.body)
        assertEquals(1, errorLines.size, errors.body)
        assertTrue(errorLines.single().contains(" ERROR SmartPool[7] error-one"), errorLines.single())

        val warns = http(port, "/log?level=warn")
        val warnLines = linesOf(warns.body)
        assertEquals(3, warnLines.size, warns.body)
        assertTrue(warnLines.none { it.contains(" INFO ") })

        val combo = http(port, "/log?tail=2&level=warn")
        val comboLines = linesOf(combo.body)
        assertEquals(1, comboLines.size, "из последних двух строк (info-one, warn-two) фильтр оставляет одну: ${combo.body}")
        assertTrue(comboLines.single().endsWith("warn-two"), comboLines.single())

        val info = http(port, "/log?level=info")
        assertEquals(linesOf(ringText()).size, linesOf(info.body).size, "level=info — без фильтра")
    }

    @Test
    fun testStatusRootStreamAndSweepAreUnchanged() {
        val port = startServer()
        seedRing()

        val status = http(port, "/status")
        assertEquals("HTTP/1.1 200 OK", status.status)
        assertEquals("application/json; charset=utf-8", status.headers["content-type"])
        assertEquals("*", status.headers["access-control-allow-origin"])
        val full = JsonUtil.fromJson(status.body, Map::class.java) as Map<*, *>
        listOf("leader", "standbys", "stash", "cold", "recruiter", "pool", "memory", "probe", "subUpdate").forEach {
            assertTrue(full.containsKey(it), "/status обязан содержать '$it'")
        }
        val json = jsonWithoutMemory(status.body)
        assertEquals(2, ((json["pool"] as Map<*, *>)["total"] as Number).toInt())

        val root = http(port, "/")
        assertEquals("HTTP/1.1 200 OK", root.status)
        assertEquals(json, jsonWithoutMemory(root.body), "GET / отдаёт тот же JSON (memory меняется от запроса)")

        val stream = http(port, "/stream")
        assertEquals("HTTP/1.1 200 OK", stream.status)
        assertEquals("application/json; charset=utf-8", stream.headers["content-type"])
        assertEquals(json, jsonWithoutMemory(stream.body), "алиас /stream = /status")

        val sweep = http(port, "/sweep")
        assertEquals("HTTP/1.1 503 Service Unavailable", sweep.status, "без пробера /sweep как раньше отдаёт 503")
        assertEquals("""{"error":"prober_unavailable"}""", sweep.body)
    }

    @Test
    fun testLogRouteDoesNotSwallowOtherPaths() {
        val port = startServer()
        seedRing()

        assertEquals("HTTP/1.1 404 Not Found", http(port, "/logx").status)
        assertEquals("HTTP/1.1 404 Not Found", http(port, "/log/x").status)
        assertEquals("HTTP/1.1 404 Not Found", http(port, "/logs").status)
    }

    @Test
    fun testEmptyRingAnswers200WithZeroLength() {
        // кольцо инициализировано ПОСЛЕ старта сервера, поэтому строк старта в нём нет
        val port = startServer()
        assertTrue(initRing())

        val resp = http(port, "/log")
        assertEquals("HTTP/1.1 200 OK", resp.status)
        assertEquals("text/plain; charset=utf-8", resp.headers["content-type"])
        assertEquals("0", resp.headers["content-length"])
        assertEquals("0", resp.headers["x-log-segments"])
        assertEquals("0", resp.headers["x-log-bytes"])
        assertEquals("", resp.body)
    }

    @Test
    fun testUninitializedRingAnswers200WithEmptyBody() {
        val port = startServer()

        val resp = http(port, "/log")
        assertEquals("HTTP/1.1 200 OK", resp.status, "пустое кольцо — не 404/500")
        assertEquals("0", resp.headers["content-length"])
        assertEquals("0", resp.headers["x-log-segments"])
        assertEquals("", resp.body)
    }

    @Test
    fun testLogBusyIsRefusedWith503AndTextPlain() {
        val port = startServer(logLimit = 0)
        seedRing()

        // лимит 0 — детерминированно воспроизводит «все слоты заняты»
        val resp = http(port, "/log")
        assertEquals("HTTP/1.1 503 Service Unavailable", resp.status)
        assertEquals("text/plain; charset=utf-8", resp.headers["content-type"])
        assertEquals("log busy\n", resp.body)
        assertFalse(resp.headers.containsKey("access-control-allow-origin"))

        // /status при этом работает
        assertEquals("HTTP/1.1 200 OK", http(port, "/status").status)
    }

    @Test
    fun testConcurrencyGateAllowsTwoAndRefusesThird() {
        val balancer = SmartPoolBalancer(listOf(createNode(1)))
        val srv = SmartPoolStatusServer(balancer, null, port = 0)
        assertTrue(srv.tryBeginLog())
        assertTrue(srv.tryBeginLog())
        assertEquals(2, srv.activeLogCount())
        assertFalse(srv.tryBeginLog(), "третий одновременный /log обязан получить отказ (503)")
        assertEquals(2, srv.activeLogCount(), "отказ не должен оставлять занятый слот")
        srv.endLog()
        srv.endLog()
        assertEquals(0, srv.activeLogCount())
        assertTrue(srv.tryBeginLog())
        srv.endLog()
        assertEquals(0, srv.activeLogCount())
    }
}
