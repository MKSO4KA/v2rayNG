# 21. Разведка SP-1: SmartPool — пустые пулы на подписке из 234 нод

Этап 1 (разведка + план). Код **не правился**, gradle/make **не запускались**, телефон не трогался.
Инструменты: только чтение (`read`, `grep`, `glob`) плюс `git status/log/show` и подсчёт строк
локального дампа подписки (`docs/sub-nodes.txt`, в отчёте — только числа, ни одного хоста/ключа/URL).

Ветка `clean-core`, HEAD `6ce18ef4`. Подписка: 236 строк = 2 строки-комментария (`#profile-title`,
`#announce`) + **186 `vless://` + 33 `hysteria2://` + 15 `ss://` = 234 ноды** (пересчитано сейчас,
совпадает с `docs/BUGS.md` SP-1).

---

## 1. Резюме (ранжированные причины)

**P1 — самая вероятная (~55 %): «целевая подписка» пула оказывается идентификатором группы
самого пула (`__smart_pool_group__`), и список кандидатов становится пустым.**
`SmartPoolUiState.fromProfileItem()` подставляет `targetSubId = profile.smartPoolTargetSubId ?:
profile.subscriptionId` (`ui/server/SmartPoolUiState.kt:70`), а у нового/глобального профиля пула
`subscriptionId` = `__smart_pool_group__` (`ui/server/ServerSmartPoolActivity.kt:36-37`,
`smartpool/SmartPoolConstants.kt:15`). Дальше `CoreConfigCustomBuilder` (строка 17) и
`SmartPoolManager.onCoreStarting` (строка 163) считают `targetSub = smartPoolTargetSubId ?:
subscriptionId`, а `getValidPoolCandidates` (строки 106, 111) при непустом `effectiveSubId` читает
`MmkvManager.decodeServerList("__smart_pool_group__")` — то есть список **самой группы пула**, где
лежат только профили `SMART_POOL`. Их всех отсеивает `AutoGroupMatcher.isValidForAutoGroup`
(`smartpool/AutoGroupMatcher.kt:42-45`: `configType == SMART_POOL → false`) ⇒ **0 кандидатов** ⇒
`SmartPoolBalancer` пуст (`smartpool/SmartPoolBalancer.kt:61,76-79`) ⇒ лидер `null`, горячий пул
пуст (`:300`), тёплый пуст, холодный пуст (`:301`). Диспетчер поднимается и молча отдаёт отказ
(`smartpool/SmartPoolDispatcher.kt:183-185,229-231`) — это и есть «сбой». Лимит портов (256) тут
ни при чём — потому «даже при 256 портах». **Тот же дефект во второй двери**: глобальный пул Quick
Tile создаётся `QuickTileResolver.planGlobalPool` → `GistAutoRuleProvider.buildPoolProfile(rule)`
без `targetSubId`, и `smartPoolTargetSubId` остаётся `null`
(`smartpool/gist/GistAutoRuleProvider.kt:164`) ⇒ `?:` снова даёт `__smart_pool_group__`.
В UI при этом написано «Все группы» (`ui/server/ServerSmartPoolActivity.kt:72-73`) — подмена
невидима.

**P2 — средняя (~20 %): регресс P2/R4 — фильтр пула матчится по строке `"[TYPE] remarks"`**
(`AutoGroupMatcher.kt:35,58-62`), а битый шаблон даёт литеральный подстроковый поиск (до P2
`SmartRegexMatcher.filter` возвращал все валидные узлы, `smartpool/SmartRegexMatcher.kt:80-84`).
Якорный (`^🇩🇪`, `^Russia`) или сломанный (`DE[`) фильтр в профиле пула ⇒ 0 кандидатов ⇒ те же
пустые пулы. Прямой диф P2: `git show 25c97df5 -- …/SmartPoolManager.kt` (−
`SmartPoolNodeFilter.filterAndDeduplicate(raw, effectiveRegex)` → +
`AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)`).

**P3 — средняя (~15 %): ядро не поднимается на конфиге из 234 inbound'ов или падает на одной
«битой» ноде.** `CoreConfigManager.getV2rayConfig` ловит любое исключение генерации
(`core/CoreConfigManager.kt:26-28`), `CoreServiceManager.launchCore` при `!result.status` или
`!isRunning()` бросает `error(...)` (`core/CoreServiceManager.kt:90,99`), сообщение уходит в UI как
`StateStartFailure` — это и есть «сбой»; `SmartPoolManager.stop()` затем гасит всё (`startSession`
начинается с `stop()`, `SmartPoolManager.kt:186`). Шаблон конфига не содержит ограничений на число
inbound'ов, но 234 socks-inbound'а = 234 слушающих сокета + до 64 параллельных проб
(`SmartPoolConstants.kt:33`) — риск по FD/времени.

