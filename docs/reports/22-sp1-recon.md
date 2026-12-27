# 22. Повторная разведка SP-1: SmartPool — пустые пулы на подписке из 234 нод

Этап 1 конвейера (разведка + план), **повторный** прогон по той же задаче, что и `21-sp1-recon.md`.
Код **не правился**, gradle/make **не запускались**, телефон не трогался (только `adb devices` не
вызывался вовсе). Инструменты: `read`, `grep`, подсчёт строк локального дампа подписки
(`docs/sub-nodes.txt`, в отчёте — только числа, ни одного хоста/ключа/URL).

Ветка `clean-core`, HEAD `6ce18ef4`. Отчёт 21 прочитан как список гипотез; каждое его утверждение
ниже помечено как **проверено** (со ссылкой файл:строка) или разобрано в §5.

Состав подписки пересчитан заново по `docs/sub-nodes.txt`: **236 строк = 2 комментария
(`#…`) + 186 `vless://` + 33 `hysteria2://` + 15 `ss://` = 234 ноды**; пустых строк нет,
`duplicate remarks` нет (234 различных), IPv6-хостов и строк без порта нет.

---

## 1. Резюме

**Наиболее вероятная причина (P1, ~60 %): «подписка-цель» профиля пула оказывается
идентификатором самой группы SmartPool (`__smart_pool_group__`), и список кандидатов становится
пустым.** В редакторе пула новый профиль создаётся с `subscriptionId = __smart_pool_group__`
(`ui/server/ServerSmartPoolActivity.kt:36-37`), а форма подставляет в `targetSubId` именно
`profile.subscriptionId`, когда `smartPoolTargetSubId` ещё `null`
(`ui/server/SmartPoolUiState.kt:70`), и при сохранении пишет это значение в
`smartPoolTargetSubId` (`SmartPoolUiState.kt:46`). Дальше старт конфига
(`core/CoreConfigCustomBuilder.kt:17`, `smartpool/SmartPoolManager.kt:163`) считают
`targetSub = smartPoolTargetSubId ?: subscriptionId`, а `getValidPoolCandidates`
(`SmartPoolManager.kt:105-112`) при непустом `effectiveSubId` читает
`MmkvManager.decodeServerList("__smart_pool_group__")` — список **самой группы пула**, куда
`reconcileSmartPoolProfiles` кладёт только профили `SMART_POOL` (`SmartPoolManager.kt:52-92`).
Все они отсеиваются `AutoGroupMatcher.isValidForAutoGroup` (`AutoGroupMatcher.kt:42-45`) ⇒
**0 кандидатов** ⇒ `SmartPoolBalancer` пуст (`SmartPoolBalancer.kt:61,76-79`) ⇒ `activeLeader = null`
⇒ `getHotNodes()` = `[]` (`:300`), тёплый (`warmStash`) пуст, `getColdCandidates()` = `[]` (`:301`).
Диспетчер при этом поднят на 127.0.0.1:10808 и молча отказывает каждому клиенту (`0x05 0x05`,
`SmartPoolDispatcher.kt:153,158,249`) — это и есть «сбой». Лимит портов (256) в этой цепочке не
участвует — поэтому «даже при 256 портах».

**Вторая причина (P2, ~20 %): регресс P2/R4 — фильтр пула применяется к строке `"[TYPE] remarks"`,
а битый шаблон даёт литеральный подстроковый поиск** (`AutoGroupMatcher.kt:35,58-62,77-92`,
`SmartRegexMatcher.kt`). Якорный (`^🇩🇪`, `^Russia`) или сломанный (`DE[`) фильтр в профиле пула
даёт 0 кандидатов при любом лимите портов и любом `targetSubId`.

**Третья (~10 %): ядро не стартует на конфиге из 234 inbound'ов или падает на одной ноде** —
`CoreConfigManager.getV2rayConfig` ловит любое исключение и отдаёт `status=false`
(`core/CoreConfigManager.kt:18-29`), `launchCore` бросает `error(...)` при `!result.status` и при
`!isRunning()` (`core/CoreServiceManager.kt:88-99`), сообщение уходит в UI как `StateStartFailure`
(`MainViewModel.kt:59`) — тоже «сбой», после которого `SmartPoolManager.stop()` гасит всё.

**Почему «почему-то»:** `LogUtil.isEnabled` пропускает `INFO` только для тега `"SmartPool"`
(`util/LogUtil.kt:52-55`); ключевые строки старта пишутся с тегом `AppConfig.TAG`
(`APPLICATION_ID`, `AppConfig.kt:8`) при дефолтном `PREF_LOGLEVEL = warning`
(`LogUtil.kt:11`) — то есть **в logcat их нет**: «found N nodes» (`CoreConfigCustomBuilder.kt:20`),
«starting session … pool size … portLimit» (`SmartPoolManager.kt:192`), «dispatcher listening»
(`:208`), «Active Ring calibrated» (`SmartPoolProber.kt:180`).

---

## 2. Путь SmartPool (сжато, со ссылками)

1. **Профиль пула.** Тип `EConfigType.SMART_POOL` (`enums/EConfigType.kt`). Создание:
   «Импорт → SmartPool вручную» (`ui/main/MainActivity.kt:190`, `MainImportMenu.kt:25`) →
   `ServerSmartPoolActivity` (`:36-37`: заготовка с `subscriptionId = __smart_pool_group__`).
   Правка: `SmartPoolUiState.fromProfileItem` (`:65-76`) → форма (`ServerSmartPoolActivity.kt:78-92`)
   → `toProfileItem` (`SmartPoolUiState.kt:37-56`) → `saveSmartPool`
   (`ServerSmartPoolActivity.kt:97-107`, `subscriptionId` принудительно = id группы, `:102`).
   Лимит портов клампится 16…1024 (`SmartPoolUiState.kt:38-39`, дефолт 256 —
   `SmartPoolConstants.kt:22`). Диспетчер всегда `127.0.0.1:10808` (`:5`).
2. **Включение.** Выбранный профиль пула → `CoreServiceManager.startCoreLoop` →
   `launchCore` (`core/CoreServiceManager.kt:86-107`): `getV2rayConfig` (`:89`) →
   **`SmartPoolManager.onCoreStarting(service, config)` (`:92`) — до старта ядра** →
   `coreController.startLoop(result.content, tunFd)` (`:98`) → `isRunning()` (`:99`) →
   `SmartPoolManager.onCoreStarted()` (`:100`).
3. **Конфиг.** `CoreConfigManager.getV2rayConfig` (`core/CoreConfigManager.kt:18-29`) →
   `CoreConfigContextBuilder.build` (`:37-39`, для `SMART_POOL` — `isCustom = true`) →
   `CoreConfigCustomBuilder.buildV2rayCustomConfig` (`:16-24`): `targetSub` (`:17`) → `limit` (`:18`)
   → `candidates = getValidPoolCandidates(regex, targetSub)` (`:19`) →
   `SmartPoolConfigBuilder.buildMultiInboundConfig(ctx, candidates, limit)` (`:21`) →
   `ConfigResult(status = true)` (`:23`).
4. **Кандидаты.** `SmartPoolManager.getValidPoolCandidates` (`:105-114`): `effectiveSubId` (`:106`),
   `effectiveRegex` (`:107-110`), список guid'ов (`:111`: пустой `effectiveSubId` →
   `getAllServerGuids()` (`:94-104`), иначе `decodeServerList(effectiveSubId)`), `raw = mapNotNull
   decodeServerConfig` (`:112`), `AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)`
   (`:114`): `isValidForAutoGroup` (не `SMART_POOL`/`CUSTOM` + `isValidProxyNode`,
   `AutoGroupMatcher.kt:42-46`) → regex по `"[TYPE] remarks"` (`:35,58-62,77-92`) → дедуп по
   `extractPhysicalEndpointKey` (`SmartPoolNodeFilter.kt:44-70`).
