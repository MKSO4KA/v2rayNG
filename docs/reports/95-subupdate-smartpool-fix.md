# Отчёт 95 — T15 (этап 2, реализация): переиспользование холодного пула при обновлении подписки

Ветка: **`clean-core-upstream-20261230`** @ `09a20e49` (база этапа 1). Изменения — в рабочем дереве, **без коммитов и пушей** (оркестратор разложит: T15-1 отдельно, T15-2… отдельно).
Этап: 2 (реализация T15-1 … T15-5 по §8 отчёта 94). Этап 3 (приёмка на `ca8fcf7`) — не выполнялся, устройство не трогалось.
Trace: `tmp-agents/trace-95.md`. Состояние задачи: `docs/state/t15.md`.

## §1 Что сделано

Решения оркестратора по §10 отчёта 94 реализованы: **В-1** (мягкая перезагрузка конфига ядра только при `differentialUpdate() == true`, без пересоздания сессии пула/диспетчера/статус-сервера), **В-2** (изменения оставлены в рабочем дереве, T15-1 отделяется оркестратором), **В-3** (порты позиционные, состояние — по hash), **В-4** (удержание живых с `isStale`, вытеснение первыми, `isDead` не удерживается никогда), **В-5** (`subscriptionId` убран). **В-6** (TV) — вне T15, не трогалось.

### T15-1 — `smartpool/SmartPoolBalancer.kt`

- `SmartNodeState`: добавлено поле `var isStale: Boolean = false` (в конец конструктора; дефолт сохраняет все существующие вызовы).
- `differentialUpdate(newCandidates)` переписан (под `synchronized(lock)`):
  - **fast path** — как раньше: список hash совпал по порядку → обновляются только `profile` (имена), возврат `false`, `isStale`/порты/латентность не трогаются;
  - итоговый список: **matched** (совпавшие по `SmartNodeHasher.computeNodeHash`, в порядке подписки) → **новые** (в порядке подписки) → **удержанные старые**. Matched: `profile` обновляется, `failCount = 0`, `cooldownUntil = 0`, `isStale = false`, остальные поля (`latencyMs`, `probeCount`, `lastProbeOk`, `lastSuccessTime`, `hash` и т.д.) сохраняются. Новые — свежие (`latencyMs = -1`, `failCount = 0`, `probeCount = 0`); их лог `➕ [Новый узел]` теперь печатается **после** назначения портов, поэтому в логе виден итоговый позиционный порт;
  - **удержание старых** (нет в подписке): только `!isDead(now) && isAvailable() && latencyMs > 0 && lastProbeOk`, не больше `maxPortLimit − (matched + new)`; удержанные получают `isStale = true`;
  - **вытеснение**: кандидаты сортируются «сначала `isStale`, затем худший `healthScore()`»; кто не влез в остаток лимита или не прошёл условие живого/проверенного — **удаляется** из `nodes` (раньше вытесненная нода оставалась, и все новые ноды получали её порт — дефект Д-1);
  - **порты позиционные**: после сборки итогового списка `localPort = SmartPoolConstants.BASE_POOL_PORT + index` (как в конструкторе и в `SmartPoolConfigBuilder.buildMultiInboundConfig`) — дублей портов больше не возникает по построению;
  - **лидер/стендби**: выживший лидер по hash → первый доступный **выживший** стендби (`nodes.any { it.hash == sb.hash }`, вытесненные стендби лидером стать не могут — их порт уже принадлежит другой ноде) → первая нода с `latencyMs > 0` → первая доступная; `standbys` — как раньше;
  - **телеметрия** (аддитивно, старые поля сохранены):
    `🔍 [Сверка нод] В пуле: N нод (совпало: X, новых: Y, удержано живых: Z, удалено мертвых: W, вытеснено: W (старых: A, по health: B), уникальных портов: P, stale: S). Лидер: '…'`.
    `удалено мертвых` (W) = суммарно удалённые старые ноды (A + B), как и прежде; `вытеснено` = A + B, где A — живые, не влезшие в лимит, B — мёртвые/в кулдауне/непрошедшие пробу.
- `healthScore()`, `isAvailable()`, `isDead()`, `effectiveRTT()` — не менялись.

### T15-2 — `core/CoreServiceManager.kt` + `smartpool/SmartPoolManager.kt`

