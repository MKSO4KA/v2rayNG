package com.v2ray.ang.smartpool.log

import com.v2ray.ang.smartpool.SmartPoolConstants
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * T8 (отчёт 58 §3, §4): файловое кольцо текстового лога для `GET /log` на порту 29998.
 *
 * Кольцо из [segmentCount] сегментов по [segmentBytes] байт в одном каталоге приложения
 * (`filesDir/logs/smartpool`): `smartpool-log-0.log` — активный (самый свежий), `…-1.log` … `…-4.log` —
 * старше; на диске не более 5 × 6 МБ = 30 МБ. В памяти — только очередь записей и буферы.
 *
 * Особенности:
 * - пишут **все процессы** (хук в `LogUtil.log`), читает `:daemon` при `GET /log`;
 * - запись идёт из фонового демон-потока батчами (200 мс / 16 КБ), `O_APPEND` открыть→записать→закрыть
 *   на батч, без `fsync`; вызов [record] не блокирует и не бросает исключений;
 * - ротация — только под `FileLock` на `.rotate.lock`; не взяли блокировку — батч пишется в активный
 *   сегмент как есть, ротация повторится на следующем батче;
 * - кольцо **никогда** не логирует через `LogUtil` (иначе рекурсия) и ничего не печатает в stdout/stderr:
 *   ошибки I/O только считаются в [stats] (`ioErrors`);
 * - строки проходят [redact] (5 правил) и [formatLine]; полезная нагрузка — только то, что и так идёт в
 *   logcat через `LogUtil`;
 * - файл — чистый JVM (без `android.*`), поэтому кольцо тестируется на `@TempDir` с уменьшенными лимитами.
 */
object SmartPoolLogRing {

    /** Длина сообщения в строке лога; хвост длиннее обрезается с суффиксом `…(+N)`. */
    const val MAX_MESSAGE_CHARS = 2000

    /** Длина текста исключения (` | exc=…`) в строке лога. */
    const val MAX_EXC_CHARS = 500

    /** 6 МБ на сегмент; 5 сегментов → потолок 30 МБ на каталог. */
    const val DEFAULT_SEGMENT_BYTES = 6L * 1024L * 1024L
    const val DEFAULT_SEGMENT_COUNT = 5

    /** Максимальная задержка сброса батча при тишине. */
    const val DEFAULT_FLUSH_INTERVAL_MS = 200L

    /** Верхняя граница `?tail=N`: больше не отдаём даже при явном запросе. */
    const val MAX_TAIL_LINES = 10_000

    const val DIR_NAME = "logs/smartpool"
    const val FILE_PREFIX = "smartpool-log-"
    const val FILE_SUFFIX = ".log"

    /** Числа совпадают с `android.util.Log` (файл не тянет `android.*`). */
    const val LEVEL_VERBOSE = 2
    const val LEVEL_DEBUG = 3
    const val LEVEL_INFO = 4
    const val LEVEL_WARN = 5
    const val LEVEL_ERROR = 6
    const val LEVEL_CRIT = 7

    private const val QUEUE_CAPACITY = 1024
    private const val MAX_BATCH_CHARS = 16 * 1024
    private const val COPY_BUFFER_BYTES = 64 * 1024
    private const val SCAN_BLOCK_BYTES = 8 * 1024
    private const val DROPPED_REPORT_INTERVAL_MS = 5_000L
    private const val LOCK_FILE_NAME = ".rotate.lock"
    private const val LINE_SEPARATOR_MARK = "␤"

    private val RE_USERINFO = Regex("(://)[^/\\s:@]+:[^/\\s@]*@")
    private val RE_KEY_VALUE = Regex("(?i)\\b(token|key|password|passwd|secret|uuid|auth|authorization)=([^\\s&;,\"']+)")
    private val RE_BEARER = Regex("(?i)bearer\\s+\\S+")
    private val RE_LONG_PATH = Regex("/([A-Za-z0-9+/=]{24,})")
    private val RE_URL = Regex("https?://\\S+")

