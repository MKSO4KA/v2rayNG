package com.v2ray.ang.util

import android.util.Log
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.smartpool.log.SmartPoolLogRing
import java.util.Locale

object LogUtil {

    private const val DEFAULT_LEVEL = "warning"
    private const val CACHE_UNSET = Int.MIN_VALUE

    @Volatile
    private var cachedMinPriority: Int = CACHE_UNSET

    private fun parsePriority(level: String?): Int {
        return when ((level ?: DEFAULT_LEVEL).lowercase(Locale.US)) {
            "verbose" -> Log.VERBOSE
            "debug" -> Log.DEBUG
            "info" -> Log.INFO
            "warn", "warning" -> Log.WARN
            "error" -> Log.ERROR
            "none", "off" -> Int.MAX_VALUE
            else -> Log.WARN
        }
    }

    @Suppress("unused")
    fun refreshLogLevel() {
        cachedMinPriority = parsePriority(MmkvManager.decodeSettingsString(AppConfig.PREF_LOGLEVEL, DEFAULT_LEVEL))
    }

    private fun minPriority(): Int {
        val cached = cachedMinPriority
        if (cached != CACHE_UNSET) {
            return cached
        }

        return synchronized(this) {
            val current = cachedMinPriority
            if (current != CACHE_UNSET) {
                current
            } else {
                parsePriority(MmkvManager.decodeSettingsString(AppConfig.PREF_LOGLEVEL, DEFAULT_LEVEL)).also {
                    cachedMinPriority = it
                }
            }
        }
    }

    private fun isEnabled(priority: Int, tag: String = ""): Boolean {
        if (priority < Log.INFO && !BuildConfig.DEBUG) return false
        if (tag == "SmartPool") return priority >= Log.INFO
        return priority >= minPriority()
    }

    private fun log(priority: Int, tag: String, message: String, throwable: Throwable? = null) {
        if (!isEnabled(priority, tag)) return

        // T8-2 (отчёт 59): tee в файловое кольцо `GET /log` — WARN+ любого тега и INFO тега SmartPool.
        // Кольцо только кладёт запись в очередь (не блокирует, не бросает) и само через LogUtil не логирует.
        if (SmartPoolLogRing.accepts(priority, tag)) {
            runCatching { SmartPoolLogRing.record(priority, tag, message, throwable) }
        }

        val logged = runCatching {
            when {
                throwable == null -> Log.println(priority, tag, message)
                priority >= Log.ASSERT -> Log.wtf(tag, message, throwable)
                priority >= Log.ERROR -> Log.e(tag, message, throwable)
                priority == Log.WARN -> Log.w(tag, message, throwable)
                priority == Log.INFO -> Log.i(tag, message, throwable)
                priority == Log.DEBUG -> Log.d(tag, message, throwable)
                else -> Log.v(tag, message, throwable)
            }
        }.isSuccess

        if (!logged) {
            val lvl = when (priority) {
                Log.ASSERT -> "A"
                Log.ERROR -> "E"
                Log.WARN -> "W"
                Log.INFO -> "I"
                Log.DEBUG -> "D"
                else -> "V"
            }
            if (throwable != null) {
                System.err.println("$lvl/$tag: $message")
                throwable.printStackTrace(System.err)
            } else {
                println("$lvl/$tag: $message")
            }
        }
    }

    fun d(tag: String = AppConfig.TAG, message: String) = log(Log.DEBUG, tag, message)
    fun i(tag: String = AppConfig.TAG, message: String) = log(Log.INFO, tag, message)
    fun w(tag: String = AppConfig.TAG, message: String) = log(Log.WARN, tag, message)
    fun e(tag: String = AppConfig.TAG, message: String) = log(Log.ERROR, tag, message)

    /** T8-8: критическое событие (`Log.ASSERT` → уровень `CRIT` в кольце `GET /log`). */
    fun crit(tag: String = AppConfig.TAG, message: String) = log(Log.ASSERT, tag, message)

    fun d(tag: String = AppConfig.TAG, message: String, throwable: Throwable) = log(Log.DEBUG, tag, message, throwable)
    fun i(tag: String = AppConfig.TAG, message: String, throwable: Throwable) = log(Log.INFO, tag, message, throwable)
    fun w(tag: String = AppConfig.TAG, message: String, throwable: Throwable) = log(Log.WARN, tag, message, throwable)
    fun e(tag: String = AppConfig.TAG, message: String, throwable: Throwable) = log(Log.ERROR, tag, message, throwable)
    fun crit(tag: String = AppConfig.TAG, message: String, throwable: Throwable) = log(Log.ASSERT, tag, message, throwable)
}