- `CoreServiceManager`:
  - новый `private fun reloadPoolConfig(): Boolean` — мягкая пересборка конфига работающего ядра: `coreController.stopLoop()` + `coreController.startLoop(newContent, tunFd)`; **`launchCore` не вызывается**, поэтому `SmartPoolManager.onCoreStarting/onCoreStarted` не запускаются: сессия пула (балансировщик, диспетчер 10808, статус-сервер 29998), прогретые состояния нод и служба/VPN-интерфейс остаются на месте. Конфиг строится `SmartPoolConfigBuilder.buildMultiInboundConfig(service, profiles, limit, routingPackRules)` по **списку нод пула** (`SmartPoolManager.getPoolConfigProfiles()`), а не по подписке — поэтому позиционные порты `30001+i` в ядре совпадают с раскладкой балансировщика, включая удержанные `isStale`-ноды. Возврат `false`, если ядро не запущено, профиль не `SMART_POOL`, сессии пула нет или уже идёт перезагрузка (`isReloading`).
  - `launchCore`: при `SMART_POOL`-профиле ставится `SmartPoolManager.coreConfigReloader = { reloadPoolConfig() }`; `stopCoreLoop`: хук снимается (`= null`). `reloadCore()` (network handover) не менялся.
- `SmartPoolManager`:
  - `var coreConfigReloader: (() -> Boolean)?` — подменяемый колбэк пересборки конфига ядра (в JVM-тестах — заглушка; в процессах без ядра — `null`).
  - `fun applyPoolUpdate(candidates: List<ProfileItem>): Boolean` — `differentialUpdate` → если вернул `true`, вызывается `coreConfigReloader` (результат и факт пропуска пишутся в лог `SmartPool: pool changed, core config reload done|skipped…`); при `false` (fast path) ядро не трогается; затем, как и раньше, `recruiter.clearWarmStash()`, `recruiter.triggerRecruitment(isCritical = true)`, `prober.calibrateOnce()`, лог лидера и заголовок уведомления.
  - `fun getPoolConfigProfiles(): List<ProfileItem>?` — профили текущего пула в порядке позиционных портов (`null`, если сессии нет).
  - `onProxiesUpdated()` теперь тонкая обёртка: `getValidPoolCandidates()` → `applyPoolUpdate(...)`.
- Процессы: пул и ядро живут в `:daemon`, `onProxiesUpdated` вызывается и из UI-процесса (`MainViewModel`, `ServerSmartPoolActivity`), но там `balancer == null` → ранний выход (как и раньше); `applyPoolUpdate` и хук работают только там, где живёт сессия пула (в `:daemon`, где `CoreServiceManager` и поставил хук). Дополнительных межпроцессных событий не потребовалось.

### T15-3 — `smartpool/SmartPoolStatusServer.kt`

- В `buildStatusJson()` в секцию `pool` добавлены аддитивные ключи (существующие не менялись):
  - `distinctPorts` — число уникальных `localPort` среди всех нод пула;
  - `stale` — число нод с `isStale = true`;
  - `duplicatePorts` — число портов, на которых сидит больше одной ноды.

### T15-4 — удалён неиспользуемый параметр `subscriptionId`

- `SmartPoolManager.onProxiesUpdated(subscriptionId: String = "")` → `onProxiesUpdated()`; поправлены все 4 вызова: `handler/AngSubscriptionUpdater.kt`, `ui/main/MainViewModel.kt` (2 места), `ui/server/ServerSmartPoolActivity.kt`. Область кандидатов по-прежнему берётся из профиля пула (`smartPoolTargetSubId`/`smartPoolFilterRegex`).

### T15-5 — `warmStash` не держит вытесненные ноды

- Проверено тестом `SmartPoolManagerPoolReloadTest.testPoolUpdateClearsWarmStashAndLeavesNoEvictedNodeThere`: после обновления состава `recruiter.clearWarmStash()` очищает тёплый пул, а `triggerRecruitment(isCritical = true)` при неудачных пробах не возвращает вытесненную ноду. Логика `SmartPoolRecruiter`/`SmartPoolProber` не менялась.

### Файлы

Изменены:
- `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolBalancer.kt` (T15-1)
- `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt` (T15-2, T15-4)
- `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreServiceManager.kt` (T15-2)
- `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolStatusServer.kt` (T15-3)
- `V2rayNG/app/src/main/java/com/v2ray/ang/handler/AngSubscriptionUpdater.kt` (T15-4)
- `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainViewModel.kt` (T15-4)
- `V2rayNG/app/src/main/java/com/v2ray/ang/ui/server/ServerSmartPoolActivity.kt` (T15-4)

