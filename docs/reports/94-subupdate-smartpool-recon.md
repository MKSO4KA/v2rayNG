# Отчёт 94 — T15 (этап 1, рекон): автообновление подписки и SmartPool

Ветка: **`clean-core-upstream-20261230`** @ `d5c6a2e6` (дерево чистое).
Статус: **этап 1 (рекон + план)**. Код, ресурсы и сабмодули не менялись; Gradle/make не запускались; коммитов/пушей нет; на устройстве `ca8fcf7` — только чтение (`logcat -d`, `cat /proc/net/tcp`, временный `adb forward` + `GET /status`, `GET /log`, затем `adb forward --remove-all`).
Trace: `tmp-agents/trace-94.md`. Состояние задачи: `docs/state/t15.md`.

## §1 Цель и источники

### Цитата владельца (дословно)

> «Проверь, как работает автообновление подписки, что именно там происходит. Он если сервера/ноды сменились, что делает? мягко перезапускает ядро, или дополняет там и выгоняет старые ноды в холодном пуле или как? Вообще самое лучшее было бы просто замена и дополнение холодного пула. Типа переиспользовать холодный пул лучше всего. Чтобы не настакивать там всё больше и больше его.»

Суть: выяснить **фактическое** поведение SmartPool при обновлении подписки (состав нод сменился), и спланировать поведение «замена/дополнение через переиспользование холодного пула, без накопления».

### Прочитанные файлы (исходники)

| Файл | Роль |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt` | `onCoreStarting`/`onCoreStarted`/`startSession`/`onProxiesUpdated`/`getValidPoolCandidates`/`getPoolUpdateCandidates`/`stop`/`publishPoolSnapshot` |
| `.../smartpool/SmartPoolBalancer.kt` | `SmartNodeState`, `SmartPoolBalancer`, `differentialUpdate` («Стакание»), `activeLeader`/`standbys`, `getColdCandidates`, `healthScore`, `isDead` |
| `.../smartpool/SmartPoolSubAutoUpdater.kt` | периодический цикл автообновления подписки (интервал, `performUpdate`) |
| `.../smartpool/SubUpdateCycle.kt` | `SubUpdateLimits`, `SubUpdateCycle`, `SubUpdateCycleRegistry`, `SubUpdateCandidates` |
| `.../smartpool/SubUpdateSharedState.kt` | межпроцессные снимки `pool`/`core`/`cycle` (MMKV MULTI_PROCESS), heartbeat, `SubUpdateProcessState` |
| `.../smartpool/SubscriptionUpdateCoordinator.kt` | антидубль-порог `canUpdate` (0.8×интервал, ≥15 с) |
| `.../smartpool/SmartPoolProber.kt` | проба (`probeActiveRing`, `sweepColdCandidatesFairly`, `fullSweep`, `calibrateOnce`, `fastArrivalRace`), `ProbeOutcome`, `SmartPoolProbeStats` |
| `.../smartpool/SmartPoolRecruiter.kt` | «тёплый пул» (`warmStash`, `WARM_POOL_CAPACITY=23`), `runColdRecruitPass*`, `runRecruitmentCycle` |
| `.../smartpool/SmartPoolConfigBuilder.kt` | `buildMultiInboundConfig` — генерация multi-inbound конфига (порты `BASE_POOL_PORT + i`) |
| `.../smartpool/SmartPoolNodeFilter.kt` | `filterAndDeduplicate`, `extractPhysicalEndpointKey` |
| `.../smartpool/SmartPoolConstants.kt` | порты 10808/30001/29998, `DEFAULT_PORT_LIMIT=256`, `MAX_PORT_LIMIT=1024`, `STANDBY_CAPACITY=8`, `MAX_CONSECUTIVE_FAILS=24`, `WARM_POOL_CAPACITY=23` |
| `.../smartpool/SmartPoolDispatcher.kt` | слушатель 10808 → всегда `balancer.getActiveLeader().localPort` |
| `.../smartpool/SmartPoolStatusServer.kt` | 127.0.0.1:29998: `/status`, `/log`, `/sweep`, `/stream` |
| `.../smartpool/SmartSubFetcher.kt` (частично) | каскад получения подписки: direct → через ноды пула → эфемерный пул |
| `.../handler/AngSubscriptionUpdater.kt` | `updateConfigViaSub`, `runWithCycle`, `parseConfigViaSub`, хэш-сверка, вызов `onProxiesUpdated` |
| `.../handler/AngConfigBatchImporter.kt` + `MmkvManager.saveServerProfiles` | `append=false` заменяет список серверов подписки (сохраняются только SMART_POOL-профили) |
| `.../core/CoreServiceManager.kt` | `launchCore` (`getV2rayConfig` → `SmartPoolManager.onCoreStarting` → `coreController.startLoop` → `onCoreStarted`), `reloadCore` (только на network handover), `stopCoreLoop` |
| `.../core/CoreConfigCustomBuilder.kt` | ветка SMART_POOL → `buildMultiInboundConfig` |
| `.../core/LauncherManager.kt`, `.../core/CoreServiceReceiver.kt` | `restartService` (`MSG_STATE_RESTART` → `stopService()` + 500 мс + `startService`) |
| `.../service/SubscriptionUpdateService.kt` | фоновое обновление с уведомлением, шлёт `MSG_SUB_UPDATE_FINISH` в UI |
| `.../ui/main/MainViewModel.kt` | `updateSubscriptionsOnly` → `onUpdated` → `SmartPoolManager.onProxiesUpdated(selectedGroupId)`; `SubUpdateFinish` → `onSubscriptionUpdateFinished` |
| `.../ui/server/ServerSmartPoolActivity.kt` | сохранение профиля пула → `onProxiesUpdated(targetSubId)` (строки 130–140) |
| `.../smartpool/gist/GistAutoRuleProvider.kt` | `LauncherManager.restartService` после смены gist-данных Quick Tile — **не** в пути обновления подписки |
| `.../smartpool/SmartPoolUiState.kt`, `ProfileItem.kt` | `smartPoolSubUpdateInterval`, `smartPoolPortLimit`, `smartPoolTargetSubId`, `smartPoolFilterRegex` |

Файлы `docs/sub.md`, `docs/sub-nodes.*` не читались. Release `com.v2ray.ang` не трогался.

### Прочитанные данные с устройства `ca8fcf7` (read-only)

- `adb logcat -d` (последние 20 000 строк, фильтр по ключевым подстрокам);
- `GET http://127.0.0.1:29998/status` (через `adb forward tcp:29998 tcp:29998`, снят `--remove-all` сразу после чтения) → `tmp-agents/t15-status.json`;
- `GET http://127.0.0.1:29998/log?tail=4000` → `tmp-agents/t15-log.txt` (4 000 строк, `X-Log-Bytes: 5 130 524`, `X-Log-Dropped: 0`, 1 сегмент);
- `adb shell cat /proc/net/tcp{,6}` → `tmp-agents/t15-procnet-tcp.txt`, `tmp-agents/t15-procnet-tcp6.txt`.

## §2 Полный поток автообновления подписки

### 2.1 Кто включает периодическое автообновление

1. Ядро стартует (`CoreServiceManager.launchCore`, `CoreServiceManager.kt:88–102`):
   `CoreConfigManager.getV2rayConfig(service, guid)` → для SMART_POOL-профиля `CoreConfigCustomBuilder.buildV2rayCustomConfig` → `SmartPoolConfigBuilder.buildMultiInboundConfig(context, candidates, limit, routingPackRules)`;
   затем `SmartPoolManager.onCoreStarting(service, config)` (`CoreServiceManager.kt:92`);
   `coreController.startLoop(...)`; затем `CoreSharedStatePublisher.onCoreStarted()` и **`SmartPoolManager.onCoreStarted()`** (`CoreServiceManager.kt:101–102`).
2. `SmartPoolManager.onCoreStarting(context, profile)` (`SmartPoolManager.kt:206–215`):
   - `targetSub = normalizeTargetSubId(profile.smartPoolTargetSubId) ?: normalizeTargetSubId(profile.subscriptionId)`;
   - `candidates = getValidPoolCandidates(profile.smartPoolFilterRegex, targetSub.orEmpty())`;
   - `startSession(candidates, profile, enableDispatcher = true, autoStart = false)` — создаёт **новый** `SmartPoolBalancer(limitedCandidates, portLimit)` (порты `30001+i` по порядку кандидатов), диспетчер 10808, про́бер, рекрутёр, статус-сервер 29998; `autoStart=false` — про́бер/рекрутёр/статус-сервер ещё не запущены;
   - `autoUpdater = SmartPoolSubAutoUpdater(targetSub.orEmpty(), profile.smartPoolSubUpdateInterval)`.