**P4 — не причина, а «почему не видно» (влияет на этап 3):** `LogUtil.isEnabled`
(`util/LogUtil.kt:52-55`) пропускает `INFO` только для тега `"SmartPool"`; для любого другого тега
(в т.ч. `AppConfig.TAG` = `BuildConfig.APPLICATION_ID`) порог — значение `PREF_LOGLEVEL`, по
умолчанию `warning`. Поэтому **все ключевые строки старта не пишутся в logcat**: «found N nodes»
(`core/CoreConfigCustomBuilder.kt:20`), «starting session … pool size / portLimit»
(`SmartPoolManager.kt:192`), «active leader →», «dispatcher listening», «Active Ring calibrated».
При дефолтных настройках логгеры видят только сообщения с тегом `SmartPool` (рекрутер, балансировщик).

**P5 — низкая (~10 %): масштаб/таймауты.** `BASE_POOL_PORT + i` = 30001…30234
(`SmartPoolConstants.kt:6`, `SmartPoolConfigBuilder.kt:85`) — диапазон не пересекается с
ephemeral (32768+); бенчмарк `SmartPoolResourceBenchmarkTest` на 128 нодах уже давал 1160 мс
(порог 1000 мс) — на 234 нодах генерация конфига и `fastArrivalRace` (18 нод × 1500 мс,
`SmartPoolProber.kt:67-68`) могут не уложиться в ожидания UI, но пустоту пула это само по себе не
даёт.

**Что точно НЕ является причиной (проверено):**
парсинг подписки (234 → `ProfileItem`, схемы `vless`/`hysteria2`/`ss` поддержаны,
`SmartSubFetcher.kt:84-91`, `fmt/Hysteria2Fmt.kt`, `fmt/ShadowsocksFmt.kt`, `fmt/VlessFmt.kt`);
поддержка hysteria-аутбаунда ядром (в `go.mod` xray-core `v1.260327…`, протокол `hysteria`
зарегистрирован — `infra/conf/xray.go:35,52`, `infra/conf/hysteria.go:19-33` требует `version==2`,
`CoreOutboundBuilder.kt:43-47` даёт `version=2`);
карантин (никто в проде не вызывает `quarantineNode`, кроме `SmartPoolDryRunValidator`, у которого
нет вызовов); порядок «ядро до пула» (воронка запускается `onCoreStarting` до `startLoop`, но это
штатно); балансировщик и рекрутер (логика сходится с тестами `SmartFastStartTest`,
`SmartWarmPoolFlowTest`, `SmartPoolBalancerTest`).

---

## 2. Путь SmartPool (сжатая карта, чтобы этапу 2 не перечитывать)

1. **Профиль пула.** Тип `EConfigType.SMART_POOL` (`enums/EConfigType.kt:18`). Правка/создание:
   `ui/server/ServerSmartPoolActivity.kt:33-104` → `SmartPoolUiState.toProfileItem`
   (`ui/server/SmartPoolUiState.kt:39-54`): `server=127.0.0.1`, `serverPort=10808`
   (`DISPATCHER_PORT`, `SmartPoolConstants.kt:5`), `subscriptionId` принудительно
   `__smart_pool_group__` (`ServerSmartPoolActivity.kt:102`), `smartPoolTargetSubId = targetSubId`
   (`SmartPoolUiState.kt:46`), `smartPoolPortLimit` клампится 16…1024 (`:51-53`, дефолт 256 —
   `SmartPoolConstants.kt:22`).
2. **Включение.** `LauncherManager.startService` → `service/CoreVpnService.onStartCommand` →
   `setupVpnService` → `runTun2socks` (hev → `service/TProxyService.kt:65`, socks = 10808) →
   `CoreServiceManager.startCoreLoop` → `launchCore` (`core/CoreServiceManager.kt:86-100`).
3. **Конфиг.** `CoreConfigManager.getV2rayConfig` (`core/CoreConfigManager.kt:18-29`) →
   `CoreConfigContextBuilder.build` (`core/CoreConfigContextBuilder.kt:37-39`,
   `isCustom = true`) → `CoreConfigCustomBuilder.buildV2rayCustomConfig` (`:16-24`):
   `targetSub(:17)` → `limit(:18)` → `candidates = getValidPoolCandidates(regex, targetSub)(:19)` →
   `SmartPoolConfigBuilder.buildMultiInboundConfig(ctx, candidates, limit)(:21)` →
   `ConfigResult(status=true)`.
4. **Кандидаты.** `SmartPoolManager.getValidPoolCandidates` (`SmartPoolManager.kt:105-115`):
   `effectiveSubId(:106)`, `effectiveRegex(:107-110)`, список guid'ов (`:111`: пустой subId →
   `getAllServerGuids()`, иначе `decodeServerList(subId)`), `raw = mapNotNull decodeServerConfig` →
   `AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)(:114)`.
   Фильтрация: `isValidForAutoGroup` (не `SMART_POOL`/`CUSTOM` + `isValidProxyNode`) → regex по
   `"[TYPE] remarks"` → дедуп по `extractPhysicalEndpointKey` (`SmartPoolNodeFilter.kt:44-70`).