Добавлены (тесты):
- `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolBalancerUpdateTest.kt`
- `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolManagerPoolReloadTest.kt`
- `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolStatusPoolPortsTest.kt`

Добавлены (документы): `docs/reports/95-subupdate-smartpool-fix.md`, `tmp-agents/trace-95.md`, секция в `docs/state/t15.md`.

Не трогалось: `SmartPoolProber`, `SmartPoolRecruiter` (логика), `SmartPoolConfigBuilder`, `CoreConfigManager`, `CoreConfigCustomBuilder`, `SmartPoolDispatcher`, существующие ключи `/status`, порты/правила, `AndroidLibXrayLite`, `scripts/ui/**`, `hev-socks5-tunnel`, `.gitignore`, geo-ассеты, routing-ruleset редактор.

## §2 Тесты

Новые наборы (JUnit 5, JVM, без Android/Robolectric):

| Файл | Тесты |
|---|---|
| `SmartPoolBalancerUpdateTest` | `testFullPoolPlusNewNodesGetsUniquePositionalPorts`, `testPartialReplacementKeepsPortsUnique` (сценарий Д-1), `testOldLiveNodesRetainedWithinLimitAsStaleAndEvictedFirst`, `testDeadNodeIsNeverRetained`, `testMatchedNodeKeepsStateAndNewNodeStartsFresh`, `testFastPathKeepsLeaderAndLatency` |
| `SmartPoolManagerPoolReloadTest` | `testReloadIsRequestedOnlyWhenCompositionChanged` (T15-2), `testPoolChangeWithoutCoreDoesNotThrow`, `testEmptyCandidatesNeverTouchThePool`, `testPoolUpdateClearsWarmStashAndLeavesNoEvictedNodeThere` (T15-5) |
| `SmartPoolStatusPoolPortsTest` | `testPoolSectionKeepsLegacyKeysAndAddsPortLayoutKeys`, `testDuplicatePortsAndStaleAreVisible` (T15-3) |

Существующие тесты не менялись. В `SmartPoolManagerPoolReloadTest` роль `CoreServiceManager` играет подменяемый `SmartPoolManager.coreConfigReloader`, пробы — заглушка `probeFunc = { _, _ -> -1L }` (реальных сетевых проб нет).

## §3 Числа (из артефактов)

### Юнит-тесты

Команда (из `E:\v2rayNG\V2rayNG`, перед прогоном удалён `app\build\test-results\testFdroidDebugUnitTest`):
`$env:ANDROID_HOME='E:\Android\Sdk'; .\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` → **BUILD SUCCESSFUL**.

Каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:

| Показатель | Значение | Требование |
|---|---|---|
| наборов (XML) | **146** | ≥ 143 |
| тестов | **895** | ≥ 883 |
| failures | **0** | 0 |
| errors | **0** | 0 |
| skipped | **1** | ≤ 1 |

Новые/изменённые наборы (из XML): `SmartPoolBalancerUpdateTest` — 6 тестов, `SmartPoolManagerPoolReloadTest` — 4, `SmartPoolStatusPoolPortsTest` — 2, `SmartColdQueueTest` — 8 (изменены 1 тест и его подготовка). Всего +12 новых тестов к базовым 883.

Первый прогон (до правки `SmartColdQueueTest`) дал `895 tests, 1 failed`: `SmartColdQueueTest.testNodesStackAcrossSubscriptionUpdates` ожидал удержания **непроверенной** ноды (`latencyMs = -1`, `lastProbeOk = false`), что противоречит В-4; тест приведён к В-4 (см. §4).

### Lint

