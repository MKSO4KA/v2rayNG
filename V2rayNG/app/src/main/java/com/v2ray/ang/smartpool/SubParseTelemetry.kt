package com.v2ray.ang.smartpool

import com.v2ray.ang.util.LogUtil

/**
 * T4-6 / D1 (отчёт 37): счётчики разбора подписки — одна строка лога
 * `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` на обновление подписки.
 *
 * Считаются только числа и имена схем: адреса, UUID, пути и заголовки в лог не попадают.
 * Хелпер чистый (без сети и без MMKV), поэтому им пользуются и штатный путь
 * ([com.v2ray.ang.handler.AngConfigBatchImporter.parseBatchConfig]), и фолбэк
 * ([SmartSubFetcher.parseNodesFromPayload]) — формат строки у них один.
 */
object SubParseTelemetry {

    /** Схемы, которые умеет разбирать парсер подписки: префикс → каноническое имя для `schemes=`. */
    private val SCHEME_PREFIXES = listOf(
        "vless://" to "vless",
        "vmess://" to "vmess",
        "trojan://" to "trojan",
        "ss://" to "ss",
        "hysteria2://" to "hysteria2",
        "hy2://" to "hysteria2",
        "wireguard://" to "wireguard",
        "socks://" to "socks",
        "socks4://" to "socks",
        "socks5://" to "socks"
    )

    /** Счётчики разбора подписки. */
    data class Counters(
        val lines: Int = 0,
        val uri: Int = 0,
        val parsed: Int = 0,
        val schemes: Map<String, Int> = emptyMap()
    ) {
        /** Сколько URI-строк не разобралось (никогда не отрицательное). */
        val failed: Int get() = (uri - parsed).coerceAtLeast(0)

        /** Готовая строка телеметрии (тег — [SmartPoolConstants.TAG]). */
        val line: String
            get() = "📋 [Sub] lines=$lines uri=$uri parsed=$parsed failed=$failed schemes=" +
                schemes.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    /** Каноническое имя схемы для URI-строки подписки; `null` — не URI, комментарий или чужая схема. */
    fun schemeOf(line: String?): String? {
        val t = line?.trim().orEmpty()
        if (t.isEmpty() || t.startsWith("#")) return null
        val lower = t.lowercase(java.util.Locale.ROOT)
        return SCHEME_PREFIXES.firstOrNull { lower.startsWith(it.first) }?.second
    }

    /** Форматирует счётчики в строку `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…`. */
    fun format(counters: Counters): String = counters.line

    /** Пишет строку телеметрии под тегом `SmartPool` (для него INFO включён всегда, см. LogUtil). */
    fun log(counters: Counters) {
        LogUtil.i(SmartPoolConstants.TAG, counters.line)
    }

    /**
     * Мутабельный сборщик: непустые строки, URI-строки поддерживаемых схем и разобранные
     * профили по схемам. Порядок схем в логе — порядок первого появления.
     */
    class Builder {
        private var lines = 0
        private var uri = 0
        private val schemes = linkedMapOf<String, Int>()

        /**
         * Учитывает очередную строку и возвращает её схему, если это URI поддерживаемой схемы.
         * [forcedScheme] — для строк, которые разбирает отдельный формат (например `v2rayn://`).
         */
        fun acceptLine(raw: String?, forcedScheme: String? = null): String? {
            val t = raw?.trim().orEmpty()
            if (t.isEmpty()) return null
            lines++
            val scheme = forcedScheme ?: schemeOf(t) ?: return null
            uri++
            return scheme
        }

        /** Учитывает успешно разобранный профиль (схема — каноническое имя из [schemeOf]). */
        fun acceptParsed(scheme: String) {
            schemes[scheme] = (schemes[scheme] ?: 0) + 1
        }

        /** Учитывает сразу [count] разобранных профилей одной схемы. */
        fun acceptParsed(scheme: String, count: Int) {
            if (count > 0) schemes[scheme] = (schemes[scheme] ?: 0) + count
        }

        fun build(): Counters = Counters(
            lines = lines,
            uri = uri,
            parsed = schemes.values.sum(),
            schemes = schemes.toMap()
        )
    }
}