5. **Мульти-inbound конфиг.** `SmartPoolConfigBuilder.buildMultiInboundConfig` (`:39-130`):
   `filterAndDeduplicate` (`:45`) → `filterNot isQuarantined` (`:46`) → `take(maxPorts)` (`:47`) →
   шаблон `assets/v2ray_config.json` (первый inbound — socks 10808, `assets/v2ray_config.json:22-24`)
   → `inbounds.clear()` (`:59`) → на ноду socks-inbound `in-<port>` на `127.0.0.1:3000x` с
   `auth=password` (`accounts=[ang_internal_pool, UUID сессии]`), `udp=true`, sniffing (`:85-116`) →
   outbound `out-<port>` через `CoreOutboundBuilder.convert` (`:117-122`) → routing-правило
   inboundTag→outboundTag (`:121`), в конце `direct`/`block` + PRIVATE_IP (`:124-127`).
   `v2rayConfig.log.loglevel = "error"` (`:57`).
6. **Сессия.** `SmartPoolManager.onCoreStarting` (`:161-168`): `targetSub` (`:163`) →
   `getValidPoolCandidates` (`:164`) → `startSession(candidates, profile, true)` (`:181-240`):
   `stop()` (`:190`), `limitedCandidates = candidates.take(portLimit)` (`:191`), лог `:192`,
   `SmartPoolBalancer(limitedCandidates, portLimit)` (`:194`), `SmartPoolDispatcher` (`:205-208`),
   `SmartPoolProber`/`SmartPoolRecruiter`/`SmartPoolStatusServer` (`:213-235`), и **сразу**
   `statusServer/recruiter/prober.start()` (`:236-238`) — то есть пробы стартуют раньше ядра.
   `onCoreStarted` (`:171-175`) повторно вызывает те же `start()` (идемпотентны по `running`).
7. **Балансировщик.** `SmartPoolBalancer.init` (`:59-80`): `filterAndDeduplicate(...).take(maxPortLimit)`
   (`:61`), порты `30001 + i` (`:65`), `activeLeader = nodes[0]` (`:77`) — но только внутри
   `if (nodes.isNotEmpty())` (`:76`); `standbys` — только с `latencyMs > 0` (`:79`).
   Горячий = `getHotNodes()` (`:300`), холодный = `getColdCandidates()` (`:301`), тёплый =
   `SmartPoolRecruiter.warmStash` (кап 23, `SmartPoolConstants.kt:34`).
8. **Пробы/рекрутинг.** `SmartPoolProber.start` (`:52-63`): baseline → `fastArrivalRace`
   (первые 18 нод, таймаут 1500 мс, `:67-68`) → `probeActiveRing` (`:157-181`) → `probeLoop`
   (`:98-107`); `SmartPoolRecruiter.start` (`:32-40`): `delay(probeIntervalMs/4)` →
   `runColdRecruitPass` → `runColdRecruitPassWithCutoff` (`:100-156`), батч ≤ 64
   (`SmartPoolConstants.kt:33`).

---

## 3. Находки с доказательствами

### F-A (P1). Целевая подписка пула = `__smart_pool_group__` ⇒ 0 кандидатов ⇒ все пулы пусты

Цепочка целиком проверена по коду:

```kotlin
// ui/server/SmartPoolUiState.kt:70  (форма профиля пула)
targetSubId = profile.smartPoolTargetSubId ?: profile.subscriptionId,
```

```kotlin
// ui/server/SmartPoolUiState.kt:46  (сохранение формы)
smartPoolTargetSubId = targetSubId,
```

```kotlin
// ui/server/ServerSmartPoolActivity.kt:36-37  (новый профиль: editGuid пустой)
initialConfig = MmkvManager.decodeServerConfig(editGuid) ?: ProfileItem.create(EConfigType.SMART_POOL).apply {
    subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID
}
```

```kotlin
// smartpool/SmartPoolManager.kt:106-114
val effectiveSubId = targetSubId ?: activeProfile?.smartPoolTargetSubId
…
val allGuids = if (effectiveSubId.isNullOrBlank()) getAllServerGuids() else MmkvManager.decodeServerList(effectiveSubId)
val raw = allGuids.mapNotNull { MmkvManager.decodeServerConfig(it) }
// The guid list above already scopes the subscription, so the profile field is not re-checked here.
return AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)
```

```kotlin
// smartpool/AutoGroupMatcher.kt:42-46
fun isValidForAutoGroup(profile: ProfileItem?): Boolean {
    if (profile == null) return false
    if (profile.configType == EConfigType.SMART_POOL || profile.configType == EConfigType.CUSTOM) return false
    return SmartPoolNodeFilter.isValidProxyNode(profile)
}
```

Разбор шагов:

1. `ProfileItem.create(SMART_POOL)` даёт `subscriptionId = ""`, `smartPoolTargetSubId = null`
   (`dto/entities/ProfileItem.kt:10,78`); `ServerSmartPoolActivity:36-37` подменяет `subscriptionId`
   на `__smart_pool_group__` (`SmartPoolConstants.kt:15`).
2. `fromProfileItem` (`:65-76`) вычисляет `assignedSubId = profile.subscriptionId.ifBlank { fallbackSubId }`
   (`:66`) — это `__smart_pool_group__` (не пусто), а `targetSubId = profile.smartPoolTargetSubId ?: profile.subscriptionId`
   (`:70`) — тоже `__smart_pool_group__`. В UI это **не видно**: выпадающий список строится из
   `allSubs`, отфильтрованных от id группы (`ServerSmartPoolActivity.kt:44`), а подпись падает в
   fallback «Все группы» (`:78`), поэтому экран показывает «Все группы», пока в состоянии лежит id
   группы. Превью «Matched» при этом тоже 0: `allNodes` читает
   `MmkvManager.decodeServerList(uiState.targetSubId)` (`:46-48`).
3. `saveSmartPool` (`:97-107`) пишет `smartPoolTargetSubId = targetSubId` (`SmartPoolUiState.kt:46`)
   и принудительно `subscriptionId = __smart_pool_group__` (`:102`). Если пользователь не трогал
   выпадающий список, в MMKV уходит `smartPoolTargetSubId = "__smart_pool_group__"` — **непустая
   строка, не идентификатор никакой подписки**.
4. На старте: `CoreConfigCustomBuilder.kt:17` и `SmartPoolManager.kt:163` считают
   `targetSub = "__smart_pool_group__"`; `getValidPoolCandidates` (`:106,111`) при непустом
   `effectiveSubId` берёт `decodeServerList("__smart_pool_group__")`.
   `MmkvManager.decodeServerList` (`handler/MmkvManager.kt:75-78`) читает ключ
   `sub_<id>`; `MmkvSubscriptionStorage.getSubscriptionId` (`MmkvSubscriptionStorage.kt:13`) пропускает
   любую непустую строку как есть, поэтому это ровно список группы пула.
5. В списке группы пула лежат **только** профили `SMART_POOL`: `reconcileSmartPoolProfiles`
   (`SmartPoolManager.kt:52-92`) собирает `smartPoolGuids` по `config.configType == EConfigType.SMART_POOL`
   (`:60`), чистит их из `DEFAULT_SUBSCRIPTION_ID` (`:73-75`) и из каждой подписки (`:78-84`) и пишет
   `merged` в id группы (`:90-91`). Для свежей установки, где единственный профиль `SMART_POOL` — сам
   пул, список группы = `[guid пула]`.