3. `SmartPoolManager.onCoreStarted()` (`SmartPoolManager.kt:217–222`): `recruiter.start()`, `prober.start(initialSweep = true)`, `autoUpdater.start()`, `statusServer.start()`.

### 2.2 Интервал

`SmartPoolSubAutoUpdater.start()` (`SmartPoolSubAutoUpdater.kt:24–40`):
`intervalMs = parseIntervalToMillis(intervalStr, defaultMs = 3600000L)` — при пустом `smartPoolSubUpdateInterval` это **3 600 000 мс = 1 час**; минимум — 5 с (`coerceAtLeast(5000L)`).
Лог: `🚀 [AutoUpdater] Запущен цикл автообновления подписки '<id|Все>' (интервал: 3600 сек.)`.
Цикл: `while (running) { delay(intervalMs); performUpdate() }` — то есть **первое** обновление через час после старта ядра.

На стенде: `smartPoolSubUpdateInterval` пуст → в логе `🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 3600 сек.)`, далее ровно в `:54–:57` каждого часа.

### 2.3 Что делает `performUpdate()`

`SmartPoolSubAutoUpdater.kt:46–77`:
- `allSubs = MmkvManager.decodeSubscriptions().filter { guid != SMART_POOL_GROUP_ID && url.isNotBlank() }`;
- `subscriptionId` пустой → берутся **все** подписки; иначе — только указанная;
- для каждой: `AngSubscriptionUpdater.updateConfigViaSub(sub, callerIntervalMs = intervalMs)`;
- логи `🔄 [AutoUpdater] Таймер сработал: запрос обновления подписки '<remark>'...` и `🏁 [AutoUpdater] Завершено обновление '<remark>': успешно=, ошибок=, пропущено=, узлов=`.

### 2.4 `AngSubscriptionUpdater.updateConfigViaSub(sub, callerIntervalMs, force)` (`AngSubscriptionUpdater.kt:30–150`)

