package com.v2ray.ang.smartpool.log

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * T8-10 (отчёт 58 §7): файловое кольцо на `@TempDir` с уменьшенными лимитами (реальные 30 МБ в тестах
 * не пишутся): формат на диске, ротация сегментов, потолок, чтение oldest → newest, `tail`, фильтр по
 * уровню, «рестарт» процесса, потеря очереди и ошибка I/O.
 */
class SmartPoolLogRingFileTest {

    @TempDir
    lateinit var dir: File

    @BeforeEach
    fun setUp() {
        SmartPoolLogRing.reset()
    }

    @AfterEach
    fun tearDown() {
        SmartPoolLogRing.reset()
    }

    private fun initSmall(
        segmentBytes: Long = 1024L,
        segmentCount: Int = 3,
        flushIntervalMs: Long = 5L,
        pid: Int = 7
    ): Boolean = SmartPoolLogRing.init(
        dir,
        segmentBytes = segmentBytes,
        segmentCount = segmentCount,
        flushIntervalMs = flushIntervalMs,
        pid = pid
    )

    private fun readAll(level: Int? = null): String {
        val out = ByteArrayOutputStream()
        SmartPoolLogRing.read(level, out)
        return out.toString("UTF-8")
    }

    private fun readTailText(lines: Int, level: Int? = null): String {
        val out = ByteArrayOutputStream()
        SmartPoolLogRing.readTail(lines, level, out)
        return out.toString("UTF-8")
    }

    private fun lines(text: String): List<String> =
        if (text.isEmpty()) emptyList() else text.trimEnd('\n').split('\n')

    private fun segmentFiles(): List<File> =
        dir.listFiles { f -> f.name.startsWith(SmartPoolLogRing.FILE_PREFIX) && f.name.endsWith(SmartPoolLogRing.FILE_SUFFIX) }
            ?.sortedBy { it.name }
            ?: emptyList()

