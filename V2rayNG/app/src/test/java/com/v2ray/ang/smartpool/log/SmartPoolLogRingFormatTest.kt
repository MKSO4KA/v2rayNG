package com.v2ray.ang.smartpool.log

import com.v2ray.ang.smartpool.SmartPoolConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T8-10 (отчёт 58 §7): чистая часть кольца — формат строки, уровни, обрезка, разбор `?level=`.
 */
class SmartPoolLogRingFormatTest {

    @Test
    fun testLevelOfMapsAndroidPrioritiesToWords() {
        assertEquals("VERBOSE", SmartPoolLogRing.levelOf(2))
        assertEquals("DEBUG", SmartPoolLogRing.levelOf(3))
        assertEquals("INFO", SmartPoolLogRing.levelOf(4))
        assertEquals("WARN", SmartPoolLogRing.levelOf(5))
        assertEquals("ERROR", SmartPoolLogRing.levelOf(6))
        assertEquals("CRIT", SmartPoolLogRing.levelOf(7))
        assertEquals("CRIT", SmartPoolLogRing.levelOf(99))
        assertEquals("VERBOSE", SmartPoolLogRing.levelOf(0))
    }

    @Test
    fun testParseLevelFilterAcceptsFourWordsAndIgnoresGarbage() {
        assertEquals(SmartPoolLogRing.LEVEL_WARN, SmartPoolLogRing.parseLevelFilter("warn"))
        assertEquals(SmartPoolLogRing.LEVEL_WARN, SmartPoolLogRing.parseLevelFilter(" WARNING "))
        assertEquals(SmartPoolLogRing.LEVEL_ERROR, SmartPoolLogRing.parseLevelFilter("error"))
        assertEquals(SmartPoolLogRing.LEVEL_CRIT, SmartPoolLogRing.parseLevelFilter("crit"))
        assertEquals(SmartPoolLogRing.LEVEL_CRIT, SmartPoolLogRing.parseLevelFilter("Critical"))
        // info/all/пусто/мусор — без фильтра (ручной curl не должен спотыкаться об опечатку)
        assertNull(SmartPoolLogRing.parseLevelFilter("info"))
        assertNull(SmartPoolLogRing.parseLevelFilter("all"))
        assertNull(SmartPoolLogRing.parseLevelFilter(""))
        assertNull(SmartPoolLogRing.parseLevelFilter(null))
        assertNull(SmartPoolLogRing.parseLevelFilter("нет-такого"))
    }

    @Test
    fun testFormatLineHasFixedWidthUtcTimestampLevelTagAndPid() {
        val line = SmartPoolLogRing.formatLine(
            1_700_000_000_123L,
            SmartPoolLogRing.LEVEL_WARN,
            SmartPoolConstants.TAG,
            42,
            "hello"
        )
        assertEquals("2023-11-14T22:13:20.123Z WARN SmartPool[42] hello", line)
        // таймстамп фиксированной ширины: 24 символа, дальше пробел и слово уровня
        assertEquals(24, line.indexOf(' '))
        assertEquals("2023-11-14T22:13:20.123Z", line.substring(0, 24))
        assertEquals("WARN", line.substring(25, line.indexOf(' ', 25)))
        assertEquals("1970-01-01T00:00:00.000Z INFO T[1] m",
            SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_INFO, "T", 1, "m"))
    }

    @Test
    fun testFormatLineEscapesCarriageReturnsAndNewLinesIntoOneLine() {
        val line = SmartPoolLogRing.formatLine(
            1_700_000_000_000L,
            SmartPoolLogRing.LEVEL_ERROR,
            "SmartPool",
            7,
            "first\nsecond\r\nthird\rfourth"
        )
        assertFalse(line.contains('\n'), "строка лога обязана быть однострочной")
        assertFalse(line.contains('\r'), "строка лога обязана быть однострочной")
        assertTrue(line.endsWith("first␤second␤third␤fourth"), "CR/LF должны стать ␤: $line")
    }

    @Test
    fun testFormatLineSanitizesTagSpaces() {
        val line = SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_WARN, "My Tag [x]", 9, "m")
        assertTrue(line.contains(" My_Tag__x_[9] "), "пробелы и скобки тега заменяются: $line")
    }

    @Test
    fun testFormatLineTruncatesLongMessageWithSuffix() {
        val message = "x".repeat(SmartPoolLogRing.MAX_MESSAGE_CHARS + 500)
        val line = SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_WARN, "T", 1, message)
        val body = line.substringAfter("T[1] ")
        assertTrue(body.startsWith("x".repeat(SmartPoolLogRing.MAX_MESSAGE_CHARS)))
        assertTrue(body.endsWith("…(+500)"), "суффикс обрезки: ${body.takeLast(16)}")
        assertEquals(SmartPoolLogRing.MAX_MESSAGE_CHARS + "…(+500)".length, body.length)

        val exact = "y".repeat(SmartPoolLogRing.MAX_MESSAGE_CHARS)
        val exactLine = SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_WARN, "T", 1, exact)
        assertEquals(exact, exactLine.substringAfter("T[1] "), "ровно MAX_MESSAGE_CHARS не обрезается")
    }

    @Test
    fun testFormatLineAppendsExceptionTailWithoutStackTrace() {
        val line = SmartPoolLogRing.formatLine(
            0L,
            SmartPoolLogRing.LEVEL_ERROR,
            "SmartPool",
            12,
            "boom",
            "java.net.SocketException: closed"
        )
        assertTrue(line.endsWith(" | exc=java.net.SocketException: closed"), line)
        assertFalse(line.contains("Exception\n"), "стектрейс не пишем")

        val withoutExc = SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_WARN, "T", 1, "m", null)
        assertFalse(withoutExc.contains("| exc="), withoutExc)
        val blankExc = SmartPoolLogRing.formatLine(0L, SmartPoolLogRing.LEVEL_WARN, "T", 1, "m", "   ")
        assertFalse(blankExc.contains("| exc="), blankExc)
    }

    @Test
    fun testFormatLineRedactsSecretsInMessageAndException() {
        val line = SmartPoolLogRing.formatLine(
            0L,
            SmartPoolLogRing.LEVEL_WARN,
            "T",
            1,
            "fetch https://example.com/sub/token?x=1 failed",
            "java.io.IOException: token=abc123"
        )
        assertFalse(line.contains("example.com"), line)
        assertFalse(line.contains("abc123"), line)
        assertTrue(line.contains("<url>"), line)
        assertTrue(line.contains("token=<redacted>"), line)
    }

    @Test
    fun testAcceptsOnlyWarnAndAbovePlusSmartPoolInfo() {
        assertTrue(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_WARN, "Other"))
        assertTrue(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_ERROR, "Other"))
        assertTrue(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_CRIT, "Other"))
        assertTrue(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_INFO, SmartPoolConstants.TAG))
        assertFalse(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_INFO, "Other"))
        assertFalse(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_DEBUG, "Other"))
        assertFalse(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_DEBUG, SmartPoolConstants.TAG))
        assertFalse(SmartPoolLogRing.accepts(SmartPoolLogRing.LEVEL_VERBOSE, SmartPoolConstants.TAG))
    }

    @Test
    fun testSegmentNamesAreStable() {
        assertEquals("smartpool-log-0.log", SmartPoolLogRing.segmentName(0))
        assertEquals("smartpool-log-4.log", SmartPoolLogRing.segmentName(4))
        assertEquals("logs/smartpool", SmartPoolLogRing.DIR_NAME)
    }
}