5. **Мульти-inbound конфиг.** `SmartPoolConfigBuilder.buildMultiInboundConfig` (`:40-129`):
   `filterAndDeduplicate(:45)` → `filterNot isQuarantined(:46)` → `take(maxPorts)(:47)` → шаблон
   `assets/v2ray_config.json` (`inbounds[0]` — socks 10808 noauth) → `inbounds.clear(:59)` → на
   каждую ноду socks-inbound `in-3000x` на `127.0.0.1:3000x` с `auth=password`
   (`accounts=[ang_internal_pool, UUID сессии]`), `udp=true`, sniffing (:85-116) → outbound
   `out-3000x` через `CoreOutboundBuilder.convert(:117)` → routing-правило
   `inboundTag→outboundTag(:121)` → в конце `direct`/`block` + PRIVATE_IP (:122-128).
6. **Сессия.** `SmartPoolManager.onCoreStarting` (`:161-168`): `targetSub(:163)` →
   `getValidPoolCandidates(regex, targetSub)(:164)` → `startSession(candidates, profile, true)`
   (`:181-227`): `stop()`, `activeProfile`, `limitedCandidates = candidates.take(portLimit)(:191)`,
   `SmartPoolBalancer(limitedCandidates, portLimit)`, `SmartPoolDispatcher` на 127.0.0.1:10808,
   `SmartPoolProber`, `SmartPoolRecruiter`, `SmartPoolStatusServer` (29998). Затем
   `coreController.startLoop(result.content, tunFd)(:98)` → `isRunning()(:99)` → `onCoreStarted()(:100)`.
7. **Балансировщик.** `SmartPoolBalancer.init` (`:60-80`): история, `filterAndDeduplicate` +
   `take(maxPortLimit)(:61)`, порты `30001+i`, `activeLeader = nodes[0](:77)` — даже без
   измеренной задержки, `standbys` — только с `latencyMs > 0(:79)` (на первом старте пуст).
   Горячий = `getHotNodes` (`:300`), тёплый = `recruiter.warmStash` (кап 23,
   `SmartPoolConstants.kt:34`), холодный = `getColdCandidates` (`:301`).
8. **Пробы.** `SmartPoolProber.start` (`:55-63`): `probeDirectBaseline` → `fastArrivalRace`
   (первые 18 нод, таймаут 1500 мс, `:67-68`) → `probeActiveRing` → `probeLoop`
   (`probeIntervalMs` из `smartPoolInterval`, «20s» → 20000, `SmartPoolSubAutoUpdater.kt:99-113`).
   Проба — `probeLocalSocks` (`:229`): SOCKS5 user/pass к `127.0.0.1:3000x`, целевой URL
   `TEST_URL_FALLBACK` (gstatic 204, `SmartPoolConstants.kt:19`) либо `GistPoolResolver.resolveTestUrls`.
9. **Рекрутер.** `SmartPoolRecruiter.start` (`:31-38`): интервал = `probeIntervalMs/4` (5000 мс),
   `runColdRecruitPass` батчами по 8 (критично — 64, `SmartPoolConstants.kt:33`).

> Замечание к промпту этапа: файлов `SmartFastStart*.kt` / `SmartWarmPoolFlow*.kt` в исходниках
> **нет** — FastStart и тёплый пул живут внутри `SmartPoolProber.kt` (`fastArrivalRace`, :67-90) и
> `SmartPoolRecruiter.kt` (`warmStash`, `runColdRecruitPassWithCutoff`). Одноимённые файлы есть
> только в тестах (`SmartFastStartTest.kt`, `SmartWarmPoolFlowTest.kt`).

---

## 3. Находки с доказательствами

### F-A (P1). «Целевая подписка» пула = `__smart_pool_group__` ⇒ 0 кандидатов

```kotlin
// ui/server/SmartPoolUiState.kt:66-70
val assignedSubId = profile.subscriptionId.ifBlank { fallbackSubId }
…
targetSubId = profile.smartPoolTargetSubId ?: profile.subscriptionId,
```

```kotlin
// ui/server/ServerSmartPoolActivity.kt:36-37  (новый профиль: editGuid пустой)
initialConfig = MmkvManager.decodeServerConfig(editGuid) ?: ProfileItem.create(EConfigType.SMART_POOL).apply {
    subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
}
```

```kotlin
// smartpool/SmartPoolManager.kt:105-114
val effectiveSubId = targetSubId ?: activeProfile?.smartPoolTargetSubId
…
val allGuids = if (effectiveSubId.isNullOrBlank()) getAllServerGuids() else MmkvManager.decodeServerList(effectiveSubId)
val raw = allGuids.mapNotNull { MmkvManager.decodeServerConfig(it) }
return AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)
```