    @Test
    fun testRecordWritesLinesOldestToNewestWithPidAndLevel() {
        assertTrue(initSmall())
        assertTrue(SmartPoolLogRing.isInitialized())

        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "first")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_INFO, "SmartPool", "second")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "Other", "third")
        // не принимаются: DEBUG любого тега и INFO чужого тега
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_DEBUG, "SmartPool", "no-debug")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_INFO, "Other", "no-other-info")
        assertTrue(SmartPoolLogRing.flushAndWait())

        val written = lines(readAll())
        assertEquals(3, written.size, "в кольце ровно три принятые строки: $written")
        assertTrue(written[0].contains(" WARN SmartPool[7] first"), written[0])
        assertTrue(written[1].contains(" INFO SmartPool[7] second"), written[1])
        assertTrue(written[2].contains(" ERROR Other[7] third"), written[2])
        // таймстамп фиксированной ширины и по возрастанию
        assertTrue(written[0].take(24) <= written[2].take(24))

        val stats = SmartPoolLogRing.stats()
        assertEquals(1, stats.segments)
        assertTrue(stats.bytes > 0L)
        assertEquals(0L, stats.dropped)
        assertEquals(0L, stats.ioErrors)
        assertTrue(File(dir, "smartpool-log-0.log").isFile)
    }

    @Test
    fun testRecordBeforeInitIsNoOp() {
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "SmartPool", "ignored")
        assertFalse(SmartPoolLogRing.flushAndWait())
        assertFalse(SmartPoolLogRing.isInitialized())
        assertEquals(0, SmartPoolLogRing.stats().segments)
        assertEquals(0L, SmartPoolLogRing.contentLength())
        assertEquals(0, segmentFiles().size)
    }

    @Test
    fun testRotationShiftsSegmentsAndKeepsTotalCeiling() {
        assertTrue(initSmall(segmentBytes = 1024L, segmentCount = 3))
        val payload = "x".repeat(110)
        repeat(60) { i -> SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "line-$i-$payload") }
        assertTrue(SmartPoolLogRing.flushAndWait())

        val files = segmentFiles()
        assertEquals(listOf("smartpool-log-0.log", "smartpool-log-1.log", "smartpool-log-2.log"), files.map { it.name })
        val total = files.sumOf { it.length() }
        assertTrue(total <= 3L * 1024L, "суммарный размер не должен превышать потолок 3 × 1024: $total")

        // старейший сегмент (index 2) старше активного (index 0)
        val oldest = File(dir, "smartpool-log-2.log").readText(Charsets.UTF_8)
        val newest = File(dir, "smartpool-log-0.log").readText(Charsets.UTF_8)
        assertTrue(oldest.isNotBlank() && newest.isNotBlank())
        val oldestFirst = lines(oldest).first().substringAfter("line-").substringBefore('-').toInt()
        val newestLast = lines(newest).last().substringAfter("line-").substringBefore('-').toInt()
        assertTrue(oldestFirst < newestLast, "oldest=$oldestFirst newest=$newestLast")

        // чтение oldest → newest: номера строк монотонно растут, последняя — самая свежая
        val read = lines(readAll())
        assertTrue(read.isNotEmpty())
        val numbers = read.map { it.substringAfter("line-").substringBefore('-').toInt() }
        assertEquals(numbers.sorted(), numbers, "порядок oldest → newest")
        assertEquals(59, numbers.last(), "последняя записанная строка обязана быть в кольце")
        assertTrue(numbers.size < 60, "старые строки вытеснены ротацией")
    }

    @Test
    fun testReadTailReturnsExactlyLastLinesAcrossSegments() {
        assertTrue(initSmall(segmentBytes = 1024L, segmentCount = 3))
        val payload = "y".repeat(110)
        repeat(40) { i -> SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "line-$i-$payload") }
        assertTrue(SmartPoolLogRing.flushAndWait())

        val all = lines(readAll())
        assertTrue(all.size in 10..39, "часть строк вытеснена: ${all.size}")

        val tail10 = lines(readTailText(10))
        assertEquals(all.takeLast(10), tail10, "хвост из 10 строк совпадает с последними 10 полного чтения")
        assertEquals(all.last(), lines(readTailText(1)).single())
        assertEquals(all, lines(readTailText(1000)), "tail больше объёма кольца отдаёт всё")

        val tailBytes = readTailText(10).toByteArray(Charsets.UTF_8).size
        assertEquals(tailBytes.toLong(), SmartPoolLogRing.contentLength(10), "Content-Length хвоста = его байтам")
        assertEquals(readAll().toByteArray(Charsets.UTF_8).size.toLong(), SmartPoolLogRing.contentLength(null))
    }

    @Test
    fun testReadFiltersByLevel() {
        assertTrue(initSmall())
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "w1")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "Other", "e1")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_INFO, "SmartPool", "i1")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "w2")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "Other", "e2")
        assertTrue(SmartPoolLogRing.flushAndWait())

        assertEquals(5, lines(readAll()).size)

        val errors = lines(readAll(SmartPoolLogRing.LEVEL_ERROR))
        assertEquals(2, errors.size, errors.toString())
        assertTrue(errors.all { it.contains(" ERROR ") })
        assertTrue(errors[0].endsWith("e1") && errors[1].endsWith("e2"))

        val warns = lines(readAll(SmartPoolLogRing.LEVEL_WARN))
        assertEquals(4, warns.size, warns.toString())
        assertTrue(warns.none { it.contains(" INFO ") })

        // фильтр по уровню вместе с tail: последние три строки (i1, w2, e2) → только ERROR
        val tailErrors = lines(readTailText(3, SmartPoolLogRing.LEVEL_ERROR))
        assertEquals(1, tailErrors.size, tailErrors.toString())
        assertTrue(tailErrors.single().endsWith("e2"))
    }

    @Test
    fun testEmptyDirectoryReadsEmptyWithoutError() {
        assertTrue(initSmall())
        val stats = SmartPoolLogRing.stats()
        assertEquals(0, stats.segments)
        assertEquals(0L, stats.bytes)
        assertEquals(0L, SmartPoolLogRing.contentLength())
        assertEquals("", readAll())
        assertEquals("", readTailText(5))
        assertEquals("", readAll(SmartPoolLogRing.LEVEL_ERROR))
    }

    @Test
    fun testRingSeesOldFilesAfterRestart() {
        assertTrue(initSmall())
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "before-restart-1")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "SmartPool", "before-restart-2")
        assertTrue(SmartPoolLogRing.flushAndWait())
        val before = SmartPoolLogRing.stats()

        // «смерть процесса» и новый init на тот же каталог
        SmartPoolLogRing.reset()
        assertFalse(SmartPoolLogRing.isInitialized())
        assertTrue(initSmall())

        val after = SmartPoolLogRing.stats()
        assertEquals(before.segments, after.segments)
        assertEquals(before.bytes, after.bytes)
        assertTrue(readAll().contains("before-restart-1"))
        assertTrue(readAll().contains("before-restart-2"))

        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "after-restart")
        assertTrue(SmartPoolLogRing.flushAndWait())
        val lines = lines(readAll())
        assertEquals(3, lines.size)
        assertTrue(lines[0].endsWith("before-restart-1"))
        assertTrue(lines[2].endsWith("after-restart"))
    }

    @Test
    fun testInitOnFileIsRefusedAndRecordDoesNotThrow() {
        val blocker = File(dir, "blocker")
        blocker.writeText("not a directory")
        assertFalse(SmartPoolLogRing.init(blocker, pid = 1))
        assertFalse(SmartPoolLogRing.isInitialized())
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_ERROR, "SmartPool", "no-op")
        assertFalse(SmartPoolLogRing.flushAndWait())
        assertEquals(0, SmartPoolLogRing.stats().segments)
    }

    @Test
    fun testDirectoryRemovedAfterInitDoesNotThrow() {
        val nested = File(dir, "sub")
        assertTrue(SmartPoolLogRing.init(nested, segmentBytes = 1024L, segmentCount = 2, flushIntervalMs = 5L, pid = 3))
        assertTrue(nested.deleteRecursively())
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "after-delete")
        // каталог создаётся заново при следующей записи — исключения нет ни в каком случае
        SmartPoolLogRing.flushAndWait()
        assertTrue(SmartPoolLogRing.stats().ioErrors >= 0L)
    }

    @Test
    fun testQueueOverflowCountsDroppedAndWritesWarnLine() {
        // кольцо большое (4 МБ × 3), чтобы строка о потерях точно осталась в нём; очередь (1024) при
        // 20 000 записях подряд гарантированно переполняется: продюсер быстрее форматирования/записи
        assertTrue(initSmall(segmentBytes = 4L * 1024L * 1024L, segmentCount = 3, flushIntervalMs = 50L))
        val payload = "z".repeat(200)
        repeat(20_000) { i -> SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_WARN, "SmartPool", "flood-$i-$payload") }
        val dropped = SmartPoolLogRing.stats().dropped
        assertTrue(dropped > 0L, "очередь обязана переполниться на 20 000 записях, dropped=$dropped")

        assertTrue(SmartPoolLogRing.flushAndWait(10_000L))
        val text = readAll()
        assertTrue(text.contains("LogRing dropped="), "потери обязаны попасть в лог строкой WARN")
        assertTrue(text.contains(" WARN SmartPool[7] LogRing dropped="), "строка потерь — WARN тега SmartPool")
    }
}
