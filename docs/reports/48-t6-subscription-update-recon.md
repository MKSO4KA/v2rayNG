# 48 — этап 1 T6: разведка и план обновления подписки через ноды SmartPool

**Задача:** T6 (слова владельца, 2026-12-28). Ветка `clean-core`, HEAD `f257301e`, дерево чистое.
**Этап:** 1 (разведка + план) — код не правился, `gradle`/`make`/`adb`/`go run` не запускались.
**Секреты:** URL подписки, mimicry-токен `X-Device-OS`, UUID/адреса нод не печатаются — `<redacted>`;
`docs/sub-nodes.b64` не открывался. Trace — `tmp-agents/trace-48.md`, состояние — `docs/state/t6.md`.

---

## §1 Цель и ограничения

Слова владельца (дословно):

> «пусть проверит как именно обновляется подписка. чисто в теории она должна обновляться и во время
> работы smartpool при включенном vpn через ноды. и даже при выключенном vpn он может поднять ядро
> если получил 0 нод или ответ не 200, чтобы через рабочую ноду из smartpool попробовать получить
> обновление. чёт такое. Если через ноду конкретную не удалось, кидать её в чс текущего цикла
> обновления и искать другого лидера и т.д. пока либо не пройдём все рабочие ноды, что есть, либо
> обнова не будет получена. потом после успешного получения, эти черные списки для обновлений
> убираем. Они новые будут для каждого цикла обновления. и ручное обновление должно это запускать и
> нет. лучше всего проверить банально прокинув порт к ноуту и типа с него просто сэмулировать
> ситуацию недоступности для оригинального ip чёт такое.»

Разложение на требования (что обязано быть в результате):

1. **Как обновляется сейчас** — все триггеры, весь путь запроса, что при не-200 / 0 нод / исключении.
2. **Обновление через ноды при включённом VPN и работающем пуле.**
3. **При выключенном VPN / при 0 нод / не-200** — поднять ядро (эфемерный пул из сохранённых нод
   SmartPool) и попытаться получить подписку через рабочую ноду.
4. **Чёрный список нод на цикл обновления**: неудачная нода → в ЧС **текущего цикла**; перебор
   лидера/нод, пока не кончатся рабочие ноды или пока обновление не получено; после успеха ЧС
   сбрасывается (новый список на каждый цикл).
5. **Ручное обновление** запускает тот же механизм (как и автообновление и остальные триггеры).
6. **Проверка на устройстве** по подсказке «прокинуть порт к ноуту и сэмулировать недоступность для
   оригинального IP».

**Ограничения (clean-core, нарушать нельзя):** никаких `res/layout/*.xml`, `*Binding`, `BaseActivity`,
RecyclerView-адаптеров, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
`POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, `VpnService.protect()`, подстроки `DIAG`
(включая логи и комментарии). UI — только Compose (или без UI, см. §4 T6-8). Уровень логов: тег
`SmartPool`, `LogUtil.i/d/w`, без секретов. **`master` целиком не мержить.** `addDisallowedApplication`
(`service/VpnBuilderHelper.kt:59-62`) не трогать.

---

## §2 Как подписка обновляется сейчас

### 2.1 Все триггеры (кто и когда вызывает путь обновления)

| # | Триггер | Вход | Файл:строка |
|---|---|---|---|
| 1 | **Ручное обновление из UI** (меню «Обновить подписку» / «Обновить все») | `MainAction.UpdateSubscriptions` → `operations.updateSubscriptions(groupId)` → `AngConfigManager.updateConfigViaSubAll()` либо `updateConfigViaSub(SubscriptionCache)` | `ui/main/MainServerOperations.kt:18-25`, `ui/main/MainViewModel.kt:128`, `ui/main/MainActionHandler.kt:29` |
| 2 | **Ручное из экрана подписок** (кнопка «Обновить подписки» в диалоге доп. параметров) | `SubscriptionsViewModel.updateSubscriptions()`: если `PREF_AUTO_TEST_AFTER_UPDATE_SUBSCRIPTION` → сервис `SubscriptionUpdateService` (`forcedUpdate=false`, а внутри — `PREF_UPDATE_SUBSCRIPTION`), иначе `updateSubscriptionsOnly()` → `AngConfigManager.updateConfigViaSubAll()` | `ui/subscription/SubscriptionsViewModel.kt:89-131`, `ui/subscription/SubSettingActivity.kt:65` |
| 3 | **Автообновление подписки по таймеру** — WorkManager (периодическая работа, `NetworkType.CONNECTED`) | `SubscriptionUpdater.UpdateTask.doWork()` → `updateLastUpdatedAndReschedule` → `MessageHelper.sendMsg2SubscriptionService(MSG_SUB_UPDATE_START, forcedUpdate=true)` → `SubscriptionUpdateService.updateSingle()` → `AngConfigManager.updateConfigViaSub(sub)` | `handler/SubscriptionUpdater.kt:36-65, 141-149, 222-252`; `service/SubscriptionUpdateService.kt:114-131` |
| 4 | **Планирование/перепланирование таймера при старте и загрузке** | `MainRepository.kt:237` (`SubscriptionUpdater.sync(app)`), `receiver/BootReceiver.kt:60` (`sync(context)`), `SubEditActivity.kt:112` (`syncOne`) | `handler/SubscriptionUpdater.kt:36-65, 112-125` |
| 5 | **Автообновление подписки из SmartPool-сессии** (пока пул работает) | `SmartPoolManager.onCoreStarted()` → `autoUpdater?.start()` → `SmartPoolSubAutoUpdater` (цикл `delay(intervalMs)` → `performUpdate()`) → `AngSubscriptionUpdater.updateConfigViaSub(sub, callerIntervalMs = intervalMs)`; подписки: все с непустым `url`, кроме группы пула, либо одна по `subscriptionId` | `smartpool/SmartPoolSubAutoUpdater.kt:25-73`, `smartpool/SmartPoolManager.kt:172-189` |
| 6 | **Импорт по URL-схеме** (`v2rayng://install-sub?url=…`, `install-config`) | `UrlSchemeActivity.parseUri` → `AngConfigManager.importBatchConfig(decodedUrl, "", false)` → `parseBatchSubscription` создаёт подписку → **сразу** `updateConfigViaSubAll()` | `ui/UrlSchemeActivity.kt:41-49, 65-90`, `handler/AngConfigManager.kt:17-28`, `handler/AngSubscriptionUpdater.kt:148-159` |
| 7 | **Импорт пачки текста**, в которой оказались `http(s)`-ссылки подписок | `AngConfigManager.importBatchConfig` → `parseBatchSubscription(server)` / `Utils.decode(server)` → `countSub > 0` → `updateConfigViaSubAll()` | `handler/AngConfigManager.kt:17-27` |
| 8 | **Gist-синк** (не сама подписка, но тот же каскад загрузки) | `GistSyncManager.syncAllFromGist()` → `GistSyncMatrixFetcher.fetchBatchMultiplexed` → `SmartSubFetcher.fetchRawContentWithCascade(url)` **без** mimicry-профиля; плюс вызывается асинхронно после успешного обновления подписки и из настроек Gist (`SettingsGistGroup.kt:94`) | `smartpool/gist/GistSyncManager.kt:20-22, 113-155`, `smartpool/gist/GistSyncMatrixFetcher.kt:42, 95`, `ui/settings/SettingsGistGroup.kt:94` |

Общий шлюз для триггеров 1–7 — **`AngSubscriptionUpdater.updateConfigViaSub`**
(`handler/AngSubscriptionUpdater.kt:28-98`), поэтому новый механизм достаточно встроить в каскад
`SmartSubFetcher.fetchRawContentWithCascade` (+ вызывающий код), и его получат все триггеры, включая
ручное обновление (требование 5).

### 2.2 Путь запроса (файл:строка)

