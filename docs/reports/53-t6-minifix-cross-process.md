# 53 — этап 2 T6: мини-фикс D1/D2 (межпроцессное состояние SmartPool)

**Дата:** 2026-12-28. **Ветка:** `clean-core` @ `ab8d474e` (дерево чистое на старте; коммитов и пушей не было).
**Задача:** закрыть два дефекта приёмки отчёта 52 — **D1** (каскад обновления подписки в UI-процессе
не видел живой пул/ядро `:daemon` и поднимал эфемерный пул на занятых портах) и **D2** (`subUpdate` в
`/status` процесса `:daemon` не менялся, потому что реестр циклов был in-process).
**На устройстве не работал** (`adb` на этапе 2 запрещён), release/master не трогал.

---

## §1 Что изменено

| Файл | Что | До → после |
|---|---|---|
| `app/src/main/java/com/v2ray/ang/smartpool/SubUpdateSharedState.kt` (новый, 393 стр.) | Межпроцессное состояние: `SubUpdateSharedStore` (сеам), `MmkvSharedStore` (`MMKV.mmkvWithID("SMARTPOOL_SUB_UPDATE", MMKV.MULTI_PROCESS_MODE)`), `PoolSharedSnapshot`/`CoreSharedSnapshot`/`CycleSharedSnapshot`, кодек `encode*/decode*`, писатели `publishPool/clearPool/publishCore/publishCycle`, читатели `poolSnapshot/isPoolSessionActive/poolNodes/poolAuth/isCoreRunning/sharedCycleStatus`, `SubUpdateProcessState` (сеам состояния для каскада), `SubUpdateHeartbeat`, `CoreSharedStatePublisher` | не было → есть (D1+D2) |
| `.../smartpool/SubUpdateCycle.kt:56-64,130-176` | `SubUpdateCycle` получил хук `onChange`; `markFailed/recordAttempt/recordNodeAttempt/markSucceeded/clearBlacklist` уведомляют его после изменения (вне `synchronized`) | снимок цикла никуда не уходил → каждое изменение цикла видно в общем состоянии |
| `.../smartpool/SubUpdateCycle.kt:178-222` | `SubUpdateCycleRegistry.start/finish` публикуют снимок цикла (`publishRunning`/`publishFinished`) | реестр был чисто локальным → `:daemon` видит чужой цикл |
| `.../smartpool/SubUpdateCycle.kt:234-278` | `statusSnapshot()`: идущий локальный цикл — приоритет; если локального снимка нет — берётся из общего состояния; из завершённых побеждает более новый (`sharedIsNewer` по `lastResultAt`, затем `cycle`) | `subUpdate` всегда из локального реестра (в `:daemon` — нули) → свежий снимок из MMKV, форма секции та же |
| `.../smartpool/SubUpdateCascade.kt:63-68` | Уровень 3 (эфемерный пул) запускается только при `!isCoreRunning() && !hasPoolSession()` | `if (!isCoreRunning())` → оба флага (D1) |
| `.../smartpool/SmartSubFetcher.kt:83-86` | Каскад берёт `isCoreRunning`/`hasPoolSession` из `SubUpdateProcessState` | `CoreServiceManager.isRunning()` / `SmartPoolManager.getCurrentLeader() != null` (объекты процесса) → своё состояние либо снимок `:daemon` |
| `.../smartpool/SmartSubFetcher.kt:96-104` | `fetchViaPoolNodesAttempt` берёт кандидатов и креды через `SubUpdateProcessState.poolCandidates()/poolAuth()` | `SmartPoolManager.getPoolUpdateCandidates()` (в UI-процессе `balancer == null` → `no_pool`) → ноды и `user+token` из снимка → перебор портов `30001+` живого пула |
| `.../smartpool/SmartPoolManager.kt:17-27,250-257,288-293,309-333,336,351` | Снимок пул-сессии: `publishPoolSnapshot()` при `startSession`, в `bal.onLeaderChanged`, по heartbeat `SubUpdateHeartbeat` (25 с); `stop()` — `stopSnapshotHeartbeat()` + `SubUpdateSharedState.clearPool()` | пул-сессия не была видна другим процессам → снимок `pool` с нодами/лидером/кредами + heartbeat |
| `.../smartpool/SmartEphemeralPoolRunner.kt:41-78` | `fetchViaEphemeralPool` передаёт в `fetchWithDeps` состояние из `SubUpdateProcessState` (ядро, пул, занятость портов); новый сеам `portsBusy` — при занятых `10807/10808/30001` скрытое ядро не поднимается | проверки только в своём процессе → плюс снимок и дешёвая проверка занятости портов |
| `.../core/CoreServiceManager.kt:99-101,125-127` | `CoreSharedStatePublisher.onCoreStarted()` в `launchCore` (после `startLoop`), `onCoreStopped()` в `stopCoreLoop` | флаг «ядро запущено» был только в памяти процесса → снимок `core` `{active, socksPort, updatedAt}` + heartbeat |