    private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
    }

    private class Raw(
        val tsMs: Long,
        val priority: Int,
        val tag: String,
        val message: String,
        val exc: String?,
        val flushLatch: CountDownLatch? = null
    )

    private class State(
        val dir: File,
        val segmentBytes: Long,
        val segmentCount: Int,
        val flushIntervalMs: Long,
        val pid: Int
    ) {
        val queue = ArrayBlockingQueue<Raw>(QUEUE_CAPACITY)
        val droppedTotal = AtomicLong(0)
        val droppedPending = AtomicLong(0)
        val ioErrors = AtomicLong(0)

        @Volatile
        var running = true

        @Volatile
        var lastDroppedReportAt = 0L

        @Volatile
        var thread: Thread? = null
    }

    /** Снимок состояния кольца: число сегментов, суммарный размер, счётчики потерь и ошибок I/O. */
    data class Stats(val segments: Int, val bytes: Long, val dropped: Long, val ioErrors: Long)

    @Volatile
    private var state: State? = null

    fun isInitialized(): Boolean = state != null

    fun defaultDir(filesDir: File): File = File(filesDir, DIR_NAME)

    /**
     * Поднимает кольцо в каталоге [dir] (создаёт его при необходимости). Идемпотентно: повторный вызов
     * ничего не меняет. Возвращает `false`, если каталог не создан (например, на его месте файл) или
     * параметры некорректны — тогда [record] остаётся no-op.
     */
    @Synchronized
    fun init(
        dir: File,
        segmentBytes: Long = DEFAULT_SEGMENT_BYTES,
        segmentCount: Int = DEFAULT_SEGMENT_COUNT,
        flushIntervalMs: Long = DEFAULT_FLUSH_INTERVAL_MS,
        pid: Int = 0
    ): Boolean {
        if (state != null) return true
        val st = try {
            if (segmentBytes <= 0L || segmentCount < 1) return false
            if (!dir.isDirectory && !dir.mkdirs()) return false
            State(dir, segmentBytes, segmentCount, flushIntervalMs.coerceAtLeast(1L), pid)
        } catch (_: Throwable) {
            return false
        }
        val thread = Thread({ writerLoop(st) }, "SmartPoolLogRing")
        thread.isDaemon = true
        st.thread = thread
        state = st
        thread.start()
        return true
    }

    /** Останавливает кольцо и снимает инициализацию (для тестов; в приложении не вызывается). */
    @Synchronized
    fun reset() {
        val st = state ?: return
        state = null
        st.running = false
        runCatching { st.thread?.interrupt() }
        runCatching { st.thread?.join(500L) }
        st.queue.clear()
    }

    /** Кольцо принимает `priority >= WARN` для всех тегов и `INFO` тега `SmartPool` (Q2/Q4 отчёта 58). */
    fun accepts(priority: Int, tag: String): Boolean =
        priority >= LEVEL_WARN || (tag == SmartPoolConstants.TAG && priority >= LEVEL_INFO)

    /**
     * Горячий путь `LogUtil`: только положить запись в очередь. Не блокирует, не бросает исключений,
     * не форматирует и не трогает диск (формат, скраббер и запись — в фоновом потоке).
     */
    fun record(priority: Int, tag: String, message: String, throwable: Throwable? = null) {
        val st = state ?: return
        if (!accepts(priority, tag)) return
        try {
            val exc = throwable?.let {
                val m = it.message
                if (m.isNullOrEmpty()) it.javaClass.name else it.javaClass.name + ": " + m
            }
            val raw = Raw(System.currentTimeMillis(), priority, tag, message, exc)
            if (!st.queue.offer(raw)) {
                st.droppedTotal.incrementAndGet()
                st.droppedPending.incrementAndGet()
            }
        } catch (_: Throwable) {
            // хук в LogUtil обязан быть безопасным при любом сбое
        }
    }

    /** Ждёт, пока фоновый поток запишет всё, что уже в очереди (для тестов). */
    fun flushAndWait(timeoutMs: Long = 2000L): Boolean {
        val st = state ?: return false
        val latch = CountDownLatch(1)
        val marker = Raw(0L, LEVEL_VERBOSE, "", "", null, latch)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!st.queue.offer(marker)) {
            if (System.currentTimeMillis() >= deadline) return false
            try {
                Thread.sleep(5L)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
    }

    // ---------------------------------------------------------------- формат и скраббер

    /** `2026-12-28T18:35:54.123Z WARN SmartPool[4123] message | exc=FQCN: msg` */
    fun formatLine(
        tsMs: Long,
        priority: Int,
        tag: String,
        pid: Int,
        message: String,
        exc: String? = null
    ): String {
        val sb = StringBuilder(96 + message.length)
        sb.append(timeFormat.get().format(Date(tsMs)))
        sb.append(' ').append(levelOf(priority))
        sb.append(' ').append(sanitizeTag(tag))
        sb.append('[').append(pid).append("] ")
        appendTruncated(sb, singleLine(redact(message)), MAX_MESSAGE_CHARS)
        if (!exc.isNullOrBlank()) {
            sb.append(" | exc=")
            appendTruncated(sb, singleLine(redact(exc)), MAX_EXC_CHARS)
        }
        return sb.toString()
    }

    fun levelOf(priority: Int): String = when {
        priority >= LEVEL_CRIT -> "CRIT"
        priority == LEVEL_ERROR -> "ERROR"
        priority == LEVEL_WARN -> "WARN"
        priority == LEVEL_INFO -> "INFO"
        priority == LEVEL_DEBUG -> "DEBUG"
        else -> "VERBOSE"
    }

    /**
     * `?level=`: минимальный приоритет, который показываем, или `null` — без фильтра.
     * `info`/`all`/пусто/мусор дают `null` (ручной `curl` не должен спотыкаться на опечатке).
     */
    fun parseLevelFilter(raw: String?): Int? =
        when ((raw ?: "").trim().lowercase(Locale.US)) {
            "warn", "warning" -> LEVEL_WARN
            "error", "err" -> LEVEL_ERROR
            "crit", "critical", "assert" -> LEVEL_CRIT
            else -> null
        }

    /** Дешёвый скраббер секретов (Q8 отчёта 58): 5 правил, порядок фиксирован. */
    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        out = RE_USERINFO.replace(out, "$1<redacted>@")
        out = RE_KEY_VALUE.replace(out, "$1=<redacted>")
        out = RE_BEARER.replace(out, "Bearer <redacted>")
        out = RE_LONG_PATH.replace(out, "/<redacted>")
        out = RE_URL.replace(out, "<url>")
        return out
    }

    private fun sanitizeTag(tag: String): String {
        if (tag.isEmpty()) return "_"
        val sb = StringBuilder(tag.length)
        for (ch in tag) {
            when {
                ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' -> sb.append('_')
                ch == '[' || ch == ']' -> sb.append('_')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun singleLine(text: String): String {
        if (text.indexOf('\n') < 0 && text.indexOf('\r') < 0) return text
        return text.replace("\r\n", LINE_SEPARATOR_MARK)
            .replace("\n", LINE_SEPARATOR_MARK)
            .replace("\r", LINE_SEPARATOR_MARK)
    }

    private fun appendTruncated(sb: StringBuilder, text: String, limit: Int) {
        if (text.length <= limit) {
            sb.append(text)
        } else {
            sb.append(text, 0, limit).append("…(+").append(text.length - limit).append(')')
        }
    }

    private fun priorityOfLevelWord(word: String): Int = when (word) {
        "CRIT" -> LEVEL_CRIT
        "ERROR" -> LEVEL_ERROR
        "WARN" -> LEVEL_WARN
        "INFO" -> LEVEL_INFO
        "DEBUG" -> LEVEL_DEBUG
        "VERBOSE" -> LEVEL_VERBOSE
        else -> -1
    }

    // ---------------------------------------------------------------- запись (фоновый поток)

    private fun writerLoop(st: State) {
        val batch = StringBuilder(MAX_BATCH_CHARS + 256)
        while (st.running) {
            val first = try {
                st.queue.poll(st.flushIntervalMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue

            var entry: Raw? = first
            while (entry != null) {
                val latch = entry.flushLatch
                if (latch != null) {
                    writeBatch(st, batch)
                    // строку о потерях пишем до countDown: тест/вызывающий видит её сразу после flushAndWait
                    reportDropped(st)
                    latch.countDown()
                } else {
                    batch.append(
                        formatLine(entry.tsMs, entry.priority, entry.tag, st.pid, entry.message, entry.exc)
                    ).append('\n')
                    if (batch.length >= MAX_BATCH_CHARS) {
                        writeBatch(st, batch)
                    }
                }
                entry = if (batch.length < MAX_BATCH_CHARS) st.queue.poll() else null
            }
            writeBatch(st, batch)
            reportDropped(st)
        }
        writeBatch(st, batch)
    }

    private fun reportDropped(st: State) {
        if (st.droppedPending.get() <= 0L) return
        val now = System.currentTimeMillis()
        if (now - st.lastDroppedReportAt < DROPPED_REPORT_INTERVAL_MS) return
        val lost = st.droppedPending.getAndSet(0L)
        if (lost <= 0L) return
        st.lastDroppedReportAt = now
        val line = formatLine(now, LEVEL_WARN, SmartPoolConstants.TAG, st.pid, "LogRing dropped=$lost")
        writeBytes(st, (line + "\n").toByteArray(Charsets.UTF_8))
    }

    private fun writeBatch(st: State, batch: StringBuilder) {
        if (batch.isEmpty()) return
        val text = batch.toString()
        batch.setLength(0)
        writeBytes(st, text.toByteArray(Charsets.UTF_8))
    }

    /**
     * Пишет батч строк в активный сегмент, разбивая его по границам строк так, чтобы сегмент не
     * перерастал `segmentBytes` (исключение — одна строка длиннее сегмента: пишем целиком, чтобы её не
     * потерять). При заполнении активного — ротация под [FileLock]; не взяли блокировку (ротирует другой
     * процесс) — дописываем как есть, ротация повторится на следующем батче.
     */
    private fun writeBytes(st: State, data: ByteArray) {
        if (data.isEmpty()) return
        try {
            if (!st.dir.isDirectory && !st.dir.mkdirs()) {
                st.ioErrors.incrementAndGet()
                return
            }
            val active = segmentFile(st.dir, 0)
            var offset = 0
            while (offset < data.size) {
                var activeLen = if (active.isFile) active.length() else 0L
                if (activeLen > 0L && activeLen >= st.segmentBytes) {
                    val rotated = rotate(st)
                    activeLen = if (active.isFile) active.length() else 0L
                    if (!rotated && activeLen >= st.segmentBytes) {
                        append(active, data, offset, data.size - offset)
                        return
                    }
                }
                var end = data.size
                val room = st.segmentBytes - activeLen
                if (end - offset > room) {
                    var cut = -1
                    val limit = offset + maxOf(1L, room).toInt().coerceAtMost(end - offset)
                    for (i in limit - 1 downTo offset) {
                        if (data[i].toInt() == '\n'.code) {
                            cut = i + 1
                            break
                        }
                    }
                    if (cut > offset) {
                        end = cut
                    } else if (activeLen == 0L) {
                        // одна строка длиннее сегмента — пишем её целиком
                        var newline = -1
                        for (i in offset until data.size) {
                            if (data[i].toInt() == '\n'.code) {
                                newline = i + 1
                                break
                            }
                        }
                        end = if (newline > offset) newline else data.size
                    } else {
                        // в остатке сегмента нет целой строки — ротируем и пробуем в новый
                        val rotated = rotate(st)
                        if (!rotated) {
                            append(active, data, offset, data.size - offset)
                            return
                        }
                        continue
                    }
                }
                append(active, data, offset, end - offset)
                offset = end
            }
        } catch (_: Throwable) {
            st.ioErrors.incrementAndGet()
        }
    }

    private fun append(active: File, data: ByteArray, offset: Int, length: Int) {
        FileOutputStream(active, true).use { it.write(data, offset, length) }
    }

    /**
     * Ротация: `count-1` удаляется, `count-2 → count-1` … `0 → 1`, активный создаётся заново.
     * Возвращает `true`, если активный сегмент свободен (пуст или отсутствует) и в него можно писать.
     */
    private fun rotate(st: State): Boolean {
        val active = segmentFile(st.dir, 0)
        if (st.segmentCount <= 1) {
            if (!active.isFile) return true
            return runCatching { active.delete() }.getOrDefault(false)
        }
        return try {
            RandomAccessFile(File(st.dir, LOCK_FILE_NAME), "rw").use { raf ->
                val lock = try {
                    raf.channel.tryLock()
                } catch (_: Throwable) {
                    null
                }
                if (lock == null) {
                    false
                } else {
                    try {
                        if ((if (active.isFile) active.length() else 0L) <= 0L) {
                            true // уже ротировал другой процесс
                        } else {
                            File(st.dir, segmentName(st.segmentCount - 1)).delete()
                            for (i in st.segmentCount - 1 downTo 1) {
                                val src = segmentFile(st.dir, i - 1)
                                if (!src.isFile) continue
                                val dst = segmentFile(st.dir, i)
                                if (dst.exists()) dst.delete()
                                src.renameTo(dst)
                            }
                            !active.isFile
                        }
                    } finally {
                        runCatching { lock.release() }
                    }
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun segmentName(index: Int): String = "$FILE_PREFIX$index$FILE_SUFFIX"

    private fun segmentFile(dir: File, index: Int): File = File(dir, segmentName(index))

    // ---------------------------------------------------------------- чтение

    fun stats(): Stats {
        val st = state ?: return Stats(0, 0L, 0L, 0L)
        return try {
            var count = 0
            var bytes = 0L
            for (i in 0 until st.segmentCount) {
                val f = segmentFile(st.dir, i)
                if (f.isFile) {
                    count++
                    bytes += f.length()
                }
            }
            Stats(count, bytes, st.droppedTotal.get(), st.ioErrors.get())
        } catch (_: Throwable) {
            Stats(0, 0L, st.droppedTotal.get(), st.ioErrors.get())
        }
    }

    /** Сегменты от самого старого к активному (oldest → newest). */
    private fun orderedSegments(st: State): List<File> {
        val list = ArrayList<File>(st.segmentCount)
        for (i in st.segmentCount - 1 downTo 0) {
            val f = segmentFile(st.dir, i)
            if (f.isFile) list.add(f)
        }
        return list
    }

    /** Длина тела ответа для `Content-Length`: весь лог или хвост из [tailLines] строк (без чтения тела). */
    fun contentLength(tailLines: Int? = null): Long {
        val st = state ?: return 0L
        return try {
            val segs = orderedSegments(st)
            val total = segs.sumOf { it.length() }
            if (tailLines == null || tailLines <= 0) return total
            val start = tailStart(segs, tailLines) ?: return total
            var bytes = 0L
            for (i in start.first until segs.size) bytes += segs[i].length()
            (bytes - start.second).coerceAtLeast(0L)
        } catch (_: Throwable) {
            0L
        }
    }

    /** Отдаёт кольцо целиком (oldest → newest), с фильтром по минимальному приоритету [level]. */
    fun read(level: Int?, out: OutputStream): Long {
        val st = state ?: return 0L
        return try {
            val segs = orderedSegments(st)
            if (segs.isEmpty()) return 0L
            streamSegments(segs, 0, 0L, level, out)
        } catch (_: Throwable) {
            -1L
        }
    }

    /** Отдаёт последние [lines] строк (oldest → newest), с фильтром по уровню [level]. */
    fun readTail(lines: Int, level: Int?, out: OutputStream): Long {
        val st = state ?: return 0L
        return try {
            val segs = orderedSegments(st)
            if (segs.isEmpty()) return 0L
            val start = tailStart(segs, lines) ?: return 0L
            streamSegments(segs, start.first, start.second, level, out)
        } catch (_: Throwable) {
            -1L
        }
    }

    /**
     * Ищет начало последних [lines] строк, просматривая сегменты с конца блоками по 8 КБ (в память не
     * тянет ни один сегмент целиком). Возвращает `(индекс сегмента в orderedSegments, смещение)`.
     */
    private fun tailStart(segs: List<File>, lines: Int): Pair<Int, Long>? {
        if (segs.isEmpty()) return null
        val need = lines.coerceAtMost(MAX_TAIL_LINES).coerceAtLeast(1)
        var counted = 0
        var skipTrailing = true
        for (si in segs.size - 1 downTo 0) {
            val f = segs[si]
            RandomAccessFile(f, "r").use { raf ->
                var pos = raf.length() - 1
                if (pos < 0) return@use
                if (skipTrailing) {
                    raf.seek(pos)
                    if (raf.read() == '\n'.code) pos--
                    skipTrailing = false
                }
                val buf = ByteArray(SCAN_BLOCK_BYTES)
                while (pos >= 0) {
                    val blockStart = maxOf(0L, pos - SCAN_BLOCK_BYTES + 1)
                    val len = (pos - blockStart + 1).toInt()
                    raf.seek(blockStart)
                    raf.readFully(buf, 0, len)
                    for (j in len - 1 downTo 0) {
                        if (buf[j].toInt() == '\n'.code) {
                            counted++
                            if (counted >= need) return Pair(si, blockStart + j + 1)
                        }
                    }
                    pos = blockStart - 1
                }
            }
        }
        return Pair(0, 0L)
    }

    private fun streamSegments(
        segs: List<File>,
        fromIndex: Int,
        fromOffset: Long,
        level: Int?,
        out: OutputStream
    ): Long {
        if (level == null) {
            val buf = ByteArray(COPY_BUFFER_BYTES)
            var written = 0L
            for (i in fromIndex until segs.size) {
                FileInputStream(segs[i]).use { input ->
                    skipFully(input, if (i == fromIndex) fromOffset else 0L)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                    }
                }
            }
            out.flush()
            return written
        }

        var written = 0L
        val buf = ByteArray(COPY_BUFFER_BYTES)
        val line = ByteArrayOutputStream(512)
        for (i in fromIndex until segs.size) {
            FileInputStream(segs[i]).use { raw ->
                skipFully(raw, if (i == fromIndex) fromOffset else 0L)
                BufferedInputStream(raw, COPY_BUFFER_BYTES).use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        for (k in 0 until n) {
                            val b = buf[k].toInt()
                            when (b) {
                                '\n'.code -> {
                                    written += emitLine(line, level, out)
                                    line.reset()
                                }
                                '\r'.code -> Unit
                                else -> if (line.size() < MAX_MESSAGE_CHARS + 256) line.write(b)
                            }
                        }
                    }
                }
                written += emitLine(line, level, out)
                line.reset()
            }
        }
        out.flush()
        return written
    }

    private fun skipFully(input: FileInputStream, count: Long) {
        var left = count
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped <= 0) break
            left -= skipped
        }
    }

    private fun emitLine(line: ByteArrayOutputStream, minLevel: Int, out: OutputStream): Long {
        if (line.size() <= 0) return 0L
        val bytes = line.toByteArray()
        val priority = levelPriorityOfLine(bytes)
        if (priority < 0 || priority < minLevel) return 0L
        out.write(bytes)
        out.write('\n'.code)
        return (bytes.size + 1).toLong()
    }

    /** Уровень из строки формата [formatLine]: слово после 24-символьного таймстампа. `-1` — не наш формат. */
    private fun levelPriorityOfLine(bytes: ByteArray): Int {
        if (bytes.size < 28) return -1
        if (bytes[24].toInt() != ' '.code) return -1
        var end = 25
        while (end < bytes.size && bytes[end].toInt() != ' '.code) end++
        if (end <= 25) return -1
        return priorityOfLevelWord(String(bytes, 25, end - 25, Charsets.US_ASCII))
    }
}
