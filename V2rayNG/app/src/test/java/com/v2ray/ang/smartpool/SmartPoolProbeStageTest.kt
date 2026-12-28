package com.v2ray.ang.smartpool

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * T5-1/T5-5: проба обязана называть **точку** отказа, а не просто `-1`.
 *
 * Fake-SOCKS5-сервер живёт на `127.0.0.1:ServerSocket(0)`, никакой внешней сети и DNS:
 * тестовая цель — `http://…/generate_204` (без TLS), поэтому все стадии до `http_status`
 * проверяются детерминированно, а `tls` — только тем, что HTTPS-цель уходит в TLS-ветку.
 */
class SmartPoolProbeStageTest {

    private val probeUrl = "http://probe.test.local/generate_204"

    /** Один fake-SOCKS5-сервер на один сценарий; закрывается в `use { … }`. */
    private class FakeSocks(
        private val greeting: ByteArray = byteArrayOf(0x05, 0x02),
        private val authReply: ByteArray = byteArrayOf(0x01, 0x00),
        private val connReply: ByteArray = byteArrayOf(0x05, 0x00, 0x00, 0x01, 0x7F, 0x00, 0x00, 0x01, 0x00, 0x50),
        private val httpReply: String? = "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n",
        private val trickle: Boolean = false,
        private val silent: Boolean = false
    ) : Closeable {

        private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = server.localPort

        private val thread = Thread { acceptLoop() }.apply {
            isDaemon = true
            start()
        }

        private fun acceptLoop() {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching { handle(sock) }
            }
        }

        private fun handle(sock: Socket) {
            sock.use { s ->
                s.soTimeout = 5000
                if (silent) {
                    // Молчащий сервер: соединение принято, ответа нет — проба обязана выйти по бюджету.
                    Thread.sleep(1500)
                    return
                }
                val input = DataInputStream(s.getInputStream())
                val out = s.getOutputStream()
                fun send(bytes: ByteArray) {
                    if (trickle) {
                        // T5-5: ответ приходит по байту — `skipBytes` мог пропустить меньше запрошенного.
                        bytes.forEach { b ->
                            out.write(b.toInt())
                            out.flush()
                            Thread.sleep(5)
                        }
                    } else {
                        out.write(bytes)
                        out.flush()
                    }
                }

                // 1. Приветствие клиента: VER, NMETHODS, METHODS…
                val head = ByteArray(2)
                input.readFully(head)
                input.readFully(ByteArray(head[1].toInt() and 0xFF))
                send(greeting)
                if (greeting.size < 2 || greeting[1] != 0x02.toByte()) return

                // 2. Учётные данные: VER, ULEN, USER, PLEN, PASS
                val authHead = ByteArray(2)
                input.readFully(authHead)
                input.readFully(ByteArray(authHead[1].toInt() and 0xFF))
                val plen = input.readByte().toInt() and 0xFF
                input.readFully(ByteArray(plen))
                send(authReply)
                if (authReply.size < 2 || authReply[1] != 0x00.toByte()) return

                // 3. CONNECT: VER, CMD, RSV, ATYP, ADDR, PORT
                val reqHead = ByteArray(4)
                input.readFully(reqHead)
                val atyp = reqHead[3].toInt() and 0xFF
                when (atyp) {
                    0x01 -> input.readFully(ByteArray(4))
                    0x04 -> input.readFully(ByteArray(16))
                    else -> {
                        val len = input.readByte().toInt() and 0xFF
                        input.readFully(ByteArray(len))
                    }
                }
                input.readFully(ByteArray(2))
                send(connReply)
                if (connReply.size < 2 || connReply[1] != 0x00.toByte()) return

                // 4. HTTP-запрос внутри туннеля — читаем до пустой строки и отвечаем статусом.
                val expected = httpReply
                val buf = StringBuilder()
                while (!buf.endsWith("\r\n\r\n") && buf.length < 2048) {
                    val b = input.read()
                    if (b < 0) break
                    buf.append(b.toChar())
                }
                if (expected == null) {
                    // Сценарий «соединение закрыто без ответа»: отдаём FIN и держим сокет, чтобы
                    // проба увидела пустую строку статуса (`no_status`), а не RST.
                    s.shutdownOutput()
                    Thread.sleep(150)
                    return
                }
                send(expected.toByteArray(Charsets.US_ASCII))
            }
        }