Новых файлов `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView нет; UI не трогался (Compose).
`libs.versions.toml`, ядро и AAR не трогались.

---

## §2 Как теперь работает межпроцессное состояние

**Хранилище.** Отдельный MULTI_PROCESS MMKV-файл `SMARTPOOL_SUB_UPDATE`
(`SubUpdateSharedState.kt:71,85-94`) — `settingsStorage` не раздувается, существующие форматы
(`MAIN`, `SUB`, `SETTING`, …) не меняются. Три ключа, значения — JSON (Gson, `JsonUtil`):

| Ключ | Кто пишет | Кто читает | Содержимое |
|---|---|---|---|
| `pool` | `SmartPoolManager` в `:daemon`: `startSession`, `bal.onLeaderChanged`, heartbeat 25 с, `stop()` | любой процесс каскада (`SubUpdateProcessState`) | `{active, user, token, leaderPort, leaderRemarks, nodes:[{key, localPort, remarks, latencyMs}], updatedAt}` |
| `core` | `CoreServiceManager` в `:daemon`: `launchCore` (после успешного `startLoop`), heartbeat 25 с, `stopCoreLoop` | любой процесс каскада | `{active, socksPort, updatedAt}` |
| `cycle` | `SubUpdateCycleRegistry` в том процессе, где идёт цикл (UI, `:daemon`, `:bg`) | `SmartPoolStatusServer` в `:daemon` (`statusSnapshot()`) | `{cycle, active, attempts, blacklist, lastVia, lastResultAt, updatedAt}` |

**TTL/протухание.** `TTL_MS = 90_000` для `pool` и `core` (`SubUpdateSharedState.kt:77`): heartbeat
пишется раз в `HEARTBEAT_MS = 25_000` (`:79`), поэтому живой `:daemon` держит снимок свежим, а после
его смерти снимок протухает ≤ 90 с и каскад ведёт себя как раньше (уровень 3 снова допустим).
Для `cycle`: `CYCLE_ACTIVE_TTL_MS = 150_000` (`:81`) — если процесс с циклом убит, `active` в снимке
перестаёт быть `true`, счётчики `cycle/attempts/blacklist/lastResultAt` остаются. `active=false`
(после `stopSession`/`stopCoreLoop`) гасит снимок немедленно.

**Приоритет источников (`SubUpdateProcessState`, `:252-337`).** Сначала «своё» состояние процесса
(`CoreServiceManager.isRunning()`, `SmartPoolManager.getCurrentLeader()`, `getPoolUpdateCandidates()`,
`getPoolAuthCredentials()`), а если его нет (UI-процесс, `:bg`) — свежий снимок из MMKV. Креды
(`user` + `token`) берутся из своего `SmartPoolManager`, когда пул в этом процессе, иначе из снимка —
именно этого не хватало в отчёте 52 (случайный UUID на процесс).

**Схема D1 (было → стало).** Было (отчёт 52 §3.2/§3.3): UI-процесс → уровень 1 `404` → уровень 2
`no_pool` (`balancer == null`) → уровень 3 поднимает эфемерный пул на занятых `30001–30016` → 11 ×
`socks_auth` + 5 × `timeout` → `❌ Все рабочие ноды перебраны (16 из 16)`. Стало: UI-процесс →
уровень 1 `404` → уровень 2 идёт по нодам **живого** пула из снимка (`30001+`, порядок
лидер → стендби → живые → холодные, ≤ 24 попыток, ЧС цикла) с `user/token` из снимка → при успехе
`✅ Получено через ноду '…' (порт …)`, при переборе `🚫 … в ЧС цикла` по нодам пула; уровень 3
**не** запускается, пока `hasPoolSession`/`isCoreRunning` по снимку (плюс страховка: занятые
`10807/10808/30001`). Без пула и ядра (VPN off) — уровень 3 работает как прежде.

**Схема D2 (было → стало).** Было: `/status` в `:daemon` читал `SubUpdateCycleRegistry` этого
процесса → всегда `{cycle:0, active:false, attempts:0, blacklist:0, lastVia:"none", lastResultAt:0}`.
Стало: цикл из UI/`:bg` публикует снимок на старте и на каждом изменении (`recordAttempt`,
`markFailed`, `markSuccess`, финиш), `/status` берёт его из MMKV; идущий локальный цикл `:daemon`
всегда приоритетнее, из завершённых побеждает более новый. Ключи `subUpdate` и их порядок не
изменились (`cycle, active, attempts, blacklist, lastVia, lastResultAt`), `probe`-ключи T5 и все
остальные ключи `/status`/`/sweep` не тронуты.

**Безопасность.** `token` — случайный UUID сессии (`SmartPoolManager.poolSessionToken`), пишется
только в приватный MMKV приложения (тот же UID) и не попадает ни в логи, ни в `/status`; в
публичном снимке цикла токена/URL нет (проверено тестом). Логи — только тег `SmartPool`/`LogUtil`,
значения кред и адреса нод не логируются (в снимке `nodes` есть только `remarks`, порт и `latencyMs`).

**Проверка «не появилось ли двойного запуска».** `SubUpdateCycleRegistry`/`AngSubscriptionUpdater`
(`runWithCycle`) и триггеры (`MainRepository`, `SubscriptionUpdateService`, `SmartPoolSubAutoUpdater`,
WorkManager) не менялись: снимок — только состояние, он не запускает обновление и не создаёт новых
циклов. `SmartPoolSubAutoUpdater` в `:daemon` идёт прежним путём (`updateConfigViaSub` →
`runWithCycle` → `fetchRawContentWithCascade`), теперь каскад в самом `:daemon` видит локальный пул
первым приоритетом — поведение идентично прежнему. Ядро/`balancer.penalize` из каскада не
вызываются (`publishPoolSnapshot` только читает: `getCurrentLeader`, `getPoolUpdateCandidates`).

---

## §3 Тесты

Все новые тесты — JVM, без MMKV и без внешних соединений: хранилище подменяется
`InMemorySubUpdateStore` (`app/src/test/java/com/v2ray/ang/smartpool/InMemorySubUpdateStore.kt`),
состояние процесса — полями `SubUpdateProcessState` (сеам), порты — `isPortListening`.

**Новый набор `SubUpdateSharedStateTest` (12 тестов):**

| Тест | Что проверяет |
|---|---|
| `testPoolSnapshotRoundTrip` | сериализация/десериализация `pool`: `active/user/token/leaderPort/nodes/updatedAt`, `poolNodes`, `poolAuth` |
| `testPoolSnapshotExpiresByTtlWhenDaemonIsDead` | на границе TTL снимок жив, на 1 мс позже — `null`; `isPoolSessionActive/poolAuth/poolNodes` пусты |
| `testStopSessionClearsPoolSnapshot` | `clearPool` → `active=false`, токена в снимке нет, `isPoolSessionActive=false` |
| `testCoreSnapshotRoundTripAndTtl` | снимок `core`: `isCoreRunning` до TTL и после, `active=false` гасит |
| `testCycleSnapshotKeepsStatusShapeAndCarriesNoToken` | ровно 6 ключей `subUpdate` с прежними значениями; в JSON снимка нет `token`/`uuid`/`http`/`url` |
| `testActiveCycleExpiresItsActiveFlag` | брошенный цикл теряет `active`, счётчики остаются; `lastVia=null → "none"` |
| `testBrokenOrMissingJsonIsTreatedAsNoState` | битый/пустой JSON и `{}` — «состояния нет», без исключений |
| `testWithoutStoreAndMmkvNothingIsWritten` | без MMKV и сеама писатели ничего не делают (важно для JVM-прогонов) |
| `testUiProcessSeesPoolAndCoreFromSnapshot` | UI-процесс: локальные флаги `false`/пусто → `hasPoolSession/isCoreRunning/poolCandidates/poolAuth` из снимка, `ephemeralAllowed()==false` |
| `testLocalProcessStateWinsOverSnapshot` | при локальном пуле кандидаты и креды берутся из своего процесса, а не из снимка |
| `testBusyPortsBlockEphemeralEvenWithoutPoolSnapshot` | занятый `30001` → `portsBusy`, `ephemeralAllowed()==false` |
| `testEphemeralAllowedWhenNothingIsRunning` | без ядра, пула и занятых портов эфемерный пул разрешён (прежнее поведение) |

**`SubUpdateCascadeTest` (+3 сценария, было 12 → 15):**

- `testUiProcessUsesPoolSnapshotAndNeverStartsEphemeral` — «UI-процесс: `hasPoolSession=true` из снимка →
  идём по нодам живого пула (`30001→30002`), креды из снимка, эфемерный пул не стартует»;
- `testExpiredPoolSnapshotAllowsEphemeral` — «снимок протух (`:daemon` мёртв) → эфемерный пул допускается»;
- `testCoreRunningFromSnapshotUsesProfileSocksOnce` — «`isCoreRunning=true` по снимку, обычный профиль →
  ровно одна попытка через SOCKS `10808`, эфемерный не стартует».

**Новый набор `SmartPoolStatusSubUpdateSnapshotTest` (4 теста):** `subUpdate` в `/status` из общего
состояния при цикле в другом процессе (все старые ключи `/status` на месте, форма секции — те же 6
ключей), идущий чужой цикл `active=true`, локальный завершённый цикл публикуется и побеждает старый
чужой, более свежий чужой цикл побеждает устаревший локальный `lastFinished`.

**`SmartEphemeralPoolRunnerTest` (+1, было 5 → 6):** `testBusyPoolPortsPreventEphemeralStart` —
при занятых портах `30001/10808/10807` скрытое ядро не поднимается и кандидаты не запрашиваются.

**Существующие наборы не менялись:** `SmartPoolStatusProbeSectionTest` (4) и
`SmartPoolStatusFailStageTest` (4) проходят — форма `/status` и T5-ключи (`probe.failStages` и др.)
на месте; `SubUpdateCycleTest` (8) и `SubUpdateCandidatesTest` (8) — без изменений.

**Числа XML (`V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`, полный прогон
`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, каталог удалён перед прогоном):**

