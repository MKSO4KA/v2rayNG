package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/**
 * T6-2: транспорт «HTTP через ноду» (SOCKS5 → HTTP/1.1) на фейковом SOCKS5-сервере.
 * Никакой внешней сети: только loopback `127.0.0.1:0`, короткие таймауты.
 */
class SubNodeHttpFetcherTest {

    private enum class BodyMode { CONTENT_LENGTH, CHUNKED, CLOSE }

    /** Мини-сервер, играющий роль SOCKS5-инбаунда ноды и «HTTP-сервера» за ним. */
    private class FakeSocksServer(
        private val expectedUser: String = "ang_internal_pool",
        private val expectedPass: String = "secret-token",
        private val statusLine: String = "HTTP/1.1 200 OK",
        private val body: ByteArray = "vmess://payload".toByteArray(Charsets.UTF_8),
        private val bodyMode: BodyMode = BodyMode.CONTENT_LENGTH,
        private val gzip: Boolean = false,
        private val silent: Boolean = false,
        private val closeAfterGreeting: Boolean = false
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = serverSocket.localPort
        @Volatile var lastRequestLine: String? = null
        @Volatile var lastUser: String? = null
        @Volatile var lastConnectHost: String? = null
        @Volatile var lastConnectPort: Int? = null
        @Volatile var lastRequestHeaders: String? = null

        private val worker = thread(isDaemon = true, name = "fake-socks") {
            runCatching {
                serverSocket.accept().use { socket ->
                    socket.soTimeout = 5_000
                    if (silent) {
                        Thread.sleep(3_000)
                        return@use
                    }
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()

                    // greeting
                    val head = ByteArray(2)
                    input.readFully(head)
                    input.readFully(ByteArray(head[1].toInt()))
                    output.write(byteArrayOf(0x05, 0x02))
                    output.flush()
                    if (closeAfterGreeting) return@use

                    // RFC 1929 auth
                    val authVer = input.readUnsignedByte()
                    val ulen = input.readUnsignedByte()
                    val user = ByteArray(ulen).also { input.readFully(it) }.toString(Charsets.UTF_8)
                    val plen = input.readUnsignedByte()
                    val pass = ByteArray(plen).also { input.readFully(it) }.toString(Charsets.UTF_8)
                    lastUser = user
                    val authOk = authVer == 0x01 && user == expectedUser && pass == expectedPass
                    output.write(if (authOk) byteArrayOf(0x01, 0x00) else byteArrayOf(0x01, 0x01))
                    output.flush()
                    if (!authOk) return@use

                    // CONNECT
                    val conn = ByteArray(4)
                    input.readFully(conn)
                    val atyp = conn[3].toInt() and 0xFF
                    val host = when (atyp) {
                        0x01 -> ByteArray(4).also { input.readFully(it) }.joinToString(".") { (it.toInt() and 0xFF).toString() }
                        0x03 -> {
                            val len = input.readUnsignedByte()
                            ByteArray(len).also { input.readFully(it) }.toString(Charsets.UTF_8)
                        }
                        else -> {
                            ByteArray(16).also { input.readFully(it) }.joinToString(":") { "%02x".format(it) }
                        }
                    }
                    val portBytes = ByteArray(2)
                    input.readFully(portBytes)
                    val targetPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)
                    lastConnectHost = host
                    lastConnectPort = targetPort
                    output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    output.flush()

                    // HTTP request
                    val request = readHead(input)
                    lastRequestLine = request.lineSequence().firstOrNull()
                    lastRequestHeaders = request

                    val payload = if (gzip) gzipOf(body) else body
                    val response = buildResponse(statusLine, payload)
                    output.write(response)
                    output.flush()
                }
            }
        }

        private fun buildResponse(statusLine: String, payload: ByteArray): ByteArray {
            val sb = StringBuilder()
            sb.append(statusLine).append("\r\n")
            sb.append("Content-Type: text/plain\r\n")
            if (gzip) sb.append("Content-Encoding: gzip\r\n")
            sb.append("Connection: close\r\n")
            val bytes = ByteArrayOutputStream()
            when (bodyMode) {
                BodyMode.CONTENT_LENGTH -> {
                    sb.append("Content-Length: ").append(payload.size).append("\r\n\r\n")
                    bytes.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                    bytes.write(payload)
                }
                BodyMode.CHUNKED -> {
                    sb.append("Transfer-Encoding: chunked\r\n\r\n")
                    bytes.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                    val half = (payload.size / 2).coerceAtLeast(1)
                    val first = payload.copyOfRange(0, half)
                    val second = payload.copyOfRange(half, payload.size)
                    bytes.write("${first.size.toString(16)}\r\n".toByteArray())
                    bytes.write(first)
                    bytes.write("\r\n".toByteArray())
                    if (second.isNotEmpty()) {
                        bytes.write("${second.size.toString(16)}\r\n".toByteArray())
                        bytes.write(second)
                        bytes.write("\r\n".toByteArray())
                    }
                    bytes.write("0\r\n\r\n".toByteArray())
                }
                BodyMode.CLOSE -> {
                    sb.append("\r\n")
                    bytes.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                    bytes.write(payload)
                }
            }
            return bytes.toByteArray()
        }