Цепочка: «Импорт → SmartPool вручную» (`MainActivity.kt:189-204`) передаёт `subscriptionId`
выбранной группы и **пустой** `guid` → `initialConfig` — заготовка с
`subscriptionId = __smart_pool_group__` и `smartPoolTargetSubId = null`
(`ProfileItem.kt:78`) → `fromProfileItem` (`SmartPoolUiState.kt:70`) подставляет
`targetSubId = "__smart_pool_group__"` → `saveSmartPool` пишет это в
`smartPoolTargetSubId` (`SmartPoolUiState.kt:46`, `ServerSmartPoolActivity.kt:102-103`).
При подключении `CoreConfigCustomBuilder.kt:17` и `SmartPoolManager.kt:163` резолвят
`targetSub = "__smart_pool_group__"`, а `getValidPoolCandidates` читает
`decodeServerList("__smart_pool_group__")` — а это **список группы SmartPool**: его наполняет
`reconcileSmartPoolProfiles` (`SmartPoolManager.kt:88-92`) только guid'ами профилей `SMART_POOL`.
Каждый такой профиль отсеивается `AutoGroupMatcher.isValidForAutoGroup`
(`AutoGroupMatcher.kt:42-45`: `configType == SMART_POOL → false`) ⇒ `candidates = emptyList()`.

Последствия ровно как в описании SP-1:
- `buildMultiInboundConfig` получает 0 нод → `inbounds` пуст (`SmartPoolConfigBuilder.kt:47,59`);
  конфиг валиден (только `direct`/`block`), ядро стартует, `isRunning()` = true;
- `startSession([], profile)` → `SmartPoolBalancer.init` → `nodes` пуст (`SmartPoolBalancer.kt:61`)
  → блок `if (nodes.isNotEmpty())` (:76) не выполняется → `activeLeader = null` ⇒ `getHotNodes()` =
  `[]` (:300), `warmStash` = ∅, `getColdCandidates()` = `[]` (:301) — **все три пула пусты**;
- диспетчер на 10808 поднят, но `getActiveLeader()` = null → `targetNode ?: break`
  (`SmartPoolDispatcher.kt:183-185`) → клиенту уходит `0x05 0x05` (`:229-231`) → «сбой» при
  любой попытке открыть сайт/измерить задержку;
- UI показывает «Все группы» (`ServerSmartPoolActivity.kt:72-73`: `targetSubId` не совпадает ни с
  одной подписью → fallback `"Все группы"`), превью-список «Matched» тоже 0
  (`:46-52`, тот же `decodeServerList("__smart_pool_group__")`).

**Вторая дверь в тот же дефект:** глобальный пул Quick Tile —
`QuickTileResolver.planGlobalPool` (`service/QuickTileResolver.kt:88-91`) вызывает
`GistAutoRuleProvider.buildPoolProfile(globalRule(regex, snapshot))` без `targetSubId`
(дефолт `""`), а `buildPoolProfile` пишет поле только при непустом значении:
`if (targetSubId.isNotBlank()) profile.smartPoolTargetSubId = targetSubId`
(`GistAutoRuleProvider.kt:164`). У нового профиля поле остаётся **`null`** ⇒ `?:` в
`CoreConfigCustomBuilder.kt:17` / `SmartPoolManager.kt:163` даёт `subscriptionId`
(`= __smart_pool_group__`) ⇒ снова 0 кандидатов.
(Авто-группы подписки этим не поражены: `ensureSmartPoolRulesFor(subId)` передаёт непустой
`subId` — `GistAutoRuleProvider.kt:345`; T4-путь `GistSyncManager.syncRulesToSmartPool` пишет
`smartPoolTargetSubId = rule.sourceGroup` = `""` — пустая строка, не `null`, поэтому там
`?`/`decodeServerList` не срабатывает: `GistRuleItem.kt:11`, `GistSyncManager.kt:96`.)

### F-B (P2). Фильтр пула применяется к `"[TYPE] remarks"` и имеет литеральный fallback (R4)

```kotlin
// smartpool/AutoGroupMatcher.kt:35,58-62
fun profileHaystack(profile: ProfileItem): String = "[${profile.configType.name}] ${profile.remarks}"
…
val haystack = profileHaystack(profile)
return regex?.containsMatchIn(haystack) ?: haystack.contains(processedRegex, ignoreCase = true)
```
Диф P2 (`git show 25c97df5 -- …/SmartPoolManager.kt`) заменил
`SmartPoolNodeFilter.filterAndDeduplicate(raw, effectiveRegex)` (→ `SmartRegexMatcher.filter`,
сравнение с `remarks`, `SmartRegexMatcher.kt:80-84`) на
`AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)`.
Следствия для живого профиля: шаблоны с якорем начала (`^🇩🇪`, `^Russia`, `^Germany`) не совпадают
(строка начинается с `[VLESS] `/`[HYSTERIA2] `/`[SHADOWSOCKS] `), а битый шаблон (`DE[`) даёт
литеральный поиск и обычно 0 совпадений (до P2 — все узлы). «Правильные» Gist-правила вида
`^(?=.*{flag:RU})…` (`gist/GistRuleParserTest.kt:19`) при этом работают.