| Метрика | База (до) | После |
|---|---|---|
| сьюты | 107 | **109** |
| тесты | 593 | **613** (+20) |
| failures | 0 | **0** |
| errors | 0 | **0** |
| skipped | 1 | **1** |

---

## §4 Clean-core / линт / сборка

- **Clean-core греп по 12 изменённым/новым файлам** (`SubUpdateSharedState.kt`, `SubUpdateCycle.kt`,
  `SubUpdateCascade.kt`, `SmartSubFetcher.kt`, `SmartPoolManager.kt`, `SmartEphemeralPoolRunner.kt`,
  `core/CoreServiceManager.kt`, `InMemorySubUpdateStore.kt`, `SubUpdateSharedStateTest.kt`,
  `SubUpdateCascadeTest.kt`, `SmartPoolStatusSubUpdateSnapshotTest.kt`,
  `SmartEphemeralPoolRunnerTest.kt`): `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|
  V2rayConfigManager|V2RayServiceManager|DIAG|.protect(|println(` — **0 совпадений**
  (`Select-String -CaseSensitive`). Новых `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView нет;
  UI не менялся (только существующий Compose-код не тронут). `master` не мержил, коммитов/пушей нет.
- **Линт** `:app:lintFdroidDebug`: `BUILD SUCCESSFUL`, `lint-results-fdroidDebug.txt` —
  **`0 errors, 289 warnings`** (как в базе; варнинги не выросли; в изменённых файлах замечаний линта нет).
- **Сборка** `:app:assembleFdroidDebug`: `BUILD SUCCESSFUL` (2 m 26 s).
- **Gradle:** `ANDROID_HOME=E:\Android\Sdk`, проект в `V2rayNG/`, два Gradle одновременно не запускались;
  `libs.versions.toml`, ядро/AAR не трогались.
- **Логи:** новых строк с URL/токенами/UUID/адресами нод нет; при пуле пишутся прежние строки
  `[SubUpdate]`/`[EphemeralPool]`, добавлена одна строка WARN
  `↩️ [EphemeralPool] Порты пула/диспетчера заняты — скрытое ядро не поднимаем` (без значений кред).

---

## §5 Отклонения и риски

1. **Heartbeat — отдельный daemon-поток (`SubUpdateHeartbeat`)**, а не корутина: в `:daemon`
   `SmartPoolManager` не имеет собственного `CoroutineScope` (он у prober/recruiter/autoUpdater),
   а сердцебиение должно жить ровно столько же, сколько сессия пула. Поток стартует только при
   `MmkvManager.isInitialized` (в JVM-тестах и до инициализации MMKV не создаётся).
2. **Снимок пишется часто** (на каждом `recordAttempt`/`markFailed` цикла — до ~50 записей за цикл,
   плюс heartbeat пула/ядра раз в 25 с): это мелкие строки (единицы КБ) в отдельном MMKV-файле.
   Если на устройстве MMKV MULTI_PROCESS окажется заметно дороже, можно троттлить публикацию цикла
   (сейчас не троттлится, чтобы `subUpdate` был свежим при опросе `/status`).
3. **Легаси-путь `fetchLegacyRawContent` (Gist, `subId == null`) не менялся** — он по-прежнему смотрит
   `CoreServiceManager.isRunning()` своего процесса. Gist-вызовы идут из `:daemon`/UI с тем же
   поведением, что и до правки; в задачу D1 (каскад подписки) не входит.
4. **Проверка занятости портов — TCP-connect на 150 мс** к `127.0.0.1:10807/10808/30001` (учитываются
   `CoreDirectSocks.PORT`, `DISPATCHER_PORT`, `BASE_POOL_PORT`). Это страховка поверх снимка; она
   добавляет один короткий коннект в диспетчер/ядро только в ветке эфемерного пула.
5. **TTL 90 с при heartbeat 25 с** — окно до 90 с, когда `:daemon` только что умер, а снимок ещё
   считается живым: каскад в этом случае пойдёт по нодам из снимка и не получит ответа (уровень 3 не
   запустится), т.е. один цикл может закончиться без обновления — безопасный отказ, не регресс.
6. **`subUpdate.active` может «зависнуть» на 150 с**, если процесс с циклом убит посередине
   (`CYCLE_ACTIVE_TTL_MS`); счётчики при этом не теряются.
7. **На устройстве не проверялось ничего** (`adb` на этапе 2 запрещён): межпроцессная работа MMKV,
   частота heartbeat, реальный перебор нод живого пула из UI-процесса — всё это предмет этапа 3.
8. **Открытый вопрос для этапа 3:** при живом VPN и пуле запись в снимок `pool.nodes` делает
   `getPoolUpdateCandidates()` в `:daemon` на каждом heartbeat — стоимость `listAll()`/`getHotNodes()`
   на 216 нодах мала, но если понадобится, можно ограничить heartbeat только обновлением `updatedAt`.

---

## §6 Чек-лист этапа 3 (отчёт **54**, устройство `ca8fcf7`)

Порядок и команды — как в §1 отчёта 52 (собрать `:app:assembleFdroidDebug`, `install -r`, вкладка
«⚡ Smart Pool (3)» → профиль пула `Overseas Auto`, кнопка службы `972,2240`; ручное обновление —
⋮ → «Обновить подписку» (`730,1181`) на вкладке `import sub (288)`).

1. **Схема B (сервер 8099 всегда `404` + `adb reverse tcp:8099 tcp:8099`), VPN on, пул `Overseas Auto`:**
   ожидаем теперь `🚫 [SubUpdate] Нода '…' (порт 300XX) в ЧС цикла: …` по нодам **живого** пула
   (`30001+`, до 24 попыток, а не 16 эфемерных), строку `⚡ [EphemeralPool] …` — **отсутствует**, и
   финал `❌ [SubUpdate] Все рабочие ноды перебраны (M из M, ЧС k)`; в GoLog — `accepted tcp:127.0.0.1:8099
   [in-300XX → out-300XX]` для портов живого пула; пул жив (`pool.total=216`, `failCount=0` у лидера и
   стендби — `penalize` от обновления не вызывается).
2. **`/status` (D2):** после цикла `subUpdate` **меняется**: `cycle>0`, `attempts>0`, `lastResultAt>0`
   (до цикла — прежние нули); ключи `subUpdate` — те же 6, `probe`-ключи T5 (`failStages`, `byProtocolFail`,
   `byTrait`, `testUrls`) и все старые ключи на месте.
3. **Схема C (ноут как SOCKS-нода + URL `http://127.0.0.2:8099/sub.txt`):** ожидаем
   `✅ [SubUpdate] Получено через ноду '…' (порт 300XX): статус 200, узлов N` и
   `♻️ [SubUpdate] ЧС цикла #… сброшена после успеха (было k нод)`, затем `📋 [Подписка] Распарсено N узлов`.
