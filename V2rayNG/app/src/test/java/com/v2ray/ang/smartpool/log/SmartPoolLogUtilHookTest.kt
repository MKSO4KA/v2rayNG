package com.v2ray.ang.smartpool.log

import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.util.LogUtil
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

/**
 * T8-2/T8-10 (отчёт 58 §4, §7): хук `LogUtil.log` пишет в кольцо WARN/ERROR любого тега и INFO тега
 * `SmartPool`, но не DEBUG/VERBOSE и не INFO чужих тегов; прежний фильтр `LogUtil` (и fallback-вывод,
 * на котором стоят существующие тесты) не изменился.
 */
class SmartPoolLogUtilHookTest {

    @TempDir
    lateinit var dir: File

    @BeforeEach
    fun setUp() {
        SmartPoolLogRing.reset()
        assertTrue(
            SmartPoolLogRing.init(
                dir,
                segmentBytes = 64 * 1024L,
                segmentCount = 3,
                flushIntervalMs = 5L,
                pid = 5
            )
        )
    }

    @AfterEach
    fun tearDown() {
        SmartPoolLogRing.reset()
    }

    private fun ringText(): String {
        val out = ByteArrayOutputStream()
        SmartPoolLogRing.read(null, out)
        return out.toString("UTF-8")
    }

    private fun ringLines(): List<String> {
        val text = ringText()
        return if (text.isEmpty()) emptyList() else text.trimEnd('\n').split('\n')
    }

    private fun captureStdout(block: () -> Unit): String {
        val original = System.out
        val buffer = ByteArrayOutputStream()
        System.setOut(PrintStream(buffer, true, "UTF-8"))
        try {
            block()
        } finally {
            System.setOut(original)
        }
        return buffer.toString("UTF-8")
    }

    private fun captureStderr(block: () -> Unit): String {
        val original = System.err
        val buffer = ByteArrayOutputStream()
        System.setErr(PrintStream(buffer, true, "UTF-8"))
        try {
            block()
        } finally {
            System.setErr(original)
        }
        return buffer.toString("UTF-8")
    }

    @Test
    fun testHookRecordsWarnAndErrorOfAnyTagAndSmartPoolInfo() {
        captureStdout {
            captureStderr {
                LogUtil.w("SomeTag", "warn-message")
                LogUtil.e("SomeTag", "error-message", RuntimeException("boom"))
                LogUtil.i(SmartPoolConstants.TAG, "info-message")
            }
        }
        assertTrue(SmartPoolLogRing.flushAndWait())

        val lines = ringLines()
        assertEquals(3, lines.size, "ровно три принятые записи: $lines")
        assertTrue(lines[0].contains(" WARN SomeTag[5] warn-message"), lines[0])
        assertTrue(lines[1].contains(" ERROR SomeTag[5] error-message"), lines[1])
        assertTrue(lines[1].contains(" | exc=java.lang.RuntimeException: boom"), lines[1])
        assertTrue(lines[2].contains(" INFO SmartPool[5] info-message"), lines[2])
    }

    @Test
    fun testHookIgnoresInfoOfOtherTagsAndDebugAndVerbose() {
        captureStdout {
            captureStderr {
                LogUtil.i("OtherTag", "other-info")
                LogUtil.d(SmartPoolConstants.TAG, "smartpool-debug")
                LogUtil.d("OtherTag", "other-debug")
            }
        }
        // прямой вызов кольца с DEBUG/VERBOSE тоже не пишется
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_DEBUG, SmartPoolConstants.TAG, "direct-debug")
        SmartPoolLogRing.record(SmartPoolLogRing.LEVEL_VERBOSE, SmartPoolConstants.TAG, "direct-verbose")
        assertTrue(SmartPoolLogRing.flushAndWait())

        val text = ringText()
        assertTrue(text.isEmpty(), "DEBUG/VERBOSE и INFO чужих тегов в кольцо не попадают: $text")
    }

    @Test
    fun testLogUtilFilterAndFallbackOutputAreUnchanged() {
        // INFO чужого тега при уровне "warning" отсекается прежним isEnabled: ни кольца, ни вывода
        val silentOut = captureStdout { captureStderr { LogUtil.i("OtherTag", "must-be-filtered") } }
        assertTrue(silentOut.isEmpty(), "LogUtil.i чужого тега обязан молчать как раньше: $silentOut")

        // WARN проходит: в JVM-тестах android.util.Log бросает, поэтому работает прежний fallback
        val warnOut = captureStdout { captureStderr { LogUtil.w("T", "kept") } }
        assertTrue(warnOut.contains("W/T: kept"), "fallback-вывод LogUtil.w не изменился: $warnOut")

        val errorErr = captureStderr {
            captureStdout { LogUtil.e("T", "with-exc", IllegalStateException("bad")) }
        }
        assertTrue(errorErr.contains("E/T: with-exc"), "fallback-вывод LogUtil.e с исключением не изменился: $errorErr")
        assertTrue(errorErr.contains("IllegalStateException"), "стектрейс в stderr остался: $errorErr")
    }

    @Test
    fun testHookWithoutRingDoesNotChangeLogUtilBehaviour() {
        SmartPoolLogRing.reset()
        assertFalse(SmartPoolLogRing.isInitialized())
        val output = captureStdout {
            captureStderr {
                LogUtil.w("T", "no-ring-warn")
                LogUtil.e("T", "no-ring-error")
            }
        }
        assertTrue(output.contains("W/T: no-ring-warn"), output)
        assertTrue(output.contains("E/T: no-ring-error"), output)
        assertFalse(SmartPoolLogRing.flushAndWait())
        assertEquals(0, SmartPoolLogRing.stats().segments)
    }

    @Test
    fun testCritIsRecordedAsCritLevelAndFilteredByLevelCrit() {
        captureStdout {
            captureStderr {
                LogUtil.crit(SmartPoolConstants.TAG, "critical-message")
                LogUtil.crit("Other", "critical-with-exc", IllegalStateException("fatal"))
            }
        }
        assertTrue(SmartPoolLogRing.flushAndWait())

        val lines = ringLines()
        assertEquals(2, lines.size, lines.toString())
        assertTrue(lines[0].contains(" CRIT SmartPool[5] critical-message"), lines[0])
        assertTrue(lines[1].contains(" CRIT Other[5] critical-with-exc"), lines[1])
        assertTrue(lines[1].contains(" | exc=java.lang.IllegalStateException: fatal"), lines[1])

        val critOnly = ByteArrayOutputStream()
        SmartPoolLogRing.read(SmartPoolLogRing.parseLevelFilter("crit"), critOnly)
        assertEquals(2, critOnly.toString("UTF-8").trimEnd('\n').split('\n').size)
    }

    @Test
    fun testHookRedactsSecretsWrittenThroughLogUtil() {
        captureStdout {
            captureStderr {
                LogUtil.w("SmartPool", "sub fetch https://example.com/sub/abcdefghijklmnopqrstuvwxyz0123 failed")
            }
        }
        assertTrue(SmartPoolLogRing.flushAndWait())
        val lines = ringLines()
        assertEquals(1, lines.size, lines.toString())
        assertFalse(lines.single().contains("example.com"), lines.single())
        assertTrue(lines.single().contains("<url>"), lines.single())
    }
}