```
updateConfigViaSub(it, callerIntervalMs, force)                    AngSubscriptionUpdater.kt:28
  ├─ проверка enabled/guid/remarks/url                              :33-35  → skipCount=1
  ├─ SubscriptionUpdateCoordinator.canUpdate(guid, callerIntervalMs) :36-38 → skipCount=1
  ├─ HttpUtil.toIdnUrl + Utils.isValidUrl / isValidSubUrl           :39-42 → failureCount=1
  ├─ log "📥 [Подписка] Запрос обновления: 'remarks' (URL: ...)"    :43    (тег SmartPool!)
  ├─ SmartSubFetcher.fetchRawContentWithCascade(url, profile=toMimicryProfile())   :44-49
  │     ├─ уровень 1: fetchDirect(url, prof)                        SmartSubFetcher.kt:25, 344-359
  │     │     OkHttp, connect/read 15 c, followRedirects=true, followSslRedirects=true
  │     │     заголовки: applyMimicryProfile (User-Agent, Accept-Language, Accept-Encoding,
  │     │     X-Device-Model, X-HWID, X-Device-OS, X-Ver-OS, X-App-Version, X-Device-Locale)
  │     │     (:412-422); gzip: декодирование по магии 1f 8b и/или Content-Encoding (:399-410)
  │     │     ⚠ НЕТ проверки resp.isSuccessful
  │     ├─ уровень 2 (если content пуст): fetchViaActiveCoreFallback  :28-30, 361-385
  │     │     только если CoreServiceManager.isRunning() (:362)
  │     │     порт = SettingsManager.getHttpPort() (= getSocksPort() при Xray, SettingsManager.kt:71)
  │     │     Proxy.Type.HTTP на 127.0.0.1:<getHttpPort()> (при httpPort>0), иначе SOCKS на 30001
  │     │     те же mimicry-заголовки, connect/read 12 c, followRedirects=true
  │     │     ⚠ НЕТ проверки resp.isSuccessful
  │     └─ уровень 3 (если content пуст): runBlocking { SmartEphemeralPoolRunner
  │           .fetchViaEphemeralPool(url, prof) }                     :32-36, SmartEphemeralPoolRunner.kt:27
  │            если CoreServiceManager.isRunning() → null (:28, :31)
  │           кандидаты: SmartPoolManager.getValidPoolCandidates()   :34
  │           отдельный CoreController: CoreNativeManager.newCoreController + startLoop(config,0) :38-58
  │           порт: 127.0.0.1:BASE_POOL_PORT (30001), Proxy.Type.SOCKS, БЕЗ авторизации  :65-70
  │           ⚠ порты 30001+ требуют SOCKS user/pass (см. §3) → отказ «no matching auth method»
  ├─ если content пуст → фолбэк HttpUtil.getUrlContentWithUserAgent(req)   :51-62
  │     UrlContentRequest: userAgent/requestHeaders подписки, timeout 15000,
  │     httpPort = SettingsManager.getHttpPort(), proxyUsername/password = SOCKS-креды
  │     ⚠ но httpPort считается всегда >0 → HTTP-прокси на 10808 (Xray) / 10809 (не-Xray)
  ├─ если content пуст → log "❌ [Подписка] Не удалось получить контент" + failureCount=1  :63-66
  ├─ parseConfigViaSub(configText, guid, false)                      :68, :137-160
  │     AngConfigBatchImporter.parseBatchConfig(Utils.decode) → parseBatchConfig(raw)
  │     → SmartSubFetcher.parseNodesFromPayload (SmartPoolNodeFilter.filterAndDeduplicate)
  │     → AngConfigBatchImporter.parseCustomConfigServer(…, logTelemetry=false)   :155
  ├─ log "📋 [Подписка] Распарсено N узлов для группы '…'"           :69
  ├─ captureRoutingPacks (T3: BalancerRoutingExtractor / PackStore)  :70-71, :100-120
  └─ count > 0 ?                                                    :72-96
        Hash-сверка состава (SmartNodeHasher + computeHash) → "⚡ [Сверка хэша]" / "🔍 [Сверка хэша]"
        SmartPoolManager.onProxiesUpdated(guid)                      :84  (дифф-обновление balancer,
             clearWarmStash, triggerRecruitment(isCritical=true), prober.calibrateOnce())
        если PREF_GIST_AUTO_SYNC_ENABLED (по умолчанию true) → CoroutineScope(IO).launch { GistSyncManager.syncAllFromGist() }  :85-89
        lastUpdated = now; SubscriptionUpdateCoordinator.markUpdated(guid); MmkvManager.encodeSubscription  :90-92
        ensureAutoGroupPools(guid, subscription)                     :93  → GistAutoRuleProvider
             .ensureSmartPoolRulesFor(subId), только если есть autoGroupRules или autoGroupGistUrl  :168-171
        → SubscriptionUpdateResult(configCount=count, successCount=1) :94
      иначе → SubscriptionUpdateResult(failureCount=1)               :96
```

**Заголовки mimicry.** `SubscriptionItem.toMimicryProfile()` (`dto/entities/SubscriptionItem.kt:33-47`)
подставляет дефолты, когда поле пустое: `User-Agent: v2rayNG/1.8.5`, `X-Device-Model: Android-Device`,
`X-HWID: [[MASK]]<<RND:16>>`, `X-Device-OS: Android`, `X-Ver-OS: 14`, `X-App-Version: 1.8.5`,
`Accept-Encoding: gzip`, `X-Device-Locale: ru_RU`, `Accept-Language: ru-RU,…`. Пресет `MimicryProfile`
по умолчанию (без полей) отправляет только `User-Agent: v2rayNG/1.8.5` и `Accept-Encoding: gzip` —
именно так ходят Gist-запросы (`GistSyncManager.fetchUrlContent` / `GistSyncMatrixFetcher` не передают
профиль). Пресет «Happ» — `smartpool/SmartRadarCapture.kt:24-36` (`HAPP_DEFAULT`), токен `X-Device-OS`
владельца снимается Smart Radar (`SmartRadarCapture.buildProfile`, `:96-118`).

### 2.3 Что происходит при не-200 / 0 нод / исключении

- **Исключение сети** (DNS, connect refused, TLS) в `fetchDirect`: `runCatching` в
  `fetchRawContentWithCascade:25` → `null` → **уровень 2** → **уровень 3** → `""` → фолбэк
  `HttpUtil.getUrlContentWithUserAgent` (там `isSuccessful` проверяется и при не-200 бросается
  `IOException` → `""`, HttpUtil.kt:58-60, 88-90) → `failureCount=1`.
- **Не-200 с непустым телом** (актуально для этой подписки: без токена `X-Device-OS` в `X-Decor-OS`
  эндпоинт отдаёт 404/19 байт — отчёты 25 и 40, наблюдение SP-2): `fetchDirect` тело **не проверяет**
  (`:344-359`), `content` непустой → **уровни 2 и 3 не вызываются**, `parseConfigViaSub` даёт 0 →
  `failureCount=1`, в логе только `📋 [Подписка] Распарсено 0 узлов` (+ телеметрия `📋 [Sub] lines=1
  uri=0 parsed=0 failed=0 …`). Ровно та дыра, о которой говорит владелец («если получил 0 нод или ответ
  не 200»).
- **200, но 0 нод** (пустой/чужой формат) — то же самое: каскад считается успешным, потому что контент
  непустой; уровни 2–3 не вызываются.
- **Пул при этом не трогается:** `onProxiesUpdated` вызывается только при `count > 0`. При неудаче
  `SubscriptionUpdateCoordinator` не помечает обновление, значит следующий автотриггер (через
  `intervalMs`) попробует снова; ручное — всегда (`callerIntervalMs=0` → `canUpdate` true).
- **Ошибка парсинга отдельных строк** не роняет подписку (`parseNodesFromText` — построчно, `:107-130`).
- **Транзиент ошибок в успешных подписках:** `lastUpdated`/`markUpdated` пишутся лишь при `count > 0`
  (`:90-92`), поэтому WorkManager при следующем `UpdateTask` снова перепланирует работу на
  `lastUpdated + interval`.

### 2.4 Запись и побочные эффекты успешного обновления

| Что | Ключ / место | Файл:строка |
|---|---|---|
| Список нод подписки | `MmkvManager.encodeServerConfig/encodeServerList` (MMKV `server`/`subscriptions`, внутри — как в `AngConfigBatchImporter.commitProfiles`) | `handler/AngSubscriptionUpdater.kt:68` → `AngConfigBatchImporter.kt` |
| `lastUpdated` подписки | `MmkvManager.encodeSubscription(guid, subscriptionItem)` | `:91-92` |
| Хэш состава нод | настройка `sub_nodes_hash_<guid>` (read/write в одном месте) | `:74-83` |
| Координатор | `SubscriptionUpdateCoordinator.markUpdated(guid)` (in-memory) | `:92`; `smartpool/SubscriptionUpdateCoordinator.kt:58-60` |
| Gist-синк | асинхронно, `PREF_GIST_AUTO_SYNC_ENABLED` (default `true`) | `:85-89` |
| Авто-группы | `GistAutoRuleProvider.ensureSmartPoolRulesFor(subId)` → профили `SMART_POOL` в группе `__smart_pool_group__` | `:168-171`; `smartpool/gist/GistAutoRuleProvider.kt` |
| Пулы живых нод | `SmartPoolManager.onProxiesUpdated(guid)` — `balancer.differentialUpdate`, `recruiter.clearWarmStash()`, `triggerRecruitment(isCritical=true)`, `prober.calibrateOnce()` | `:84`; `smartpool/SmartPoolManager.kt:127-143` |
| Routing-паки | `BalancerRoutingExtractor` → `BalancerRoutingPackStore.saveForSubscription` (T3) | `:70-71, 100-120` |
| Итог для UI | `SubscriptionUpdateResult(configCount, successCount, failureCount, skipCount)`; UI показывает тост с числами | `dto/SubscriptionUpdateResult.kt:6-13`; `ui/subscription/SubscriptionsViewModel.kt:101-131` |