1. Отсев: `!enabled || guid пуст || remarks пуст || url пуст` → `skipCount = 1`.
2. `SubscriptionUpdateCoordinator.canUpdate(guid, callerIntervalMs, force, subscription.lastUpdated)`: при `callerIntervalMs > 0` и `elapsed < max(0.8×interval, 15 с)` → пропуск с логом `⏳ [Coordinator] Пропуск дублирования…`.
3. Проверка URL (`isValidUrl`, `isValidSubUrl`, `allowInsecureUrl`).
4. `runWithCycle(guid, remarks)` → `SubUpdateCycleRegistry.start(guid)`: создаётся `SubUpdateCycle` (ЧС нод на цикл в памяти, дедлайн 120 с), лог `🔄 [SubUpdate] Цикл #N подписка '<remark>': старт (tier=direct)`; цикл публикуется в межпроцессный снимок (`SubUpdateSharedState.publishCycle`) — оттуда берётся `/status.subUpdate`.
5. Лог `📥 [Подписка] Запрос обновления: '<remark>' (URL: …)`.
6. Получение содержимого: `SmartSubFetcher.fetchRawContentWithCascade(url, profile, subId, cycle, onResponseHeaders)` — каскад уровней: **direct** → **через ноды пула** (`SubUpdateCandidates.plan`: лидер → стендби по latency → живые → холодные, ≤24 попыток, ЧС цикла) → **эфемерный пул** (`SmartEphemeralPoolRunner`, только при выключенном ядре/без сессии пула); заголовки ответа снимают данные аккаунта (трафик/срок). Если каскад вернул пусто — фолбэк `HttpUtil.getUrlContentWithUserAgent`.
7. `parseConfigViaSub(configText, guid, append = false)` → `AngConfigBatchImporter.parseBatchConfig(...)` → `MmkvManager.saveServerProfiles(..., append = false)`: список серверов подписки **заменяется** (в списке остаются только `SMART_POOL`-профили, новые guid'ы добавляются в начало). Лог `📋 [Подписка] Распарсено N узлов для группы '<remark>'`.
8. `captureRoutingPacks` (routing-паки из JSON-подписки).
9. Если `count > 0`:
   - считается хэш состава нод подписки (SHA-256 от отсортированных `SmartNodeHasher.computeNodeHash`), сравнивается с ключом MMKV `sub_nodes_hash_<guid>`: лог `🔍 [Сверка хэша] Хэши всех N нод … идентичны` либо `⚡ [Сверка хэша] Обнаружены изменения в составе нод …!`;
   - лог `✅ [SubUpdate] Подписка '<remark>' получена через <via|direct> с попытки N; ЧС цикла #N (K нод) сброшена`;
   - **`SmartPoolManager.onProxiesUpdated(it.guid)`** (`AngSubscriptionUpdater.kt:127`) — единственный вызов из автообновления;
   - при включённом `PREF_GIST_AUTO_SYNC_ENABLED` — `GistSyncManager.syncAllFromGist()` в IO-корутине;
   - `subscription.lastUpdated = now`; `usageInfo`; `SubscriptionUpdateCoordinator.markUpdated(guid)`; `MmkvManager.encodeSubscription`; `ensureAutoGroupPools` (только если у подписки есть auto-group правила);
   - возврат `SubscriptionUpdateResult(configCount = count, successCount = 1)`.
10. Если `count == 0` → лог `❌ [SubUpdate] Подписка '<remark>': обновление не получено…`, `failureCount = 1` (**пул не трогается**).
11. Если контент не получен вовсе → `❌ [Подписка] Не удалось получить контент …` + `failureCount = 1`.

### 2.5 Все вызовы `SmartPoolManager.onProxiesUpdated`

| Вызов | Когда |
|---|---|
| `AngSubscriptionUpdater.kt:127` | любое успешное обновление подписки (`count > 0`) — ручное, автообновление пула, WorkManager, сервис |
| `MainViewModel.kt:117` (`updateSubscriptionsOnly` → `onUpdated`) | быстрое обновление выбранной подписки/«Все» из UI |
| `MainViewModel.kt:97` (`onSubscriptionUpdateFinished`) | пришёл `MSG_SUB_UPDATE_FINISH` от `SubscriptionUpdateService` (фоновое обновление «More») |
| `ServerSmartPoolActivity.kt:138` | сохранение профиля пула (в т.ч. смена фильтра/лимита/целевой подписки) |

`GistAutoRuleProvider` `onProxiesUpdated` **не** вызывает (в поручении это упомянуто ошибочно); в `GistAutoRuleProvider.kt:422` есть только `LauncherManager.restartService(...)` после обновления gist-данных Quick Tile.

### 2.6 Что делает `SmartPoolManager.onProxiesUpdated(subscriptionId)` (`SmartPoolManager.kt:130–149`)

```kotlin
val bal = balancer ?: return                      // пула нет → no-op
val candidates = getValidPoolCandidates()          // ВАЖНО: аргумент subscriptionId НЕ используется
if (candidates.isNotEmpty()) {
    bal.differentialUpdate(candidates)
    recruiter?.clearWarmStash()                    // тёплый пул сбрасывается целиком
    recruiter?.triggerRecruitment(isCritical = true) // внеочередной набор холодных нод
    prober?.calibrateOnce()                        // baseline + fastArrivalRace + probeActiveRing
    bal.getCurrentLeader()?.let { leader ->
        LogUtil.i(TAG, "SmartPool: proxies updated, leader is '…' (127.0.0.1:<port>)")
        currentLeaderRemarks = leader.profile.remarks
        NotificationManager.updateTitle("⚡ Smart Pool → <remarks>")
    }
}
```

- `getValidPoolCandidates()` (`SmartPoolManager.kt:110–126`) берёт область из **профиля пула**: `smartPoolTargetSubId` (пусто → все группы, `getAllServerGuids()` = default-группа + все подписки, кроме группы пула) и `smartPoolFilterRegex` (пусто → regex из выбранного профиля). На стенде: `scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост…|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=479 cand=321` — то есть пул собирает кандидатов из **всех** подписок, а не из той, которая обновилась.
- **Пересборки конфига ядра и перезапуска ядра здесь нет** (см. §4).
- Тёплый пул (`recruiter.warmStash`) обнуляется; при повторном наборе ноды снова проходят cutoff-пробу через холодный пул.

### 2.7 UI / статус после обновления

- `MainViewModel.onSubscriptionUpdateFinished` / `updateSubscriptionsOnly.onUpdated`: `onProxiesUpdated(selectedGroupId)` → `setupGroupTab(forceRefresh = true)` → `refreshSelectedGuid()` (группа и выбранный сервер перечитываются из MMKV).
- Название уведомления обновляется: `⚡ Smart Pool → <лидер>`.
- `/status.subUpdate`: `SubUpdateCycleRegistry.statusSnapshot()` — свой активный цикл приоритетнее; иначе свежий снимок из `SubUpdateSharedState` (MMKV MULTI_PROCESS, живёт 150 с для `active=true`), иначе локальный последний; поля `cycle`, `active`, `attempts`, `blacklist`, `lastVia`, `lastResultAt`.
- Снимок пула для других процессов (`SubUpdateSharedState.publishPool`, heartbeat раз в 25 с, TTL 90 с) публикуется при `startSession`, смене лидера и по heartbeat; в нём `user`/`token` (для каскада через ноды пула) и до 24 нод (`getPoolUpdateCandidates`).

## §3 Что делает `differentialUpdate` / «Стакание»

`SmartPoolBalancer.differentialUpdate(newCandidates)` (`SmartPoolBalancer.kt:251–337`), под `synchronized(lock)`; `maxPortLimit` = `profile.smartPoolPortLimit ?: 256` (`DEFAULT_PORT_LIMIT=256`, `MIN_PORT_LIMIT=16`, `MAX_PORT_LIMIT=1024`), базовый порт `BASE_POOL_PORT=30001`.

### 3.1 Шаги

1. `unique = SmartPoolNodeFilter.filterAndDeduplicate(newCandidates)` (валидность адреса/порта, regex не применяется — regex уже в `getValidPoolCandidates`, дедуп по `extractPhysicalEndpointKey`: proto/host/port/user/key/network/path/host/serviceName/security/flow/alpn/fp/obfs/obfsP/xhttpMode/headerType/sid/spx/extra);
   `allowedUnique = unique.take(maxPortLimit)`.
2. **Fast path**: если список `SmartNodeHasher.computeNodeHash` совпал с текущим **по порядку** (`newHashes == currentHashes`) — только обновляются `profile` (имена) у узлов с теми же индексами, возврат `false`. Никаких изменений портов/состояния.
3. `existingByHash = nodes.associateBy { hash }`; `usedPorts = nodes.map { localPort }`; `allValidPorts = 30001 until 30001+maxPortLimit`; `freePorts = allValidPorts - usedPorts`.
4. Для каждого кандидата:
   - **совпал по хэшу** (`existing != null`): `profile = новый`, `failCount = 0`, `cooldownUntil = 0`, узел остаётся на своём порту; сохраняются `latencyMs`, `probeCount`, `lastProbeAt`, `lastProbeOk`, `lastFail*`, `lastSuccessTime`, `firstSeenTime`, `hash`. `matchedCount++`.
   - **новый**: порт = `freePorts.removeAt(0)`, а если свободных нет —
     `val evicted = nodes.minByOrNull { it.healthScore() }; evicted?.localPort ?: (30001 + updatedNodes.size)`.
     **Важно: `evicted` из `nodes` не удаляется и его порт нигде не помечается занятым, поэтому все последующие новые узлы этого же вызова получают тот же самый порт.** `healthScore() = (1000/(latencyMs+5) при latency>0, иначе 0) − failCount*12` — первыми «вытесняются» ноды с `latencyMs ≤ 0` (непро́бованные/упавшие) и с бо́льшим `failCount`.
     `addedCount++`, лог `➕ [Новый узел] '…' (host:port, proto, port=N, auth=<маска>, транспорт)`.
5. **«Стакание»** (`SmartPoolBalancer.kt:310–322`): для оставшихся в `existingByHash` (нод, которых **нет** в ответе подписки):
   ```kotlin
   if (!remainingNode.isDead(now) && updatedNodes.size < maxPortLimit) { updatedNodes.add(...); retainedCount++ }
   else prunedDeadCount++
   ```
   - `isDead(now)` — `failCount >= SmartPoolConstants.MAX_CONSECUTIVE_FAILS (24)`; `now` в проверке не используется, срока жизни у ноды нет (константа `NODE_DEADLINE_MS = 86 400 000` в проверке не участвует).
   - то есть старая нода удерживается **только если в пуле ещё есть место** после matched+new; при заполненном лимите (типичный случай: подписка даёт ≥256 кандидатов) удержание = 0, и все отсутствующие в подписке ноды уходят (`prunedDeadCount` в логе называется «удалено мертвых», хотя мёртвость здесь ни при чём — это отсечение по лимиту).
6. `nodes.clear(); nodes.addAll(updatedNodes)` (порядок: сначала matched+new в порядке кандидатов, затем удержанные старые).
7. Лидер/стендби:
   - `survivingLeader = nodes.firstOrNull { hash == activeLeader?.hash }`; если он есть и `isAvailable()` → остаётся лидером;
   - иначе первый доступный из прежних `standbys` (его `failCount = 0`);
   - иначе `nodes.firstOrNull { latencyMs > 0 && available } ?: nodes.firstOrNull { available }` — то есть при полной ротации лидером становится просто первый выживший с известной задержкой;
   - `standbys = nodes.filter { hash != leader && latencyMs > 0 && isAvailable() }.sortedBy { effectiveRTT(baselineLatencyMs) }.take(STANDBY_CAPACITY = 8)`.
8. Лог: `🔍 [Сверка нод] В пуле: N нод (совпало: X, новых: Y, удержано живых: Z, удалено мертвых: W). Лидер: '<remark>'`.
   Возврат `true` (изменилось) / `false` (fast path).

### 3.2 Что такое «холодный пул», кто его перемеряет и что с `SmartNodeState`

- **Холодный пул = `nodes` минус (leader + standbys)**, доступные: `getColdCandidates()` (`SmartPoolBalancer.kt:341–344`). Отдельной структуры/кэпа у холодного пула нет: его размер = `pool.total − 1 − 8` (на стенде 256 − 9 = 247, совпадает с `/status.cold`).
- **Про́бер** (`SmartPoolProber`), интервал `profile.smartPoolInterval` (по умолчанию 20 с, в логе `prober started (interval: 20s, tolerance: 30.0ms)`):
  - `probeLoop`: каждые `probeIntervalMs` (или по `triggerEarlyProbe`): `probeDirectBaseline()` → `probeActiveRing()` → `sweepColdCandidatesFairly()`;
  - `sweepColdCandidatesFairly`: размер батча `calculateAdaptiveBatchSize(cold, interval)` = `ceil(cold / (59 мин / interval))` в пределах 1…8 → за ~59 минут перебирается весь холодный пул; успешная проба → `latencyMs = rtt`, `failCount = 0`, `markProbeOutcome` (обновляет `probeCount`, `lastProbeAt`, `lastProbeOk`, `lastFailStage/Ms/At/SocksRep/Error`), `SmartPoolStorage.recordSuccess`, затем `replaceOrUpgradeStandby` (если лучше худшего стендби в пределах tolerance) или `fillStandbys` при дефиците;
  - `fullSweep` (initial sweep после старта сессии и `GET /sweep`): все ноды, `SWEEP_CONCURRENCY=12`, `SWEEP_TIMEOUT_MS=3000` — только `markProbeOutcome` + при успехе `latencyMs/failCount/lastSuccessTime`, лидер/стендби не меняет;
  - `calibrateOnce()` (из `onProxiesUpdated`): baseline + `fastArrivalRace` (первые 18 доступных нод, 1500 мс; первый ответивший → `setEarlyLeader`, далее `addEarlyStandby`, остальные в `warmStash`) + `probeActiveRing`.
- **Рекрутёр** (`SmartPoolRecruiter`): раз в `probeIntervalMs/4` (2…20 с) `runColdRecruitPass()` по холодным нодам с cutoff `worstStandby + tolerance`; успешные кладутся в `warmStash` (кэп `WARM_POOL_CAPACITY=23`) и при достижении кэпа `onWarmPoolFilled` → `prober.triggerEarlyProbe()`; `runRecruitmentCycle` (по `notifyDeficit`/`triggerRecruitment`) повышает cutoff 150→5000 мс и в конце `drainAllWarmNodes()` → `rebalanceTopTier`. На каждый переход `penalize()` (`failCount++`, при `failCount ≥ 3` cooldown 2 мин; если это лидер — `rotateLeader()`; `onDeficitDetected`).
- `SmartNodeState`-поля: `latencyMs`, `failCount`, `cooldownUntil`, `isBanned`, `hash`, `firstSeenTime`, `lastSuccessTime`, `probeCount`, `lastProbeAt`, `lastProbeOk`, `lastFailStage/Ms/At`, `lastSocksRep`, `lastProbeError`.
  При `differentialUpdate` совпавшие ноды **сохраняют** все поля кроме `failCount=0`, `cooldownUntil=0`, `profile`; новые — начинают с `latencyMs=-1`, `failCount=0`, `probeCount=0` (история из `SmartPoolStorage.loadHistory()` читается **только** в конструкторе `SmartPoolBalancer`, не в `differentialUpdate`).

## §4 Что происходит с ядром и конфигом

### 4.1 Где вообще строится multi-inbound конфиг

| Место | Когда |
|---|---|
| `CoreConfigCustomBuilder.buildV2rayCustomConfig` (~строка 20) → `SmartPoolConfigBuilder.buildMultiInboundConfig(context, candidates, limit, packingRules)` | внутри `CoreConfigManager.getV2rayConfig(service, guid)` — вызывается **только** из `CoreServiceManager.launchCore` (старт ядра) |
| `SmartPoolManager.generateMultiInboundJson(context)` (`SmartPoolManager.kt:196–203`) | отдельный API (используется не в рантайм-пути старта; из UI/экспорта) |
| `SmartEphemeralPoolRunner` (`SmartEphemeralPoolRunner.kt:119`) | временный эфемерный пул для каскада подписки при выключенном ядре |
| `SmartPoolDryRunValidator` (`crash/SmartPoolDryRunValidator.kt:34,66`) | валидатор конфига |

Порты: `port = BASE_POOL_PORT + i` (30001, 30002, …) по индексу `validNodes` после `filterAndDeduplicate` + `filterNot { isQuarantined }` + `take(maxPorts)`; теги `in-3000X`/`out-3000X`, socks inbound с паролем (`SmartPoolManager.getPoolAuthCredentials()`), routing `inboundTag=[in-3000X] → outboundTag=out-3000X`, плюс direct socks `socks-10807`. Строка `built multi-inbound config: nodes=…, inbounds=…, outbounds=…, rules=…` пишется только при `validNodes.size > 128`.

### 4.2 Перезапускается ли ядро после обновления подписки

**Нет.**

- `SmartPoolManager.onProxiesUpdated` не вызывает ни `LauncherManager.restartService`, ни `CoreServiceManager.reloadCore`, ни `coreController.stopLoop`, ни пересборку конфига.
- `CoreServiceManager.reloadCore()` (`CoreServiceManager.kt:147–165`) — `private`, вызывается только из `NetworkMonitor(onHandover = { reloadCore() })`, то есть при смене сети.
- `LauncherManager.restartService(context)` (`MSG_STATE_RESTART`) → `CoreServiceReceiver`: `stopService()` → `delay(500)` → `startService()` (полный перезапуск службы, не «мягкий»). Кто его зовёт: `MainActivity` (результат редактора профиля / смена настроек через `SettingsChangeManager` / пункт меню `RestartService`), `NotificationManager` (кнопка «перезапустить» в уведомлении), `GistAutoRuleProvider.kt:422` (после смены gist-данных Quick Tile), `LauncherManager.restartServiceOrStart`. В пути обновления подписки — никто.
- `MainViewModel.onSubscriptionUpdateFinished` / `updateSubscriptionsOnly.onUpdated` → только `onProxiesUpdated(...)`, `setupGroupTab(forceRefresh=true)`, `refreshSelectedGuid()`.
- `SubscriptionUpdateService` (фоновое обновление) — `AngConfigManager.updateConfigViaSub` + (по настройкам) тест/удаление невалидных/сортировка; ядро не перезапускает; в конце `MSG_SUB_UPDATE_FINISH`.

### 4.3 Что из этого следует для работающего ядра (и подтверждено на устройстве)

1. В ядре живёт **тот** port→node mapping, который был собран при последнем старте ядра (`launchCore` → `getV2rayConfig`). После `differentialUpdate` в памяти пула порты приписаны другим нодам, но в работающем Xray эти порты по-прежнему ведут в **старые** outbound'ы (старые серверы). На стенде последний старт ядра — `16:53:58` (`built multi-inbound config: nodes=256 … in 255,8 ms`), а обновления подписки прошли в `17:54`, `18:54`, `19:55`, `20:57` — и ни одного нового `built multi-inbound`/`starting session` после `16:53:58` нет.
2. Диспетчер `127.0.0.1:10808` (`SmartPoolDispatcher`) на каждый клиентский CONNECT берёт `balancer.getActiveLeader()` и коннектится к `127.0.0.1:<leader.localPort>`; следовательно, после обновления подписки трафик идёт через порт, который в ядре принадлежит **старому** узлу, а список горячих нод/статус показывают новые имена — расхождение «что видно» vs «куда идём».
3. Из-за коллизии портов в `differentialUpdate` (см. §3.1 п.4 и §5) часть нод пула делит один порт: на стенде 81 нода сидят на 3 портах (`30002`×33, `30004`×18, `30169`×30), всего 178 уникальных портов на 256 нод. Для этих нод `localPort` в пуле **не** соответствует их outbound'у даже после перезапуска ядра — при пересборке конфига порты будут назначены заново по индексу, а состояние (`SmartNodeState`) привязано к hash.
4. Слушатели на устройстве (`/proc/net/tcp`, read-only): 256 портов **30001…30256 подряд** + `10807` (direct socks); `/proc/net/tcp6`: `10808` (dispatcher), `29998` (status). То есть в ядре ровно 256 inbound'ов из конфига старта — «новых» портов после обновления не появилось, старые не исчезли.
5. Про́бер и рекрутёр ходят на `127.0.0.1:3000X` и измеряют **тот же старый mapping** — то есть после обновления подписки задержки/живость новых нод фактически измеряются через старые outbound'ы (до перезапуска ядра).
6. Статус `29998` (`/status`) отдаёт состояние пула в памяти (`pool`, `leader`, `standbys`, `stash`, `cold`, `probe`, `subUpdate`, `memory`), порт `10807` — direct socks, порт `10808` — SOCKS-вход диспетчера; «подхватить» новые порты они не могут, пока ядро не перезапущено.

## §5 Факты с устройства `ca8fcf7` (read-only)

Стенд: `com.v2ray.ang.fdroid` 2.4.10, VPN вкл, пул `Overseas Auto` (`smartPoolPortLimit=256`, `smartPoolTargetSubId` пуст, `smartPoolSubUpdateInterval` пуст → 3600 с), VPN-ядро и пул живут в процессе `com.v2ray.ang.fdroid:daemon` PID **22820**. Временные метки в кольцевом логе — UTC. Данные: `/log?tail=4000` (4 000 строк, покрывают `15:44…21:53 UTC`), `/status` (снят ~`21:33Z`), `/proc/net/tcp{,6}`, `logcat -d`.

### 5.1 Хронология `/log` (ключевые строки дословно)

| Время (UTC) | Строка (сокращённо) |
|---|---|
| `15:57:16.239` | `SmartPool: starting session for 'Overseas Auto', pool size: 256, portLimit: 256` |
| `15:57:16.525` | `🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 3600 сек.)` |
| `15:57:16.531` | `SmartPoolStatusServer listening on 127.0.0.1:29998` |
| `15:57:55.893` | `📊 [Sweep] total=256 alive=107 dead=149 unprobed=0 aliveRatio=0.42 elapsedMs=32370 … failStages=budget:87,tls:62` |
| `16:26:19` / `16:47:59` / `16:53:58` | перезапуски ядра/сессии: `SmartPool: scope='' … raw=458 cand=309` → `built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 255,8 ms` → `manager stopped` → `starting session for 'Overseas Auto', pool size: 256, portLimit: 256` → `dispatcher listening on 127.0.0.1:10808` → `prober started (interval: 20s, tolerance: 30.0ms)` → `🚀 [AutoUpdater] … (интервал: 3600 сек.)` |
| `17:54:00.550` | `SmartPool: scope='' … raw=503 cand=343` → `📋 [Подписка] Распарсено 269 узлов для группы 'online_sub'` → `⚡ [Сверка хэша] Обнаружены изменения…` |
| `17:54:00.856` | `🔍 [Сверка нод] В пуле: 256 нод (совпало: 97, новых: 159, удержано живых: 0, удалено мертвых: 152). Лидер: '🇸🇪 🎮 ♾️ Sweden \| Hysteria2'` |
| `17:54:00.857` | `SmartPool: proxies updated, leader is '🇸🇪 🎮 ♾️ Sweden \| Hysteria2' (127.0.0.1:30096)` |
| `18:54:32.376` | `scope raw=517 cand=359` → `Распарсено 283 узлов` → `🔍 [Сверка нод] В пуле: 256 нод (совпало: 128, новых: 128, удержано живых: 0, удалено мертвых: 119). Лидер: '🇳🇱 🎮 ♾️ Netherlands \| Hysteria2-3'` → `proxies updated … (127.0.0.1:30043)` |
| `19:55:59.036` | `scope raw=497 cand=347` → `Распарсено 263 узлов` → `🔍 [Сверка нод] … (совпало: 141, новых: 115, удержано живых: 0, удалено мертвых: 106). Лидер: '🇫🇮 ♾️ Finland \| gRPC-2'` → `proxies updated … (127.0.0.1:30084)` |
| `20:57:12.735` | `scope raw=479 cand=321` → `Распарсено 245 узлов` → `🔍 [Сверка нод] … (совпало: 131, новых: 125, удержано живых: 0, удалено мертвых: 118). Лидер: '🇩🇪 ♾️ Germany \| Shadowsocks'` → `proxies updated … (127.0.0.1:30133)` |
| `20:57:12.957` | `🔄 [AutoUpdater] Таймер сработал: запрос обновления подписки 'import sub'` → `🔄 [SubUpdate] Цикл #8` → `↩️ [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула` → 24 × `🚫 [SubUpdate] Нода '…' (порт 30XXX) в ЧС цикла: timeout` |
| `20:58:30.240` | `❌ [SubUpdate] Все рабочие ноды перебраны (24 из 24, ЧС 24), обновление не получено` → `🏁 [AutoUpdater] Завершено обновление 'import sub': успешно=0, ошибок=1, пропущено=0, узлов=0` |

**Чего в логе нет:**
- после `16:53:58` нет ни одного `starting session`, `built multi-inbound config`, `manager stopped`, `Restart service`, `LauncherManager:` → **ядро после обновлений подписки не перезапускалось и конфиг не пересобирался**;
- ни одной строки с `удержано живых` > 0 (всегда `0`).

### 5.2 Распределение портов у новых нод по циклам (из `➕ [Новый узел] … port=N`)

| Цикл | всего в пуле | совпало | новых | удержано | удалено | порты новых нод |
|---|---|---|---|---|---|---|
| `17:54:00` | 256 | 97 | 159 | 0 | 152 | **30169 ×154**, 30186 ×3, 30002 ×2 (3 разных порта на 159 нод) |
| `18:54:32` | 256 | 128 | 128 | 0 | 119 | 128 разных портов (30001, 30003, 30004, …) |
| `19:55:59` | 256 | 141 | 115 | 0 | 106 | **30004 ×52**, далее 63 разных порта |
| `20:57:12` | 256 | 131 | 125 | 0 | 118 | **30002 ×33**, далее 92 разных порта |

Это прямой след бага назначения порта в `differentialUpdate` (§3.1 п. 4): когда `freePorts` пуст, все новые ноды получают порт ноды с минимальным `healthScore()` (`nodes.minByOrNull { it.healthScore() }`), а поскольку вытесненный узел из `nodes` не удаляется, порт повторяется; разные порты внутри одного цикла (154/3/2) — результат того, что про́бер параллельно меняет `latencyMs`/`failCount` у нод (запись полей `SmartNodeState` идёт без лока балансировщика) и `minByOrNull` возвращает то другую ноду.

### 5.3 `/status` (снят ~21:33Z)

```json
{
  "leader": {"remarks":"🇩🇪 ♾️ Germany | TCP-2","port":30041,"latencyMs":145,"failCount":0,
             "protocol":"vless","server":"189.24.82.215","isAvailable":true,"lastProbeOk":true},
  "standbys": [30134, 30133, 30205, 30154, 30046, 30136, 30093, 30123],   // 8 шт., 258…381 ms
  "stash": [],                                                            // тёплый пул пуст
  "cold": 247,
  "recruiter": {"worstStandbyRTT":381,"stashSize":0},
  "pool": {"total":256,"available":256,"inCooldown":0,"activeConnections":1,"baselineLatencyMs":230},
  "probe": {"total":256,"probed":206,"unprobed":50,"alive":25,"dead":181,"aliveRatio":0.1,
            "failStages":{"budget":76,"tls":105},"testUrls":["https://www.gstatic.com/generate_204"]},
  "subUpdate": {"cycle":8,"active":false,"attempts":25,"blacklist":24,"lastVia":"none",
                "lastResultAt":1798750710266},                              // = 2026-12-31T20:58:30Z
  "memory": {"javaHeapMb":14,"nativeHeapMb":15}
}
```

- `pool.total = 256` = 1 лидер + 8 стендби + 247 холодных → пул **заполнен до лимита 256** и не растёт;
- `stash = 0` (после обновления `clearWarmStash()`, затем рекрутёр снова набирает — в `logcat` `00:51–00:53` видны `📦 [Recruiter] Добавлена в Тёплый пул … 4/23`);
- `probe`: `alive=25`, `dead=181` (105 `tls` + 76 `budget`), `unprobed=50`;
- `subUpdate.lastResultAt` = `20:58:30Z` — это финиш цикла #8 (неудачная попытка `import sub`), т.е. `/status.subUpdate` показывает **последний завершённый** цикл.

### 5.4 Коллизии портов и «сколько портов реально в пуле»

- 256 нод пула → **178 уникальных портов**; дубли: `30002` ×33, `30004` ×18, `30169` ×30 (81 нода на 3 портах);
- 247 холодных нод → 169 уникальных портов (те же три коллизии);
- `failCount`: 255 нод с `0`, 1 нода с `1` → `isDead()` (`failCount ≥ 24`) практически всегда `false`; строки `удалено мертвых: 106…152` — это отсечение по лимиту `updatedNodes.size < maxPortLimit`, а не признак мёртвости;
- холодный пул: `probed` 197 из 247, `lastProbeOk=true` у 16, `latencyMs > 0` у 16, 50 нод ни разу не пробовались.

### 5.5 Слушатели ядра (`/proc/net/tcp{,6}`)

- `tcp`: 257 LISTEN — `10807` (direct socks) + **256 портов 30001…30256 подряд** (из стартового конфига `16:53:58`);
- `tcp6`: 2 LISTEN — `10808` (dispatcher), `29998` (status).

Вывод: ядро слушает полный диапазон 30001…30256, но в памяти пула сейчас 178 уникальных портов → у ~78 нод нет «своего» порта в ядре; лидер (30041) и стендби (30046, 30093, 30123, 30133, 30134, 30136, 30154, 30205) ходят через те outbound'ы, которые были привязаны к этим портам в конфиге 16:53.

### 5.6 Наблюдение вне контура T15 (TV-приложение)

В `logcat` видны циклы от **другого приложения** `com.v2ray.ang.tv:tasks` (PID 7466): `01-01 00:34:00` `Цикл #25 подписка 'online l'`, `00:49:00` `Цикл #26` — примерно каждые 15 минут; каждый раз `↩️ [SubUpdate] Прямой ответ отклонён: code=SSLHandshakeException nodes=0 → пробую через ноды пула` → `↩️ [EphemeralPool] Порты пула/диспетчера заняты — скрытое ядро не поднимаем` → `❌ [SubUpdate] Все рабочие ноды перебраны (0 из 0, ЧС 0)`. У TV-приложения свой процесс и свой MMKV (снимок пула fdroid ему не виден), VPN-TV выключен; на пул fdroid это не влияет (PID 22820 не перезапускался). Отдельное наблюдение оркестратору (лишний трафик/логи TV), к T15 не относится.

### 5.7 Что на устройстве НЕ подтвердилось

- «мягкий перезапуск ядра» при обновлении подписки — нет ни в коде, ни в логах;
- «удержано живых > 0» — ни одного случая за ~5 часов наблюдения (лимит всегда заполнен);
- рост `pool.total` выше 256 — нет.

## §6 Ответ на вопрос владельца

**Коротко:** автообновление подписки сейчас **не перезапускает ядро и не пересобирает конфиг**. Раз в час (по умолчанию, `smartPoolSubUpdateInterval` пуст) `SmartPoolSubAutoUpdater` получает подписки каскадом (direct → через ноды пула → эфемерный пул), заменяет список серверов подписки в MMKV и зовёт `SmartPoolManager.onProxiesUpdated` → `SmartPoolBalancer.differentialUpdate`. Тот **пересобирает пул только в памяти**: совпавшие по хэшу ноды остаются на своих портах (сохраняя latency/failCount/пробы), новые получают порт из свободных, а «Стакание» (старый код удержания отсутствующих в подписке нод) удерживает старую ноду, только если `!isDead` и `pool.size < maxPortLimit`. При лимите 256 (стенд) лимит всегда заполнен, поэтому `удержано живых = 0`, а старые ноды просто выбрасываются (`удалено мертвых: 106…152`) — **накопления нет**, пул всегда 256. Если же подписка даст меньше 256 нод, старые живые ноды добьют пул до 256 — вот это и есть «стакание» (ограничено лимитом 256 = порты 30001…30256). А главное: **ядро (Xray) остаётся на конфиге последнего старта** — `built multi-inbound config` после обновлений не было (последний в `16:53:58`), порты `in-30001…in-30256` не менялись, и поэтому новый пул «врёт»: у ~78 из 256 нод порт занят другим узлом (30002 ×33, 30004 ×18, 30169 ×30) из-за бага назначения порта (вытесненная нода не удаляется из `nodes`, и все новые ноды получают её порт). Холодный пул — это просто `nodes` минус лидер и 8 стендби (отдельного кэпа нет), тёплый пул (`warmStash`, ≤23) при обновлении сбрасывается целиком. То есть «замены и дополнения холодного пула» как механизма нет: есть замена in-memory + отсутствие пересборки ядра + коллизии портов; «мягкого перезапуска» тоже нет.

| Вопрос владельца | Что фактически |
|---|---|
| Мягко перезапускает ядро? | **Нет.** Ни `CoreServiceManager.reloadCore` (private, только на network handover), ни `LauncherManager.restartService` из пути обновления подписки не вызываются; в логах после `16:53:58` нет ни `starting session`, ни `built multi-inbound config` |
| Дополняет пул новыми нодами? | **Да, в памяти.** matched (по `SmartNodeHasher.computeNodeHash`) сохраняют порт и состояние; новые получают порт (свободный, иначе порт «вытесненной» ноды) |
| Выгоняет старые ноды в холодный пул? | **Нет.** Отсутствующие в подписке ноды либо удерживаются в пуле как обычные холодные (если есть место: `!isDead && size < limit`), либо удаляются совсем (`prunedDeadCount`). Отдельного «архива/холодного списка» нет |
| Накапливается ли пул? | **Нет, выше `smartPoolPortLimit` (256) не растёт**; но при `кандидатов < лимита` старые живые ноды добивают пул до лимита (до 256) — до первого обновления, где новых хватит |
| Сколько занимают старые ноды? | На стенде при лимите 256 и подписке 245–283 нод: всегда `удержано живых: 0` — старые не занимают места; занимают место **дубли портов**: 81 нода на 3 портах (порты 30002/30004/30169) |
| Что с ядром и портами? | Ядро слушает 30001…30256 из стартового конфига; новых `in-3000X` в ядре не появляется, старые не исчезают; диспетчер 10808 ведёт на `leader.localPort`, который в ядре указывает на **старую** ноду |
| Что с `activeLeader`/`standbys`? | Пересчитываются: выживший лидер по hash → иначе первый доступный standby → иначе первая нода с `latency > 0`; `standbys` = до 8 нод с `latency > 0`, отсортированы по RTT |
| Что с холодным пулом? | `getColdCandidates()` = `nodes` − лидер − `standbys` (247 на стенде); перемеряется про́бером (батчами 1…8 за цикл 20 с, полный обход ~59 мин) и рекрутёром (`warmStash` ≤ 23, cutoff-проба) |

## §7 Варианты решения и рекомендация

Цель владельца: «замена и дополнение холодного пула, переиспользовать холодный пул, чтобы не настакивать». С учётом фактов (§4, §5) задача распадается на три независимых изменения; рекомендую все три, в порядке приоритета:

### Вариант A (рекомендуемый) — детерминированная раскладка портов + вытеснение «старых» первыми

1. **Порты — позиционные, состояние — по хэшу.** В `differentialUpdate` строить итоговый список `survivors + newcomers`, затем **переприсвоить порты по индексу**: `localPort = BASE_POOL_PORT + i` (как в конструкторе `SmartPoolBalancer` и в `buildMultiInboundConfig`). `SmartNodeState` (latency/failCount/probe*/hash) переносится по hash, а не по порту. Это одним движением убирает и коллизии (`30002` ×33 и т.п.), и расхождение «порт в пуле ≠ порт в конфиге».
2. **Явное вытеснение:** если новых больше, чем свободных слотов, удалять из списка кандидатов на вытеснение **сначала** ноды, отсутствующие в подписке («старые»), затем ноды с худшим `healthScore()` (учитывая `isDead`, `failCount`, `lastProbeOk`); вытесненный узел удалять из `nodes` (сейчас он остаётся и порт назначается повторно).
3. **Порядок и приоритет:** совпавшие (matched) → новые (в порядке подписки) → удержанные старые (только если `newCount < limit`, только `isAvailable() && latencyMs > 0 && lastProbeOk`, не больше `limit − newCount`, помечены флагом `isStale = true` и вытесняются первыми при следующем обновлении). Так «стакание» остаётся, но оно ограничено пулом и вытесняется первым же приходом новых нод — это и есть «переиспользование холодного пула без накопления».
4. **Лог и телеметрия:** в `[Сверка нод]` добавить `вытеснено: X (старых: Y, по health: Z)`, `уникальных портов: P`; в `/status.pool` — `distinctPorts`, `stale` (аддитивно, старые ключи не менять).

### Вариант B — пересборка конфига ядра при смене состава (обязательный, иначе A не виден ядру)

- `differentialUpdate` уже возвращает `Boolean` (изменилось ли что-то существенно; сейчас результат игнорируется в `onProxiesUpdated`). Нужно: если вернулось `true` (или если изменился `localPort`-набор/маппинг) и ядро запущено и выбранный профиль — SMART_POOL, то **перезагрузить конфиг ядра**: либо `LauncherManager.restartService` (полный перезапуск службы: `stopService` → 500 мс → `startService`, как кнопка «Перезапустить» в уведомлении), либо, предпочтительнее, «мягкая» перезагрузка — сделать публичный вход в `CoreServiceManager` (например, `fun reloadCoreForConfigChange(): Boolean`, который уже существующий `private reloadCore()` использует: `coreController.stopLoop()` + `launchCore(..., isReload = true)` без остановки службы/VPN-интерфейса). Тогда новые `in-3000X` появляются в ядре сразу, VPN не поднимается заново, а `onCoreStarting/onCoreStarted` пересоздадут сессию пула — важно: при `reloadCore` `startSession` пересоздаст балансировщик с нуля (порты 30001+i по кандидатам) и **сотрёт прогретые состояния**; поэтому предпочтительнее не создавать новую сессию, а пересобрать только конфиг ядра по текущему `candidates`-списку (т.е. вызвать `CoreConfigManager.getV2rayConfig` → `coreController.startLoop(newContent, tunFd)` без `SmartPoolManager.onCoreStarting`), либо согласовать, что пересоздание сессии допустимо (это ~10–30 с на первый обмер, но пул сразу корректный).
- Быстрый путь (`hashes` совпали, вернулось `false`) перезапуск не делает — это сохранит «мягкость» при обновлении без изменения состава.

### Вариант C — не перезапускать ядро, а ограничиться «правильной» раскладкой

- Если перезапуск/перезагрузка ядра при обновлении подписки нежелательны (обрыв соединений, мигание VPN), то минимальное лечение: детерминированная раскладка портов (A.1) + **запрет менять состав работающего пула без перезапуска ядра**: новые ноды в горячую часть не пускать до рестарта, а помечать как «pending» (или, наоборот, при первом же обновлении с изменением состава делать один плановый рестарт, например через 2–3 с после обновления). Это компромисс; рекомендую A+B, а C — как fallback, если рестарт ядра признают нежелательным.

### Сопутствующее (в том же плане, мелкое)

- `onProxiesUpdated(subscriptionId)` — аргумент **не используется**; либо убрать параметр, либо использовать для лога/ограничения области (сейчас обновление любой подписки пересверяет пул по всем группам).
- `SmartPoolNodeFilter.filterAndDeduplicate` логирует `[Filter]` на каждый вызов — при обновлениях это лишний шум; не трогать в рамках T15.
- `SmartNodeState.isDead()` игнорирует `now`/`NODE_DEADLINE_MS` — для «Стакания» стоит учитывать `lastProbeOk == false && failCount >= 3` как кандидата на вытеснение (это делает `healthScore`), отдельный срок жизни не обязателен.
- TV-приложение (`com.v2ray.ang.tv:tasks`) каждые ~15 минут пытается обновить подписку и падает (наблюдение §5.6) — отдельная задача, если оркестратор решит.

### Тесты (§7, что добавить)

- JVM-юнит-тесты `SmartPoolBalancerTest`: (1) лимит заполнен + новых N → все порты уникальны и равны 30001…30001+limit−1; (2) подписка даёт меньше лимита → старые живые удержаны в пределах лимита и помечены stale, при следующем обновлении вытесняются первыми; (3) `isDead` (failCount 24) не удерживается никогда; (4) matched сохраняет latency/failCount→0/cooldown, новые — свежие; (5) fast path: hash-список совпал → возврат `false`, порты не меняются; (6) детерминизм: одинаковый вход → одинаковый mapping портов.
- `SmartPoolManagerEmptyPoolTest`/`SmartPoolSubAutoUpdaterTest`: обновление подписки с изменением состава вызывает перезагрузку конфига (проверять через подменяемый колбэк/сеам), с неизменным составом — нет.
- `SmartPoolStatusProbeSectionTest`-подобный тест на новые ключи `/status` (если добавляем `distinctPorts`, `stale`).

## §8 План этапа 2: T15-1 … T15-7

| # | Файлы | Что меняем | Проверки | Риски | Откат |
|---|---|---|---|---|---|
| **T15-1** | `smartpool/SmartPoolBalancer.kt` (`differentialUpdate`, `SmartNodeState` + `var isStale: Boolean = false`) | Позиционная раскладка портов (`port = BASE_POOL_PORT + index` по итоговому списку), вытеснение отсутствующих-в-подписке первыми, затем по `healthScore()`; удержание старых только при `newCount < limit` и `isAvailable() && latencyMs > 0 && lastProbeOk`, с `isStale = true`; убрать повторное назначение порта вытесненной ноды; в `[Сверка нод]` добавить `вытеснено`, `уникальных портов` | JVM-тесты `SmartPoolBalancerTest` (см. §7), `./gradlew :V2rayNG:app:testFdroidDebugUnitTest --tests '*SmartPoolBalancer*'` | Меняет поведение пула при каждом обновлении подписки; если ядро не перезапускать (без T15-2) — маппинг в ядре всё равно старый (см. T15-2) | `git revert` коммита T15-1; поведение возвращается к прежнему (включая коллизии портов) |
| **T15-2** | `core/CoreServiceManager.kt` (новый публичный `fun reloadCoreForPoolChange(): Boolean`), `smartpool/SmartPoolManager.kt` (`onProxiesUpdated`: если `differentialUpdate` вернул `true` и пул активен и профиль SMART_POOL выбран → попытка перезагрузки конфига через колбэк/`CoreServiceManager`) | Пересборка multi-inbound конфига и перезапуск loop ядра без остановки службы/VPN (через существующий `private reloadCore()`); **не** вызывать `onCoreStarting`/новый `startSession` (сохранить прогретые состояния) — пересобрать только конфиг (`CoreConfigManager.getV2rayConfig` → `coreController.startLoop(newContent, tunFd)`), уточнить у оркестратора (§10 В-1) | `SmartPoolSubAutoUpdaterTest`-подобный тест на вызов колбэка; на устройстве — лог `built multi-inbound config` после обновления подписки, `/proc/net/tcp` без дублей, трафик через 10808 | Кратковременный обрыв активных соединений при перезагрузке loop; риск гонки с `SmartPoolManager.stop()` (нужен флаг/лок) | `git revert`; до появления T15-2 T15-1 безопасен и сам по себе |
| **T15-3** | `smartpool/SmartPoolStatusServer.kt` (`buildStatusJson`: `pool.distinctPorts`, `pool.stale`, `pool.duplicatePorts` — аддитивно) + тест `SmartPoolStatusProbeSectionTest` | Наблюдаемость: видно, что пул не «настакан» и портов ровно столько, сколько нод | `--tests '*SmartPoolStatus*'`; на устройстве `GET /status` | Нет (аддитивные ключи) | `git revert` |
| **T15-4** | `smartpool/SmartPoolManager.kt` (`onProxiesUpdated`), `ui/main/MainViewModel.kt`, `ui/server/ServerSmartPoolActivity.kt`, `handler/AngSubscriptionUpdater.kt` | Убрать неиспользуемый параметр `subscriptionId` либо использовать его в логе/ограничении области; лог `proxies updated` дополнить `scope/cand/pool` | компиляция + существующие тесты | Мелкий рефакторинг сигнатур (4 вызывающих) | `git revert` |
| **T15-5** | `smartpool/SmartPoolRecruiter.kt` / `SmartPoolProber.kt` (без изменения логики) | Документировать/проверить, что `clearWarmStash()` при обновлении + `triggerRecruitment(isCritical = true)` не оставляет ссылок на вытесненные ноды в `warmStash` (проверка тестом `SmartPoolRecruiterTest`) | `--tests '*SmartPoolRecruiter*'` | Низкий | `git revert` |
| **T15-6** | `docs/` | Обновить отчёт/состояние по итогам этапа 2 (T15-1…T15-5) | — | Нет | — |
| **T15-7** | устройство `ca8fcf7` | Приёмка по §9 | см. §9 | — | — |

Ограничения clean-core соблюдаются: в плане нет `POLICYGROUP|policyGroup`, `res/layout`, `*Binding`, `BaseActivity`, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `VpnService.protect()`, `println(`; geo-ассеты и редактор routing-ruleset'ов не возвращаются; правки — только `smartpool/`, `core/CoreServiceManager.kt`, `handler/AngSubscriptionUpdater.kt`, `ui/...` вызовы и тесты.

## §9 План приёмки на `ca8fcf7` (этап 3)

Предусловие: установлена сборка с T15-1/T15-2; VPN вкл, пул `Overseas Auto` (лимит 256), fdroid 2.4.10+ на переднем плане; локальный HTTP-сервер на ПК (поднимает приёмочный агент) с двумя разными `sub.txt`, доступный устройству через `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`.

1. **Базовая точка.** `GET /status` (через временный `adb forward tcp:29998 tcp:29998`, затем `--remove-all`): зафиксировать `pool.total`, `leader.port`, `cold`, `stash`, `pool.distinctPorts` (новый ключ), `pool.stale`; `adb shell cat /proc/net/tcp` — число LISTEN в 30001…30256; `/log` — последняя строка `[Сверка нод]` и `built multi-inbound config`.
2. **Подписка A (256+ нод, состав A).** Подменить `sub.txt` на сервере, в приложении инициировать обновление подписки (ручное меню обновления — **тапы делает приёмочный агент**, этап 3), либо дождаться часового `AutoUpdater` (в логе `🔄 [AutoUpdater] Таймер сработал`). Ожидаем: `📋 [Подписка] Распарсено N узлов`, `🔍 [Сверка нод] В пуле: 256 нод (совпало: X, новых: Y, удержано живых: 0, удалено мертвых: Z)`, `вытеснено …`, `SmartPool: proxies updated`; **`built multi-inbound config: nodes=256 …` после строки `proxies updated`** (T15-2); `pool.total == 256`; `distinctPorts == 256`; в `/proc/net/tcp` ровно 256 LISTEN 30001…30256; в логе `➕ [Новый узел] … port=N` — **разные порты** (нет «×154 на одном порту»); LEADER и трафик: `curl` через SOCKS 10808 (устройство → `adb forward tcp:10808 tcp:10808`? нет — 10808 слушает на 127.0.0.1 устройства, проверять с устройства: `adb shell` + `curl`/`toybox` недоступен → использовать проверку с ПК через `adb forward tcp:10808 tcp:10808` для SOCKS: `curl --socks5 127.0.0.1:10808 …`). Проверить, что задержка/ответ идут (204/200), и что `leader.port` в `/status` совпадает с inbound'ом ядра.
3. **Подписка B (меньше лимита, например 50 нод).** Обновить подписку на вариант B. Ожидаем: `совпало` + `новых` ≈ 50, `удержано живых` ≤ 256−50 (у нас при `limit=256`), `pool.stale > 0`, `pool.total == 256` (не больше), `distinctPorts == 256`, старые ноды в конце списка с `isStale`. Затем вернуть подписку A → `stale`-ноды вытесняются первыми (`вытеснено (старых: …)`), `pool.total == 256`.
4. **Повторить A→B→A 2–3 раза** и убедиться: `pool.total` не растёт, `distinctPorts`=256, `stale` не накапливается (> 0 только при `newCount < limit`), нет дубликатов портов в `/status`, нет дублирующихся `in-3000X` в ядре (`/proc/net/tcp` всегда 256 в диапазоне).
5. **Без изменений состава (подписка A дважды подряд).** Ожидаем: `🔍 [Сверка хэша] Хэши … идентичны`; `[Сверка нод]` либо отсутствует (fast path), либо `новых: 0`, `вытеснено: 0`; **`built multi-inbound config` отсутствует** → ядро не перезапускалось (мягкий путь).
6. **Уборка.** `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all`, вернуть подписку A, снять `/status` и `/log` в `tmp-agents/` для отчёта 95.

Учесть: локальный сервер на ПК поднимает приёмочный агент; тапы в UI — только на этапе 3 (в этапе 1 запрещены).

## §10 Вопросы оркестратору

1. **В-1 (главный).** Допустимо ли в T15-2 перезагружать конфиг работающего ядра (короткий обрыв активных TCP) при каждом обновлении подписки с изменением состава? Рекомендация: да, но «мягко» — пересобрать конфиг и перезапустить `coreController`-loop без остановки службы/VPN и без пересоздания сессии пула (иначе теряются прогретые latency/состояния). Альтернатива, если перезапуск ядра нежелателен: оставить ядро как есть, но не пускать новые ноды в горячую часть до рестарта (сложнее и хуже по UX).
2. **В-2.** Приоритет: делать T15-1 (баг коллизий портов) отдельным быстрым фиксом первым (он ломает смысл пула уже сейчас: 78 нод на 3 портах), или одним пакетом с T15-2? Рекомендация: T15-1 отдельным коммитом, T15-2 — следующим.
3. **В-3.** Порты в `differentialUpdate` делать позиционными (`30001 + index`) — это меняет поведение, при котором совпавшая нода сохраняет «свой» порт. Рекомендация: позиционные (совпадает с `buildMultiInboundConfig` и `startSession`); состояние всё равно по hash.
4. **В-4.** «Старые» ноды, удержанные при `newCount < limit`: держать их до лимита (как сейчас в коде, но с `isStale` и вытеснением первыми) или ограничить отдельным кэпом (например ≤ 32)? Рекомендация: удерживать до лимита, но вытеснять первыми — тогда пул «переиспользуется» без накопления.
5. **В-5.** `onProxiesUpdated(subscriptionId)` — параметр игнорируется: убрать или начать использовать? Рекомендация: убрать (T15-4).
6. **В-6.** TV-приложение (`com.v2ray.ang.tv:tasks`) каждые ~15 минут безуспешно дёргает подписку `online l` (§5.6) — заводить ли отдельную задачу?

## §11 Состояние для следующего агента

- **Что сделано (этап 1, этот отчёт):** рекон автообновления подписки и SmartPool по коду + факты с `ca8fcf7` (read-only). Код/ресурсы/сабмодули не менялись, коммитов/пушей нет, на устройстве только чтение; `adb forward` снят (`--remove-all`), `reverse` не поднимался.
- **Ключевые выводы для этапа 2:**
  1. `SmartPoolBalancer.differentialUpdate` (`SmartPoolBalancer.kt:251–337`): при исчерпании `freePorts` **все** новые ноды получают порт одной и той же вытесненной ноды (`nodes.minByOrNull { it.healthScore() }`, вытесненная нода не удаляется) → на устройстве 81 нода на 3 портах (`30002` ×33, `30004` ×18, `30169` ×30), 178 уникальных портов на 256 нод. Это **дефект №1**, лечится T15-1.
  2. `SmartPoolManager.onProxiesUpdated` (`SmartPoolManager.kt:130–149`) **не перезапускает ядро и не пересобирает конфиг**: `built multi-inbound config` и `starting session` после `16:53:58` отсутствуют; `/proc/net/tcp` — 256 LISTEN 30001…30256 (из стартового конфига); после обновлений подписки 17:54/18:54/19:55/20:57 ядро осталось на маппинге 16:53. Это **дефект №2** (вернее, отсутствующая функция), лечится T15-2.
  3. «Стакание» реально не срабатывает при заполненном лимите (`удержано живых: 0` каждый час, `удалено мертвых: 106…152` — это отсечение по лимиту, `isDead` = `failCount ≥ 24`, а `failCount` на устройстве 0 у 255 нод из 256). Пул не растёт выше `smartPoolPortLimit`.
  4. Аргумент `subscriptionId` в `onProxiesUpdated` не используется; область пула определяется профилем (`smartPoolTargetSubId` пуст → все группы, на стенде `raw=479 cand=321`).
  5. Про́бер/рекрутёр работают, холодный пул = `nodes` − лидер − 8 стендби (247), `warmStash` сбрасывается на каждом обновлении; `SmartNodeState` совпавших нод сохраняет latency/failCount/probe* (failCount сбрасывается в 0).
- **Артефакты:** `tmp-agents/t15-status.json` (`/status`), `tmp-agents/t15-log.txt` (`/log`), `tmp-agents/t15-procnet-tcp.txt`, `tmp-agents/t15-procnet-tcp6.txt`, вспомогательные скрипты `tmp-agents/t15-*.py`, выгрузки `tmp-agents/t15-analyze*-out.txt`.
- **Стенд после работы:** `com.v2ray.ang.fdroid` 2.4.10, VPN вкл, пул `Overseas Auto` (лидер `🇩🇪 ♾️ Germany | TCP-2`, 30041), `pool.total=256`, `cold=247`, `standbys=8`, `stash=0`; `forward`/`reverse` сняты; release `com.v2ray.ang` не тронут; дерево репозитория — только 3 новых файла (`docs/reports/94-subupdate-smartpool-recon.md`, `docs/state/t15.md`, `tmp-agents/trace-94.md`).
- **Что делать следующему агенту (этап 2):** получить ответы на §10 (в первую очередь В-1), затем T15-1 (`SmartPoolBalancer.kt` + юнит-тесты), затем T15-2 (`CoreServiceManager` мягкая перезагрузка конфига + вызов из `onProxiesUpdated`), T15-3 (аддитивные ключи `/status` + тест), T15-4 (параметр `subscriptionId`). После каждого шага — `./gradlew :V2rayNG:app:testFdroidDebugUnitTest --tests '*SmartPool*'` и XML-отчёт. Приёмка — §9 (тапы делает этап 3).