### F-C (P4). Стартовые логи SmartPool невидимы при дефолтном `loglevel`

```kotlin
// util/LogUtil.kt:52-55
private fun isEnabled(priority: Int, tag: String = ""): Boolean {
    if (priority < Log.INFO && !BuildConfig.DEBUG) return false
    if (tag == "SmartPool") return priority >= Log.INFO
    return priority >= minPriority()          // PREF_LOGLEVEL, дефолт "warning" → Log.WARN
}
```
`LogUtil.i(AppConfig.TAG, …)` (`AppConfig.kt:8` — тег = applicationId) при дефолтных настройках
**не выводится**. Значит в logcat нет: `CoreConfigCustomBuilder.kt:20` («found N nodes»),
`SmartPoolManager.kt:192` («pool size … portLimit»), `:202,208`, `SmartPoolProber.kt:198`
(«Active Ring calibrated»). Есть только теги `SmartPool` (балансировщик/рекрутер/faststart).
Отсюда «почему-то» в описании бага и требование к этапу 3 поднять `PREF_LOGLEVEL` до `info` или
смотреть отдельный лог (см. I1, I3).

### F-D. Нет раннего выхода и предупреждения при 0 кандидатов

`SmartPoolManager.startSession` (`:181-192`) принимает пустой список, логирует `pool size: 0`
(INFO с тегом `AppConfig.TAG` → не видно, F-C) и поднимает диспетчер/пробы/статус-сервер;
`SmartPoolConfigBuilder` молча отдаёт конфиг с 0 inbound'ов. Ни одного `WARN`/`ERROR` про пустой
пул в коде нет — пустоту видно только через `SmartPoolStatusServer` (`/status`, порт 29998,
`SmartPoolStatusServer.kt:73-137`) или через отказ соединений.

### F-E. Пути «сбоя» через старт ядра (P3)

`CoreServiceManager.launchCore` (`:87-100`): `error(...)` на `!result.status` (:90) и на
`!isRunning()` (:99); `startCoreLoop` ловит исключение, пишет
`LogUtil.e(AppConfig.TAG, "StartCore-Manager: …")` (ERROR виден), шлёт
`MSG_STATE_START_FAILURE` → `MainViewModel.kt:59` показывает `toastError` («сбой» в UI) и
`updateRunningState(false)`; `CoreVpnService.startService` → `stopAllService()` →
`CoreServiceManager.stopCoreLoop()` → `SmartPoolManager.stop()` гасит сессию.
Любое исключение при генерации конфига ловится в `CoreConfigManager.kt:26-28` и отдаётся
`status=false` → снова `error(...)` в `launchCore`. Реальные кандидаты на исключение при 234
нодах: `NumberFormatException` в `toOutbound*` (`profileItem.serverPort.orEmpty().toInt()`,
`CoreOutboundProtocolBuilder.kt:15,29,43,61,80,95,131`) и сбой парсинга xray-конфига с 234
inbound'ами. Проверка на устройстве — N3.

### F-F. Масштаб и ресурсы (P5)

- Порты пула: `30001 … 30001+limit-1` (`SmartPoolConfigBuilder.kt:85`, `SmartPoolBalancer.kt:62`).
  С лимитом 256 это 30001…30256; `limit = min(256, 234) = 234` → 30001…30234. Конфликта с
  ephemeral-диапазоном (обычно 32768+) нет.
- 234 socks-inbound'а = 234 слушающих сокета в процессе приложения (xray — in-process через
  gomobile) + до 64 параллельных проб (`SmartPoolConstants.kt:33`), каждая проба — 2–3 сокета.
  Итого ~400–600 FD — упирается в `RLIMIT_NOFILE` только на очень старых сборках; на API 30
  ожидается 32768.
- Время: бенчмарк на 128 синтетических нодах уже показывал 1160 мс против порога 1000 мс
  (`SmartPoolResourceBenchmarkTest.kt:52-53`); на 234 реальных нодах с `extra`/`fm` JSON
  генерация конфига и сериализация ~350–600 КБ JSON могут занять секунды.
- `fastArrivalRace` берёт первые 18 нод (`SmartPoolProber.kt:68`) — если в списке первыми идут
  «мёртвые» или hysteria2-ноды, первый лидер появится позже, но пул от этого не станет пустым.

### F-G. Парсинг 234 нод — в порядке (проверено)

