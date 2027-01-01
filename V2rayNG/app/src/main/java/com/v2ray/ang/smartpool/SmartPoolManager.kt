package com.v2ray.ang.smartpool

import android.content.Context
import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID
import com.v2ray.ang.core.CoreConfigInboundBuilder
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.MutableStateFlow
import com.v2ray.ang.smartpool.SmartPoolStatusServer
import java.util.UUID

object SmartPoolManager {
    private var dispatcher: SmartPoolDispatcher? = null
    private var balancer: SmartPoolBalancer? = null
    var prober: SmartPoolProber? = null

    private var autoUpdater: SmartPoolSubAutoUpdater? = null
    var recruiter: SmartPoolRecruiter? = null
    /**
     * T15-2 (отчёт 95): мягкая пересборка конфига работающего ядра после смены состава пула.
     * Ставится `CoreServiceManager` при старте ядра (в процессе, где живёт ядро) и снимается при
     * остановке ядра; в остальных процессах и в JVM-тестах null — перезагрузка не выполняется.
     */
    var coreConfigReloader: (() -> Boolean)? = null
    /**
     * T15-D1 (отчёт 97): канал «обновление подписки → процесс службы». Пул и ядро живут в
     * `:daemon`, поэтому в UI-процессе `balancer == null` и обновить пул на месте нельзя: запрос
     * пересылается службе broadcast-сообщением. В JVM-тестах колбэк подменяется.
     */
    var poolUpdateRelay: ((List<ProfileItem>) -> Unit)? = { _ ->
        MessageHelper.sendMsg2Service(AngApplication.application, AppConfig.MSG_SMART_POOL_PROXIES_UPDATED, "")
    }
    private var radar: SmartRadarCapture? = null
    var activeProfile: ProfileItem? = null
    @Volatile var currentLeaderRemarks: String? = null
    private val poolSessionToken: String = UUID.randomUUID().toString()
    private var statusServer: SmartPoolStatusServer? = null
    private var snapshotHeartbeat: SubUpdateHeartbeat? = null

    val radarCountState = MutableStateFlow(0)
    val radarRunningState = MutableStateFlow(false)

    fun isSmartPoolConfig(profile: ProfileItem?): Boolean = profile?.configType == EConfigType.SMART_POOL

    fun getPoolAuthCredentials(): Pair<String, String> {
        return Pair(SmartPoolConstants.INTERNAL_POOL_USER, poolSessionToken)
    }

    fun ensureSmartPoolGroup() {
        if (!MmkvManager.isInitialized) return
        val current = MmkvManager.decodeSubscription(SmartPoolConstants.SMART_POOL_GROUP_ID)
        if (current == null) {
            val subItem = SubscriptionItem(
                remarks = SmartPoolConstants.SMART_POOL_REMARKS,
                url = "",
                autoUpdate = false
            )
            MmkvManager.encodeSubscription(SmartPoolConstants.SMART_POOL_GROUP_ID, subItem)
        }
        reconcileSmartPoolProfiles()
    }