---

## §3 Почему сейчас обновление НЕ идёт через ноды (факты)

1. **Приложение исключено из VPN.** `CoreVpnService.configureVpnService` вызывает
   `VpnBuilderHelper.configurePerAppProxy` (`service/VpnBuilderHelper.kt:59-62` →
   `builder.addDisallowedApplication(BuildConfig.APPLICATION_ID)`). Следствие: **все собственные
   сокеты приложения идут мимо TUN** — и `fetchDirect` всегда выходит «оригинальным» IP устройства,
   даже когда VPN включён и пул работает. Это и есть первый ответ на «почему не через ноды»: путь
   «через ноду» возможен только там, где приложение само явно идёт на локальный порт ядра/диспетчера.
   (Исключение собственного процесса из VPN умышленное и не трогается: без него запросы к
   `127.0.0.1:*` и до самого ядра могли бы зацикливаться.)
2. **Уровень 2 (`fetchViaActiveCoreFallback`, `SmartSubFetcher.kt:361-385`) — единственный нынешний
   путь «через ноду» — и он вызывается только если `fetchDirect` вернул пустую строку.** А
   `fetchDirect` (`:344-359`) не проверяет `resp.isSuccessful`: 404/403 с непустым телом считается
   успехом, каскад останавливается. 0 нод при 200 — тоже «успех».
3. **Что реально делает уровень 2.**
   - `targetPort = SettingsManager.getHttpPort()`; `getHttpPort() = getSocksPort() + (isXray ? 0 : 1)`
     (`handler/SettingsManager.kt:71`), `getSocksPort()` по умолчанию 10808 (`AppConfig.PORT_SOCKS`).
     Для Xray это **10808**, и `httpPort > 0` всегда → `Proxy.Type.HTTP` на `127.0.0.1:10808`
     (ветка `Proxy.Type.SOCKS` на `BASE_POOL_PORT` практически недостижима).
   - **Пулы работают, пул активен** → на 10808 слушает **`SmartPoolDispatcher`**
     (`SmartPoolManager.kt:213-219`, `SmartPoolDispatcher.kt:57-58`). Диспетчер **понимает HTTP
     CONNECT**: первый байт `0x43` ('C') → ветка `isHttpConnect` (`SmartPoolDispatcher.kt:72-113`),
     затем соединение к `balancer.getActiveLeader()` на `127.0.0.1:<localPort 30001+>`
     (`:153-162`) с внутренней SOCKS-авторизацией `SmartPoolManager.getPoolAuthCredentials()`
     (`:171-192`; `SmartPoolManager.kt:33-35`, `INTERNAL_POOL_USER` + случайный
     `poolSessionToken` на сессию). Значит **в режиме VPN+пул уровень 2 технически работает**, но:
     только через **лидера** (выбирает балансировщик), без выбора ноды, без ЧС, без ретраев, и при
     отказе диспетчер вызывает `balancer.penalize(currentNode)` (`:222, :241, :244`) — это
     **портит живой трафик**: `failCount++`, при 3 отказах кулдаун 2 минуты и ротация лидера
     (`SmartPoolBalancer.kt:140-155`).
   - **Ядро запущено без пула** (обычный профиль: VPN или «только прокси») → 10808 — это
     **SOCKS-инбаунд Xray** (`core/CoreConfigInboundBuilder.kt:20-35`: `inbound1.port = socksPort`,
     `auth = noauth` без SOCKS-кред). HTTP CONNECT к SOCKS-инбаунду не поддерживается → уровень 2
     падает. (Поэтому «через ноду» не работает даже при включённом VPN, если выбран не пул.)
4. **Уровень 3 (`SmartEphemeralPoolRunner`, `smartpool/SmartEphemeralPoolRunner.kt:27-93`) сейчас
   нерабочий — это D-5.**
   - Условие входа: `CoreServiceManager.isRunning()` == false (`:28, :31`). Т.е. **при включённом
     VPN/запущенном ядре уровень 3 не вызывается вообще**.
   - Поднимает **отдельный** `CoreController` (`CoreNativeManager.newCoreController` +
     `startLoop(configJson, 0)`, `:38-58`) с конфигом
     `SmartPoolConfigBuilder.buildMultiInboundConfig(context, candidates, limit)` (`:53`), где
     лимит = `max(STANDBY_CAPACITY=8, min(candidates, DEFAULT_PORT_LIMIT=256))` (`:55`).
   - Инбаунды `30001+` строятся с `auth = "password"` и `accounts = [INTERNAL_POOL_USER /
     poolSessionToken]` (`SmartPoolConfigBuilder.kt:121-126`), а раннер коннектится
     `Proxy.Type.SOCKS` на `127.0.0.1:BASE_POOL_PORT` (`:65-70`) **без кредов** → приветствие
     `05 01 00` без метода с паролем отклоняется (`GoLog: rejected proxy/socks: no matching auth
     method`, D-5 в отчётах 44/46).
   - Даже с авторизацией он пробует **только первый** порт 30001 (кандидат №0), а не «лидера» и не
     перебор нод; `SmartPoolManager.getValidPoolCandidates()` (`:34`) при выключенном ядре берёт
     область по `activeProfile` (null) → все группы и regex выбранного профиля.
   - Порт-риски: `buildMultiInboundConfig` при `isVpnMode()` (это **режим из настроек**, а не факт
     запущенного туннеля — `SettingsManager.isVpnMode()` = `PREF_MODE == VPN`, по умолчанию true!)
     добавляет инбаунд `socks-10807` (`addDirectSocksExit`, `SmartPoolConfigBuilder.kt:172-190`). Если
     10807/30001+ заняты другим ядром, эфемерный `startLoop` упадёт целиком.
5. **Фолбэк `HttpUtil.getUrlContentWithUserAgent`** (`AngSubscriptionUpdater.kt:51-62`) идёт через
   `Proxy.Type.HTTP` на `getHttpPort()` (10808) и передаёт **не** mimicry-заголовки, а
   `userAgent`/`requestHeaders` подписки; в пуле он тоже попадает в диспетчер (HTTP CONNECT → лидер),
   без пула — в SOCKS-инбаунд (не работает). Плюс это уже после `configText.isEmpty()`, т.е. при
   404-теле до него дело не доходит.
6. **Gist-синк** (`GistSyncManager.fetchUrlContent` / `GistSyncMatrixFetcher`) использует тот же
   каскад, но **без** mimicry-профиля и без ноды; к подписке не относится, но должен остаться
   работоспособным при рефакторинге сигнатур (вызовы из `settings/SettingsGistGroup.kt:94` и
   `SubscriptionUpdater.UpdateTask` для QS-плитки).

### Варианты «запроса подписки через ноду» — сравнение

| Вариант | Как | Плюсы | Минусы / риски | Вердикт |
|---|---|---|---|---|
| **A. Через диспетчер 10808 (HTTP CONNECT)** | `Proxy.Type.HTTP` на 127.0.0.1:10808, как сейчас в уровне 2 | уже работает, 0 нового сетевого кода | только лидер (выбор не наш), нет ЧС по нодам, `balancer.penalize` при отказе **портит живой трафик** (кулдаун/ротация), нет контроля, что именно лидер | **нет** (только как дешёвая «первая попытка» до перебора) |
| **B. Прямо в порт ноды `30001+` с внутренней SOCKS-авторизацией** | ручной SOCKS5-хендшейк (как `SmartPoolProber.probeSingleUrl`, `SmartPoolProber.kt:362-456`): greeting `05 01 02`, auth `INTERNAL_POOL_USER`/`poolSessionToken` (`SmartPoolManager.getPoolAuthCredentials()`), `CONNECT` ATYP=3 (домен), затем TLS и HTTP/1.1 GET с mimicry-заголовками | полный контроль: какая нода, в каком порядке, ЧС на ноду; **не трогает балансировщик** (никаких `penalize`/ротаций); работает и при VPN on, и при proxy-only; переиспользует уже существующий протокол | нужен небольшой свой HTTP-over-SOCKS клиент (в проекте уже есть образец в пробере); порты 30001+ существуют только пока пул жив; таймауты надо задавать самим (дедлайн на попытку) | **рекомендую как основной транспорт** |
| **C. Отдельный (дополнительный) инбаунд в основном конфиге пула** | добавить в `buildMultiInboundConfig` ещё один socks-инбаунд «для обновления» и правило | можно подключаться без авторизации | **ломает инварианты** (число inbounds/rules, `rules = cand + 3`, порядок правил, форма конфига) и требует пересборки конфига ради подписки; лишняя поверхность атаки на loopback; риск регресса SP-1/T1/T4 | **нет** |
| **D. Эфемерный пул (отдельный `CoreController`)** | тот же `buildMultiInboundConfig` во временном ядре, затем перебор портов 30001+ через **B** | работает при выключенном VPN/выключенном ядре; ничего не ломает в основном состоянии (порты 30001+ свободны, ядро не запущено) | второй `CoreController` в процессе; 10807-инбаунд при `isVpnMode()` (свободен, если ядро выключено); FD/время старта (234 ноды → ~0.3 с сборка + старт ~1 с); обязательно `stopLoop()` в `finally`; нельзя, когда пул уже жив (порты заняты) | **рекомендую для VPN off/ядро off** |
| E. `VpnService.protect()` / свои сокеты наружу | — | — | **прямо запрещено** clean-core; не нужно (приложение и так вне VPN) | нет |