236 строк = 2 комментария + 186 `vless` + 33 `hysteria2` + 15 `ss`. Разбор:
`SmartSubFetcher.parseNodesFromText` (`:72-93`) → `VlessFmt.parse` (требует непустой `rawQuery`,
`:17`), `Hysteria2Fmt.parse`, `ShadowsocksFmt.parse` (SIP002/legacy). `hysteria2` даёт
`security=tls`, `network=hysteria`, `obfsPassword`, `portHopping`, `pinnedCA256` — всё это
поддержано `CoreOutboundTransportBuilder.kt:96-116`; `hysteria`-аутбаунд поддержан ядром
(`infra/conf/xray.go:35,52`, `hysteria.go:19-33`). Дедуп по
`extractPhysicalEndpointKey` (`SmartPoolNodeFilter.kt:44-56`): ключ
`proto://host:port#u=… #k=publicKey?/sni?/host?` — схлопывает только реальные двойники
(одинаковые host:port:uuid:pubkey, коих в подписке есть: один хост несколько раз с разными
портами/ключами) ⇒ ожидаем 200–230 уникальных кандидатов, но не 0.
Шаблон `assets/v2ray_config.json`: один socks-inbound (10808, noauth) — из него строится каждый
`in-*` (`SmartPoolConfigBuilder.kt:87-116`), `userLevel: 8` ядро принимает (он есть и в обычном
конфиге).

---

## 4. План

### Инфраструктура и наблюдаемость

**I1.** `smartpool/SmartPoolManager.kt`, `getValidPoolCandidates` (:105-115).
Добавить **одну** `LogUtil.i(SmartPoolConstants.TAG, …)` строку с `effectiveSubId`,
`effectiveRegex`, `raw.size`, `candidates.size` (тег `SmartPool`, не `AppConfig.TAG` — чтобы было
видно при дефолтном loglevel, см. F-C). Ожидаемо: в logcat видно `scope=…`, `raw=234`, `cand=2xx`
(или `0` при дефекте). Риск: нет (только лог).

**I2.** `smartpool/SmartPoolManager.kt`, `startSession` (:181-192).
При `candidates.isEmpty()` — `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: EMPTY pool …")` с
причиной (subId, regex, limit) **до** поднятия диспетчера. Поведение не менять (не бросать).
Ожидаемо: WARN в logcat сразу при пустом наборе. Риск: низкий.

**I3.** `util/LogUtil.kt`, `isEnabled` (:52-55) **или** точечно теги.
Минимальный вариант без изменения фильтра: в `CoreConfigCustomBuilder.kt:20` и
`SmartPoolManager.kt:192,202,208,217` заменить `AppConfig.TAG` на `SmartPoolConstants.TAG`.
Ожидаемо: «found N nodes», «starting session … pool size …», «dispatcher listening» видны при
`loglevel=warning`. Риск: смена тега логов — придётся обновить `make log` только если там
захардкожено (там как раз перечислены `SmartPool`, `Лидер`, … — эти сообщения начнут попадать).

### Правки кода

**F1.** `smartpool/SmartPoolManager.kt` (`getValidPoolCandidates`, :106-111) и
`core/CoreConfigCustomBuilder.kt:17`, `SmartPoolManager.kt:163` —
никогда не трактовать `__smart_pool_group__` как «подписку-цель»:
`val sub = effectiveSubId?.takeIf { it.isNotBlank() && it != SmartPoolConstants.SMART_POOL_GROUP_ID }`
→ при `null` брать `getAllServerGuids()`; в `CoreConfigCustomBuilder.kt:17` и `:163` —
`profile.smartPoolTargetSubId?.takeIf { it.isNotBlank() && it != SMART_POOL_GROUP_ID } ?: profile.subscriptionId?.takeIf { it != SMART_POOL_GROUP_ID }`.
Ожидаемо: `getValidPoolCandidates` для профиля с `smartPoolTargetSubId = "__smart_pool_group__"`
возвращает все валидные ноды (≈200–230 после дедупа). Риск: низкий — поведение меняется только для
заведомо битого значения; профили, созданные авто-группами (непустой `subId`), не задеты.

**F2.** `ui/server/SmartPoolUiState.kt`, `fromProfileItem` (:70) и `toProfileItem` (:46) —
не подставлять `profile.subscriptionId` как `targetSubId`:
`targetSubId = profile.smartPoolTargetSubId ?: ""`, а при сохранении
`smartPoolTargetSubId = targetSubId.takeIf { it.isNotBlank() && it != SMART_POOL_GROUP_ID } ?: ""`.
Ожидаемо: новый профиль из редактора, оставленный на «Все группы», сохраняет `targetSubId = ""`
(не `__smart_pool_group__`), а показанное в UI «Все группы» совпадает с сохранённым. Риск: низкий;
`SmartPoolUiStateTest*` (если есть аналогичные) и тест `SmartPoolDeduplicationTest` не задеть.

**F3.** `smartpool/gist/GistAutoRuleProvider.kt:164`, `buildPoolProfile` — писать поле всегда:
`profile.smartPoolTargetSubId = targetSubId.ifBlank { "" }` (не `null`). Ожидаемо: глобальный QS-пул
(`QuickTileResolver.planGlobalPool`) получает `""` → берёт все подписки. Риск: нет; проверить
`QuickTileResolverTest`/`GistAutoRuleProviderTest` (в них может проверяться `null`).

