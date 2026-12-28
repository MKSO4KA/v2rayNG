package com.v2ray.ang.smartpool

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Ответ мини-клиента «HTTP через ноду»: либо статус+тело, либо ошибка (без секретов).
 * [bytes] — сколько байт тела реально пришло по проводу, [contentLength] — размер из заголовка
 * (`null` — заголовка нет), [chunked] — тело пришло в `Transfer-Encoding: chunked`.
 * Числа нужны только для телеметрии и классификации обрезки (D55-1, отчёт 56, без секретов).
 */
data class SubHttpResponse(
    val status: Int?,
    val body: String?,
    val error: String?,
    val bytes: Int = 0,
    val contentLength: Int? = null,
    val chunked: Boolean = false
) {
    /** Успех — только 2xx БЕЗ ошибки: `200` с обрезанным телом успехом не считается (D55-1). */
    val isSuccess: Boolean get() = status != null && status in 200..299 && error == null
}

/**
 * T6-2 (вариант B): свой мини-клиент «SOCKS5 → TLS → HTTP/1.1» прямо в порт ноды 30001+
 * (и в порт эфемерного пула) с внутренней SOCKS-авторизацией [SmartPoolManager.getPoolAuthCredentials].
 * Диспетчер 10808 для перебора не используется: он ведёт только к лидеру и штрафует балансировщик.
 *
 * Построен по образцу [SmartPoolProber.probeSingleUrl] (тот же SOCKS5-хендшейк с паролем), но
 * читает полный HTTP-ответ: статус-строку, заголовки, тело (Content-Length / chunked / до EOF) и
 * gzip-декодирует его через [SmartSubFetcher.decompressBytes].
 */
object SubNodeHttpFetcher {

    const val ERR_TIMEOUT = "timeout"
    const val ERR_REFUSED = "refused"
    const val ERR_TLS = "tls"
    const val ERR_SOCKS_GREETING = "socks_greeting"
    const val ERR_SOCKS_AUTH = "socks_auth"
    const val ERR_SOCKS_CONNECT = "socks_connect"
    const val ERR_BAD_URL = "url"
    const val ERR_EMPTY = "empty"
    const val ERR_IO = "io"
    /** Тело пришло не полностью (меньше Content-Length / оборван chunked) — не успех (D55-1). */
    const val ERR_TRUNCATED = "truncated"
    /** Тело не распаковалось (битый или обрезанный gzip) — не успех (D55-1). */
    const val ERR_GZIP = "gzip"

    /**
     * Выполняет GET [url] через SOCKS5-инбаунд ноды на `127.0.0.1:[socksPort]`.
     * @param auth пара user/pass внутреннего SOCKS-инбаунда пула (`null` — инбаунд без пароля).
     * @param timeoutMs дедлайн на всю попытку (connect + хендшейк + запрос + чтение тела).
     */
    fun get(
        url: String,
        profile: MimicryProfile,
        socksPort: Int,
        auth: Pair<String, String>? = null,
        timeoutMs: Long = SubUpdateLimits.ATTEMPT_TIMEOUT_MS,
        host: String = "127.0.0.1"
    ): SubHttpResponse {
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1L)
        val urlObj = runCatching { URL(url) }.getOrNull()
            ?: return SubHttpResponse(null, null, ERR_BAD_URL)
        val isHttps = urlObj.protocol.equals("https", ignoreCase = true)
        val targetHost = urlObj.host ?: return SubHttpResponse(null, null, ERR_BAD_URL)
        val targetPort = if (urlObj.port > 0) urlObj.port else if (isHttps) 443 else 80
        val path = urlObj.file?.takeIf { it.isNotBlank() } ?: "/"