        override fun close() {
            runCatching { server.close() }
            thread.interrupt()
        }
    }

    private fun prober(target: String = probeUrl): SmartPoolProber =
        SmartPoolProber(SmartPoolBalancer(emptyList()), customTestUrls = listOf(target))

    @Test
    fun testFullFlowIsOkAndKeepsLongProbeBackCompat() {
        FakeSocks().use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertTrue(outcome.ok, "полный ответ SOCKS+HTTP должен дать ok, стадия: ${outcome.stage}")
            assertEquals(ProbeOutcome.STAGE_OK, outcome.stage)
            assertTrue(outcome.rttMs > 0L)
            assertNull(outcome.socksRep)
            assertNull(outcome.errorClass)
            // T5-1: `doProbe` остаётся прежним Long-контрактом для probeFunc/тестов.
            assertTrue(prober().doProbe(fake.port, 2000L) > 0L, "doProbe возвращает время ответа, как раньше")
        }
    }

    @Test
    fun testTrickledReplyStillSucceedsBecauseSkipBytesBecameReadFully() {
        FakeSocks(trickle = true).use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 3000L)
            assertEquals(
                ProbeOutcome.STAGE_OK, outcome.stage,
                "T5-5: ответ по байту не должен ломать пробу (раньше skipBytes мог пропустить меньше)"
            )
            assertTrue(outcome.ok)
        }
    }

    @Test
    fun testSocksConnectRepIsClassifiedWithCode() {
        val refused = byteArrayOf(0x05, 0x05, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        FakeSocks(connReply = refused).use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertEquals(ProbeOutcome.STAGE_SOCKS_CONNECT, outcome.stage)
            assertEquals(5, outcome.socksRep)
            assertFalse(outcome.ok)
            assertEquals(-1L, outcome.rttMs)
            assertTrue(outcome.failMs >= 0L)
        }
    }

    @Test
    fun testGreetingWithoutUserPassAuthIsClassified() {
        FakeSocks(greeting = byteArrayOf(0x05, 0x00)).use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertEquals(ProbeOutcome.STAGE_SOCKS_GREETING, outcome.stage)
            assertFalse(outcome.ok)
        }
    }

    @Test
    fun testAuthRejectionIsClassified() {
        FakeSocks(authReply = byteArrayOf(0x01, 0x01)).use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertEquals(ProbeOutcome.STAGE_SOCKS_AUTH, outcome.stage)
            assertFalse(outcome.ok)
        }
    }

    @Test
    fun testNon2xxStatusIsHttpStatusStage() {
        FakeSocks(httpReply = "HTTP/1.1 403 Forbidden\r\nConnection: close\r\n\r\n").use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertEquals(ProbeOutcome.STAGE_HTTP_STATUS, outcome.stage)
            assertFalse(outcome.ok)
        }
    }

    @Test
    fun testConnectionClosedWithoutStatusIsNoStatusStage() {
        FakeSocks(httpReply = null).use { fake ->
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 2000L)
            assertEquals(ProbeOutcome.STAGE_NO_STATUS, outcome.stage)
            assertFalse(outcome.ok)
        }
    }

    @Test
    fun testSilentServerConsumesBudgetAndKeepsTimeout() {
        FakeSocks(silent = true).use { fake ->
            val startedAt = System.currentTimeMillis()
            val outcome = prober().probeLocalSocksOutcome(fake.port, timeoutMs = 300L)
            val elapsed = System.currentTimeMillis() - startedAt
            assertEquals(ProbeOutcome.STAGE_BUDGET, outcome.stage, "молчание — это исчерпанный бюджет пробы")
            assertEquals("SocketTimeoutException", outcome.errorClass, "класс исключения — без message")
            assertFalse(outcome.ok)
            assertTrue(elapsed < 1500L, "проба обязана уложиться в timeoutMs=300, факт: $elapsed мс")
        }
    }

    @Test
    fun testClosedPortIsConnectStage() {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val outcome = prober().probeLocalSocksOutcome(port, timeoutMs = 1000L)
        assertEquals(ProbeOutcome.STAGE_CONNECT, outcome.stage)
        assertFalse(outcome.ok)
        assertNotNull(outcome.errorClass, "не удалось открыть порт пула — класс исключения сохраняется")
        assertTrue(outcome.errorClass!!.endsWith("ConnectException"), "факт: ${outcome.errorClass}")
    }
}