**F4 (решение заказчика, R4).** `smartpool/AutoGroupMatcher.kt:58-62,77-93` —
выбрать одно из: (а) матчить ещё и по `profile.remarks` (как до P2) наряду с `"[TYPE] remarks"`;
(б) при `compileSafe == null` возвращать `candidates` (как `SmartRegexMatcher.filter`). Ожидаемо:
якорные шаблоны снова работают, битый фильтр не обнуляет пул. Риск: средний — надо обновить
`AutoGroupMatcherTest` (2 кейса: `^🇩🇪`, битый regex) и согласовать с UI-превью
(`ServerSmartPoolActivity.kt:51`).

**F5.** `smartpool/SmartPoolConfigBuilder.kt`, `buildMultiInboundConfig` (:40-47) — вернуть/залогировать
факт `validNodes.isEmpty()` (`LogUtil.w(SmartPoolConstants.TAG, "0 inbound: …")`) и время генерации
при `validNodes.size > 128`. Ожидаемо: в логе виден факт пустого конфига и тайминг. Риск: нет.

### Тесты (JUnit 5, `V2rayNG/app/src/test/java/com/v2ray/ang/…`)

**T1.** Новый `smartpool/SmartPoolCandidateScopeTest`:
`testSmartPoolGroupIdIsNotASubscriptionScope` — профиль `SMART_POOL` с
`smartPoolTargetSubId = "__smart_pool_group__"` и `subscriptionId = "__smart_pool_group__"`,
5 синтетических нод (3 vless, 1 ss, 1 hysteria2) в обычной подписи; ассерт: набор кандидатов = 5
(после F1). Плюс `testNullTargetSubIdFallsBackToAllServers` — `smartPoolTargetSubId = null` ⇒ 5.
**Числа: 5 / 5, до фикса — 0.**

**T2.** Тот же класс: `testMembersOfSmartPoolGroupAreNeverCandidates` — в группе пула лежит сам профиль
пула + 5 нод; ассерт: 5, профиль пула не попадает.

**T3.** `ui/server/SmartPoolUiStateTest` (или новый `smartpool/SmartPoolUiStateTargetTest`):
`newPoolWithAllGroupsKeepsBlankTarget` — `fromProfileItem(ProfileItem.create(SMART_POOL).apply {
subscriptionId = SMART_POOL_GROUP_ID }, "sub-1")` → `targetSubId == ""`; `toProfileItem` →
`smartPoolTargetSubId == ""`. **Числа: строки 0, одна проверка.**

**T4.** `smartpool/gist/GistAutoRuleProviderTest` (дополнить):
`globalPoolProfileHasBlankTargetSubId` — `buildPoolProfile(rule, null, "")` →
`smartPoolTargetSubId == ""` (после F3); и существующие тесты `planPoolProfiles` не меняются.

**T5.** `smartpool/SmartPoolManagerEmptyPoolTest`:
`testStartSessionWithEmptyCandidatesLogsAndDoesNotThrow` —
`SmartPoolManager.startSession(emptyList(), profile, enableDispatcher = false)` →
`balancer.listAll().isEmpty()`, `getHotNodes().isEmpty()`, исключения нет (использует
`SmartPoolManager.stop()` в `finally`, как `SmartWarmPoolFlowTest.kt:100-102`).

**T6.** Расширить `smartpool/SmartPoolResourceBenchmarkTest`:
`benchmarkMultiInboundAt234Nodes` — 234 синтетические ноды, `buildMultiInboundConfig(null, nodes,
maxPorts = 256)`: `inbounds.size == 234`, первый порт 30001, последний 30234, `outbounds.size >=
234+2`, время печатается (порог не жёстче 2000 мс, метрика шумная — см. HANDOFF §3). **Числа: 234
inbound / ≥236 outbound / 234 routing-правила на инбаунды.**

### Проверки на устройстве (`ca8fcf7`)

**N1 (диагноз, до правок).** `adb logcat -c`; в приложении выставить `Уровень логов = info`
(Настройки → журнал ядра), либо рассчитывать на теги `SmartPool`; включить SmartPool-профиль.
Смотреть: `adb logcat -d -s SmartPool:* com.v2ray.ang:* GoLog:* AndroidRuntime:*` и
`… -s v2rayNG:*` (тег `AppConfig.TAG` = applicationId). Ключевые строки ожиданий:
`SmartPool: building multi-inbound config … found N nodes (limit: 256)`,
`SmartPool: starting session … pool size: N, portLimit: 256`,
`SmartPoolDispatcher listening on 127.0.0.1:10808`,
`⚡ [FastStart] …`, `📦 [Recruiter] Добавлена в Тёплый пул`,
`SmartPool: active leader → …`.
Плюс до правок I1/I2 — `adb logcat -d -s SmartPool:* | Select-String 'EMPTY|scope='`.