        var socket: Socket? = null
        return try {
            val plain = Socket()
            socket = plain
            val connectTimeout = remaining(deadline).coerceAtMost(SubUpdateLimits.CONNECT_TIMEOUT_MS)
            if (connectTimeout <= 0) return SubHttpResponse(null, null, ERR_TIMEOUT)
            plain.tcpNoDelay = true
            plain.connect(InetSocketAddress(host, socksPort), connectTimeout.toInt())
            plain.soTimeout = remaining(deadline).coerceAtLeast(1L).toInt()

            val input = DataInputStream(BufferedInputStream(plain.getInputStream()))
            val output = plain.getOutputStream()

            // 1) SOCKS5 greeting: с паролем (0x02) или без (0x00).
            val methods = if (auth != null) byteArrayOf(0x05, 0x01, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
            output.write(methods)
            output.flush()
            val greeting = readFully(input, 2, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
            if (greeting[0] != 0x05.toByte()) return SubHttpResponse(null, null, ERR_SOCKS_GREETING)
            if (auth != null) {
                if (greeting[1] != 0x02.toByte()) return SubHttpResponse(null, null, ERR_SOCKS_GREETING)
                // 2) RFC 1929: user/pass.
                val user = auth.first.toByteArray(Charsets.UTF_8)
                val pass = auth.second.toByteArray(Charsets.UTF_8)
                val authBuf = ByteArray(3 + user.size + pass.size)
                authBuf[0] = 0x01
                authBuf[1] = user.size.toByte()
                System.arraycopy(user, 0, authBuf, 2, user.size)
                authBuf[2 + user.size] = pass.size.toByte()
                System.arraycopy(pass, 0, authBuf, 3 + user.size, pass.size)
                output.write(authBuf)
                output.flush()
                val authResp = readFully(input, 2, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
                if (authResp[0] != 0x01.toByte() || authResp[1] != 0x00.toByte()) {
                    return SubHttpResponse(null, null, ERR_SOCKS_AUTH)
                }
            } else if (greeting[1] != 0x00.toByte()) {
                return SubHttpResponse(null, null, ERR_SOCKS_GREETING)
            }

            // 3) CONNECT: IP-литерал — ATYP 1/4, домен — ATYP 3.
            val v4 = ipv4Bytes(targetHost)
            val v6 = if (v4 == null) ipv6Bytes(targetHost) else null
            val req = ByteArrayOutputStream()
            req.write(0x05)
            req.write(0x01) // CONNECT
            req.write(0x00)
            when {
                v4 != null -> {
                    req.write(0x01)
                    req.write(v4)
                }
                v6 != null -> {
                    req.write(0x04)
                    req.write(v6)
                }
                else -> {
                    val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
                    req.write(0x03)
                    req.write(hostBytes.size)
                    req.write(hostBytes)
                }
            }
            req.write((targetPort shr 8) and 0xFF)
            req.write(targetPort and 0xFF)
            output.write(req.toByteArray())
            output.flush()

            val connHead = readFully(input, 4, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
            if (connHead[0] != 0x05.toByte() || connHead[1] != 0x00.toByte()) {
                return SubHttpResponse(null, null, ERR_SOCKS_CONNECT)
            }
            val atyp = connHead[3].toInt() and 0xFF
            val boundLen = when (atyp) {
                0x01 -> 4
                0x04 -> 16
                0x03 -> {
                    val len = readFully(input, 1, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
                    len[0].toInt() and 0xFF
                }
                else -> 4
            }
            val bound = readFully(input, boundLen + 2, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
            if (bound.isEmpty()) return SubHttpResponse(null, null, ERR_SOCKS_CONNECT)

            // 4) TLS поверх туннеля (если схема https).
            val transport: Socket = if (isHttps) {
                plain.soTimeout = remaining(deadline).coerceAtLeast(1L).toInt()
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(plain, targetHost, targetPort, true) as SSLSocket
                ssl.soTimeout = remaining(deadline).coerceAtLeast(1L).toInt()
                ssl.startHandshake()
                ssl
            } else {
                plain
            }

            // 5) HTTP/1.1 GET с mimicry-заголовками.
            val requestText = buildRequest(path, urlObj, targetHost, targetPort, isHttps, profile)
            transport.getOutputStream().write(requestText.toByteArray(Charsets.US_ASCII))
            transport.getOutputStream().flush()

            // 6) Ответ: статус-строка, заголовки, тело.
            // D55-1 (отчёт 56): для plain HTTP читаем ответ ТЕМ ЖЕ буфером, что читал SOCKS-хендшейк,
            // — исключаем даже теоретическую потерю байт, уже попавших в старый BufferedInputStream.
            val responseInput = if (transport === plain) input else BufferedInputStream(transport.getInputStream())
            readResponse(transport, responseInput, deadline)
        } catch (e: SocketTimeoutException) {
            SubHttpResponse(null, null, ERR_TIMEOUT)
        } catch (e: java.net.ConnectException) {
            SubHttpResponse(null, null, ERR_REFUSED)
        } catch (e: java.net.NoRouteToHostException) {
            SubHttpResponse(null, null, ERR_REFUSED)
        } catch (e: UnknownHostException) {
            SubHttpResponse(null, null, ERR_BAD_URL)
        } catch (e: javax.net.ssl.SSLException) {
            SubHttpResponse(null, null, ERR_TLS)
        } catch (e: Exception) {
            SubHttpResponse(null, null, ERR_IO)
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun buildRequest(
        path: String,
        urlObj: URL,
        host: String,
        port: Int,
        isHttps: Boolean,
        profile: MimicryProfile
    ): String {
        val defaultPort = if (isHttps) 443 else 80
        val hostHeader = if (port == defaultPort) host else "$host:$port"
        val sb = StringBuilder()
        sb.append("GET ").append(path).append(" HTTP/1.1\r\n")
        sb.append("Host: ").append(hostHeader).append("\r\n")
        if (profile.userAgent.isNotBlank()) sb.append("User-Agent: ").append(profile.userAgent).append("\r\n")
        if (profile.lang.isNotBlank()) sb.append("Accept-Language: ").append(profile.lang).append("\r\n")
        if (profile.encoding.isNotBlank()) sb.append("Accept-Encoding: ").append(profile.encoding).append("\r\n")
        if (profile.model.isNotBlank()) sb.append("X-Device-Model: ").append(profile.model).append("\r\n")
        if (profile.hwid.isNotBlank()) sb.append("X-HWID: ").append(profile.hwid).append("\r\n")
        if (profile.os.isNotBlank()) sb.append("X-Device-OS: ").append(profile.os).append("\r\n")
        if (profile.osVer.isNotBlank()) sb.append("X-Ver-OS: ").append(profile.osVer).append("\r\n")
        if (profile.appVer.isNotBlank()) sb.append("X-App-Version: ").append(profile.appVer).append("\r\n")
        if (profile.locale.isNotBlank()) sb.append("X-Device-Locale: ").append(profile.locale).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        return sb.toString()
    }

    private fun readResponse(socket: Socket, input: InputStream, deadline: Long): SubHttpResponse {
        socket.soTimeout = remaining(deadline).coerceAtLeast(1L).toInt()
        val head = readHead(input, deadline) ?: return SubHttpResponse(null, null, ERR_TIMEOUT)
        val text = String(head, Charsets.ISO_8859_1)
        val lines = text.split("\r\n")
        val statusLine = lines.firstOrNull() ?: return SubHttpResponse(null, null, ERR_IO)
        val status = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
            ?: return SubHttpResponse(null, null, ERR_IO)
        val headers = HashMap<String, String>()
        lines.drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        val chunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        val contentLength = headers["content-length"]?.trim()?.toIntOrNull()
        // D55-1 (отчёт 56): недобор тела при известной длине/оборванный chunked — ОШИБКА попытки,
        // а не `200` с частью тела: иначе подписка молча урезается (42 узла из 236 на устройстве).
        val bodyBytes: ByteArray = when {
            chunked -> when (val read = readChunked(input, deadline)) {
                is BodyRead.Ok -> read.bytes
                BodyRead.Timeout -> return SubHttpResponse(null, null, ERR_TIMEOUT, chunked = true)
                is BodyRead.Truncated -> return SubHttpResponse(
                    status, null, ERR_TRUNCATED, bytes = read.bytesRead, chunked = true
                )
            }
            contentLength != null -> {
                val len = contentLength.coerceAtLeast(0)
                when (val read = readExact(input, len, deadline)) {
                    is BodyRead.Ok -> read.bytes
                    BodyRead.Timeout -> return SubHttpResponse(null, null, ERR_TIMEOUT, contentLength = len)
                    is BodyRead.Truncated -> return SubHttpResponse(
                        status, null, ERR_TRUNCATED, bytes = read.bytesRead, contentLength = len
                    )
                }
            }
            // Ни Content-Length, ни chunked: тело — всё до закрытия потока (это по определению полно).
            else -> when (val read = readToEof(input, deadline)) {
                is BodyRead.Ok -> read.bytes
                BodyRead.Timeout -> return SubHttpResponse(null, null, ERR_TIMEOUT)
                is BodyRead.Truncated -> return SubHttpResponse(status, null, ERR_TRUNCATED, bytes = read.bytesRead)
            }
        }
        if (bodyBytes.isEmpty()) {
            return SubHttpResponse(status, "", null, bytes = 0, contentLength = contentLength, chunked = chunked)
        }
        val body = try {
            SmartSubFetcher.decompressBytesStrict(bodyBytes, headers["content-encoding"])
        } catch (e: Exception) {
            // Битый/обрезанный gzip — ошибка, а не «текст из сырых байт» (D55-1).
            return SubHttpResponse(
                status, null, ERR_GZIP, bytes = bodyBytes.size, contentLength = contentLength, chunked = chunked
            )
        }
        return SubHttpResponse(
            status, body, null, bytes = bodyBytes.size, contentLength = contentLength, chunked = chunked
        )
    }

    private fun readHead(input: InputStream, deadline: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        var matched = 0
        val marker = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (true) {
            if (remaining(deadline) <= 0) return null
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toByteArray()
            out.write(b)
            if (b.toByte() == marker[matched]) {
                matched++
                if (matched == marker.size) return out.toByteArray()
            } else {
                matched = if (b.toByte() == marker[0]) 1 else 0
            }
            if (out.size() > 64 * 1024) return out.toByteArray()
        }
    }

    /**
     * `Transfer-Encoding: chunked`. Оборванный поток (EOF на размере чанка, недобор байт чанка,
     * несовпадение размера) — [BodyRead.Truncated], истечение дедлайна — [BodyRead.Timeout].
     */
    private fun readChunked(input: InputStream, deadline: Long): BodyRead {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input, deadline) ?: return BodyRead.Timeout
            // Пустая строка размера — поток закрыт до очередного чанка (EOF).
            if (sizeLine.isEmpty()) return BodyRead.Truncated(out.size())
            val sizeHex = sizeLine.substringBefore(';').trim()
            val size = sizeHex.toIntOrNull(16) ?: return BodyRead.Truncated(out.size())
            if (size == 0) {
                readLine(input, deadline) // завершающий CRLF/трейлеры: тело уже собрано целиком
                return BodyRead.Ok(out.toByteArray())
            }
            when (val chunk = readExact(input, size, deadline)) {
                is BodyRead.Ok -> out.write(chunk.bytes, 0, chunk.bytes.size)
                BodyRead.Timeout -> return BodyRead.Timeout
                is BodyRead.Truncated -> return BodyRead.Truncated(out.size() + chunk.bytesRead)
            }
            val crlf = readLine(input, deadline) ?: return BodyRead.Timeout
            // После данных чанка обязан идти ровно CRLF; любой другой текст — размер чанка не сошёлся.
            if (crlf.isNotEmpty()) return BodyRead.Truncated(out.size())
        }
    }

    /** Строка до `\n`; `null` — только истёк дедлайн, EOF возвращает то, что успело прийти. */
    private fun readLine(input: InputStream, deadline: Long): String? {
        val sb = StringBuilder()
        while (true) {
            if (remaining(deadline) <= 0) return null
            val b = input.read()
            if (b < 0) return sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 4096) return sb.toString()
        }
    }

    /**
     * Ровно [size] байт тела (из `Content-Length` или чанка). Короткий поток — [BodyRead.Truncated]:
     * D55-1 (отчёт 56), раньше возвращались частичные байты как успех.
     */
    private fun readExact(input: InputStream, size: Int, deadline: Long): BodyRead {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < size) {
            if (remaining(deadline) <= 0) return BodyRead.Timeout
            val want = minOf(buf.size, size - total)
            val read = input.read(buf, 0, want)
            if (read < 0) return BodyRead.Truncated(total)
            out.write(buf, 0, read)
            total += read
        }
        return BodyRead.Ok(out.toByteArray())
    }

    /** Тело без длины и без chunked: читается до EOF (EOF здесь и есть конец тела). */
    private fun readToEof(input: InputStream, deadline: Long): BodyRead {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            if (remaining(deadline) <= 0) return BodyRead.Timeout
            val read = input.read(buf, 0, buf.size)
            if (read < 0) return BodyRead.Ok(out.toByteArray())
            out.write(buf, 0, read)
        }
    }

    private fun readFully(input: DataInputStream, length: Int, deadline: Long): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            if (remaining(deadline) <= 0) return null
            val n = runCatching { input.read(buf, read, length - read) }.getOrElse { return null }
            if (n < 0) return null
            read += n
        }
        return buf
    }

    private fun remaining(deadline: Long): Long = deadline - System.currentTimeMillis()

    private fun ipv4Bytes(host: String): ByteArray? {
        val parts = host.split(".")
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for ((i, p) in parts.withIndex()) {
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            bytes[i] = v.toByte()
        }
        return bytes
    }

    private fun ipv6Bytes(host: String): ByteArray? {
        if (!host.contains(":")) return null
        return runCatching {
            val addr = java.net.InetAddress.getByName(host)
            if (addr is java.net.Inet6Address) addr.address else null
        }.getOrNull()
    }
}

/** Итог чтения тела HTTP-ответа: полное тело, обрезка (D55-1) или истёкший дедлайн. */
private sealed interface BodyRead {
    class Ok(val bytes: ByteArray) : BodyRead
    data class Truncated(val bytesRead: Int) : BodyRead
    object Timeout : BodyRead
}