`.gradlew.bat :app:lintFdroidDebug --console=plain` → **BUILD SUCCESSFUL**; `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (последняя строка): **0 errors, 287 warnings, 2 hints** — требования (0 errors, warnings ≤ 287) выполнены.

### APK

`.gradlew.bat :app:assembleFdroidDebug :app:assembleTvDebug --console=plain` → **BUILD SUCCESSFUL** in 1m 40s (82 задачи). Версия/код не менялись: `versionName 2.4.10`.

| APK | Размер | Время (локальное, UTC+3) |
|---|---|---|
| `apk\fdroid\debug\v2rayNG_2.4.10-fdroid_universal.apk` | 75.91 MB | 2027-01-01 01:47:53 |
| `apk\fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk` | 32.34 MB | 2027-01-01 01:47:54 |
| `apk\fdroid\debug\v2rayNG_2.4.10-fdroid_armeabi-v7a.apk` | 33.08 MB | 2027-01-01 01:47:51 |
| `apk\fdroid\debug\v2rayNG_2.4.10-fdroid_x86.apk` | 34.04 MB | 2027-01-01 01:47:51 |
| `apk\fdroid\debug\v2rayNG_2.4.10-fdroid_x86_64.apk` | 33.58 MB | 2027-01-01 01:47:55 |
| `apk\tv\debug\v2rayNG_2.4.10_universal.apk` | 75.91 MB | 2027-01-01 01:48:40 |
| `apk\tv\debug\v2rayNG_2.4.10_arm64-v8a.apk` | 32.34 MB | 2027-01-01 01:48:41 |
| `apk\tv\debug\v2rayNG_2.4.10_armeabi-v7a.apk` | 33.08 MB | 2027-01-01 01:48:40 |
| `apk\tv\debug\v2rayNG_2.4.10_x86.apk` | 34.04 MB | 2027-01-01 01:48:40 |
| `apk\tv\debug\v2rayNG_2.4.10_x86_64.apk` | 33.58 MB | 2027-01-01 01:48:40 |

### Обвязка `scripts/ui`

`C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` → **Ran 103 tests … OK** (папка не тронута).

### Грепы 7 запретов clean-core

По добавленным строкам изменённых файлов (`git diff -U0`, 183 строки `+`) и новых файлов (3 тестовых `.kt`, 354 строки) — всего **537** строк:

| Запрет | Совпадений |
|---|---|
| `POLICYGROUP` | 0 |
| `policyGroup` | 0 |
| `res/layout` | 0 |
| `Binding` (в т.ч. `*Binding`) | 0 |
| `BaseActivity` | 0 |
| `V2RayVpnService` | 0 |
| `V2rayConfigManager` | 0 |
| `V2RayServiceManager` | 0 |
| `DIAG` (подстрока, даже в комментариях) | 0 |
| `VpnService.protect` | 0 |
| `println(` | 0 |

Новых зависимостей нет; тулчейн, `scripts/ui/**`, `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`, `.gitignore` не тронуты.

## §4 Отклонения от плана §8 отчёта 94

- В `CoreServiceManager` нет публичного `reloadCoreForPoolChange(): Boolean`: вход оставлен `private` (`reloadPoolConfig()`), а наружу отдан подменяемый колбэк `SmartPoolManager.coreConfigReloader`. Причина: перезагрузку инициирует сам пул (`SmartPoolManager.applyPoolUpdate`), а прямой публичный вызов из UI-процесса всё равно невозможен (там нет ни ядра, ни сессии пула) и требовал бы межпроцессного события; колбэк даёт тот же эффект и тестируемый seam.
- `reloadPoolConfig()` строит конфиг по списку нод пула (`getPoolConfigProfiles()`), а не через `CoreConfigManager.getV2rayConfig` (тот берёт кандидатов из подписки через `CoreConfigCustomBuilder`, который трогать запрещено). Это осознанно: только так порты удержанных `isStale`-нод существуют в ядре, и порт→нода совпадает с балансировщиком. Аргументы `buildMultiInboundConfig` те же, что у `CoreConfigCustomBuilder` (`limit`, `SmartPoolRoutingPlan.rulesFor(smartPoolRoutingPackIds)`), плюс `JsonUtil.toJsonPretty`.
- Дополнительно (сверх §8): в `differentialUpdate` стендби, вытесненные из пула, больше не могут стать лидером (раньше `standbys.removeAt(0)` мог вернуть ноду, которой уже нет в `nodes`; с позиционными портами это увело бы трафик на чужой порт).
- `hidden`-деталь: лог `➕ [Новый узел]` теперь печатается после назначения портов (в нём итоговый порт).
- **Изменён существующий тест** `SmartColdQueueTest.testNodesStackAcrossSubscriptionUpdates`: он кодировал прежнюю семантику «стакания» (удерживалась нода, которую ни разу не мерили: `latencyMs = -1`, `lastProbeOk = false`), что прямо противоречит В-4 (`isAvailable() && latencyMs > 0 && lastProbeOk`). В тесте ноды перед обновлением помечены измеренными живыми (`latencyMs = 80`, `lastProbeOk = true`), добавлена проверка `isStale` у удержанной ноды. Новых ассертов «непроверенная не удерживается» — в `SmartPoolBalancerUpdateTest.testMatchedNodeKeepsStateAndNewNodeStartsFresh`.
- В сессии остался осиротевший фоновый обёртка-таск `bg_1447` (первый прогон тестов, завершившийся `BUILD FAILED`): сам Gradle-процесс закончился, обёртка не завершается; на диск и последующие сборки не влияет.

## §5 Риски

- **Кваратин нод** (`SmartPoolQuarantineManager`): `buildMultiInboundConfig` отфильтровывает карантинные ноды перед присвоением портов, а балансировщик — нет. Если в пуле есть карантинная нода, индексы (и порты) в конфиге и в пуле разойдутся. Это предсуществующее поведение (так же было при старте ядра: `startSession` и `buildMultiInboundConfig` фильтруют по-разному), T15 его не ухудшает, но и не лечит.
- **Короткий обрыв соединений** при `reloadPoolConfig` (`stopLoop` + `startLoop`, ~0.3–1 с) — только при реальном изменении состава (при `false` от `differentialUpdate` ядро не трогается). VPN-интерфейс и служба не перезапускаются, `NetworkMonitor` не пересоздаётся.
- **Гонка с `stopCoreLoop`/`reloadCore`**: `reloadPoolConfig` уважает `isReloading` (общий флаг с `reloadCore`) и `isRunning()`; при остановке ядра хук снимается. Остаётся узкое окно между проверкой `isRunning()` и `stopLoop()` — как и в существующем `reloadCore`.
- **Повторный пересбор конфига при каждом изменении состава**: `differentialUpdate` возвращает `true` и при чисто «перестановочном» изменении (порядок/новые ноды). Это ожидаемо: порты позиционные, любое изменение состава требует пересборки, иначе ядро разойдётся с пулом.
- **Удержанные stale-ноды** живут до первого обновления, где новых хватит на лимит; про́бер продолжает их мерить (в конфиге ядра их порты есть) — это и есть «переиспользование холодного пула».
- **Тесты**: в `SmartPoolManagerPoolReloadTest` используется `SmartPoolManager` (object) и `smartPoolPortLimit = 8`, пробы заглушены; после каждого теста вызывается `SmartPoolManager.stop()`.
- **Устройство**: приёмка этапа 3 не выполнялась, `ca8fcf7` не трогался; проверка «мягкая пересборка видна в логе `SmartPool: core config reloaded for pool change`» — на этапе 3.

## §6 Состояние для следующего агента (этап 3 — приёмка)

Чек-лист §9 отчёта 94 (что нужно проверить на `ca8fcf7` после установки сборки с T15-1/T15-2):

1. **Базовая точка**: `GET /status` (временный `adb forward tcp:29998 tcp:29998`, затем `remove-all`) — зафиксировать `pool.total`, `pool.distinctPorts` (новый ключ = `total`), `pool.stale`, `pool.duplicatePorts` (= 0), `leader.port`, `cold`, `stash`; `/log` — последняя строка `[Сверка нод]`; `/proc/net/tcp` — 256 LISTEN в 30001…30256.
2. **Обновление с изменением состава** (подписка A → B, локальный сервер + `adb reverse`, как в §9 отчёта 94): в логе ожидаются `🔍 [Сверка нод] … (… вытеснено: X (старых: Y, по health: Z), уникальных портов: P, stale: S)`, `SmartPool: pool changed, core config reload done`, `SmartPool: core config reloaded for pool change (nodes=…, limit=…)`; `/status.pool.duplicatePorts = 0`, `distinctPorts = total`; `/proc/net/tcp` — те же 256 портов; `pool.total` не растёт выше лимита.
3. **Обновление без изменения состава**: fast path → нет `core config reloaded`, порты/лидер/латентность не меняются.
4. **Подписка меньше лимита** (например 200 нод при лимите 256): ожидается `удержано живых: 56 … stale: 56`, `pool.stale = 56`, все `distinctPorts = 256`; следующее обновление с новыми нодами вытесняет stale первыми.
5. **Диспетчер 10808** после пересборки ведёт на порт лидера, который в новом конфиге принадлежит именно этому лидеру (порт→нода совпал).
6. Проверить, что VPN не переподнимается (нет `starting session`/`dispatcher listening`/`prober started` после обновления подписки), т.е. сессия пула не пересоздаётся.