4. **VPN off / служба выключена:** эфемерный пул снова допустим (`⚡ [EphemeralPool] Запуск скрытого
   SmartPool без VPN (16 нод)...` и `⏹️ … завершил работу, порты закрыты`), т.к. снимок `pool`/`core`
   погашен (`stopSession`/`stopCoreLoop`) или протух.
5. **Два цикла подряд (п.6 §7 отчёта 51):** `🔄 [SubUpdate] Цикл #id` растёт, ЧС нового цикла пуста.
6. **D3:** свежий импорт подписки → в `/status` `probe.byNetwork.hysteria > 0` (после фикса T5-4).
7. **Регрессии (п.10/12 §7 отчёта 51):** `10808 socks → 204`, `10807 socks/http → 204`,
   `/sweep` 200 и 409 `{"busy":true}`, `elapsedMs`, стендби 8/8, `GistSync` без новых ошибок,
   `FATAL EXCEPTION` = 0, `EMPTY pool` = 0, `invalid filter regex` = 0; `LISTEN` = 216 портов `30001+` +
   `10807/10808/29998`.
8. **Статика этапа 3:** полный UNIT (ожидается ≥109 наборов / ≥613 тестов / 0/0/≤1 skipped), линт
   (0 errors, ≤289 warnings), clean-core грепы, `git status --short` — только файлы отчётов/состояния.