6. `AutoGroupMatcher.isValidForAutoGroup` (`:44`) отсеивает каждый такой профиль ⇒ `candidates = []`.
7. Итог ровно как в SP-1:
   - `buildMultiInboundConfig` получает 0 нод: `validNodes = []` (`:47`), `inbounds` после `clear()`
     (`:59`) не пополняется, конфиг валиден (только `direct`/`block`) ⇒ **ядро стартует штатно**,
     `isRunning()` = `true`, ошибки старта нет;
   - `startSession([], profile)` (`:181-240`): `limitedCandidates` пуст (`:191`), `SmartPoolBalancer`
     пуст (`SmartPoolBalancer.kt:61`), блок `if (nodes.isNotEmpty())` (`:76`) не выполняется,
     `activeLeader = null` ⇒ `getHotNodes()` = `[]` (`:300`), `warmStash` пуст (рекрутер не находит
     холодных кандидатов, `SmartPoolRecruiter.kt:104-105`), `getColdCandidates()` = `[]` (`:301`);
   - диспетчер поднят на 10808 (`SmartPoolManager.kt:205-208`,
     `SmartPoolDispatcher.kt:41-52`), но `targetNode = balancer.getActiveLeader()` = `null` (`:153`) ⇒
     `val currentNode = targetNode ?: break` (`:158`) ⇒ `connectSuccess = false` ⇒ клиенту уходит
     `0x05 0x05 …` (`:249`) → любое соединение через SmartPool падает = «сбой».

**Вторая дверь в тот же дефект (Quick Tile, режимы 3/4).** `QuickTileResolver.planGlobalPool`
(`service/QuickTileResolver.kt:83-91`) вызывает `GistAutoRuleProvider.buildPoolProfile(globalRule(...))`
без `targetSubId` (дефолт `""`), а `buildPoolProfile` пишет поле только при непустом значении:
`if (targetSubId.isNotBlank()) profile.smartPoolTargetSubId = targetSubId`
(`gist/GistAutoRuleProvider.kt:164`). У нового профиля поле остаётся `null` ⇒ `?:` в
`CoreConfigCustomBuilder.kt:17` / `SmartPoolManager.kt:163` снова даёт `subscriptionId`, а он у пула
всегда `__smart_pool_group__` (`GistAutoRuleProvider.kt:157`, `ServerSmartPoolActivity.kt:102`) ⇒
снова 0 кандидатов. (Авто-группы подписки не задеты: `ensureSmartPoolRulesFor` передаёт непустой
`subId`; путь `GistSyncManager.syncRulesToSmartPool` пишет `smartPoolTargetSubId = rule.sourceGroup`
(`:96`) — пустая строка, а не `null`, поэтому там работает ветка «Все группы».)

**Третья дверь (мёртвый `targetSubId`).** Если подписка-цель была удалена, а
`smartPoolTargetSubId` остался её guid, `decodeServerList(guid)` вернёт пустой список
(`MmkvManager.kt:75-78`, ключа `sub_<guid>` больше нет) — те же 0 кандидатов без единой ошибки.
`ensureSmartPoolGroup`/`reconcileSmartPoolProfiles` такие значения не чистят
(`SmartPoolManager.kt:52-92`).

**Четвёртая дверь (пустое значение vs `null`).** Если в форме реально выбрать «Все группы»,
`uiState.targetSubId = ""` (`ServerSmartPoolActivity.kt:79-81`), и тогда `effectiveSubId = ""` →
`isNullOrBlank()` → `getAllServerGuids()` (`:111`) — работает. То есть **«Все группы» работает
только после того, как пользователь явно перевыберет пункт**; по умолчанию форма хранит id группы.
Это ключевая деталь для этапа 3: пустота зависит от того, трогал ли пользователь дропдаун.

### F-B (P2/R4). Фильтр пула матчится по `"[TYPE] remarks"`, битый шаблон → литеральный поиск

```kotlin
// smartpool/AutoGroupMatcher.kt:35
fun profileHaystack(profile: ProfileItem): String = "[${profile.configType.name}] ${profile.remarks}"
// :58-60
fun matchProfile(profile: ProfileItem, processedRegex: String, regex: Regex?): Boolean {
    val haystack = profileHaystack(profile)
    return regex?.containsMatchIn(haystack) ?: haystack.contains(processedRegex, ignoreCase = true)
}
```

```kotlin
// smartpool/SmartRegexMatcher.kt (filter — прежняя семантика, до P2)
fun filter(pattern: String?, profiles: List<ProfileItem>): List<ProfileItem> {
    if (pattern.isNullOrBlank()) return profiles
    val regex = compileSafe(pattern) ?: return profiles
    return profiles.filter { regex.containsMatchIn(it.remarks) }
}
```

Следствия для живого профиля пула: шаблоны с якорем начала (`^🇩🇪`, `^Russia`, `^Germany`) не
совпадают, потому что haystack начинается с `[VLESS] ` / `[HYSTERIA2] ` / `[SHADOWSOCKS] `
(`EConfigType.name`); битый шаблон (`DE[`) не проходит `compileSafe` (`SmartRegexMatcher.kt:66-71`)
и даёт литеральный поиск подстроки → почти всегда 0 кандидатов (до P2 возвращались все узлы).
Пустой и пробельный фильтр — безопасны: `if (filter.isNullOrBlank()) candidates`
(`AutoGroupMatcher.kt:84-86`), что подтверждают тесты `testEmptyFilterMatchesEveryValidNode`.
Этот же путь используется и превью в редакторе (`ServerSmartPoolActivity.kt:50-52`,
`isRegexError` на `:82`), поэтому «0 совпадений» видно в UI.

### F-C (P4). Стартовые логи SmartPool невидимы при дефолтном `loglevel`

```kotlin
// util/LogUtil.kt:52-55
private fun isEnabled(priority: Int, tag: String = ""): Boolean {
    if (priority < Log.INFO && !BuildConfig.DEBUG) return false
    if (tag == "SmartPool") return priority >= Log.INFO
    return priority >= minPriority()          // PREF_LOGLEVEL, дефолт "warning" (LogUtil.kt:11)
}
```

`LogUtil.i(AppConfig.TAG, …)` (`AppConfig.kt:8` — тег = `APPLICATION_ID`) при дефолтном
`PREF_LOGLEVEL = warning` (`AppConfig.kt:55`) **не выводится**. Значит в logcat нет:
`CoreConfigCustomBuilder.kt:20` («building multi-inbound config … found N nodes (limit: …)»),
`SmartPoolManager.kt:192` («starting session … pool size: … portLimit: …»), `:196` («active leader →»),
`:208` («dispatcher listening»), `SmartPoolProber.kt:180` («Active Ring calibrated»),
`SmartPoolProber.kt:137` (baseline), и даже `:257` («manager stopped»). Видны только сообщения с
тегом `SmartPool` (`SmartPoolConstants.kt:4`): рекрутер (`📦 [Recruiter] …`), faststart
(`⚡ [FastStart] …`), диспетчер/статус-сервер (`SmartPoolDispatcher.kt:49`,
`SmartPoolStatusServer.kt:44`), и все `WARN/ERROR` (`StartCore-Manager: …`,
`Failed to get V2ray config`, `Dispatcher server socket error`). Отсюда «почему-то» в описании SP-1.

### F-D. Нет раннего выхода и ни одного WARN при 0 кандидатов

`SmartPoolManager.startSession` (`:181-240`) принимает пустой список как штатный: пишет `pool size: 0`
через невидимый тег (F-C), поднимает диспетчер, пробы, рекрутера и статус-сервер.
`SmartPoolConfigBuilder.buildMultiInboundConfig` (`:39-130`) при `validNodes.isEmpty()` молча отдаёт
конфиг с 0 inbound'ов и 2 outbound'ами. Ни одного `LogUtil.w/e` про пустой пул в коде нет — пустоту
видно только через `SmartPoolStatusServer` (`GET /status` на 127.0.0.1:29998:
`"pool" to mapOf("total" to allNodes.size, …)`, `SmartPoolStatusServer.kt:142-143`) или по отказу
соединений. Это надо закрыть в `I1/I2`.

### F-E. Пути «сбоя» через старт ядра

