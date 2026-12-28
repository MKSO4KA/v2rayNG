package com.v2ray.ang.smartpool

import com.v2ray.ang.util.LogUtil

/**
 * T6-4: перебор нод активного пула для получения подписки. Каждая попытка идёт в порт ноды
 * 30001+ напрямую (SOCKS5 с внутренней авторизацией → TLS → HTTP/1.1), без диспетчера 10808 —
 * балансировщик не штрафуется и лидер не меняется.
 *
 * Неудачная нода уходит в ЧС ТЕКУЩЕГО цикла (`cycle.markFailed`), успех помечает цикл
 * (`cycle.markSucceeded`) и возвращает тело ответа. Все зависимости внедряются, поэтому
 * перебор полностью проверяется на JVM без ядра и сети.
 */
object SubUpdateViaNodes {

    fun fetch(
        url: String,
        profile: MimicryProfile,
        cycle: SubUpdateCycle,
        candidates: List<SubUpdateNode>,
        auth: Pair<String, String>?,
        timeoutMs: Long = SubUpdateLimits.ATTEMPT_TIMEOUT_MS,
        getter: (url: String, profile: MimicryProfile, port: Int, auth: Pair<String, String>?, timeoutMs: Long) -> SubHttpResponse =
            { u, p, port, a, t -> SubNodeHttpFetcher.get(u, p, socksPort = port, auth = a, timeoutMs = t) },
        isUsablePayload: (String) -> Boolean = { SmartSubFetcher.isUsableSubscriptionPayload(it) },
        log: (String) -> Unit = { LogUtil.i(SmartPoolConstants.TAG, it) },
        warn: (String) -> Unit = { LogUtil.w(SmartPoolConstants.TAG, it) },
        now: () -> Long = { System.currentTimeMillis() },
        deadlineAtMs: Long = cycle.deadlineAtMs
    ): SubFetchAttempt {
        if (candidates.isEmpty()) return SubFetchAttempt(error = "no_pool")
        cycle.nodeCandidates = candidates.size

        for (node in candidates) {
            if (cycle.nodeAttempts >= SubUpdateLimits.MAX_NODE_ATTEMPTS) {
                warn("⏹️ [SubUpdate] Лимит попыток ${SubUpdateLimits.MAX_NODE_ATTEMPTS} исчерпан, перебор остановлен")
                break
            }
            if (cycle.isBlacklisted(node.key)) continue
            val remaining = deadlineAtMs - now()
            if (remaining <= 0) {
                warn("⏱️ [SubUpdate] Дедлайн цикла #${cycle.id} исчерпан на порту ${node.localPort}")
                break
            }

            cycle.recordAttempt()
            cycle.recordNodeAttempt()
            val attemptTimeout = minOf(timeoutMs, remaining)
            val resp = runCatching { getter(url, profile, node.localPort, auth, attemptTimeout) }.getOrElse {
                SubHttpResponse(null, null, SubNodeHttpFetcher.ERR_IO)
            }

            if (resp.isSuccess && !resp.body.isNullOrBlank() && isUsablePayload(resp.body)) {
                val nodes = SmartSubFetcher.parseNodesFromPayload(resp.body, logTelemetry = false).size
                cycle.markSucceeded(VIA_POOL, node.remarks, node.localPort)
                log("📥 [SubUpdate] Нода '${node.remarks}' (порт ${node.localPort}): тело ${bodyLabel(resp)}")
                log("✅ [SubUpdate] Получено через ноду '${node.remarks}' (порт ${node.localPort}): статус ${resp.status}, узлов $nodes")
                return SubFetchAttempt(
                    status = resp.status,
                    body = resp.body,
                    error = null,
                    via = VIA_POOL,
                    viaRemarks = node.remarks,
                    viaPort = node.localPort,
                    nodes = nodes
                )
            }

            val reason = when {
                resp.status == null -> resp.error ?: SubNodeHttpFetcher.ERR_IO
                resp.status !in 200..299 -> "status=${resp.status}"
                // 2xx, но тело неполное/битое: ошибка мини-клиента важнее «пустого тела» (D55-1).
                resp.error != null -> resp.error
                resp.body.isNullOrBlank() -> SubNodeHttpFetcher.ERR_EMPTY
                else -> "nodes=0"
            }
            if (resp.error == SubNodeHttpFetcher.ERR_TRUNCATED) {
                warn(
                    "✂️ [SubUpdate] Обрезано тело через ноду '${node.remarks}' (порт ${node.localPort}): " +
                        "${truncatedLabel(resp)} → в ЧС"
                )
            }
            cycle.markFailed(node.key, reason)
            warn("🚫 [SubUpdate] Нода '${node.remarks}' (порт ${node.localPort}) в ЧС цикла: $reason")
        }
        return SubFetchAttempt(error = "pool_exhausted")
    }

    /** Тело ответа для лога: байты против Content-Length, без URL/токенов/адресов (D55-1). */
    private fun bodyLabel(resp: SubHttpResponse): String = when {
        resp.contentLength != null -> "${resp.bytes} из ${resp.contentLength} байт (status ${resp.status})"
        resp.chunked -> "${resp.bytes} байт (chunked, status ${resp.status})"
        else -> "${resp.bytes} байт (до EOF, status ${resp.status})"
    }

    /** Сколько успело прийти при обрезке: для Content-Length — «X из Y», иначе — «X байт». */
    private fun truncatedLabel(resp: SubHttpResponse): String = when {
        resp.contentLength != null -> "${resp.bytes} из ${resp.contentLength} байт"
        resp.chunked -> "${resp.bytes} байт (chunked оборван)"
        else -> "${resp.bytes} байт (до EOF)"
    }

    const val VIA_POOL = "pool"
}