---

## §7 Состояние для следующего агента

- **HEAD:** `clean-core` @ `ab8d474e`; коммитов и пушей не было, дерево содержит только правки этого
  этапа (`git status --short`: 6 изменённых `main`-файлов, 1 новый `main`-файл, 2 изменённых и 3 новых
  тестовых файла, плюс `docs/reports/53-…` и `docs/state/t6.md`).
- **Файлы правки:** `smartpool/SubUpdateSharedState.kt` (новый), `smartpool/SubUpdateCycle.kt`,
  `smartpool/SubUpdateCascade.kt`, `smartpool/SmartSubFetcher.kt`, `smartpool/SmartPoolManager.kt`,
  `smartpool/SmartEphemeralPoolRunner.kt`, `core/CoreServiceManager.kt`;
  тесты: `SubUpdateSharedStateTest.kt` (новый), `SmartPoolStatusSubUpdateSnapshotTest.kt` (новый),
  `InMemorySubUpdateStore.kt` (новый хелпер), `SubUpdateCascadeTest.kt`, `SmartEphemeralPoolRunnerTest.kt`.
- **Числа:** UNIT `suites=109 tests=613 failures=0 errors=0 skipped=1` (база 107/593/0/0/1);
  линт `0 errors, 289 warnings`; `assembleFdroidDebug` — `BUILD SUCCESSFUL`.
- **Инварианты:** форматы `/status` и `/sweep`, `probe`-ключи T5, `subUpdate` (6 ключей),
  `rules = cand + 3` при `packs=0`, порядок правил (`socks-10807` → блоклист → ноды → паки →
  `PRIVATE_IP_LIST`), порты `10807/10808/29998/30001+`, SP-1/F4/T1/T3/T4/U1, `/sweep` single-flight 409,
  отсутствие `balancer.penalize` от обновления подписки — не тронуты.
- **Следующий номер отчёта — 54** (этап 3: приёмка D1/D2 + непроверенные пункты §7 отчёта 51 +
  D3 после свежего импорта). Приёмка — на `ca8fcf7`; профиль пула `Overseas Auto`, вкладка
  `import sub (288)`.
- **Временные файлы:** `tmp-agents/trace-53.md` оставлен; `worklog-53.md` не создавался.