`CoreServiceManager.launchCore` (`:86-107`): `error(...)` на `!result.status` (`:90`) и на
`!isRunning()` (`:99`); `startCoreLoop` ловит `Exception`, пишет
`LogUtil.e(AppConfig.TAG, "StartCore-Manager: …")` (`:72-79`, ERROR виден и при `warning`), шлёт
`MSG_STATE_START_FAILURE` → `MainViewModel.kt:59` показывает `toastError(event.message ?: toast_services_failure)`
и `updateRunningState(false)`; `stopCoreLoop` → `SmartPoolManager.stop()` (`SmartPoolManager.kt:243-258`)
гасит сессию. Любое исключение при генерации ловится в `CoreConfigManager.kt:26-28` (лог
`Failed to get V2ray config` + `status=false`) → снова `error(...)` в `launchCore`.
Реальные кандидаты на исключение при 234 нодах: `NumberFormatException` в
`CoreOutboundProtocolBuilder.toOutbound*` (`profileItem.serverPort.orEmpty().toInt()` — строки 17, 31, 46,
`toOutboundHysteria2` :135), либо отказ ядра принять конфиг с 234 inbound'ами/234 outbound'ами.
В подписке все строки с явным портом (проверено: `noport=0`), поэтому первый сценарий маловероятен
именно на этих 234 нодах.

### F-F. Дедупликация: 234 ноды в подписи → меньше 234 кандидатов

Числа по `docs/sub-nodes.txt` (посчитано по схеме URL, без вывода хостов):

| Метрика | Значение |
|---|---|
| строк всего / комментариев / нод | 236 / 2 / 234 |
| по схемам | vless 186, hysteria2 33, ss 15 |
| различных `remarks` | 234 (дубликатов нет) |
| различных хостов (грубый разбор) | 179 (в `BUGS.md` указано 166 — см. §5) |
| различных `host:port` | 205 |
| различных ключей `proto|host|port|userinfo|pbk|sni` | 216 |

Ключ дедупа приложения — `proto://host:port#u=<password ?: username>#k=<publicKey ?: sni ?: host>`
(`SmartPoolNodeFilter.kt:44-56`), поэтому ожидаемый размер пула после дедупа — **порядка 205–216**, а
не 234. Дедуп применяется трижды и идемпотентно: в `getFilteredRoutingProxies` (`AutoGroupMatcher.kt:92`),
в `SmartPoolConfigBuilder` (`:45`) и в `SmartPoolBalancer.init` (`:61`). На пустоту пулов это не влияет,
но эталонные числа для приёмки — не 234, а ~205–216 (этап 3 должен зафиксировать фактические).

### F-G. Генерация мульти-inbound конфига на 234 нодах

- Порты: `BASE_POOL_PORT + i`, `BASE_POOL_PORT = 30001` (`SmartPoolConstants.kt:6`,
  `SmartPoolConfigBuilder.kt:85`, `SmartPoolBalancer.kt:65`). При лимите 256 и 234 кандидатах
  `validNodes = take(234)` (`:47`) → порты 30001…30234. Диапазон не пересекается с ephemeral
  (обычно 32768+) и с 10808/29998/29999 (`SmartPoolConstants.kt:5,7,8`).
- Исчерпание лимита: `candidates.take(portLimit)` (`SmartPoolManager.kt:191`), `take(maxPorts)`
  (`SmartPoolConfigBuilder.kt:47`), `nodes < maxPortLimit` в `differentialUpdate`
  (`SmartPoolBalancer.kt:264`), `getHotNodes`/`getColdCandidates` не ограничены лимитом сверх этого.
- Размеры по умолчанию: горячий = лидер + ≤ `STANDBY_CAPACITY` (8) (`SmartPoolConstants.kt:10,300`),
  тёплый = `WARM_POOL_CAPACITY` (23) (`:34`, `SmartPoolRecruiter.kt:141-146`), холодный = остальные
  (`SmartPoolBalancer.kt:301-303`). При 234 нодах: ~9 горячих + 23 тёплых + ~200 холодных.
- Null-возврат конвертера: inbound добавляется **до** `CoreOutboundBuilder.convert(node)`
  (`SmartPoolConfigBuilder.kt:88-116` против `:117-122`); если конвертер вернёт `null`, останется
  inbound `in-<port>` без своего outbound и без routing-правила — трафик такого порта уйдёт в первый
  outbound списка (обычно первый же `out-30001`). Для наших схем конвертер не `null`:
  `CoreOutboundBuilder.convert` покрывает VMESS/SHADOWSOCKS/SOCKS/VLESS/TROJAN/WIREGUARD/HYSTERIA2/HTTP
  (`CoreOutboundBuilder.kt:10-21`), `toOutboundHysteria2` — `:129-140` (`version = 2`). Это не отказ,
  но нежелательное «молчаливое перенаправление» — кандидат на `F5`.
- Время: бенчмарк `SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits` гоняет 128/256/512/1024
  синтетических нод и режет `configGenMs < 1000.0` (`:44-53`), т.е. порог на 256 нод уже
  закладывался и в базе метрика шумная (в HANDOFF — 1160 мс до переноса). Здесь это узкое место по
  времени, но не причина пустоты.

### F-H. Порядок «пробы раньше ядра»

`SmartPoolManager.onCoreStarting` вызывается из `launchCore` **до** `coreController.startLoop`
(`CoreServiceManager.kt:92` против `:98`), при этом `startSession` сам запускает пробы и рекрутера
(`SmartPoolManager.kt:236-238`). Сразу после этого `probeDirectBaseline()` и `fastArrivalRace()`
(`SmartPoolProber.kt:52-63,67-90`) долбятся в порты 30001+ до того, как xray начал слушать: все пробы
возвращают `-1`, `setEarlyLeader` не вызывается, ранний лидер не находится. Дальше лидер появится
только на следующем цикле — `probeLoop` ждёт `probeIntervalMs` (по умолчанию 20 с,
`SmartPoolSubAutoUpdater.parseIntervalToMillis`, `:87-108`), затем `probeActiveRing()` (`:157-181`).
Это не делает пул пустым (ноды в `nodes` есть), но объясняет «пустой горячий пул» первые десятки
секунд и после смены профиля. Кандидат на отдельный пункт плана (`F6`) с проверкой N4.

### F-G2. Парсинг 234 нод (проверено — не причина)

`SmartSubFetcher.parseNodesFromPayload` (`:48-67`) пробует сырой текст и `Utils.decode(content)`,
затем `parseNodesFromText` (`:69-103`) — vless/vmess/trojan/ss/hysteria2/wireguard/socks, плюс
JSON-ветка `:76-82`. Комментарии и пустые строки пропускаются (`:90`). `filterAndDeduplicate`
применяется к результату (`:63`). Так как в подписке 234 валидные строки с явными портами и
непустыми хостами, а `isValidProxyNode` (`SmartPoolNodeFilter.kt:23-41`) отбрасывает только
локальные/резервные адреса и «мусорные» remarks без точки в адресе, парсинг даёт ~205–216
уникальных кандидатов, но **не 0**. Сторона отдачи подписки (mimicry-заголовки) — на импорте, не на
старте пула, и на разбираемый путь пула не влияет: в `SmartPoolManager` подписка повторно не
скачивается (кроме `SmartPoolSubAutoUpdater`, который работает только по таймеру и только по
реальным подписям, `:45-54`).

### F-I. Карантин не участвует

`SmartPoolQuarantineManager.isQuarantined` вызывается в
`SmartPoolConfigBuilder.kt:46`, но `quarantineNode` в прод-коде не вызывается нигде: единственный
вызов — `crash/SmartPoolDryRunValidator.kt:51`, а сам валидатор из прода не вызывается. То есть
пустой набор inbound'ов карантином не объясняется.

---

## 4. Ранжированные альтернативы (как отличить на устройстве)