**Ответ на «почему не через ноды» кратко:** потому что (а) приложение исключено из VPN и его
`fetchDirect` всегда идёт оригинальным IP; (б) переключение на «через ядро» происходит только при
**пустом** теле ответа, а 404/403/0-нод тело непустое; (в) при активном пуле единственный путь — HTTP
CONNECT в диспетчер 10808, а он ведёт к лидеру без выбора/ЧС и наказывает лидера при отказе; (г) при
работающем ядре без пула 10808 — это SOCKS-инбаунд, куда HTTP CONNECT не работает; (д) эфемерный
уровень 3 не умеет внутреннюю SOCKS-авторизацию (D-5) и пробует только порт 30001.

---

## §4 План этапа 2 (пункты `T6-1 … T6-10`)

Обозначения: **P0** — без этого требование владельца не выполнено; **P1** — качество/наблюдаемость.
Все лог-строки — тег `SmartPool`, `LogUtil.i/w/d`, **без URL/токенов/UUID**; имя ноды (`remarks`) и
номер локального порта — можно (так уже пишет пул). Запрещённых подстрок clean-core не появляется.

### T6-1 (P0). Чёрный список нод на цикл обновления
**Новый файл** `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SubUpdateCycle.kt` (чистый Kotlin,
без Android):
- `data class SubUpdateNode(val key: String, val remarks: String, val localPort: Int)` — либо
  переиспользовать `SmartNodeState.hash` (`SmartNodeHasher.computeNodeHash`) как ключ ЧС ноды.
- `class SubUpdateCycle(val id: Long, val subId: String, val startedAtMs: Long)` с
  `attempts: Int`, `blacklisted: LinkedHashSet<String>`, `lastVia: String`, `lastFailure: String`;
  методы `isBlacklisted(key)`, `markFailed(key, reason)`, `markSucceeded(via)`, `snapshot()`.
- `object SubUpdateCycleRegistry`: `fun start(subId: String): SubUpdateCycle` — новая запись
  (предыдущая по этому `subId` отбрасывается), `fun current(subId): SubUpdateCycle?`,
  `fun finish(subId, cycle)` — после успеха/исчерпания **удаляет** запись; доступ под
  `synchronized`/`ConcurrentHashMap`; `id` — `AtomicLong`.
- Память, **не MMKV** (владелец: «они новые будут для каждого цикла обновления»; переживать
  перезапуск процесса ЧС не должна). Лог `[SubUpdate]` не печатает ключи целиком (достаточно
  `remarks`+`localPort`, при желании `hash.take(8)`).
- **Инвариант:** после успеха запись удаляется (ЧС сброшена); новый вызов `start()` даёт пустую ЧС.

### T6-2 (P0). Транспорт «HTTP через конкретную ноду»: SOCKS5 + TLS + HTTP/1.1
**Новый файл** `smartpool/SubNodeHttpFetcher.kt`:
- `data class SubHttpResponse(val status: Int?, val body: String?, val error: String?)`
- `fun get(url: String, profile: MimicryProfile, socksPort: Int, auth: Pair<String,String>?, timeoutMs: Long): SubHttpResponse`
  — ручной SOCKS5: connect `127.0.0.1:socksPort` → `05 01 02` (с паролем) или `05 01 00` (без) →
  auth `user/pass` → `CONNECT` ATYP=3 (домен; IP-литерал можно ATYP=1) → TLS через
  `SSLSocketFactory.getDefault().createSocket(socket, host, port, true)` + `startHandshake()` →
  `GET <path> HTTP/1.1` с заголовками `applyMimicryProfile` (`User-Agent`, `Accept-Encoding`,
  `X-Device-*`, `Host`, `Connection: close`) → читать статус и тело (учитывать
  `Content-Length`/`Transfer-Encoding: chunked`/EOF), декодировать gzip через
  `SmartSubFetcher.decompressBytes(bytes, contentEncoding)` (`SmartSubFetcher.kt:399-410`).
- Образец — `SmartPoolProber.probeSingleUrl` (`SmartPoolProber.kt:362-456`): там тот же SOCKS5 с
  авторизацией, `arm()`-дедлайн на блокирующие операции и TLS-хендшейк; **вынести** из пробера общий
  мини-хелпер SOCKS-коннекта или продублировать компактно, не меняя сам пробер (P0 — не трогать пробу).
- Таймаут на попытку: **8 с** (connect 4 с + handshake/read остаток); дедлайн общий —
  `System.currentTimeMillis() + timeoutMs`.
- Юнит-тестируемо без ядра/сети: тест поднимает `ServerSocket` на `127.0.0.1:0` и играет роль
  SOCKS5-сервера (и при необходимости роль HTTP-сервера после CONNECT).

### T6-3 (P0). Перестроить каскад `SmartSubFetcher.fetchRawContentWithCascade`
Файл `smartpool/SmartSubFetcher.kt`:
- `fetchDirect` (`:344`) → возвращает `SubHttpResponse` (или пару `status`/`body`), проверяет
  `resp.isSuccessful` (`status in 200..299`); **не-200 = провал уровня**, тело не возвращается.
  (Сохранить gzip-декодирование и `applyMimicryProfile`.)
- Новая сигнатура с обратной совместимостью:
  `fun fetchRawContentWithCascade(subUrl, secret = null, profile = null, subId: String? = null): String`
  — при `subId == null` (Gist-вызовы: `GistSyncManager.kt:20-22`, `GistSyncMatrixFetcher.kt:42, 95`)
  поведение прежнее (1 → 2 → 3, но с проверкой `isSuccessful`).
- При `subId != null` (подписка, вызов из `AngSubscriptionUpdater.kt:44-49`):
  1. **Уровень 1**: direct. Критерий приёма: `200..299` **и** `isUsablePayload(content)`.
     `isUsablePayload` — переданный из вызывающего валидатор или
     `parseNodesFromPayload(content, logTelemetry = false).isNotEmpty()` (не логировать второй раз;
     `parseConfigViaSub` в `AngSubscriptionUpdater` остаётся как был и даёт итоговый `count`).
  2. **Уровень 2**: ноды активного пула (`T6-4`).
  3. **Уровень 3**: эфемерный пул (`T6-5`), если пула нет и ядро не запущено (см. §9 Q2).
  4. Возврат `""` только когда всё перебрано; в логах — итог (T6-8).
- Провал любого уровня — не исключение наружу (как сейчас `runCatching`), а нормальный переход к
  следующему.
- **Не ломать:** `fetchWithTierCascade` (`:46-49`) и `SmartCascadeFallbackTest` (использует только
  `decompressBytes`); `parseNodesFromPayload`/телеметрию `📋 [Sub] lines=…` (D1, `AngSubscriptionUpdater.kt:155`
  `logTelemetry=false`).

### T6-4 (P0). Обновление через ноды активного пула (VPN on / пул работает)
- В `SmartPoolManager` (`smartpool/SmartPoolManager.kt`, рядом с `getCurrentLeader():145`) добавить
  читаемый список кандидатов **без** изменения существующих методов:
  `fun getPoolUpdateCandidates(): List<SmartNodeState>` — `leader` + `balancer.getHotNodes()`
  (стендби) + остальные `balancer.listAll().filter { it.isAvailable() && it.latencyMs > 0 }`,
  без дублей по `localPort`, порядок: лидер → стендби по `latencyMs` → живые по `latencyMs`.
  (`SmartPoolBalancer.listAll():307`, `getHotNodes():310` уже есть; `balancer` приватный.)