        private fun readHead(input: InputStream): String {
            val out = ByteArrayOutputStream()
            var tail = 0
            while (true) {
                val b = input.read()
                if (b < 0) break
                out.write(b)
                tail = (tail shl 8) or (b and 0xFF)
                if (tail == 0x0D0A0D0A) break
            }
            return out.toString(Charsets.ISO_8859_1)
        }

        private fun gzipOf(raw: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream()
            GZIPOutputStream(bos).use { it.write(raw) }
            return bos.toByteArray()
        }

        override fun close() {
            runCatching { serverSocket.close() }
            runCatching { worker.join(2_000) }
        }
    }

    private fun url() = "http://node-target.example/sub.txt"

    @Test
    fun testSuccessWithAuthAndGzipBody() {
        val payload = "vless://node-1#N1\nvless://node-2#N2".toByteArray(Charsets.UTF_8)
        FakeSocksServer(expectedPass = "token-1", body = payload, gzip = true).use { server ->
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "token-1",
                timeoutMs = 4_000
            )
            assertEquals(200, resp.status)
            assertTrue(resp.isSuccess)
            assertEquals(String(payload, Charsets.UTF_8), resp.body, "gzip-тело должно быть декодировано")
            assertNull(resp.error)
            assertNotNull(server.lastRequestLine)
            assertTrue(server.lastRequestLine!!.startsWith("GET /sub.txt HTTP/1.1"), "запрос уходит в CONNECT-туннель")
            assertTrue(server.lastRequestHeaders!!.contains("Host: node-target.example"), "Host-заголовок обязателен")
            assertTrue(server.lastRequestHeaders!!.contains("User-Agent: v2rayNG/1.8.5"), "mimicry-заголовки применяются")
            assertEquals("node-target.example", server.lastConnectHost, "домен передаётся как ATYP=3")
            assertEquals(80, server.lastConnectPort)
            assertEquals("ang_internal_pool", server.lastUser)
        }
    }

    @Test
    fun testWrongPasswordGivesAuthError() {
        FakeSocksServer(expectedPass = "right-token").use { server ->
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "wrong-token",
                timeoutMs = 4_000
            )
            assertNull(resp.status)
            assertNull(resp.body)
            assertEquals(SubNodeHttpFetcher.ERR_SOCKS_AUTH, resp.error)
        }
    }

    @Test
    fun testSilentServerTimesOutWithinBudget() {
        FakeSocksServer(silent = true).use { server ->
            val started = System.currentTimeMillis()
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "secret-token",
                timeoutMs = 400
            )
            val elapsed = System.currentTimeMillis() - started
            assertNull(resp.status)
            assertEquals(SubNodeHttpFetcher.ERR_TIMEOUT, resp.error)
            assertTrue(elapsed < 3_000, "попытка обязана уложиться в таймаут (было $elapsed мс)")
        }
    }

    @Test
    fun testNon200StatusIsReturnedAndNotSuccess() {
        FakeSocksServer(statusLine = "HTTP/1.1 404 Not Found", body = "not found body 19".toByteArray()).use { server ->
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "secret-token",
                timeoutMs = 4_000
            )
            assertEquals(404, resp.status)
            assertTrue(!resp.isSuccess, "404 — не успех для каскада")
            assertNull(resp.error)
        }
    }

    @Test
    fun testChunkedResponseBodyIsAssembled() {
        val payload = "vless://a#A\nvless://b#B\nvless://c#C".toByteArray(Charsets.UTF_8)
        FakeSocksServer(body = payload, bodyMode = BodyMode.CHUNKED).use { server ->
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "secret-token",
                timeoutMs = 4_000
            )
            assertEquals(200, resp.status)
            assertEquals(String(payload, Charsets.UTF_8), resp.body)
        }
    }

    @Test
    fun testBodyWithoutLengthIsReadToEof() {
        val payload = "vless://eof#EOF".toByteArray(Charsets.UTF_8)
        FakeSocksServer(body = payload, bodyMode = BodyMode.CLOSE).use { server ->
            val resp = SubNodeHttpFetcher.get(
                url = url(),
                profile = MimicryProfile(),
                socksPort = server.port,
                auth = "ang_internal_pool" to "secret-token",
                timeoutMs = 4_000
            )
            assertEquals(200, resp.status)
            assertEquals(String(payload, Charsets.UTF_8), resp.body)
        }
    }

    @Test
    fun testClosedPortGivesRefusedError() {
        // Порт, на котором никто не слушает: 1 — заведомо не наш сервер.
        val resp = SubNodeHttpFetcher.get(
            url = url(),
            profile = MimicryProfile(),
            socksPort = freePort(),
            auth = "ang_internal_pool" to "secret-token",
            timeoutMs = 1_500
        )
        assertNull(resp.status)
        assertNotNull(resp.error)
        assertTrue(resp.error in setOf(SubNodeHttpFetcher.ERR_REFUSED, SubNodeHttpFetcher.ERR_IO, SubNodeHttpFetcher.ERR_TIMEOUT))
    }

    private fun freePort(): Int {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { return it.localPort }
    }
}