**N2 (состояние пулов).**
`adb -s ca8fcf7 forward tcp:29998 tcp:29998`, затем
`Invoke-WebRequest http://127.0.0.1:29998/status | Select-Object -Expand Content` →
JSON `{leader, standbys, stash, cold, recruiter, pool{total,available,inCooldown}}`
(`SmartPoolStatusServer.kt:73-137`). Ожидание после F1/F2: `pool.total` = числу кандидатов
(≈200–230), `leader != null` в течение ~30 с, `standbys` до 8, `cold` > 0, `stash` 0…23.
До фикса ожидается `pool.total = 0`, `leader = null`, все списки пусты.

**N3 (старт ядра).** `adb logcat -d -s GoLog:* com.v2ray.ang:* AndroidRuntime:*` — искать
`Starting core successfully` / `config error:` / `core init failed:` / `startup failed:`
(строки из `AndroidLibXrayLite/libv2ray_main.go:186-215`), а также
`StartCore-Manager: …` (`CoreServiceManager.kt:72`) и `StateStartFailure`.
Дополнительно: `adb shell "cat /proc/$(pidof com.v2ray.ang)/limits" | Select-String 'open files'`
(лимит FD) и `adb shell "netstat -ltn | Select-String ':30' | Measure-Object"` (число слушающих
портов 30001+).

**N4 (масштаб).** Сравнить время от тапа «подключить» до `SmartPool: active leader →` при
`smartPoolPortLimit = 16 / 64 / 256` — если пул наполняется только на малых лимитах, это P3/P5
(ядра/ресурсы), а не F1/F2.

### Критерии (C)

**C1.** Этап 1: `git status --short` в `E:\v2rayNG` — только `?? docs/reports/21-sp1-recon.md`;
код, тесты, Makefile, gradle не тронуты; `docs/sub-nodes.*`/`docs/sub.md` не менялись.
**C2.** Этап 2: полный прогон `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`:
`tests = 354 + новые` (ориентир 354 + ~8 = 362), `failures = 0`, `errors = 0`, `skipped = 1`
(число наборов 66 + 1–3), `BUILD SUCCESSFUL`; линтер — 0 errors.
**C3.** Этап 3 (устройство): подписка 234 ноды, лимит 256 → в логе `found N nodes` с `N ≥ 200`
(N1), после подключения `pool.total ≥ 200`, `leader != null` (N2), горячий пул ≥ 1, тёплый
наполняется в течение 1–2 минут при работающих нодах, холодный > 0; подключение через
SmartPool-профиль реально проходит трафик (открывается тестовый URL, задержка измеряется).
Если `N = 234`, а `leader` всё равно null — смотреть N3 (ядро/порты) и N4 (лимит).

---

## 5. Что осталось непроверенным (для этапа 3)

1. **Как именно заказчик включал SmartPool** — редактор «Импорт → SmartPool вручную» (тогда
   ожидается F-A и `smartPoolTargetSubId = __smart_pool_group__` в MMKV), авто-группы подписки
   (`smartPoolTargetSubId = subId`, тогда F-A не применима и в игре F-B/F4) или Quick Tile
   (F-A через `planGlobalPool`). Этап 3 должен снять фактическое значение:
   лог I1 или разбор `MmkvManager.decodeServerConfig(<guid пула>)` (поле
   `smartPoolTargetSubId`, `smartPoolFilterRegex`, `smartPoolPortLimit`).
2. **Задан ли у профиля `smartPoolFilterRegex`** — если непустой, надо проверить F-B (R4) на
   живом значении: при сохранённом шаблоне вида `^🇩🇪` пул будет пуст даже после F1/F2.
3. **Сколько нод реально в MMKV** после импорта (дедуп в `SmartSubFetcher.parseNodesFromPayload`
   может дать меньше 234; ожидаемо 200–230) — этап 3 фиксирует `raw=` из I1.
4. **Поднимает ли ядро 234 inbound'а** на этом устройстве (FD-лимит, время `LoadJSONConfig`) —
   N3/N4; здесь только теоретическая оценка (F-F).
5. **Поведение UI-превью** (`SmartPoolMatchedList`, число совпавших нод) на реальном экране — не
   открывалось; при F-A превью покажет 0 при «Все группы».
6. **Повод «сбоя» из описания** — не установлено документально, какой сценарий дал сбой у
   заказчика (пустой пул с отказом диспетчера, P1/P2, или `StateStartFailure` ядра, P3). Лог N1/N3
   должен это развести.
7. **Карантин и dry-run** (`SmartPoolQuarantineManager`/`SmartPoolDryRunValidator`) не вызываются из
   прод-кода → в текущем поведении участия не принимают; отдельная проверка не нужна.
8. **Динамический socks-порт** (`PREF_DYNAMIC_SOCKS_PORT` = true → `SettingsManager.getSocksPort()`
   случайный из 10000…65535, `SettingsManager.kt:54-67`): тогда hev-туннель смотрит не в 10808, а в
   случайный порт диспетчера не будет → отдельный класс сбоя, не описанный в SP-1; проверить, что
   у заказчика этот флаг выключен (по умолчанию `false`, `AppConfig.kt:46`).