- В новом `SubUpdateNodeFetcher` (можно в том же `SubUpdateCycle.kt`-файле или `SubUpdateViaNodes.kt`):
  `fun fetchViaPoolNodes(url, prof, cycle, candidates, fetcher): String?` — для каждого кандидата:
  если `cycle.isBlacklisted(hash)` → пропустить; `SubNodeHttpFetcher.get(url, prof, port=localPort, auth=getPoolAuthCredentials(), timeoutMs=8000)`;
  принять только `status in 200..299` и `isUsablePayload`; иначе `cycle.markFailed(hash, reason)`
  (`reason` = `status=404/nodes=0/timeout/refused/auth`) и **следующий** кандидат; при успехе —
  `cycle.markSucceeded("pool")` + возврат контента.
- Ограничить перебор: `MAX_NODE_ATTEMPTS = 12` (или все кандидаты, если меньше), общий дедлайн
  цикла `60 с` на подписку — чтобы обновление не висело (см. §6 R5).
- Если пул активен, но `getPoolUpdateCandidates()` пуст (0 нод/нет лидера) — считать уровень
  проваленным и идти дальше (в т.ч. в уровень 3, если ядро не запущено).
- Никаких вызовов `balancer.penalize`/`rotateLeader` из этого пути — **живой трафик не трогаем**.

### T6-5 (P0). Эфемерный пул при VPN off / ядро off (и при 0 нод / не-200)
Файл `smartpool/SmartEphemeralPoolRunner.kt`:
- Вход: `CoreServiceManager.isRunning()` == false (как сейчас) **и** нет активной пул-сессии
  (`SmartPoolManager.getCurrentLeader() == null`); уже есть `ephemeralMutex` (`:24`) — сохранить.
- Кандидаты: `SmartPoolManager.getValidPoolCandidates()` (`:34`), удалить уже чёрные из цикла
  (`cycle.isBlacklisted(hash)`), ограничить `limit` как сейчас (`:55`, но не больше
  `MAX_EPHEMERAL_NODES = 16`, чтобы не поднимать 256 портов ради обновления; T6-4-перебор берёт
  первых `MAX_NODE_ATTEMPTS`).
- Запуск: `CoreNativeManager.initCoreEnv(context)` + `newCoreController(dummyHandler)` +
  `SmartPoolConfigBuilder.buildMultiInboundConfig(context, candidates, limit)` + `startLoop(json, 0)`
  (`:38-58`) — как сейчас, но **после старта** подождать готовности (сейчас `Thread.sleep(200)`,
  `:60`; предложить ожидание до 3 с с проверкой TCP-connect на 30001 или фиксированные 500 мс).
- **Главное исправление:** для каждой попытки — `SubNodeHttpFetcher.get(url, prof,
  port = BASE_POOL_PORT + index, auth = SmartPoolManager.getPoolAuthCredentials(), …)` (T6-2) —
  с внутренней SOCKS-авторизацией (устраняет D-5) и **перебором** нод, а не одним 30001.
- `finally`: `controller?.stopLoop()` (как `:91`), лог `⏹️ [EphemeralPool]` (существующий),
  `SubUpdateCycleRegistry.finish(...)` только по завершении всего цикла (успех/исчерпание), а
  промежуточные ЧС — в `cycle`.
- Учесть 10807-инбаунд (`addDirectSocksExit`, `SmartPoolConfigBuilder.kt:172`): при выключенном
  ядре порт свободен; если `startLoop` не поднялся, в логе — причина (WARN), уровень считается
  проваленным, исключение не всплывает.
- Ни в коем случае не вызывать `SmartPoolManager.stop()` / `startSession()` — это состояние
  основного пула.

### T6-6 (P0). Запуск из всех триггеров, включая ручное обновление
- Единая точка входа уже одна — `AngSubscriptionUpdater.updateConfigViaSub` (`:28`): передать
  `it.guid` в `fetchRawContentWithCascade` (`:44-49`), открыть/закрыть цикл здесь же:
  `val cycle = SubUpdateCycleRegistry.start(it.guid)` в начале (после проверок enabled/url) и
  `SubUpdateCycleRegistry.finish(it.guid, cycle)` в конце (успех — `markSucceeded`, провал —
  лог; сброс в любом случае, но **запоминаем** факт сброса для лога/статуса).
- Проверить, что новый путь получают: ручное из главного меню (`MainServerOperations.kt:18-25`),
  ручное из подписок (`SubscriptionsViewModel.kt:101-131`), сервис с `forcedUpdate` (`SubscriptionUpdateService.kt:129-130`),
  WorkManager (`SubscriptionUpdater.UpdateTask:222-252`), SmartPool-автообновление
  (`SmartPoolSubAutoUpdater.kt:63`), импорт по схеме (`UrlSchemeActivity.kt:41-49, 65-90`),
  `AngConfigManager.updateConfigViaSubAll()` (`AngConfigManager.kt:17-27`).
- `force`/`callerIntervalMs`: ручные вызовы уже проходят `canUpdate` (`callerIntervalMs = 0` →
  `true`, `SubscriptionUpdateCoordinator.kt:13-26`); менять это не нужно.
- Gist-вызовы (`GistSyncManager.fetchUrlContent`, `GistSyncMatrixFetcher`) оставить с
  `subId = null` (без цикла и без нод) — их поведение не должно измениться, кроме проверки
  `isSuccessful` в `fetchDirect`.

### T6-7 (P1). Отрицательный случай «перебрали все рабочие ноды — обновление не получено»
- В `AngSubscriptionUpdater` при `count == 0` (ветка `:95-96`, сейчас без лога) добавить:
  `LogUtil.w(TAG, "❌ [SubUpdate] Подписка '…': обновление не получено, попыток=${cycle.attempts}, нод в ЧС=${cycle.blacklistSize}, последняя причина=…")`
  — без URL/секретов. В ветке `configText.isEmpty()` (`:63-66`) — добавить к существующему WARN
  сводку `via`/`attempts`/`blacklistSize`.
- UI: новых полей не заводить — `SubscriptionUpdateResult(failureCount = 1)` уже даёт тост с числом
  ошибок (`SubscriptionsViewModel.kt:115-129`) и уведомление в сервисе. Индикатор прогресса/статуса
  в UI — открытый вопрос (§9 Q4), по умолчанию **не делать** (P1).
- Лог успеха: `✅ [SubUpdate] Подписка '…' получена через <direct|pool|ephemeral> ноду 'remarks'
  (порт 30043) с попытки N; ЧС цикла (k нод) сброшена` — чтобы на устройстве был явный маркер
  требования 4.

### T6-8 (P1). Телеметрия (только тег `SmartPool`, без секретов)
Строки-якоря для приёмки (`logcat -s SmartPool:*`):
- `🔄 [SubUpdate] Цикл #<id> подписка '<remarks>': старт (tier=direct)` — начало;
- `↩️ [SubUpdate] Прямой ответ отклонён: code=<n|err> nodes=<k> → пробую через ноды пула (M)` —
  отказ уровня 1 (именно то, чего не хватало);
- `🚫 [SubUpdate] Нода '<remarks>' (порт <port>) в ЧС цикла: <reason>` — каждая неудачная нода;
- `✅ [SubUpdate] Получено через ноду '<remarks>' (порт <port>): статус 200, узлов N` — успех;
- `♻️ [SubUpdate] ЧС цикла #<id> сброшена после успеха (было k нод)` — сброс;
- `❌ [SubUpdate] Все рабочие ноды перебраны (M из M, ЧС k), обновление не получено` — негатив;
- `⚡ [EphemeralPool] …` (существующие) — подъём/останов эфемерного ядра;
- GoLog ядра (`accepted tcp:<host>:443 [in-300XX -> out-300XX]`) — независимое подтверждение, что
  запрос реально ушёл через ноду (использовалось в отчёте 46).

### T6-9 (P1, опционально). Счётчики в `/status`
- Если успеется: в `SmartPoolStatusServer.buildStatusJson` (`SmartPoolStatusServer.kt:117-200`)
  **аддитивно** добавить ключ `"subUpdate": { "cycle": id, "attempts": N, "blacklist": k,
  "lastVia": "pool|ephemeral|direct|none", "lastResultAt": ts }` из `SubUpdateCycleRegistry`
  (последний завершённый цикл). Формат `/status` и `/sweep` для существующих ключей **не меняется**.
- Если время этапа 2 ограничено — пункт можно снять (приёмка тогда проверяет всё по логам).

### T6-10 (P0). Тесты (JVM) и регрессия
См. §7.

