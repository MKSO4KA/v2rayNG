package com.v2ray.ang.handler

import android.text.TextUtils
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.SubscriptionUpdateResult
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.smartpool.gist.GistAutoRuleProvider
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import okhttp3.Headers
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object AngSubscriptionUpdater {
    fun updateConfigViaSubAll(): SubscriptionUpdateResult {
        return try {
            MmkvManager.decodeSubscriptions().fold(SubscriptionUpdateResult()) { acc, sub -> acc + updateConfigViaSub(sub) }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to update config via all subscriptions", e)
            SubscriptionUpdateResult()
        }
    }

    fun updateConfigViaSub(
        it: SubscriptionCache,
        callerIntervalMs: Long = 0L,
        force: Boolean = false
    ): SubscriptionUpdateResult {
        if (!it.subscription.enabled || TextUtils.isEmpty(it.guid) || TextUtils.isEmpty(it.subscription.remarks) || TextUtils.isEmpty(it.subscription.url)) {
            return SubscriptionUpdateResult(skipCount = 1)
        }
        if (!com.v2ray.ang.smartpool.SubscriptionUpdateCoordinator.canUpdate(it.guid, callerIntervalMs, force, it.subscription.lastUpdated)) {
            return SubscriptionUpdateResult(skipCount = 1)
        }
        val url = HttpUtil.toIdnUrl(it.subscription.url)
        if (!Utils.isValidUrl(url) || (!it.subscription.allowInsecureUrl && !Utils.isValidSubUrl(url))) {
            return SubscriptionUpdateResult(failureCount = 1)
        }
        // T6-6: единый цикл обновления для ВСЕХ триггеров (ручное меню/экран подписок, сервис,
        // WorkManager, автообновление пула, импорт по схеме): ЧС нод живёт только внутри цикла.
        return runWithCycle(it.guid, it.subscription.remarks) { cycle ->
            LogUtil.i(com.v2ray.ang.smartpool.SmartPoolConstants.TAG, "📥 [Подписка] Запрос обновления: '${it.subscription.remarks}' (URL: $url)")
            // b8d13bf5: данные аккаунта из заголовков ответа панели (трафик/срок/ссылки). Пока только
            // копятся в SubscriptionItem.usageInfo — экран подписки читает их в партии C.
            var usageInfo: SubscriptionUsageInfo? = null
            // Уровни «через ноду» и эфемерный пул заголовков не несут, поэтому пустой разбор
            // обнуляет данные только тогда, когда заголовки реально пришли (панель их сняла).
            var usageInfoHeadersSeen = false
            val captureUsageInfo: (Headers) -> Unit = { headers ->
                usageInfoHeadersSeen = true
                usageInfo = SubscriptionInfoParser.parse(
                    userInfo = headers["Subscription-Userinfo"],
                    profileTitle = headers["Profile-Title"],
                    supportUrl = headers["Support-Url"],
                    webPageUrl = headers["Profile-Web-Page-Url"],
                )
                usageInfo?.let { info ->
                    LogUtil.i(
                        AppConfig.TAG,
                        "📊 [Подписка] Данные аккаунта '${it.subscription.remarks}': " +
                            "used=${info.used} total=${info.total} expire=${info.expire} " +
                            "title=${info.title != null} links=${info.supportUrl != null || info.webPageUrl != null}"
                    )
                }
            }
            var configText = runCatching {
                com.v2ray.ang.smartpool.SmartSubFetcher.fetchRawContentWithCascade(
                    url,
                    profile = it.subscription.toMimicryProfile(),
                    subId = it.guid,
                    cycle = cycle,
                    onResponseHeaders = captureUsageInfo
                )
            }.getOrDefault("")

            if (configText.isEmpty()) {
                val req = UrlContentRequest(
                    url = url,
                    userAgent = it.subscription.userAgent,
                    requestHeaders = it.subscription.requestHeaders,
                    timeout = 15000,
                    httpPort = SettingsManager.getHttpPort(),
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword()
                )
                configText = runCatching {
                    HttpUtil.getUrlContentWithUserAgent(req, captureUsageInfo)
                }.getOrDefault("")
            }
            if (configText.isEmpty()) {
                LogUtil.w(
                    com.v2ray.ang.smartpool.SmartPoolConstants.TAG,
                    "❌ [Подписка] Не удалось получить контент для '${it.subscription.remarks}' " +
                        "(цикл #${cycle.id}, попыток=${cycle.nodeAttempts} из ${cycle.nodeCandidates}, " +
                        "нод в ЧС=${cycle.blacklistSize()}, причина=${cycle.lastFailure ?: "нет"})"
                )
                return SubscriptionUpdateResult(failureCount = 1)
            }

            val count = parseConfigViaSub(configText, it.guid, false)
            LogUtil.i(com.v2ray.ang.smartpool.SmartPoolConstants.TAG, "📋 [Подписка] Распарсено $count узлов для группы '${it.subscription.remarks}'")
            captureRoutingPacks(configText, it.guid, it.subscription.remarks)
            return if (count > 0) {
                val serverGuids = MmkvManager.decodeServerList(it.guid)
                val parsedNodes = serverGuids.mapNotNull { guid -> MmkvManager.decodeServerConfig(guid) }
                val newHash = parsedNodes.map { node -> com.v2ray.ang.smartpool.SmartNodeHasher.computeNodeHash(node) }
                    .sorted().joinToString(",").let { joined -> com.v2ray.ang.smartpool.SmartPoolSubAutoUpdater.computeHash(joined) }
                val oldHashKey = "sub_nodes_hash_${it.guid}"
                val oldHash = MmkvManager.decodeSettingsString(oldHashKey)
                if (oldHash != null && oldHash == newHash) {
                    LogUtil.i(com.v2ray.ang.smartpool.SmartPoolConstants.TAG, "🔍 [Сверка хэша] Хэши всех ${parsedNodes.size} нод подписки '${it.subscription.remarks}' идентичны (${newHash.take(10)}...). Структурных изменений нет.")
                } else {
                    LogUtil.i(com.v2ray.ang.smartpool.SmartPoolConstants.TAG, "⚡ [Сверка хэша] Обнаружены изменения в составе нод '${it.subscription.remarks}'! Старый хэш: ${oldHash?.take(10) ?: "none"}, Новый: ${newHash.take(10)}...")
                    MmkvManager.encodeSettings(oldHashKey, newHash)
                }
                LogUtil.i(
                    com.v2ray.ang.smartpool.SmartPoolConstants.TAG,
                    "✅ [SubUpdate] Подписка '${it.subscription.remarks}' получена через ${cycle.lastVia ?: "direct"} " +
                        "с попытки ${cycle.attempts}; ЧС цикла #${cycle.id} (${cycle.blacklistSize()} нод) сброшена"
                )
                com.v2ray.ang.smartpool.SmartPoolManager.onProxiesUpdated(it.guid)
                if (MmkvManager.decodeSettingsBool(AppConfig.PREF_GIST_AUTO_SYNC_ENABLED, true)) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        com.v2ray.ang.smartpool.gist.GistSyncManager.syncAllFromGist()
                    }
                }
                it.subscription.lastUpdated = System.currentTimeMillis()
                // Перезаписывается на каждом успешном обновлении с заголовками: если панель
                // перестала их слать, инфо-бокс исчезает (как у апстрима b8d13bf5).
                if (usageInfoHeadersSeen) it.subscription.usageInfo = usageInfo
                com.v2ray.ang.smartpool.SubscriptionUpdateCoordinator.markUpdated(it.guid)
                MmkvManager.encodeSubscription(it.guid, it.subscription)
                ensureAutoGroupPools(it.guid, it.subscription)
                SubscriptionUpdateResult(configCount = count, successCount = 1)
            } else {
                // T6-7: 404/403-тело или 200 без единой ноды — это неуспех обновления.
                LogUtil.w(
                    com.v2ray.ang.smartpool.SmartPoolConstants.TAG,
                    "❌ [SubUpdate] Подписка '${it.subscription.remarks}': обновление не получено, " +
                        "попыток=${cycle.nodeAttempts} из ${cycle.nodeCandidates}, нод в ЧС=${cycle.blacklistSize()}, " +
                        "последняя причина=${cycle.lastFailure ?: "payload без узлов"}"
                )
                SubscriptionUpdateResult(failureCount = 1)
            }
        }
    }

    /**
     * T6-6: единый вход цикла обновления подписки для ВСЕХ триггеров (ручное меню и экран
     * подписок, сервис обновления, WorkManager, автообновление пула, импорт по URL-схеме).
     * Цикл регистрируется на время работы [block] и удаляется в `finally` при любом исходе —
     * ЧС нод не переезжает в следующий цикл и не пишется в MMKV.
     */
    inline fun <T> runWithCycle(guid: String, remarks: String, block: (com.v2ray.ang.smartpool.SubUpdateCycle) -> T): T {
        val cycle = com.v2ray.ang.smartpool.SubUpdateCycleRegistry.start(guid)
        LogUtil.i(
            com.v2ray.ang.smartpool.SmartPoolConstants.TAG,
            "🔄 [SubUpdate] Цикл #${cycle.id} подписка '$remarks': старт (tier=direct)"
        )
        try {
            return block(cycle)
        } finally {
            com.v2ray.ang.smartpool.SubUpdateCycleRegistry.finish(guid, cycle)
        }
    }

    /**
     * Keeps the `routing` of a JSON subscription that carries balancers: the upstream routing is
     * harvested into [com.v2ray.ang.smartpool.BalancerRoutingPack]s and stored per subscription, so
     * the owner can pick it in the pool editor. A URI subscription, a payload without routing or a
     * broken JSON gives no packs and writes nothing; a failure here never fails the update.
     */
    private fun captureRoutingPacks(configText: String, subId: String, subRemarks: String) {
        runCatching {
            val packs = com.v2ray.ang.smartpool.BalancerRoutingExtractor
                .extractFromPayload(configText, subId, subRemarks)
            if (packs.isEmpty()) return@runCatching
            com.v2ray.ang.smartpool.BalancerRoutingPackStore
                .saveForSubscription(subId, subRemarks, packs)
            val ruleCount = packs.sumOf { it.ruleCount() }
            LogUtil.i(
                com.v2ray.ang.smartpool.SmartPoolConstants.TAG,
                "📦 [RoutingPack] Подписка '$subRemarks': паков ${packs.size} (правил $ruleCount)"
            )
        }.onFailure {
            LogUtil.w(com.v2ray.ang.smartpool.SmartPoolConstants.TAG, "📦 [RoutingPack] Паки подписки '$subRemarks' не извлечены", it)
        }
    }

    fun parseConfigViaSub(server: String?, subid: String, append: Boolean): Int {
        var count = AngConfigBatchImporter.parseBatchConfig(Utils.decode(server), subid, append)
        if (count <= 0) count = AngConfigBatchImporter.parseBatchConfig(server, subid, append)
        if (count <= 0) {
            val smartNodes = com.v2ray.ang.smartpool.SmartSubFetcher.parseNodesFromPayload(server.orEmpty())
            if (smartNodes.isNotEmpty()) {
                val parsedProfiles = smartNodes.map { node ->
                    node.subscriptionId = subid
                    node.description = AngConfigManager.generateDescription(node)
                    AngConfigBatchImporter.ParsedProfile(node)
                }
                AngConfigBatchImporter.commitProfiles(parsedProfiles, subid, append)
                count = smartNodes.size
            }
        }
        // D1: строку телеметрии этого payload уже написал вызов parseNodesFromPayload выше —
        // parseCustomConfigServer зовёт его повторно, поэтому без второй такой же строки.
        if (count <= 0) count = AngConfigBatchImporter.parseCustomConfigServer(server, subid, append, logTelemetry = false)
        return count
    }

    fun parseBatchSubscription(servers: String?): Int {
        if (servers == null) return 0
        var count = 0
        servers.lines().distinct().forEach { if (Utils.isValidSubUrl(it)) count += importUrlAsSubscription(it) }
        return count
    }

    fun importUrlAsSubscription(url: String): Int {
        if (MmkvManager.decodeSubscriptions().any { it.subscription.url == url }) return 0
        val uri = URI(Utils.fixIllegalUrl(url))
        val subItem = SubscriptionItem(remarks = uri.fragment ?: "import sub", url = url)
        MmkvManager.encodeSubscription("", subItem)
        return 1
    }

    /**
     * Materialises the auto-group rules of a subscription into Smart Pool profiles after its nodes
     * were refreshed: local rules plus the rules of its Gist, mapped by
     * [GistAutoRuleProvider.ensureSmartPoolRulesFor]. Subscriptions without rules and without a
     * rules Gist never reach the provider, so the update path of everybody else is unchanged.
     *
     * The call is a plain function call on the caller's IO dispatcher (no coroutine is started),
     * and a failure is logged instead of failing the update.
     */
    private fun ensureAutoGroupPools(subId: String, subscription: SubscriptionItem) {
        if (subscription.autoGroupRules.isEmpty() && subscription.autoGroupGistUrl.isNullOrBlank()) return
        runCatching { GistAutoRuleProvider.ensureSmartPoolRulesFor(subId) }
            .onFailure { LogUtil.w(AppConfig.TAG, "Auto-group rules of a subscription were not materialised", it) }
    }

    fun removeInvalidServer(subId: String) {
        val invalid = MmkvManager.decodeServerList(subId).filter { guid ->
            val config = MmkvManager.decodeServerConfig(guid)
            config?.configType != com.v2ray.ang.enums.EConfigType.SMART_POOL &&
                MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis?.let { d -> d < 0L } == true
        }
        MmkvManager.removeServers(invalid, subId)
    }

    fun sortByTestResultsForSub(subId: String) {
        val list = MmkvManager.decodeServerList(subId)
        if (list.isEmpty()) return
        val sorted = list.map { it to (MmkvManager.decodeServerAffiliationInfo(it)?.testDelayMillis ?: 0L).let { d -> if (d <= 0L) Long.MAX_VALUE else d } }
            .sortedBy { it.second }.map { it.first }.toMutableList()
        MmkvManager.encodeServerList(sorted, subId)
    }
}