| # | Причина | Вероятность | Что увидим, если это она | Как отличить (этап 3) |
|---|---|---|---|---|
| P1 | `smartPoolTargetSubId = __smart_pool_group__` (или битый guid) ⇒ 0 кандидатов | **~60 %** | старт без ошибки; диспетчер слушает 10808; `/status`: `pool.total = 0`, `leader = null`; в UI «Matched Proxies: 0» и «Все группы» в дропдауне; каждое соединение через пул — `0x05 0x05` | N1: строка `scope=… cand=0 raw=0` из `I1`; либо N2: `pool.total = 0`; N5: чтение полей профиля пула (`smartPoolTargetSubId`) — через лог `I1` (без adb-дампа MMKV) |
| P2 | фильтр пула (R4): haystack `[TYPE] remarks` и/или битый regex | **~20 %** | то же самое, но `raw = 205…216`, `cand = 0` | N1: `I1`-строка покажет `raw > 0, cand = 0` и сам `regex`; в UI поле фильтра непустое |
| P3 | ядро не стартует/падает на 234 inbound'ах | ~10 % | тост «ошибка запуска», `StartCore-Manager: …` в logcat, `StateStartFailure`, сервис гаснет | N3: `logcat -s GoLog:* com.v2ray.ang:* AndroidRuntime:*`, искать `Starting core successfully` / `config error:` / `StartCore-Manager:`; N4: тот же профиль с `portLimit = 16` |
| P4 | лимит/таймауты/ресурсы (234 socks-inbound'а, FD, время генерации) | ~5 % | пул наполняется на малых лимитах и пуст на 256; долгая пауза до старта | N4: сравнить `smartPoolPortLimit = 16 / 64 / 256`; N3: `cat /proc/$(pidof com.v2ray.ang)/limits` → `open files` |
| P5 | пробы не проходят (нет сети/целевой URL недоступен/Gist-пул с битым `testUrls`) ⇒ лидер не назначается | ~3 % | `pool.total ≈ 205…216`, но `leader = null`, `cold` не пополняется; в логе `📦 [Recruiter]`/`⚡ [FastStart]` нет | N2: `pool.total > 0` при `leader = null`; N1: `probe` ошибок нет в логе — смотреть, что вообще ходит по `SmartPool`-тегу; проверить, что профиль пула не привязан к Gist-пулу с чужими `testUrls` (`GistPoolResolver.resolveTestUrls`) |
| P6 | порядок «пробы раньше ядра» (F-H) — только задержка первого лидера | — | `leader` появляется через ~20–40 с, пул не пуст | N4: замер времени от тапа до `SmartPool: active leader →` |

«Сбой» из описания бага — это, скорее всего, **отказ соединений через диспетчер** (P1/P2) и/или
**тост ошибки старта** (P3). Оба сценария разводятся логом N1/N3: при P1/P2 в logcat нет ни
`StartCore-Manager:`, ни `GoLog`-ошибок, при P3 — есть.

---

## 5. Расхождения с 21-sp1-recon.md

### Подтверждено (проверено по коду, ссылки 21 сверил)

- **F-A (P1)**: цепочка `ServerSmartPoolActivity.kt:36-37` → `SmartPoolUiState.kt:70` → `:46` →
  `CoreConfigCustomBuilder.kt:17` → `SmartPoolManager.kt:163` → `getValidPoolCandidates` (`:106,111`)
  → `reconcileSmartPoolProfiles` (`:52-92`, чистка из других групп `:73-84`, запись в группу `:90-91`)
  → `AutoGroupMatcher.isValidForAutoGroup` (`:42-46`) → `SmartPoolBalancer.kt:61,76-79,300-301`
  → `SmartPoolDispatcher.kt:153,158,249`. **Все ссылки отчёта 21 подтверждаю** (уточнения по номерам
  строк — ниже).
- **F-B (R4)**: `AutoGroupMatcher.kt:35,58-60,77-92`, прежняя семантика `SmartRegexMatcher.filter`
  (возвращала все узлы при `compileSafe == null`), тест
  `AutoGroupMatcherTest.testBrokenRegexFallsBackToLiteralSubstring` и
  `testMatchProfileUsesTypeAndRemarksHaystack` (`assertFalse(AutoGroupMatcher.matchProfile(vless, "^Moscow"))`)
  — подтверждаю, регресс зафиксирован тестами.
- **F-C (логи)**: `LogUtil.kt:11,52-55`, `AppConfig.kt:8,55` — подтверждаю.
- **F-D (нет WARN при пустом пуле)**: подтверждаю, `SmartPoolManager.kt:181-240`,
  `SmartPoolConfigBuilder.kt:39-130`.
- **F-E (сбой через старт ядра)**: `CoreServiceManager.kt:72-79,88-100`, `CoreConfigManager.kt:18-29`,
  `MainViewModel.kt:59` — подтверждаю.
- **Вторая дверь (Quick Tile)**: `QuickTileResolver.kt:83-91`, `GistAutoRuleProvider.kt:150-166`
  (особенно `:157,164`), `GistSyncManager.kt:96`, авто-группы через `ensureSmartPoolRulesFor`
  (`GistAutoRuleProvider.kt:336`) — подтверждаю.
- **Gist-путь не задваивает дедуп**: `GistAutoRuleProvider.planPoolProfiles` (`:187-222`) отбрасывает
  правило, не нашедшее ни одного кандидата (`validCandidates.none { … }` → `continue`), т.е. при P1/P2
  авто-правила вообще не создадут пул — согласуется с выводом 21.
- **Парсинг/схемы/ядро**: `SmartSubFetcher.kt:69-103`, `CoreOutboundBuilder.kt:10-21`,
  `CoreOutboundProtocolBuilder.kt:129-140` (`version = 2`), `EConfigType.kt` — подтверждаю.
- **Замечание 21 про отсутствие `SmartFastStart*.kt`/`SmartWarmPoolFlow*.kt` в исходниках**:
  подтверждаю — в `smartpool/` таких файлов нет, FastStart/тёплый пул живут в `SmartPoolProber.kt` и
  `SmartPoolRecruiter.kt`, одноимённые файлы есть только в тестах
  (`app/src/test/java/com/v2ray/ang/smartpool/SmartFastStartTest.kt`, `SmartWarmPoolFlowTest.kt`).
- **Карантин не вызывается в проде**: подтверждаю (`SmartPoolDryRunValidator.kt:51` — единственный
  вызов `quarantineNode`, сам валидатор из прода не зовётся).

### Уточнения номеров строк (мелкие, поведение то же)

| Утверждение 21 | Факт |
|---|---|
| `SmartPoolUiState.kt:70` `fromProfileItem` | `targetSubId` — действительно `:70`; сама функция `:65`, `assignedSubId` — `:66` |
| `SmartPoolUiState.kt:39-54` `toProfileItem`, `:51-53` кламп | `toProfileItem` — `:37`, `parsedLimit` — `:38-39`, `smartPoolTargetSubId = targetSubId` — `:46` |
| `ServerSmartPoolActivity.kt:72-73` отображение «Все группы» | `:78` (`currentSubName`), дропдаун `:79-81`; `allNodes`/превью — `:46-52` |
| `SmartPoolManager.kt:161-168` `onCoreStarting` | подтверждаю (`targetSub` `:163`, `getValidPoolCandidates` `:164`), `startSession` — `:181-240` (не `:181-227`) |
| `SmartPoolProber.kt:67-68` `fastArrivalRace` / `take(18)` | подтверждаю (`:67-68`); `probeActiveRing` `:157-181`, лог калибровки `:180` |
| `SmartPoolBalancer.kt:62` порт | `localPort = BASE_POOL_PORT + i` — `:65`, `take(maxPortLimit)` — `:61`, лидер `:77` |
| `SmartPoolConfigBuilder.kt:85-116` inbound | inbound `:85-116`, outbound `:117-122`, `inbounds.clear()` `:59`, `take(maxPorts)` `:47` |
| `SmartPoolDispatcher.kt:183-185,229-231` отказ | `targetNode = balancer.getActiveLeader()` `:153`, `targetNode ?: break` `:158`, отказ `0x05 0x05` — `:249` |
| `CoreServiceManager.kt:90,99` `error(...)` | `:90` (`!result.status`), `:99` (`!isRunning()`); `onCoreStarting` — `:92`, `startLoop` — `:98` |

### Новое (в отчёте 21 этого нет)

1. **Третья дверь P1**: мёртвый `targetSubId` (удалённая подписка) даёт тот же результат —
   `decodeServerList(guid)` пуст. `MmkvSubscriptionStorage.getSubscriptionId`
   (`MmkvSubscriptionStorage.kt:13`) пропускает любую непустую строку как есть, поэтому id группы и
   id удалённой подписки ведут себя одинаково — тихий 0.
2. **«Все группы» работает только после явного перевыбора пункта**: `toProfileItem` пишет
   `targetSubId` из состояния формы; выбор пункта «Все группы» ставит `""`
   (`ServerSmartPoolActivity.kt:79-81`), и тогда `effectiveSubId.isNullOrBlank()` → `getAllServerGuids()`
   (`SmartPoolManager.kt:111`). То есть у одного и того же профиля после сохранения без касания
   дропдауна и после перевыбора «Все группы» — разное поведение. Это главный вопрос для этапа 3.
3. **Порядок запуска**: `onCoreStarting` (`CoreServiceManager.kt:92`) вызывается **до**
   `coreController.startLoop` (`:98`), а `startSession` сам поднимает пробы/рекрутера/статус-сервер
   (`SmartPoolManager.kt:236-238`) ⇒ первые пробы (`fastArrivalRace`) уходят в порты 30001+ до того, как
   ядро начало слушать, и не находят лидера; следующий шанс — через `probeIntervalMs` (20 с) в
   `probeLoop` → `probeActiveRing`. Отчёт 21 называл этот порядок «штатным»; на деле это задержка
   первого лидера, и её стоит убрать (`F6`).
4. **Осиротевший inbound**: `SmartPoolConfigBuilder.kt:88-122` добавляет inbound до
   `CoreOutboundBuilder.convert(node)`; при `null` остаётся inbound без своего outbound и правила
   (трафик уйдёт в первый outbound списка). Для vless/hysteria2/ss конвертер не `null`, но
   защита нужна (`F5`).
5. **Дедуп-числа**: 234 ноды → ~205–216 уникальных кандидатов (distinct `host:port` = 205, distinct
   `proto|host|port|userinfo|pbk|sni` = 216), поэтому эталон «234 inbound'а» в N/T надо заменить на
   «= числу уникальных кандидатов, ожидаемо 205–216».
6. **`SmartPoolUiState`/`SmartPoolManager` тестов нет**: в `app/src/test/java/com/v2ray/ang` нет
   `SmartPoolUiStateTest` и нет теста на `getValidPoolCandidates` с `targetSubId` — `T1…T4` создают
   покрытие с нуля (планировать `Fake`/без MMKV — `getValidPoolCandidates` трогает `MmkvManager`,
   поэтому основной покрываемый юнит — чистая `AutoGroupMatcher.getFilteredRoutingProxies` и
   выделенная чистая функция нормализации `targetSubId`).

### Опровергнуто / поправлено

1. **«166 различных хостов, максимум 6 нод на один хост»** (из `BUGS.md`, повторено в 21) — мой
   пересчёт по `docs/sub-nodes.txt` даёт **179 различных хостов** и до 14 строк на хост. Разница,
   скорее всего, в способе выделения хоста (я не декодирую base64-часть `ss://` и не нормализую
   поддомены). Для вывода SP-1 это не важно: дедуп идёт по `host:port`+ключу, а не по хосту, и
   ожидаемый размер пула — 205–216; но эталонные числа в `BUGS.md` стоит перепроверить на устройстве
   (N1: `raw`/`cand` из `I1`).
2. **«234 ноды > лимита 256 только формально … очередь рекрутинга и прогрев должны покрывать 234
   кандидата»** — с поправкой на дедуп кандидатов ~205–216, лимит 256 их покрывает полностью с
   запасом 40+ портов. То есть лимит действительно ни при чём ни при какой трактовке.
3. Отчёт 21 писал про `SmartPoolConfigBuilder` «`inbounds` пуст (`:47,59`), конфиг валиден» — это
   верно; добавляю, что `v2rayConfig.log.loglevel` принудительно `"error"` (`:57`), поэтому ошибки
   ядра по конфигу всё равно видны только в `GoLog`/`AndroidRuntime` на устройстве.

---

## 6. План

### Инфраструктура и наблюдаемость

**I1. `smartpool/SmartPoolManager.kt`, `getValidPoolCandidates` (`:105-114`).**
Добавить **одну** строку `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: scope='${effectiveSubId.orEmpty()}' regex='${effectiveRegex.orEmpty()}' raw=${raw.size} cand=${candidates.size}")`
(тег `SmartPool`, чтобы было видно при дефолтном `loglevel`, см. F-C). Сам метод не менять.
*Ожидаемо:* в logcat на устройстве видно `scope=… raw=… cand=…`; при P1 `scope=__smart_pool_group__ raw=0 cand=0`, при P2 `raw≈205-216 cand=0`.
*Риск:* нет (только лог). Не логировать сами хосты/ключи — только счётчики и `scope`/`regex`.

**I2. `smartpool/SmartPoolManager.kt`, `startSession` (`:181-192`).**
При `limitedCandidates.isEmpty()` — `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: EMPTY pool for '${profile.remarks}' …")`
с `smartPoolTargetSubId`, `subscriptionId`, `smartPoolFilterRegex`, `portLimit` — до поднятия
диспетчера; поведение не менять (не бросать).
*Ожидаемо:* `WARN` в logcat сразу при пустом наборе.
*Риск:* низкий (лог + одна ветка `if`).

**I3. Смена тега у стартовых INFO-логов** (без изменения `LogUtil.isEnabled`):
`core/CoreConfigCustomBuilder.kt:20`, `smartpool/SmartPoolManager.kt:192,196,208,257`,
`smartpool/SmartPoolProber.kt:137,180` — заменить `AppConfig.TAG` на `SmartPoolConstants.TAG`.
*Ожидаемо:* «building multi-inbound config … found N nodes», «starting session … pool size …»,
«dispatcher listening», «Active Ring calibrated» видны при `loglevel=warning`.
*Риск:* низкий; `make log` уже грепает `SmartPool` (WORKFLOW §6), но проверить, что фильтр
`make log` не завязан на `com.v2ray.ang` (в нём есть оба тега).

**I4. `smartpool/SmartPoolConfigBuilder.kt`, `buildMultiInboundConfig` (`:39-47`).**
Лог `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: 0 inbound (dedup=${…}, quarantined=${…}, maxPorts=$maxPorts)")`
при `validNodes.isEmpty()`; при `validNodes.size > 128` — `LogUtil.i` с временем генерации и числом
inbound/outbound.
*Ожидаемо:* факт пустого конфига и тайминг на 234 нодах видны в логе.
*Риск:* нет.

### Правки кода

**F1. `smartpool/SmartPoolManager.kt` + `core/CoreConfigCustomBuilder.kt` — не считать id группы
пула подпиской-целью.**
Ввести одну чистую функцию (например `SmartPoolManager.normalizeTargetSubId(raw: String?): String?`,
`:105-115` рядом): `raw?.takeIf { it.isNotBlank() && it != SmartPoolConstants.SMART_POOL_GROUP_ID }`.
Применить в трёх местах: `SmartPoolManager.getValidPoolCandidates:106`
(`val effectiveSubId = normalizeTargetSubId(targetSubId) ?: normalizeTargetSubId(activeProfile?.smartPoolTargetSubId)`),
`SmartPoolManager.onCoreStarting:163`
(`val targetSub = normalizeTargetSubId(profile.smartPoolTargetSubId) ?: normalizeTargetSubId(profile.subscriptionId)`),
`CoreConfigCustomBuilder.buildV2rayCustomConfig:17` (там же).
*Ожидаемо:* для профиля с `smartPoolTargetSubId = "__smart_pool_group__"` (и с `null`) кандидаты =
все валидные ноды всех подписок (≈205–216 для нашей подписки); `scope` в логе `I1` — пустой.
*Риск:* низкий — меняется только трактовка заведомо битого значения; авто-группы с реальным
`subId` не задеты; поведение при `targetSubId = null` не меняется (`getAllServerGuids()`).

**F2. `ui/server/SmartPoolUiState.kt`, `fromProfileItem` (`:65-76`) и `toProfileItem` (`:37-56`).**
`targetSubId = profile.smartPoolTargetSubId ?: profile.subscriptionId` (`:70`) заменить на
`normalizeTargetSubId(profile.smartPoolTargetSubId) ?: ""` (с `subscriptionId = __smart_pool_group__`
в fallback не уходить); в `toProfileItem:46` писать
`smartPoolTargetSubId = targetSubId.takeUnless { it == SmartPoolConstants.SMART_POOL_GROUP_ID }.orEmpty()`.
*Ожидаемо:* новый пул, оставленный на «Все группы», сохраняет `smartPoolTargetSubId = ""`
(а не id группы), и показанное в UI «Все группы» совпадает с сохранённым; старые профили с
`__smart_pool_group__` читаются как «Все группы» и работают.
*Риск:* низкий; проверить, что `ServerSmartPoolActivity.kt:46-48` (превью `allNodes`) и
`:78` (подпись) после этого показывают те же значения; тесты UI на `fromProfileItem` отсутствуют —
появятся в `T3`.

**F3. `smartpool/gist/GistAutoRuleProvider.kt`, `buildPoolProfile` (`:150-166`).**
Строку `:164` `if (targetSubId.isNotBlank()) profile.smartPoolTargetSubId = targetSubId` заменить на
безусловную запись `profile.smartPoolTargetSubId = targetSubId.ifBlank { "" }` (при пустом входе —
пустая строка, а не `null`); для существующего профиля (`base != null`) пустой вход не должен
затирать ранее сохранённый `smartPoolTargetSubId` — писать `targetSubId.ifBlank { base?.smartPoolTargetSubId.orEmpty() }`.
*Ожидаемо:* глобальный QS-пул (`QuickTileResolver.planGlobalPool`) получает `""` → «Все группы»
вместо тихого 0.
*Риск:* низкий; проверить `QuickTileResolverTest`, `GistAutoRuleProviderTest`,
`GistAutoRulePoolProvenanceTest` (там может ожидаться `null`).

**F4 (решение заказчика, R4). `smartpool/AutoGroupMatcher.kt`, `matchProfile`/`getFilteredRoutingProxies` (`:58-92`).**
Выбрать одно (рекомендация — оба сразу, тогда покрываются оба симптома R4):
(а) матчить и по `profile.remarks`: `haystack` → `profile.remarks` **или** объединение
`"$profileHaystack\n$remarks"`; (б) при `compileSafe == null` возвращать `candidates` без
фильтрации (вернуть семантику до P2). Обновить `AutoGroupMatcherTest`
(`testMatchProfileUsesTypeAndRemarksHaystack`, `testBrokenRegexFallsBackToLiteralSubstring`).
*Ожидаемо:* шаблон `^🇩🇪` снова матчит, битый `DE[` не обнуляет пул.
*Риск:* средний — меняется поведение превью и балансировщика одновременно (они оба идут через
`AutoGroupMatcher`), требуется решение заказчика и правка двух тестов.

**F5. `smartpool/SmartPoolConfigBuilder.kt`, `buildMultiInboundConfig` (`:85-122`).**
Не добавлять inbound, если `CoreOutboundBuilder.convert(node) == null`: сначала сконвертировать
outbound, при `null` — `continue` (с логом `LogUtil.w`), затем добавлять inbound/outbound/правило.
*Ожидаемо:* нет осиротевших inbound'ов; для нашей подписки число inbound'ов не меняется.
*Риск:* низкий; проверить `SmartPoolResourceBenchmarkTest` (там ожидается `inbounds.size <= count`).

**F6. `smartpool/SmartPoolManager.kt`, `startSession`/`onCoreStarted` (`:181-240`, `:171-175`).**
Не поднимать пробы/рекрутера/статус-сервер внутри `startSession`, а делать это в `onCoreStarted`
(после `isRunning()`), либо добавить параметр `autoStart: Boolean = true` и передавать `false` из
`onCoreStarting`; `SmartPoolDispatcher` оставить в `startSession` (он не зависит от ядра).
*Ожидаемо:* первый `fastArrivalRace` идёт по уже поднятым портам 30001+, лидер появляется в
пределах первых секунд после старта ядра, а не через 20–40 с.
*Риск:* средний — `startSession` используется тестами (`SmartWarmPoolFlowTest`, `SmartFastStartTest`,
`SmartEphemeralPoolRunnerTest`); нужен разбор их ожиданий и, при необходимости, правка теста на
явный вызов `onCoreStarted`/`autoStart = true`.

### Тесты (JUnit 5, `V2rayNG/app/src/test/java/com/v2ray/ang/…`)

**T1. Новый `smartpool/SmartPoolCandidateScopeTest`.**
- `testPoolGroupIdIsNotASubscriptionScope` — `SmartPoolManager.normalizeTargetSubId("__smart_pool_group__") == null`,
  `normalizeTargetSubId("sub-1") == "sub-1"`, `normalizeTargetSubId("") == null`, `normalizeTargetSubId(null) == null`
  (после F1). **Числа: 4 проверки, до фикса первая падает.**
- `testCandidatesFromPoolGroupMembersAreExcluded` — 5 валидных нод (`sub-a`) + профиль `SMART_POOL`
  в одном списке: `AutoGroupMatcher.getFilteredRoutingProxies(list, null, null).size == 5`, профиль
  пула не входит (поведение уже есть, фиксируем как регресс-тест).

**T2. `smartpool/SmartPoolUiStateTest` (новый, без Android-зависимостей).**
- `poolProfileWithGroupSubscriptionShowsAllGroups` — `fromProfileItem(ProfileItem.create(SMART_POOL).apply { subscriptionId = SMART_POOL_GROUP_ID }, "sub-1").targetSubId == ""`;
- `toProfileItemNeverWritesPoolGroupId` — `SmartPoolUiState(targetSubId = SMART_POOL_GROUP_ID).toProfileItem(base).smartPoolTargetSubId == ""`;
- `toProfileItemKeepsRealSubscription` — `targetSubId = "sub-1"` сохраняется.
  **Числа: 3 проверки.**

**T3. `smartpool/gist/GistAutoRuleProviderTest` (дополнить).**
- `globalPoolProfileHasBlankTargetSubId` — `buildPoolProfile(rule, null, "")` → `smartPoolTargetSubId == ""`
  (после F3; до фикса `null`);
- `globalPoolProfileKeepsExistingTarget` — `buildPoolProfile(rule, existingWithSub, "")` не затирает
  `smartPoolTargetSubId` существующего профиля.
  **Числа: 2 проверки; существующие тесты `planPoolProfiles` без изменений.**

**T4. `smartpool/AutoGroupMatcherTest` (обновить 2 кейса после F4).**
- `testAnchorMatchesRemarksAndHaystack` — `matchProfile(vless, "^Moscow")` = true (после (а)),
  `matchProfile(vless, "^\\[VLESS\\] Moscow #1$")` = true;
- `testBrokenRegexFallsBackToAllCandidates` — при `compileSafe == null` возвращаются все валидные
  узлы (после (б)); прежний `testBrokenRegexFallsBackToLiteralSubstring` переписать под выбранный
  вариант.
  **Числа: 2 кейса изменены, 8 остаются.**

**T5. `smartpool/SmartPoolManagerEmptyPoolTest` (новый).**
- `testStartSessionWithEmptyCandidatesDoesNotThrow` — `SmartPoolManager.startSession(emptyList(), profile, enableDispatcher = false)`
  → `balancer.listAll().isEmpty()`, `getHotNodes().isEmpty()`, исключения нет; в `finally` —
  `SmartPoolManager.stop()` (как `SmartWarmPoolFlowTest`).
  **Числа: 1 проверка.**

**T6. `smartpool/SmartPoolResourceBenchmarkTest` (дополнить).**
- `benchmarkMultiInboundAt234Nodes` — 234 синтетические ноды (уникальные `server:port`),
  `buildMultiInboundConfig(null, nodes, maxPorts = 256)`: `inbounds.size == 234`,
  первый порт 30001, последний 30234, `outbounds.size >= 236` (234 + direct + block), число
  routing-правил с `inboundTag` = 234. Время печатать, порог не жёстче 2000 мс (метрика шумная).
- `benchmarkEmptyPoolProducesZeroInbounds` — `buildMultiInboundConfig(null, emptyList(), 256)`:
  `inbounds.isEmpty()`, `outbounds.size == 2` (после F5 не падает).
  **Числа: 2 проверки.**

**T7. `service/QuickTileResolverTest` (дополнить).**
- `planGlobalPoolWritesBlankTargetSubId` — после `planGlobalPool` у возвращённого профиля
  `smartPoolTargetSubId == ""` (после F3) и `subscriptionId == SMART_POOL_GROUP_ID`.
  **Числа: 1 проверка.**

### Проверки на устройстве (`ca8fcf7`, только в этапе 3)

**N1 (диагноз, до правок — и после I1/I2/I3).**
```powershell
$adb = 'E:\Android\Sdk\platform-tools\adb.exe'
& $adb -s ca8fcf7 devices
& $adb -s ca8fcf7 logcat -c
# включить SmartPool-профиль в приложении
& $adb -s ca8fcf7 logcat -d -s SmartPool:* com.v2ray.ang:* GoLog:* AndroidRuntime:*
```
Смотреть: `SmartPool: scope='…' regex='…' raw=… cand=…` (I1), `SmartPool: EMPTY pool …` (I2),
`SmartPool: building multi-inbound config … found N nodes` (I3),
`SmartPool: starting session … pool size: N, portLimit: 256`, `SmartPool: dispatcher listening on 127.0.0.1:10808`,
`SmartPoolStatusServer listening on 127.0.0.1:29998`, `⚡ [FastStart] …`, `📦 [Recruiter] Добавлена в Тёплый пул`,
`SmartPool: active leader → …`. Ключевые ожидания до фикса при P1: `scope='__smart_pool_group__' raw=0 cand=0`,
`SmartPool: EMPTY pool …`; при P2: `raw≈205-216 cand=0`.
**До правок** этого лога нет — поэтому этап 3 сначала фиксирует пустое состояние через N2.

**N2 (состояние пулов, работает без правок).**
```powershell
& $adb -s ca8fcf7 forward tcp:29998 tcp:29998
(Invoke-WebRequest http://127.0.0.1:29998/status).Content
```
Ожидание **до** фикса при P1/P2: `"pool":{"total":0,…}`, `"leader":null`, `standbys:[]`, `stash:[]`,
`cold:[]`. Ожидание **после** F1/F2: `pool.total` = числу кандидатов (≈205–216), `leader != null`
в течение ~30 с, `standbys` до 8, `stash` 0…23, `cold` > 0. Если `pool.total > 0`, а `leader = null` —
это P5/F-H, а не P1/P2.

**N3 (старт ядра и ресурсы).**
```powershell
& $adb -s ca8fcf7 logcat -d -s GoLog:* com.v2ray.ang:* AndroidRuntime:*
& $adb -s ca8fcf7 shell "cat /proc/`$(pidof com.v2ray.ang)/limits"   # ищем 'open files'
& $adb -s ca8fcf7 shell "netstat -ltn"                               # ищем 30001+ и 10808
```
Искать: `Starting core successfully` / `config error:` / `core init failed:` / `startup failed:`
(Go-ядро), `StartCore-Manager: …` (`CoreServiceManager.kt:73`, ERROR — виден при `warning`),
`Failed to get V2ray config` (`CoreConfigManager.kt:27`), `Dispatcher server socket error`.
Отсутствие этих строк при пустом пуле = P1/P2, наличие = P3.

**N4 (масштаб и задержка первого лидера).**
Повторить запуск с `smartPoolPortLimit = 16`, затем `64`, затем `256`: замер времени от тапа
«подключить» до `SmartPool: active leader →` и `pool.total`. Если на 16 пул наполняется, а на 256
пуст — P4/P3; если лидер появляется через 20–40 с на всех лимитах — F-H (порядок проб).

### Критерии

**C1 (этап 1).** `git status --short` в `E:\v2rayNG` — только `?? docs/reports/21-sp1-recon.md`
и `?? docs/reports/22-sp1-recon.md`; `docs/sub-nodes.*`, `docs/sub.md`, исходники, тесты, Makefile,
gradle-файлы не тронуты; в отчёте нет хостов/ключей/URL.

**C2 (этап 2).** Полный прогон
`.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`:
`tests = 354 + новые` (ориентир 354 + 14…16 ≈ 368…370), `failures = 0`, `errors = 0`, `skipped = 1`
(число наборов 66 + 2…3), `BUILD SUCCESSFUL`; линтер `:app:lintFdroidDebug` — 0 errors.

**C3 (этап 3, устройство).** Подписка 234 ноды, `smartPoolPortLimit = 256`, профиль пула, созданный
через «Импорт → SmartPool вручную» **без касания дропдауна**: `scope=''` в строке `I1`, `cand` в
205…216, `pool.total` ≥ 200 через 60 с, `leader != null`, горячий пул ≥ 1, тёплый наполняется за
1–2 мин при живых нодах, холодный > 0; трафик через SmartPool-профиль реально проходит (открывается
тестовый URL). Пустой пул допустим только при объяснённой причине (нет живых нод из-за сети) и с
`WARN` из `I2`.

**C4 (этап 3, без регрессий).** Профиль с `smartPoolFilterRegex = "^🇩🇪"` (якорь) матчит ноды после
F4; битый `DE[` не обнуляет пул; авто-группа подписки (`ensureSmartPoolRulesFor`) продолжает
создавать пул с `smartPoolTargetSubId = subId` и наполняться; QS-плитка в режиме regex создаёт
глобальный пул с `""` и наполняется.

---

## 7. Что осталось непроверенным (этап 3)

1. **Каким путём заказчик включил SmartPool** — «Импорт → SmartPool вручную» (тогда ждём P1 и
   `smartPoolTargetSubId = __smart_pool_group__` по умолчанию), авто-группы подписки
   (`smartPoolTargetSubId = subId`, тогда P1 не применима и в игре P2/F4) или Quick Tile
   (P1 через `planGlobalPool`). До фикса это снимается только N2 + превью, после I1 — строкой `scope=`.
2. **Реальное значение `smartPoolFilterRegex`** у профиля на устройстве; при непустом якорном или
   битом шаблоне пул будет пуст даже после F1/F2.
3. **Сколько нод реально в MMKV** после импорта подписки (дедуп `SmartSubFetcher.parseNodesFromPayload`
   → `filterAndDeduplicate`, ожидаемо 205–216, а не 234) — зафиксирует `raw=` из I1.
4. **Поднимает ли ядро 234 inbound'а** на этом устройстве (FD-лимит, время `LoadJSONConfig`) — N3/N4;
   здесь только теоретическая оценка (F-F, F-E).
5. **Повод «сбоя» из описания SP-1** — документально не установлено, пустой пул с отказом диспетчера
   (P1/P2) или `StateStartFailure` (P3). Разводятся N1/N3.
6. **Динамический socks-порт** (`PREF_DYNAMIC_SOCKS_PORT`): если включён, hev-туннель идёт в
   случайный порт, а диспетчер слушает 10808 — отдельный класс сбоя, не описанный в SP-1; этап 3
   должен убедиться, что флаг выключен (дефолт `false`).
7. **Живые пробы**: доступность `TEST_URL_FALLBACK` (`gstatic`) с устройства и поведение hysteria2-нод
   в пуле — на JVM не проверяется; влияет на P5.
8. **Почему расходится число хостов** (166 в `BUGS.md` против 179 в моём пересчёте) — не влияет на
   диагноз, но эталонные числа в `BUGS.md` стоит поправить по факту N1.