**Порядок работ этапа 2 (куски):** 1) T6-1 + T6-2 + юнит-тесты; 2) T6-3 + T6-4 + T6-6; 3) T6-5;
4) T6-7 + T6-8 (+T6-9); 5) полный прогон тестов/линт/сборка. Коммит — оркестратор.

---

## §5 Инварианты — что НЕ должно измениться

1. **Форма конфига пула:** `SmartPoolConfigBuilder.buildMultiInboundConfig` не меняется по составу:
   при `packs=0` — `rules = cand + 3` (например `cand=212 → rules=215`), `inbounds = cand + 1`
   (пул + `socks-10807` в VPN-режиме), `outbounds = cand + 3`; порядок правил: blacklist → правила
   `in-3000X → out-3000X` → routing-паки (ниже `in-`-правил, выше PRIVATE_IP) → `direct` для
   `PRIVATE_IP_LIST`; инбаунды 30001+ с `auth = "password"` и `INTERNAL_POOL_USER`/`poolSessionToken`.
2. **Порты:** 10808 — диспетчер (SOCKS5 + HTTP CONNECT), 10807 — `socks-10807 → direct-original`
   (T1), 29998 — статус-сервер (`/status`, `/sweep`), 30001…30000+`cand` — ноды пула. Никаких новых
   постоянных портов не заводить; эфемерный пул использует тот же диапазон и закрывает его за собой.
3. **Протокол диспетчера и `/status`, `/sweep`** — не ломать (новые ключи только аддитивно).
4. **Поведение пула:** SP-1 (F1–F6), F4 (семантика фильтра/regex), T1 (10807), T3 (routing-паки),
   T4 (sweep/счётчики/дедуп/транспорт), U1 (D-1/D-2/D-3; blacklist.json в routing) — без изменений.
   `SmartPoolProber.probeLocalSocks/probeSingleUrl` не менять по смыслу (общий хелпер — только вынос).
5. **`VpnBuilderHelper.configurePerAppProxy` / `addDisallowedApplication`** — не трогать.
6. **Чистота clean-core:** 0 совпадений по `POLICYGROUP|policyGroup|res/layout|Binding|BaseActivity|
   V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|VpnService.protect` в изменённых файлах;
   UI — только Compose (в этом плане UI-изменений нет вовсе).
7. **Gist-путь** (`GistSyncManager.fetchUrlContent`, `GistSyncMatrixFetcher`) — работает как раньше,
   без mimicry-профиля и без перебора нод; единственное допустимое изменение — отказ от тела при
   не-200 (это исправление).
8. **`SmartSubFetcher` API** — `fetchRawContentWithCascade(url, secret, profile)` и
   `fetchWithTierCascade` остаются вызываемыми без новых обязательных параметров.
9. **Логи:** тег `SmartPool`; в строках нет URL подписки, `X-Device-OS`-токена, UUID/ключей нод,
   Gist-токенов; `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` (D1) не дублируется.
10. **Тесты:** база 95 наборов / 519 тестов / 0 failed / 0 errors / 1 skipped не должна падать;
    пропущенный тест (1 skipped) остаётся пропущенным; живые тесты не включаются в зелёный прогон.

---

## §6 Риски

| # | Риск | Проявление | Митигация в плане |
|---|---|---|---|
| R1 | Цикл обновления блокирует UI/сервис надолго (перебор 12 нод × 8 с + старт эфемерного ядра) | тост/уведомление «висит», WorkManager таймаутит | общий дедлайн цикла `60 с` на подписку; `MAX_NODE_ATTEMPTS=12`; таймаут попытки 8 с; все вызовы уже вне main-потока (`Dispatchers.IO`/сервис/`runBlocking` внутри IO) |
| R2 | Гонка с `SmartPoolManager.onCoreStarting/onCoreStarted` (`startSession` сначала делает `stop()`) | подмена сессии, лидер пропал, ЧС «поехала» | уровень 3 стартует **только** при `CoreServiceManager.isRunning()==false`; `SmartPoolManager.stop()`/`startSession()` из подписки не вызываются; кандидаты и `SmartNodeState` читаются внутри попытки; цикл — отдельный объект без ссылок на `balancer` |
| R3 | Двойной старт ядра / конфликт портов 30001+ и 10807 | эфемерный `startLoop` падает (bind error), пул ломается | `ephemeralMutex` (уже есть) + проверка `CoreServiceManager.isRunning()` + `SmartPoolManager.getCurrentLeader() == null`; при неудаче — WARN и отказ уровня, не исключение |
| R4 | Утечка сокетов/FD (при 234 нодах лимит open files 32768, уже ~540 открытых) | падение ядра/приложения | каждое соединение в `use {}`, `socket.close()` в `finally`, дедлайн-таймауты; эфемерный пул ограничен 16 нодами |
| R5 | Бесконечный/повторяющийся перебор | автообновление «съедает» батарею/трафик | один проход по кандидатам на цикл; каждый провал — в ЧС цикла; следующий цикл начинается только по новому триггеру/таймеру |
| R6 | `balancer.penalize` через диспетчер портит живой трафик | лидер уходит в кулдаун, пользователь теряет соединение | транспорт «через ноду» идёт **прямо в порт 30001+**, не через диспетчер; `penalize` не вызывается |
| R7 | Побочный эффект для балансировщика от наших «неудач» | не нужен и вреден | в план не входит; ЧС — только наша, в памяти |
| R8 | Фоновые ограничения Android (Doze, WorkManager, батарея), таймеры не срабатывают вовремя | автообновление подписки «не случилось» | поведение не новое; эфемерный пул работает без `VpnService`, разрешений не требует; в отчётах этапа 2 — отметить как непроверенное в фоне |
| R9 | Оборванный/чужой ответ принимается за подписку | «Распарсено N узлов» где N=0/мусор; порча списка нод | критерий приёма — `200..299` **и** `parseNodesFromPayload(...).isNotEmpty()`; при отказе уровень идёт дальше, `parseConfigViaSub` остаётся финальным арбитром `count` |
| R10 | Регресс Gist-синка (вызывается после каждой успешной подписки) | пропал `rules.json`/`blacklist.json` | `subId = null` для Gist-вызовов; отдельный тест |
| R11 | Секреты в логах (URL подписки, mock-токен, ключи) | утечка | в логах только `remarks`, локальный порт, статус, число узлов; URL не печатается (существующая строка `📥 [Подписка] … (URL: …)` — оставлена как есть, это текущее поведение) |
| R12 | Эфемерный пул берёт `SmartPoolConfigBuilder` с `addDirectSocksExit` (10807) при `isVpnMode()` | bind-ошибка 10807, если порт ещё держит умирающее ядро | `finally`-останов основного цикла это гарантирует (порт освобождается вместе с ядром); WARN при отказе; при необходимости — параметр `includeDirectSocksExit` не вводить без нужды (это поменяло бы сигнатуру) |
| R13 | Смена `fetchDirect` на возврат структуры ломает тесты/вызовы | красный прогон | `fetchDirect` приватный (`SmartSubFetcher.kt:344`); публичные сигнатуры сохраняются; новые параметры — со значениями по умолчанию |
| R14 | Нода-«ломатель»: через ноду ответ 200, но с подменённым/битым payload | 0 нод → нода в ЧС → следующая | уже покрыто критерием «200 + parse>0»; битый payload логируется как `nodes=0` |

---

## §7 План проверки (для этапа 2)

**База (снята этапом 1 из `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`):**
`suites=95  tests=519  failures=0  errors=0  skipped=1` (95 файлов `*Test.kt` в
`app/src/test/java/com/v2ray/ang/**`). Линт по прошлым отчётам: **0 errors / 289 warnings**.
После этапа 2 ожидаем: `failures=0 errors=0 skipped=1`, новые наборы +N, тесты +M (числа снять из XML
после `--rerun-tasks --no-build-cache`), `assembleFdroidDebug` — `BUILD SUCCESSFUL`, линт — **0 errors**,
новых warnings на изменённых файлах нет.

**Новые JVM-наборы (имена и что проверяют):**
1. `smartpool/SubUpdateCycleTest` — новый цикл пустой; `markFailed` добавляет ключ; `isBlacklisted`
   истинно; `markSucceeded` + `finish` → регистр пуст; повторный `start(subId)` даёт новый `id` и
   пустую ЧС; два разных `subId` независимы; конкурентный `markFailed` из 4 потоков не теряет записи.
2. `smartpool/SubNodeHttpFetcherTest` — фейковый SOCKS5-сервер на `127.0.0.1:0`: (а) успех: greeting
   `05 01 02`, пароль принят, CONNECT ATYP=3, затем «HTTP-сервер» отдаёт `200` + gzip-тело → `status=200`,
   тело декодировано; (б) неверный пароль → `SubHttpResponse(error=…, status=null)`; (в) таймаут (сервер
   молчит) → ошибка за ≤ timeoutMs+ε; (г) `404` → `status=404`; (д) чанкованный ответ/`Content-Length`.
   Ядро/Android не нужны, сеть — только loopback.