    fun reconcileSmartPoolProfiles() {
        if (!MmkvManager.isInitialized) return
        val allGuids = MmkvManager.decodeAllServerList().distinct()
        val smartPoolGuids = mutableListOf<String>()
        val seenRemarks = mutableMapOf<String, String>()

        for (guid in allGuids) {
            val config = MmkvManager.decodeServerConfig(guid) ?: continue
            if (config.configType == EConfigType.SMART_POOL) {
                val existingGuidForRemarks = seenRemarks[config.remarks]
                if (existingGuidForRemarks != null && existingGuidForRemarks != guid) {
                    MmkvManager.removeServer(guid)
                    continue
                }
                seenRemarks[config.remarks] = guid
                if (config.subscriptionId != SmartPoolConstants.SMART_POOL_GROUP_ID) {
                    config.subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
                    MmkvManager.encodeServerConfig(guid, config)
                }
                smartPoolGuids.add(guid)
            }
        }

        val defaultList = MmkvManager.decodeServerList(DEFAULT_SUBSCRIPTION_ID)
        if (defaultList.removeAll(smartPoolGuids.toSet())) {
            MmkvManager.encodeServerList(defaultList, DEFAULT_SUBSCRIPTION_ID)
        }

        MmkvManager.decodeSubscriptions().forEach { sub ->
            if (sub.guid != SmartPoolConstants.SMART_POOL_GROUP_ID) {
                val subList = MmkvManager.decodeServerList(sub.guid)
                if (subList.removeAll(smartPoolGuids.toSet())) {
                    MmkvManager.encodeServerList(subList, sub.guid)
                }
            }
        }

        val currentPoolList = MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)
        val merged = (smartPoolGuids + currentPoolList).distinct().toMutableList()
        MmkvManager.encodeServerList(merged, SmartPoolConstants.SMART_POOL_GROUP_ID)
    }

    fun getAllServerGuids(): List<String> {
        val result = mutableListOf<String>()
        result.addAll(MmkvManager.decodeServerList(""))
        MmkvManager.decodeSubscriptions().forEach { sub ->
            if (sub.guid != SmartPoolConstants.SMART_POOL_GROUP_ID) {
                result.addAll(MmkvManager.decodeServerList(sub.guid))
            }
        }
        return result.distinct()
    }

    /**
     * A pool profile always lives in the SmartPool group, so [SmartPoolConstants.SMART_POOL_GROUP_ID]
     * is never a real subscription id: treating it as a target scope makes `decodeServerList` read
     * the pool group itself (only SMART_POOL profiles, all rejected by the matcher) and the pool
     * comes out empty. Blank values mean "all groups" as well. Everything else is passed through.
     */
    fun normalizeTargetSubId(raw: String?): String? =
        raw?.takeIf { it.isNotBlank() && it != SmartPoolConstants.SMART_POOL_GROUP_ID }

    fun getValidPoolCandidates(targetFilterRegex: String? = null, targetSubId: String? = null): List<ProfileItem> {
        val effectiveSubId = normalizeTargetSubId(targetSubId ?: activeProfile?.smartPoolTargetSubId)
        val effectiveRegex = targetFilterRegex ?: activeProfile?.smartPoolFilterRegex ?: run {
            val sel = MmkvManager.getSelectServer()
            if (!sel.isNullOrBlank()) MmkvManager.decodeServerConfig(sel)?.smartPoolFilterRegex else null
        }
        val allGuids = if (effectiveSubId.isNullOrBlank()) getAllServerGuids() else MmkvManager.decodeServerList(effectiveSubId)
        val raw = allGuids.mapNotNull { MmkvManager.decodeServerConfig(it) }
        // The guid list above already scopes the subscription, so the profile field is not re-checked here.
        val candidates = AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)
        LogUtil.i(SmartPoolConstants.TAG, "SmartPool: scope='${effectiveSubId.orEmpty()}' regex='${effectiveRegex.orEmpty()}' raw=${raw.size} cand=${candidates.size}")
        return candidates
    }

    /**
     * Точка входа обновления подписки (UI-процесс, `:bg`, тесты). Если в этом процессе пула нет,
     * состав пересылается процессу службы через [poolUpdateRelay] — см. T15-D1.
     */
    fun onProxiesUpdated() {
        val candidates = getValidPoolCandidates()
        if (candidates.isNotEmpty()) {
            applyPoolUpdate(candidates)
        }
    }

    /**
     * T15-D1 (отчёт 97): тот же расчёт состава, но со стороны процесса службы — запрос пришёл от
     * [poolUpdateRelay] и пересылаться обратно не должен (иначе при незапущенном пуле в `:daemon`
     * сообщение зациклилось бы на самом себе).
     */
    internal fun onProxiesUpdatedInService() {
        val candidates = getValidPoolCandidates()
        if (candidates.isNotEmpty()) {
            applyPoolUpdateInternal(candidates, relay = false)
        }
    }

    /**
     * T15-2 (отчёт 95): применяет новый состав кандидатов к живому пулу.
     * `differentialUpdate` пересобирает раскладку в памяти (позиционные порты 30001+i, состояние
     * переносится по hash); если состав изменился, пул просит мягко пересобрать конфиг работающего
     * ядра через [coreConfigReloader] (его ставит `CoreServiceManager` при старте ядра). При
     * неизменном составе (fast path) ядро не трогается.
     *
     * @return true, если состав пула изменился.
     */
    fun applyPoolUpdate(candidates: List<ProfileItem>): Boolean = applyPoolUpdateInternal(candidates, relay = true)

    private fun applyPoolUpdateInternal(candidates: List<ProfileItem>, relay: Boolean): Boolean {
        if (candidates.isEmpty()) return false
        val bal = balancer
        if (bal == null) {
            if (relay) {
                LogUtil.i(
                    SmartPoolConstants.TAG,
                    "SmartPool: pool update requested outside the service process (cand=${candidates.size}) - forwarded to the service"
                )
                relayPoolUpdateToService(candidates)
            } else {
                LogUtil.i(
                    SmartPoolConstants.TAG,
                    "SmartPool: pool update skipped, no running pool in this process (cand=${candidates.size})"
                )
            }
            return false
        }
        val changed = bal.differentialUpdate(candidates)
        if (changed) {
            val reloader = coreConfigReloader
            if (reloader == null) {
                LogUtil.i(SmartPoolConstants.TAG, "SmartPool: pool changed, core config reload skipped (no running core in this process)")
            } else {
                val reloaded = runCatching { reloader() }.getOrDefault(false)
                LogUtil.i(SmartPoolConstants.TAG, "SmartPool: pool changed, core config reload ${if (reloaded) "done" else "skipped"}")
            }
        }
        recruiter?.clearWarmStash()
        recruiter?.triggerRecruitment(isCritical = true)
        prober?.calibrateOnce()
        bal.getCurrentLeader()?.let { leader ->
            LogUtil.i(SmartPoolConstants.TAG, "SmartPool: proxies updated, leader is '${leader.profile.remarks}' (127.0.0.1:${leader.localPort})")
            currentLeaderRemarks = leader.profile.remarks
            try {
                com.v2ray.ang.handler.NotificationManager.updateTitle("${SmartPoolConstants.SMART_POOL_REMARKS} → ${leader.profile.remarks}")
            } catch (_: Throwable) {}
        }
        return changed
    }

    /** T15-D1 (отчёт 97): пересылка запроса на пересборку пула в процесс службы. */
    private fun relayPoolUpdateToService(candidates: List<ProfileItem>) {
        val relay = poolUpdateRelay ?: return
        runCatching { relay(candidates) }
            .onFailure { LogUtil.w(SmartPoolConstants.TAG, "SmartPool: pool update relay failed: ${it.javaClass.simpleName}") }
    }

    /**
     * T15-2 (отчёт 95): профили текущего пула в порядке позиционных портов (индекс = порт −
     * BASE_POOL_PORT). Из них `CoreServiceManager` пересобирает multi-inbound конфиг, поэтому
     * порт→нода в ядре совпадает с раскладкой балансировщика. null — сессии пула нет.
     */
    fun getPoolConfigProfiles(): List<ProfileItem>? = balancer?.listAll()?.map { it.profile }

    fun getCurrentLeader(): SmartNodeState? = balancer?.getCurrentLeader()

    /**
     * T6-4: кандидаты на обновление подписки через ноды пула. Порядок: лидер → стендби по
     * `latencyMs` → живые (`isAvailable()` и `latencyMs > 0`) → холодные (ещё не меряны/0 мс),
     * без дублей по порту и не больше [SubUpdateLimits.MAX_NODE_ATTEMPTS] попыток.
     * Только чтение: балансировщик не штрафуется (`penalize` не вызывается).
     */
    fun getPoolUpdateCandidates(limit: Int = SubUpdateLimits.MAX_NODE_ATTEMPTS): List<SubUpdateNode> {
        val bal = balancer ?: return emptyList()
        fun toNode(state: SmartNodeState) = SubUpdateNode(
            key = state.hash,
            remarks = state.profile.remarks.orEmpty(),
            localPort = state.localPort,
            latencyMs = state.latencyMs
        )

        val leader = bal.getCurrentLeader()?.let(::toNode)
        val hotStates = bal.getHotNodes()
        val hotPorts = hotStates.map { it.localPort }.toSet()
        val hot = hotStates.filter { it.isAvailable() }.map(::toNode)
        val allAvailable = bal.listAll().filter { it.localPort !in hotPorts && it.isAvailable() }
        val alive = allAvailable.filter { it.latencyMs > 0 }.map(::toNode)
        val cold = allAvailable.filter { it.latencyMs <= 0 }.map(::toNode)
        return SubUpdateCandidates.plan(
            leader = leader,
            hot = hot,
            alive = alive,
            cold = cold,
            limit = limit
        )
    }

    fun getNotificationTitle(defaultTitle: String): String {
        val remarks = currentLeaderRemarks
        if (!remarks.isNullOrBlank()) {
            return "${SmartPoolConstants.SMART_POOL_REMARKS} → $remarks"
        }
        val leader = getCurrentLeader()
        return if (leader != null && leader.profile.remarks.isNotBlank()) {
            currentLeaderRemarks = leader.profile.remarks
            try {
                com.v2ray.ang.handler.NotificationManager.updateTitle("${SmartPoolConstants.SMART_POOL_REMARKS} → ${leader.profile.remarks}")
            } catch (_: Throwable) {}
            "${SmartPoolConstants.SMART_POOL_REMARKS} → ${leader.profile.remarks}"
        } else {
            defaultTitle
        }
    }

    fun generateMultiInboundJson(context: Context): String {
        val candidates = getValidPoolCandidates()
        val limit = activeProfile?.smartPoolPortLimit ?: SmartPoolConstants.DEFAULT_PORT_LIMIT
        val routingPackRules = SmartPoolRoutingPlan.rulesFor(activeProfile?.smartPoolRoutingPackIds)
        val v2rayConfig = SmartPoolConfigBuilder.buildMultiInboundConfig(context, candidates, limit, routingPackRules)
        return JsonUtil.toJsonPretty(v2rayConfig).orEmpty()
    }

    fun onCoreStarting(context: Context, profile: ProfileItem) {
        if (!isSmartPoolConfig(profile)) return
        val targetSub = normalizeTargetSubId(profile.smartPoolTargetSubId) ?: normalizeTargetSubId(profile.subscriptionId)
        val candidates = getValidPoolCandidates(profile.smartPoolFilterRegex, targetSub.orEmpty())
        // Probe start is deferred to onCoreStarted(): the core does not listen on the 30001+ ports yet.
        startSession(candidates, profile, enableDispatcher = true, autoStart = false)

        val subUpdateStr = profile.smartPoolSubUpdateInterval
        autoUpdater = SmartPoolSubAutoUpdater(targetSub.orEmpty(), subUpdateStr)
    }

    fun onCoreStarted() {
        recruiter?.start()
        // T4-5: после старта ядра — однократный полный обмер пула (в фоне, один раз на сессию).
        prober?.start(initialSweep = true)
        autoUpdater?.start()
        statusServer?.start()
    }

    /**
     * Unified session starter used by both the Android service flow and unit tests.
     */
    fun startSession(
        candidates: List<ProfileItem>,
        profile: ProfileItem,
        probeFunc: ((localPort: Int, timeoutMs: Long) -> Long)? = null,
        enableDispatcher: Boolean = true,
        autoStart: Boolean = true
    ): SmartPoolBalancer {
        // Ensure a clean state before starting a new session
        stop()
        activeProfile = profile
        val portLimit = profile.smartPoolPortLimit ?: SmartPoolConstants.DEFAULT_PORT_LIMIT
        val limitedCandidates = candidates.take(portLimit)
        if (limitedCandidates.isEmpty()) {
            LogUtil.w(
                SmartPoolConstants.TAG,
                "SmartPool: EMPTY pool for '${profile.remarks}' (candidates=${candidates.size}, targetSubId='${profile.smartPoolTargetSubId.orEmpty()}', subscriptionId='${profile.subscriptionId}', filterRegex='${profile.smartPoolFilterRegex.orEmpty()}', portLimit=$portLimit)"
            )
        }
        LogUtil.i(SmartPoolConstants.TAG, "SmartPool: starting session for '${profile.remarks}', pool size: ${limitedCandidates.size}, portLimit: $portLimit")

        val bal = SmartPoolBalancer(limitedCandidates, portLimit)
        bal.onLeaderChanged = { leader ->
            LogUtil.i(SmartPoolConstants.TAG, "SmartPool: active leader → '${leader.profile.remarks}' (127.0.0.1:${leader.localPort})")
            currentLeaderRemarks = leader.profile.remarks
            try {
                com.v2ray.ang.handler.NotificationManager.updateTitle("${SmartPoolConstants.SMART_POOL_REMARKS} → ${leader.profile.remarks}")
            } catch (_: Throwable) {}
            // T6 (отчёт 53): смена лидера — новый снимок сессии для других процессов.
            publishPoolSnapshot()
        }
        balancer = bal

        if (enableDispatcher) {
            val listenHost = CoreConfigInboundBuilder.lanListenHost()
            val disp = SmartPoolDispatcher(bal, listenHost = listenHost)
            dispatcher = disp
            disp.start()
            LogUtil.i(SmartPoolConstants.TAG, "SmartPool: dispatcher listening on $listenHost:${SmartPoolConstants.DISPATCHER_PORT}")
            if (listenHost == AppConfig.ALL_INTERFACES) {
                LogUtil.i(
                    SmartPoolConstants.TAG,
                    "SmartPool: LAN sharing on — socks listen=${AppConfig.ALL_INTERFACES} (${SmartPoolConstants.DISPATCHER_PORT})"
                )
            }
        }

        bal.getCurrentLeader()?.let { leader ->
            currentLeaderRemarks = leader.profile.remarks
            try {
                com.v2ray.ang.handler.NotificationManager.updateTitle("${SmartPoolConstants.SMART_POOL_REMARKS} → ${leader.profile.remarks}")
            } catch (_: Throwable) {}
        }

        val probeInterval = SmartPoolSubAutoUpdater.parseIntervalToMillis(profile.smartPoolInterval)
        val tolerance = profile.smartPoolTolerance ?: 30.0
        val probeUrls = com.v2ray.ang.smartpool.gist.GistPoolResolver.resolveTestUrls(profile.remarks)
        val baselineUrl = com.v2ray.ang.smartpool.gist.GistPoolResolver.resolveBaselineUrl(profile.remarks)

        val prb = SmartPoolProber(bal, probeInterval, tolerance, probeUrls, baselineUrl, probeFunc, recruiterProvider = { recruiter })
        prober = prb

        val rec = SmartPoolRecruiter(balancer = bal, toleranceMs = tolerance, probeIntervalMs = probeInterval, probeFunc = probeFunc ?: prb::probeLocalSocks)


        rec.onWarmPoolFilled = { prb.triggerEarlyProbe() }
        bal.onDeficitDetected = { isCrit -> rec.notifyDeficit(isCrit) }
        recruiter = rec

        val sServer = SmartPoolStatusServer(bal, rec, prober = prb)
        sServer.routingSummary = SmartPoolRoutingPlan.statusSummary(profile.smartPoolRoutingPackIds)
        statusServer = sServer

        // T6 (отчёт 53): сессия пула стала видна другим процессам (каскад обновления подписки).
        publishPoolSnapshot()
        startSnapshotHeartbeat()

        if (autoStart) {
            statusServer?.start()
            recruiter?.start()
            prober?.start()
        }

        return bal
    }

    /**
     * T6 (отчёт 53, дефект D1): снимок живой сессии пула в межпроцессное состояние
     * (`:daemon` → UI/`:bg`). Токен сессии остаётся только в приватном MMKV приложения и
     * никогда не пишется в логи. Балансировщик не штрафуется — только чтение.
     */
    private fun publishPoolSnapshot() {
        val bal = balancer
        if (bal == null) {
            SubUpdateSharedState.clearPool()
            return
        }
        val (user, token) = getPoolAuthCredentials()
        val leader = bal.getCurrentLeader()
        runCatching { SubUpdateSharedState.publishPool(user, token, leader?.localPort, leader?.profile?.remarks, getPoolUpdateCandidates()) }
            .onFailure { LogUtil.w(SmartPoolConstants.TAG, "SmartPool: snapshot publish failed: ${it.javaClass.simpleName}") }
    }

    /** Такт `updatedAt` снимка, пока сессия жива: иначе снимок протух бы по TTL. */
    private fun startSnapshotHeartbeat() {
        snapshotHeartbeat?.stop()
        if (!MmkvManager.isInitialized) return
        val heartbeat = SubUpdateHeartbeat { publishPoolSnapshot() }
        snapshotHeartbeat = heartbeat
        heartbeat.start()
    }

    private fun stopSnapshotHeartbeat() {
        snapshotHeartbeat?.stop()
        snapshotHeartbeat = null
    }

    fun stop() {
        stopSnapshotHeartbeat()
        activeProfile = null
        currentLeaderRemarks = null
        autoUpdater?.stop()
        autoUpdater = null
        recruiter?.stop()
        recruiter = null
        dispatcher?.stop()
        dispatcher = null
        prober?.stop()
        prober = null
        balancer = null
        statusServer?.stop()
        statusServer = null
        // T6 (отчёт 53): сессии нет — гасим снимок, чтобы другие процессы не считали пул живым.
        SubUpdateSharedState.clearPool()
        LogUtil.i(SmartPoolConstants.TAG, "SmartPool: manager stopped")
    }

    fun startRadar(onCaptured: (MimicryProfile) -> Unit) {
        radar?.stop()
        radarCountState.value = 0
        radarRunningState.value = true
        val rad = SmartRadarCapture()
        radar = rad
        rad.start(
            onProgress = { count -> radarCountState.value = count },
            onComplete = {
                radarCountState.value = 3
                radarRunningState.value = false
                onCaptured(it)
            }
        )
    }

    fun stopRadar() {
        radar?.stop()
        radar = null
        radarRunningState.value = false
    }
}