3. `smartpool/SubUpdateCascadeTest` — с внедряемыми лямбдами `directFetcher` / `nodeFetcher` /
   `ephemeralFetcher` (без сокетов): порядок уровней; `404` у direct → идёт уровень 2; `200`+0 нод →
   идёт уровень 2; успех на 2 → уровень 3 не вызывается; успех на 3; все провалены → `""`; ЧС
   заполняется и **не** даёт повторно пробовать ту же ноду; после успеха ЧС пуста; `MAX_NODE_ATTEMPTS`.
4. `smartpool/SubUpdateCandidatesTest` — `SmartPoolManager`-подобный выбор: лидер первым, стендби по
   `latencyMs`, потом живые (`latencyMs>0`, `isAvailable`), мёртвые/кулдаун/`isBanned` исключены, дублей
   по порту нет, чёрные пропущены, лимит попыток соблюдён (чистая функция — без Android).
5. `smartpool/SmartEphemeralPoolRunnerTest` (расширить существующий) — `isCoreActive()==true` → `null`
   без запуска; `limit` эфемерного пула ≤ 16; при `candidates.isEmpty()` — `null` и лог.
6. Правки существующих: `SmartCascadeFallbackTest` (декодирование — без изменений);
   `SmartSubFetcherTelemetryTest` (строки `📋 [Sub]` не изменились); `SmartSubAutoUpdaterTest`/
   `SubscriptionUpdateCoordinatorTest` (не менялись); `SmartPoolConfigBuilderRoutingPackTest` /
   `DirectSocksInboundTest` — инвариант `rules = cand + 3` не сломан.
7. `HttpUtilTest`/`HttpRedirectGuardTest` — не трогать (проверяют `HttpUtil`, а не `SmartSubFetcher`).

**Команды этапа 2 (запускает этап 2, не этап 1):**
```powershell
$env:ANDROID_HOME='E:\Android\Sdk'; cd E:\v2rayNG\V2rayNG
.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain
.\gradlew.bat :app:lintFdroidDebug --console=plain
.\gradlew.bat :app:assembleFdroidDebug --console=plain
```
Числа — только из XML `app\build\test-results\testFdroidDebugUnitTest\*.xml`.
Живые тесты (`SmartSubOnlineIntegrationTest` и пр.) не включать.

**Чего в JVM-тестах проверить нельзя (уходит в §8):** реальный старт эфемерного ядра, реальные
порты 30001+/10808, реальный обход через ноды, поведение VPN.

---

## §8 Чек-лист этапа 3 (устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

Общие приготовления (как в отчётах 25/40/46): `install -r` из APK этого этапа; одна подписка
`import sub`; профиль пула `Overseas Auto`; `adb -s ca8fcf7 forward tcp:29998 tcp:29998` для
`/status`; лог `adb -s ca8fcf7 logcat -c` перед сценарием, затем
`adb -s ca8fcf7 logcat -d -s SmartPool:* GoLog:* AndroidRuntime` (плюс `grep 'accepted tcp'`).

### 8.1 Как эмулировать «недоступность для оригинального IP» (подсказка владельца)

Ключ к эмуляции: приложение **исключено из VPN** (`VpnBuilderHelper.kt:61`), поэтому прямой запрос
всегда идёт с **оригинального IP** устройства, а запрос «через ноду» выходит из **VPS-ноды**. Значит
эмулятор — сервер, который различает источник. Ниже три схемы; **основная — A**.

**Схема A (основная, дословно по владельцу: «прокинуть порт к ноуту»).**
1. На ноуте — маленький HTTP-сервер (Python, свой скрипт, не `http.server`): слушает `0.0.0.0:8099`,
   отдаёт payload подписки (файл `sub.txt` из `docs/sub-nodes.txt` или свежий, как в отчётах 25/40),
   **но только если IP клиента НЕ равен IP устройства**; для «оригинального» IP — `404` и тело 19 байт
   (ровно то, что реальный эндпоинт отдаёт без `X-Device-OS`-токена). В лог сервера — строка
   `peer=<ip> → 200|404`.
2. Порт ноута проброшен так, чтобы до него дотягивались и устройство, и ноды: либо проброс порта на
   роутере (публичный адрес ноута), либо туннель до VPS. Устройство ходит на этот адрес напрямую с
   «оригинального» IP → `404`.
3. Подписка `import sub` указывает на этот URL. Ожидание: `fetchDirect` получает `404` → отклонён →
   перебор нод пула → первая же живая нода (лидер) получает `200` → `✅ [SubUpdate] … через ноду …`
   → `Распарсено N узлов`, `⚡ [Сверка хэша]` (или `🔍` если состав тот же), ЧС сброшена.
4. В логе сервера на ноуте видно **два** запроса: `peer=<IP устройства> → 404`, затем
   `peer=<IP VPS-ноды> → 200` — это и есть прямое доказательство «через ноду».

**Схема B (локальная, если проброс порта наружу невозможен; проверяет перебор, ЧС и негативный
случай).** `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`, сервер на ноуте `127.0.0.1:8099` **всегда
отдаёт `404`** (или `200` с телом `ok`). Подписка смотрит на `http://127.0.0.1:8099/sub.txt`:
- прямой уровень получает `404` → отклонён (в логе `↩️ [SubUpdate] Прямой ответ отклонён: code=404 …`);
- уровень 2 идёт в ноды пула: в GoLog ядра видны `accepted tcp:127.0.0.1:8099 [in-300XX → out-300XX]`
  и отказ соединения (для VPS `127.0.0.1:8099` — свой loopback);
- каждая нода попадает в ЧС (`🚫 [SubUpdate] Нода '…' (порт …) в ЧС цикла`), перебор ограничен
  `MAX_NODE_ATTEMPTS`, итог — `❌ [SubUpdate] Все рабочие ноды перебраны …` и `Распарсено 0 узлов`;
- повторный запуск (ручное «Обновить подписку») — новый цикл: ЧС снова пуста (видно по `Цикл #<id>`,
  id растёт), ноды пробуются заново → подтверждает требование «новые ЧС на каждый цикл».

**Схема C (локальная, даёт настоящий `200` **через ноду** без внешнего проброса — рекомендую как
дополнение к A/B, если роутер/туннель недоступны).** «Нодой» становится сам ноут:
1. На ноуте — HTTP-сервер подписки на `0.0.0.0:8099` (отдаёт payload) и простой SOCKS5-сервер на
   `0.0.0.0:1080`.
2. `adb -s ca8fcf7 reverse tcp:1080 tcp:1080` (устройство connect'ится на свой `127.0.0.1:1080` →
   SOCKS5 на ноуте).
3. В локальную тестовую подписку (`sub.txt` для импорта) добавить **1–2 SOCKS-ноды** вида
   `socks://:@<LAN-IP ноута>:1080#LaptopNode` (формат — `fmt/SocksFmt.kt`; `SmartPoolNodeFilter`
   пропускает приватные LAN-адреса — `SmartPoolNodeFilter.kt:13-22`; `CoreOutboundBuilder.kt:13` умеет
   `EConfigType.SOCKS`, `toOutboundSocks`). Вторая нода — на порт, где SOCKS-сервера нет (мёртвая:
   проверит ЧС и переход к следующей).
4. URL подписки для обновления — **`http://127.0.0.2:8099/sub.txt`**: на устройстве `127.0.0.2` —
   собственный loopback, там никто не слушает → **прямой уровень падает** (`ECONNREFUSED`), а через
   SOCKS-ноду ноута запрос уходит на ноут, где `127.0.0.2:8099` = тот же HTTP-сервер (`0.0.0.0`) →
   **`200` + payload**. Так «оригинальному IP» (устройству) адрес недоступен, а «ноде» — доступен.
5. В пуле (VPN on) и/или на эфемерном пуле (VPN off) ожидается: `↩️ … → перебор`, `🚫` на мёртвую
   ноду, `✅ [SubUpdate] Получено через ноду 'LaptopNode' …`, `♻️ ЧС сброшена`, `Распарсено N узлов`.
   Независимое подтверждение: `curl --socks5-hostname 127.0.0.1:10808 http://127.0.0.2:8099/sub.txt`
   отвечает `200`, а `curl http://127.0.0.2:8099/sub.txt` с устройства — отказ.

**Какая схема основная:** **A** (прямое соответствие словам владельца и она же проверяет «через
ноду» без подлога). **B** обязательна как быстрая проверка отказов/ЧС/сброса. **C** — если A
невозможна (нет возможности открыть порт ноута наружу): она даёт настоящий `200` через ноду, но
честно считать её «модельной» (нода — ноут, а не VPS).

### 8.2 Пункты чек-листа

| # | Что проверить | Как | PASS |
|---|---|---|---|
| 1 | Сборка/установка | `install -r` APK этапа, `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` | приложение стартует, `FATAL EXCEPTION` 0 |
| 2 | База: пул `Overseas Auto` на `import sub` | FAB «Запустить службу», `logcat -s SmartPool:*` | `starting session … pool size: N`, `built multi-inbound config: nodes=N, inbounds=N+1, outbounds=N+3, rules=N+3 … directSocks=socks-10807`, `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998` (инварианты §5) |
| 3 | Уровень 1 отвергает не-200 | схема B: прямой `404` | `↩️ [SubUpdate] Прямой ответ отклонён: code=404 …` (а не молчаливое «Распарсено 0»); раньше такого не было |
| 4 | Перебор нод и ЧС (VPN on, пул) | схема B | `🚫 [SubUpdate] Нода '…' (порт 300XX) в ЧС цикла` ≥ 1 (столько же попыток, не больше `MAX_NODE_ATTEMPTS`); в GoLog `accepted tcp:127.0.0.1:8099 [in-300XX → out-300XX]`; лидер/стендби пула при этом не штрафуются (`/status`: `failCount` не растёт от наших попыток) |
| 5 | Успех через ноду (VPN on) | схема A (или C) | `✅ [SubUpdate] Получено через ноду '<remarks>' (порт 300XX): статус 200, узлов N`; `📋 [Подписка] Распарсено N узлов`; `⚡/🔍 [Сверка хэша]`; `♻️ ЧС цикла #… сброшена после успеха`; в логе сервера ноута `peer=<IP ноды> → 200` |
| 6 | Сброс ЧС и новый цикл | схема B → схема A (или B ×2) | в двух циклах `id` растёт и ЧС второго начинается пустой (попытки снова с лидера); после успеха ЧС пуста |
| 7 | VPN off / ядро off | выключить службу, затем ручное «Обновить подписку» на схеме B (и/или C) | `⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (M нод)…`; `SmartPool: … built multi-inbound config`; попытки через `30001+` с авторизацией (нет `no matching auth method` в GoLog); в конце `⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты`; порты 30001+ после — не в LISTEN |
| 8 | Негативный случай | схема B, все ноды недоступны | `❌ [SubUpdate] Все рабочие ноды перебраны (M из M, ЧС k), обновление не получено`; `📋 Распарсено 0`; UI-тост с `failureCount=1` (числа в тосте); приложение не падает, пул/VPN не ломаются |
| 9 | Ручное обновление запускает механизм | меню «Обновить подписку» и экран подписок → «Обновить» | те же строки `[SubUpdate]` в логе (не только автотаймер) |
| 10 | Инварианты и регрессии | как в отчёте 46 §3: `10808 socks → 204`, `10807 socks/http → 204`, `/status` 200, лидер менялся (не только один), порты LISTEN = `cand` (30001…30001+cand-1) + 10807/10808/29998, `FATAL EXCEPTION` 0, `EMPTY pool` 0 | все пункты PASS |
| 11 | `/status` (если T6-9 сделан) | `adb forward tcp:29998`; `curl http://127.0.0.1:29998/status` | ключ `subUpdate` присутствует и меняется после цикла; старые ключи на месте |
| 12 | Gist не сломан | в логе после успешного обновления `[GistSync] …`; после чистого старта | `SmartPool profiles synced from Gist rules: 3` (как в отчёте 25) / без новых ошибок |

**Вердикт:** `PASS` — все пункты с доказательствами из logcat/`/status`/лога сервера ноута и
отсутствием регрессов; `WARN` — механизм работает, но какой-то пункт (например, схема A) заменён
модельным (C) или `/status`-счётчики не сделаны; `FAIL` — уровень 1 всё ещё «съедает» не-200, или
неты перебора/ЧС/сброса нет, или сломан любой инвариант §5.

---

## §9 Открытые вопросы (с рекомендацией)

1. **Транспорт «через ноду».** Рекомендация: **B — прямо в порт ноды 30001+ с внутренней
   SOCKS-авторизацией** (свой мини-клиент SOCKS5+TLS+HTTP по образцу пробера). Диспетчер 10808 не
   использовать для перебора: он ведёт к лидеру и штрафует его. Вопрос владельцу не требует ответа —
   это инженерный выбор этапа 1.
2. **Поднимать ли эфемерное ядро только при выключенном VPN?** Рекомендация: **да, только когда
   `CoreServiceManager.isRunning()==false`** (и нет активной пул-сессии). Если ядро запущено с
   обычным (не-пул) профилем, обновление идёт через SOCKS-инбаунд 10808 (один «профиль-нода», без
   перебора) — либо, как опция этапа 2, эфемерный пул допускается и в этом случае (порты 30001+
   свободны); по умолчанию — **не поднимать** второй ядро поверх работающего, чтобы не рисковать.
3. **Лимиты цикла.** Рекомендация: `MAX_NODE_ATTEMPTS = 12`, таймаут попытки 8 с, общий дедлайн
   цикла 60 с, эфемерный пул — не более 16 нод. Если владелец хочет «пока не пройдём все рабочие
   ноды» буквально — поднять лимит до всех `cand` (212) не рекомендуется (212 × 8 с > 28 минут).
4. **UI-индикатор.** Рекомендация: **не делать** в T6 (никаких новых экранов/строк): достаточно
   существующего тоста `SubscriptionUpdateResult` и логов. Если владелец захочет — отдельная задача
   (Compose-строка в уведомлении сервиса).
5. **Ручное обновление при работающем VPN-туннеле.** Рекомендация: не менять поведение — ручное
   обновление идёт тем же путём (direct → pool-ноды при VPN on → эфемерный при VPN off); туннель и
   пул не перезапускаются.
6. **Нужно ли хранить ЧС в MMKV/переживать перезапуск?** Рекомендация: **нет** — владелец явно
   сказал «они новые будут для каждого цикла обновления».
7. **Что делать с 404-телом при `parseConfigViaSub` (текущая ветка `:95-96` без лога)?**
   Рекомендация: добавить WARN (T6-7) — не менять возвращаемое значение.
8. **Схема проверки на устройстве (A/B/C, §8.1).** Нужен ответ владельца, есть ли возможность
   открыть порт ноута наружу (схема A) или используем B+C. Рекомендация: **B обязательно**, A — если
   владелец пробросит порт, иначе C.

---

## §10 Состояние для следующего агента

- **Сделано (этап 1, отчёт 48):** разведка всех триггеров и всего пути обновления подписки
  (`§2`), разбор «почему не через ноды» с фактами (`§3`), сравнение вариантов транспорта,
  пронумерованный план `T6-1 … T6-10` (`§4`), инварианты (`§5`), риски R1–R14 (`§6`), план
  проверки с именами тестов и числами (`§7`), чек-лист и три схемы проверки на устройстве (`§8`),
  открытые вопросы с рекомендациями (`§9`). Код не правился, `gradle`/`adb`/`make` не запускались.
- **Числа базы:** 95 наборов / 519 тестов / 0 failures / 0 errors / 1 skipped (из XML,
  `tmp-agents/count48.py`); 95 файлов `*Test.kt`; линт 0 errors / 289 warnings (по отчётам).
- **HEAD/ветка:** `clean-core` @ `f257301e`; дерево чистое до этапа 1 (после — только
  `docs/reports/48-…`, `docs/state/t6.md`, `tmp-agents/trace-48.md`).
- **Следующие номера:** этап 2 — **отчёт 51** (`docs/reports/51-t6-subscription-update-fix.md`),
  этап 3 — **отчёт 52** (`docs/reports/52-t6-subscription-update-acceptance.md`). Номера 49 и 50
  заняты задачей T5 — не трогать `docs/reports/47-*`, `docs/state/t5.md`, `tmp-agents/trace-47.md`.
- **Что не проверено на этапе 1 (и почему):** реальное поведение эфемерного пула на устройстве
  (этап 1 не запускает ни ядро, ни устройство); фактический статус `SmartSubOnlineIntegrationTest`
  (1 skipped — не выяснял, какой именно тест); актуальность `docs/sub-nodes.txt` (помечен как
  устаревший — при этапе 3 брать свежий payload, как в отчётах 40/46).
- **Блокеры:** нет. **Развилки для оркестратора:** выбор схемы проверки (§9 Q8) и подтверждение
  лимитов (§9 Q3).
