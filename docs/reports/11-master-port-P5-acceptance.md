# 11. Приёмка P5 (Quick Tile: сервисная часть — режимы 3/4 и авто-обновление)

Этап 3 (независимая приёмка), кусок **P5**. Код **не правился**: чтение, `git status/diff/show`,
`Select-String`, разбор JUnit XML и один перепрогон Gradle. Основание:
`docs/reports/01-master-port-recon.md` (§4 п.2, §6 **P5**, §7), `docs/reports/10-master-port-P5.md`
(заявленное), `docs/reports/08-master-port-P4.md` + `09-master-port-P4-acceptance.md` (как принимали),
`AGENTS.md`, `docs/WORKFLOW.md` (§5–§6), `docs/HANDOFF.md`,
`V2rayNG/app/src/main/java/com/v2ray/ang/service/AGENTS.md` (инварианты сервисов).
Ветка `clean-core`, дерево `E:\v2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** по пунктам чек-листа приёмки.
Блокирующих дефектов нет, правок кода для закрытия P5 не требуется. Замечания (§2): R1 (низкий —
`PREF_QS_TILE_LAST_UPDATE` пишется безусловно, неудачная выборка Gist тоже сбрасывает таймер),
R2 (низкий, формальный — нет JVM-теста на обёртку `SubscriptionUpdater.syncQsTile`),
R3–R7 — информационные/доковые. Вне чек-листа НЕ ПРОВЕРЕНО: полный прогон тестов,
`assembleFdroidDebug`, `lintFdroidDebug`, живой Gist, поведение плитки и WorkManager на устройстве (§3).

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы и объёмы по отчёту 10 | **ПОДТВЕРЖДЕНО** | `git diff --numstat`: `64 0 handler/SubscriptionUpdater.kt`, `34 25 service/QSTileService.kt`, `4 0 res/values/arrays.xml` — все три числа совпали с §3.4 отчёта 10 посимвольно. `git status --short` (41 строка): `?? service/QuickTileResolver.kt` (6834 Б), `?? service/QuickTileAutoUpdatePolicy.kt` (2388 Б), `?? smartpool/gist/GistAutoRuleProvider.kt` (16654 Б), `?? test/.../service/QuickTileResolverTest.kt` (11445 Б), `?? test/.../service/QuickTileAutoUpdatePolicyTest.kt` (4130 Б), `?? test/.../smartpool/gist/GistAutoRuleProviderTest.kt` (14983 Б) — размеры совпали с §1/§3.4. `GistAutoRuleProviderTest` — файл P3, поэтому «16 → 17» проверено числом `@Test`: `Select-String '@Test'` → **17** и XML `tests="17"`. Иных путей P5 в дереве нет |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|Binding\|DIAG'` по семи файлам P5 (`QuickTileResolver.kt`, `QuickTileAutoUpdatePolicy.kt`, `QSTileService.kt`, `SubscriptionUpdater.kt`, `GistAutoRuleProvider.kt`, `QuickTileResolverTest.kt`, `QuickTileAutoUpdatePolicyTest.kt`) → **0 совпадений**. `Test-Path V2rayNG\app\src\main\res\layout` → `False`. В `res/` P5 тронут только `res/values/arrays.xml` (+4/−0), новых XML-экранов нет |
| 3 | Чистота хелперов | **ПОДТВЕРЖДЕНО** | `Select-String '^import android\.\|MmkvManager\|SettingsManager'` по `QuickTileResolver.kt` и `QuickTileAutoUpdatePolicy.kt` → **0 строк в каждом**. Импорты резолвера: `dto.entities.AutoGroupRule`, `dto.entities.ProfileItem`, `enums.EConfigType`, `smartpool.gist.GistAutoRuleProvider` (`QuickTileResolver.kt:3–6`); политики — `com.v2ray.ang.AppConfig` (`:3`). Значения приходят в `data class Snapshot` / параметрами `plan(...)` |
| 4 | Инварианты `service/AGENTS.md` | **ПОДТВЕРЖДЕНО** | (**а**) `QSTileService.kt:25` — `class QSTileService : TileService()`; греп `onStartCommand\|startForeground\|ensureForeground\|GlobalScope\|CoroutineScope\|runBlocking\|Thread(\|launch\|Dispatchers\|\.execute\(\)` по всему файлу даёт только `:14` (`import ...LauncherManager`), `:78` (`LauncherManager.stopService(this)`), `:89` (`LauncherManager.startServiceFromToggle(this)`) — то есть **ни `onStartCommand`, ни `ensureForeground`, ни корутин** в классе нет, правило `ensureForeground()` к нему не применимо; дифф затронул только `resolveTargetAndStart`/`findSmartPoolGuid` → `readSnapshot`/`applyGlobalPool`, ветки `onStartListening`/`onStopListening`/`onClick`/`setState` не менялись. (**б**) `SubscriptionUpdater.kt:234–241` — ветка `subId == AppConfig.QS_TILE_RESERVED_ID` стоит **до** `updateLastUpdatedAndReschedule` (`:243`) и до `MessageHelper.sendMsg2SubscriptionService` (`:246…`), поэтому сервис подписок не получает сообщение с несуществующим id; `scheduleOne`/`syncOne`/`cancelOne`/`updateLastUpdatedAndReschedule` не тронуты (дифф ровно `+64/−0`), `syncQsTile` дописан после цикла подписок (`:56`). (**в**) Перезапуск ядра: `GistAutoRuleProvider.syncQuickTileGists` → `LauncherManager.restartService(AngApplication.application)` (`core/LauncherManager.kt:58–60`) → `MessageHelper.sendMsg2Service(ctx, MSG_STATE_RESTART, "")` → `sendMsg` → `messageIntent(...)` с `` `package` = AppConfig.ANG_PACKAGE `` (`helper/MessageHelper.kt:41`), то есть по правилу «broadcast с явным package», без UI-синглтонов, без `V2RayServiceManager.isRunning()`-флага и без `MessageUtil`-хака. Корутин/`GlobalScope`/`runBlocking`/`Thread(` по четырём файлам P5 → **0** |
| 5 | Сверка с `master` | **ПОДТВЕРЖДЕНО** (с отклонениями §4 отчёта 10) | `git show master:.../handler/QuickTileManager.kt`: `"1"`→`getBestPingGuid()`, `"2"`→`POLICYGROUP` с `remarks.equals(value)`, `"3","4"`→`POLICYGROUP` `remarks == "Global QS Target"` ?: best ping, `else`→`getSelectServer() ?: best`. Порт: 0/1/2 — семантика `clean-core` (требование задания), 3/4 — `SMART_POOL` «Global QS Target» ?: best ping; `POLICYGROUP` не вводился (отклонение 4.1). `master:.../handler/GistRuleProvider.kt#syncQuickTileGists` (`mode == 4`, blocklist, запись `policyGroup*`, `MessageUtil.sendMsg2Service(MSG_STATE_RESTART)` под `isRunning()`) ↔ порт (`mode == MODE_GIST`, blocklist, `refreshQuickTileGlobalPool()`, `LauncherManager.restartService`) — расхождения описаны в 4.11/4.12. `master:.../handler/SubscriptionUpdater.kt` (`syncQsTile` → `scheduleOne(subId = QS_TILE_RESERVED_ID, maxOf(15, interval))`, воркер: `notificationManager.notify(3, …)` → `GistRuleProvider.syncQuickTileGists()` → `LAST_UPDATE` → `cancel(3)`) ↔ порт (свой enqueue, без уведомления, тот же порядок записи) — 4.9/4.11. Второго конкурирующего механизма нет: `POLICYGROUP`/`policyGroup` в файлах P5 → 0, `QuickTileManager` не переносился |
| 6 | Смысл режимов 0…4 | **ПОДТВЕРЖДЕНО** | `QuickTileResolver.resolveTarget` (`:75–80`): `0` и неизвестный → `null` (выбор не меняется — прежнее поведение `clean-core`, где ветка `"0"` не делала ничего; в master `else` возвращал `getSelectServer() ?: best`); `1` → `resolveSmartPool` (`:104–110`: `targetGuid`, если это профиль `SMART_POOL`, иначе первый непустой guid группы, иначе первый `SMART_POOL`, иначе `null` — цепочка прежнего `clean-core` + ужесточение 4.3); `2` → `bestPingGuid` (`:77`); `3`/`4` → `resolveGlobalPool(snapshot) ?: bestPingGuid` (`:78`), где `resolveGlobalPool` при `value.isBlank()` возвращает `null` (`:112–115`) — **пустой regex уводит 3/4 на best ping**, что подтверждено тестом `mode3AndMode4FallBackToBestPingWithoutPoolOrRegex` (XML `QuickTileResolverTest` 14/0/0/0). Глобальная цель — профиль `EConfigType.SMART_POOL` с `remarks == "Global QS Target"` (`globalPool`, `:117–120`), без `POLICYGROUP`; чужой тип с тем же `remarks` игнорируется (тест `mode3IgnoresAForeignProfileNamedLikeTheGlobalPool`) |
| 7 | Авто-обновление и WorkManager | **ПОДТВЕРЖДЕНО** (R1) | Политика — чистая `QuickTileAutoUpdatePolicy.plan(...)` (`QuickTileAutoUpdatePolicy.kt:33–62`): `intervalMinutes <= 0L` → `DEFAULT_INTERVAL_MINUTES = 1440L` (`:21`, `:37–41`), положительный меньше минимума → `maxOf(minIntervalMinutes, …)` (дефолт `AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES = 15L`, `AppConfig.kt:32`); 5-секундный пол `scheduleOne` при `forceReplace` — `MIN_DELAY_FLOOR_MILLIS = 5_000L` (`:22`) и `if (forceReplace && initialDelayMillis < MIN_DELAY_FLOOR_MILLIS) initialDelayMillis = MIN_DELAY_FLOOR_MILLIS` (`:55–57`); выключено → `shouldRun=false`, задержка 0 (`:42`). Постановка: `RemoteWorkManager.getInstance(context).enqueueUniquePeriodicWork(taskName(QS_TILE_RESERVED_ID), existingWorkPolicy, request)` (`SubscriptionUpdater.kt:102–106`) — **уникальное имя** (`taskName = "${SUBSCRIPTION_UPDATE_TASK_NAME}_$subId"`, `:152`) с `existingWorkPolicy`, поэтому дублей нет; отмена при `!shouldRun` — `cancelOne(context, AppConfig.QS_TILE_RESERVED_ID)` (`:91`, `:132–134`). `forceReplace` передан как `existingWorkPolicy == REPLACE` (`:78`), то есть KEEP-путь (boot) пол не навязывает. Тег/ограничения/input — те же, что у `scheduleOne`: `NetworkType.CONNECTED`, тег `SUBSCRIPTION_UPDATE_TASK_NAME`, `KEY_SUB_ID to QS_TILE_RESERVED_ID` |
| 8 | Тесты: наборы и числа XML | **ПОДТВЕРЖДЕНО** | Каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest`: **40 файлов = 40 наборов**, сумма **`tests=163 failures=0 errors=0 skipped=1`** — совпало с §3.3 отчёта 10. По наборам: `service.QuickTileResolverTest` **14**/0/0/0, `service.QuickTileAutoUpdatePolicyTest` **7**/0/0/0, `smartpool.gist.GistAutoRuleProviderTest` **17**/0/0/0, `service.DialerWebviewServiceTest` 11, `service.RealPingExecutionLimiterTest` 2, `service.VpnBuilderHelperTest` 1, `smartpool.SubscriptionMimicryTest` 10, остальные 33 набора `smartpool.*` — 0 падений. Единственный `skipped=1` — прежний `smartpool.SmartSubOnlineIntegrationTest` (живой сетевой). Арифметика: 141 + 14 + 7 + 1 = 163; 38 + 2 = 40 |
| 9 | Перепрогон Gradle | **ПОДТВЕРЖДЕНО** | Фоновая задача `bg_77` из `E:\v2rayNG\V2rayNG`: `.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.service.*" --rerun-tasks --console=plain` → `exit 0`, `BUILD SUCCESSFUL in 49s`, `28 actionable tasks: 28 executed`. После прогона (mtime всех XML `12/26/2026 4:17:31 AM`, новее исходников) — те же **40 / 163 / 0 / 0 / 1** и те же три целевых набора (`14`, `7`, `17`). `git status --short` до и после — те же 41 строка, дерево не изменилось |
| 10 | Чистота, циклы и оценка отклонения №9 | **ПОДТВЕРЖДЕНО** (R4, R5) | `tmp-agents` на старте приёмки → `False` (создавалась только под `worklog-11.md`, удалена в конце — §4); `Get-ChildItem docs\reports` → ровно `01-master-port-recon.md` … `10-master-port-P5.md` (+ этот 11); меток `DIAG` в файлах P5 → 0, единственное совпадение по `app/src` — `smartpool/crash/CrashReportPayload.kt:78` (строка «Encrypted Diagnostics» в файле, закоммиченном в `e6f0bddc`, к P5 не относится). Цикл пакетов: `service/QuickTileResolver.kt:6` → `com.v2ray.ang.smartpool.gist.GistAutoRuleProvider`, обратно `smartpool/gist/GistAutoRuleProvider.kt:11` → `com.v2ray.ang.service.QuickTileResolver`. Оценка: **не критично** (Kotlin/JVM цикл пакетов компилирует и исполняет; `smartpool` и до P5 импортировал `handler`, `core`, `ui.compose`), но слой `smartpool` → `service` новый и нежелательный — предложение в §4 (P10) |

## 2. Дефекты и замечания (приоритет)

Блокирующих дефектов нет. Ни одно замечание не требует правки кода ради закрытия P5.

| ID | Приоритет | Что | Что сделать |
|---|---|---|---|
| R1 | низкий (логика таймера) | `SubscriptionUpdater.kt:236–239` (ветка QS в `UpdateTask.doWork`): `MmkvManager.encodeSettings(PREF_QS_TILE_LAST_UPDATE, now)` выполняется **безусловно**, даже когда `GistAutoRuleProvider.syncQuickTileGists()` вернул `false` (нет сети, битый JSON, пустой URL). Следствие: неудачная выборка сбрасывает таймер, и следующая попытка — только через полный интервал (по умолчанию 1440 мин = 24 ч). Поведение **унаследовано от master** (`GistRuleProvider.syncQuickTileGists()` + безусловная запись `LAST_UPDATE` в воркере), то есть не регресс, но при `autoUpdate=true` и недоступном GitHub плитка сутки остаётся со старым фильтром | При желании (не блокирует P5): `if (GistAutoRuleProvider.syncQuickTileGists()) encodeSettings(LAST_UPDATE, now)` либо отдельный ключ `LAST_ATTEMPT` и `LAST_UPDATE` только при успехе. Место — P10 |
| R2 | низкий (формальный) | План §6 P5 (`01-master-port-recon.md:283`) называл тест `SubscriptionUpdaterQsTileTest`; фактически чистое решение о планировании вынесено в `service/QuickTileAutoUpdatePolicy.kt` и покрыто `QuickTileAutoUpdatePolicyTest` (7/0/0/0) — сути требования это удовлетворяет (`service/AGENTS.md`: deterministic lifecycle decisions → pure helper + JVM test). Но самой обёртки `SubscriptionUpdater.syncQsTile` (ветка `!shouldRun → cancelOne`, `enqueueUniquePeriodicWork`, `forceReplace = policy == REPLACE`) JVM-теста нет: нужны `Context`/`WorkManager`, в JVM не запускается (в §5.7 отчёта 10 это заявлено честно) | Ничего сейчас; в P10 при желании вынести `shouldRun/policy/имя задачи` в чистую функцию и покрыть, либо зафиксировать в `HANDOFF.md`, что обёртка проверена чтением кода |
| R3 | информационное (поток) | `QSTileService.applyGlobalPool` (`:92–96`) пишет профиль (`MmkvManager.encodeServerConfig`) синхронно из `onClick` → главный поток. По букве `service/AGENTS.md` правило перечисляет `onCreate`/`onStartCommand`/`onRevoke`/`onDestroy` — `onClick` в списке нет, и прежний код так же писал `setSelectServer` из `onClick`; фактически это запись строки MMKV. `planGlobalPool` возвращает `null` при совпадении настроек, поэтому запись происходит один раз, а не на каждый клик | Ничего; помнить при P6, если запись станет тяжелее |
| R4 | информационное (архитектура, P10) | Пакетный цикл `service` ⇄ `smartpool.gist` (отклонение 4.13 отчёта 10): `QuickTileResolver.kt:6` → `GistAutoRuleProvider`, `GistAutoRuleProvider.kt:11` → `QuickTileResolver`. До P5 `smartpool` не импортировал `service` | На P10 развязать одним из двух способов: (а) перенести `planGlobalPool` + константы режимов/дефолтов в `smartpool` (например `smartpool/gist/QuickTileGlobalPoolPolicy.kt`), оставив в `service.QuickTileResolver` тонкий ре-экспорт; либо (б) убрать из `GistAutoRuleProvider.syncQuickTileGists()` прямой вызов `refreshQuickTileGlobalPool()` — возвращать результат «что изменилось», а обновление пула делать в `SubscriptionUpdater.UpdateTask` (`handler` уже импортирует и `service`, и `smartpool`) |
| R5 | информационное | `syncQsTile` вызывается из `sync()` (`SubscriptionUpdater.kt:56`) на каждом `SubscriptionUpdater.sync(...)`, а его зовут `BootReceiver.kt:60` и `MainRepository.kt:237`. При `autoUpdate=false` это каждый раз `cancelUniqueWork` — операция идемпотентная и безвредная, но лишняя | Ничего; при желании пропускать `cancelOne`, если задачи нет |
| R6 | информационное (миграция, к P6/P10) | Нумерация режимов в `clean-core` исторически отличается от `master`: `clean-core` — 0 Last Selected, 1 Smart Pool (Auto Group), 2 Best Ping; `master` (`QsTileConfigActivity` — `modes = listOf("Last Selected (Default)", "Best Ping (Global)", "Specific Policy Group", "Global Regex Match", "Gist-Based Global Targeting")`, позиция = значение режима; `QuickTileManager`) — 0 Last Selected, 1 Best Ping, 2 Specific Policy Group, 3 Global Regex, 4 Gist. P5 добавил 3/4 с **мастерскими** подписями (`res/values/arrays.xml`: `Global Regex Match`, `Gist-Based Global Targeting` — совпадают с master-списком), а 1/2 сохранил по `clean-core` (как и требовало задание, отклонение 4.2). Практическое следствие: у пользователя, приехавшего с форка `master` со значением `PREF_QS_TILE_MODE=1`, плитка начнёт выбирать Smart Pool вместо Best Ping | Записать одной строкой в `HANDOFF.md` (P10); кода не требует |
| R7 | доки (P10) | `docs/HANDOFF.md` от **25.12.2026** описывает только P1, §3 держит старую базу «52 набора, tests=171, failures=1», в §6 P5 помечен как «высокий» без статуса; отчёты 02–11 в нём не отражены | В P10 добавить: «P1–P5 сделаны и приняты (отчёты 02…11)», базу по фильтру «40 наборов / 163 теста / 0 / 0 / 1», строку про глобальный пул `SMART_POOL` «Global QS Target» вместо `POLICYGROUP`, про `QuickTileAutoUpdatePolicy`/`syncQsTile` и про R6. Сам `HANDOFF.md` в приёмке не правлю (запрет этапа 3) |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (наборы вне `smartpool.*` и `service.*`: `util.*`,
   `dto.*`, `ui.*`, `core.*`, `handler.*`) — не запускался; гонялся только фильтр по заданию, поэтому
   40 наборов / 163 теста — это ровно результат фильтра. Регресс `SubscriptionUpdater.sync()` в
   `handler.*`-тестах не проверялся (кроме компиляции и чтения кода).
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** — не запускались (шаг P10). Подтверждены
   только компиляция Kotlin (через тестовый таск) и unit-тесты. Линт на новые литералы `arrays.xml`,
   на KDoc/импорты новых файлов и на `data class Snapshot` с `ProfileItem` не смотрели.
3. **Устройство/эмулятор — не проверялось ничего из плиточной механики и `service/AGENTS.md`
   §validation mapping**: клик по Quick Settings в режимах 0…4 (в том числе первое создание
   глобального пула и повторный клик — идемпотентность), фактическая маршрутизация через SmartPool по
   regex/gist-фильтру, поведение WorkManager (`RemoteWorkManager`: постановка, отмена при
   `autoUpdate=false`, `initialDelay`, тег/уникальное имя), перезапуск ядра после обновления Gist,
   подпись/иконка плитки. По `service/AGENTS.md` эти сценарии требуют эмулятора или устройства и не
   могут быть заменены JVM-тестом или собранным APK; ни эмулятор, ни телефон в рамках приёмки не
   поднимались.
4. **Сеть не проверялась**: живой Gist не запрашивался, `fetchGistContent`
   (`GistSyncManager.fetchUrlContent` → `SmartSubFetcher.fetchRawContentWithCascade`) в тестах не
   исполнялся; все сетевые пути закрыты параметром `fetch`. Реальный формат боевого Gist-файла правил
   и блок-листа и `?nocache=` на GitHub raw не проверялись.
5. **`syncQuickTileGists` и `refreshQuickTileGlobalPool` на JVM не исполнялись**: при
   неинициализированном `MmkvManager` функция возвращает `false` до любых действий (это и проверяет
   строка `assertFalse(GistAutoRuleProvider.syncQuickTileGists())` в `GistAutoRuleProviderTest.kt:340`).
   Ветки записи `PREF_QS_TILE_VAL` / `PREF_QS_TILE_BLOCKLIST_JSON` / `encodeServerConfig` /
   `LauncherManager.restartService` проверены только чтением кода; чистая часть (`quickTileRegexFor`,
   `planGlobalPool`) — тестами.
6. **`QSTileService.readSnapshot`/`applyGlobalPool` и `SubscriptionUpdater.syncQsTile`** на JVM не
   исполнялись (нужны Android `TileService`/`Context`/WorkManager). Связка «настройки → снапшот → пул →
   выбор цели» проверена по частям: резолвер и политика — тестами (21 кейс), чтение настроек и enqueue —
   чтением кода по образцу прежнего `resolveTargetAndStart`/`scheduleOne`.
7. **Утверждение «без запущенного сервиса broadcast никем не принимается»** опирается на греп:
   `BROADCAST_ACTION_SERVICE` (`AppConfig.kt:96`) регистрируется только в `CoreServiceManager.kt:66`
   внутри `startCoreLoop` (и ещё формируется в `NotificationManager.kt:75,80` как intent-действия);
   на устройстве не проверялось. Отдельно не проверено, что `LauncherManager.restartService` из
   фонового воркера (не из UI-процесса) доходит до демона.
8. **Прочее вне P5**: `docs/HANDOFF.md` не обновлялся (запрет этапа 3); коммитов не делалось, дерево
   осталось в том же состоянии, что и до приёмки (41 строка `git status --short`).

## 4. Рекомендация

**P5 можно считать закрытым**: 10 из 10 пунктов чек-листа — `ПОДТВЕРЖДЕНО`, блокирующих дефектов нет,
заявленные числа из JUnit XML (40 наборов, `tests=163`, `failures=0`, `errors=0`, `skipped=1`;
`QuickTileResolverTest` 14, `QuickTileAutoUpdatePolicyTest` 7, `GistAutoRuleProviderTest` 17) совпали
и независимо подтверждены перепрогоном (`exit 0`, `BUILD SUCCESSFUL in 49s`, 28 задач исполнено).
Правок кода по итогам приёмки не требуется; цикл «этап 1 по дефектам» не нужен.

Что оставить хвостами:

- **до P6 (Quick Tile UI)**: полей ввода режимов 3/4 (`PREF_QS_TILE_VAL`/`INTERVAL`/`TOLERANCE`/
  `GIST_URL`/`RULE_REMARKS`/`BLOCKLIST_URL`/`AUTO_UPDATE`/`AUTO_UPDATE_INTERVAL`) в UI пока нет — выбор
  `3`/`4` в `SettingsUiGroups` запишет режим, но regex останется пустым, и плитка честно уйдёт на
  фолбэк «лучший пинг» (отклонение 4.7/4.14 отчёта 10). После сохранения настроек экран должен звать
  `QuickTileResolver.planGlobalPool` и `SubscriptionUpdater.syncQsTile(context)` — метод уже публичный;
  плюс ключи `qs_tile_mode_regex/gist`, `qs_tile_val_hint`, `qs_tile_config_desc` из плана §6 P6.
- **до P9/P10**: у `PREF_QS_TILE_BLOCKLIST_JSON` по-прежнему нет рантайм-потребителя (хвост P3 R5) —
  кэш блок-листа пишется, но в правила маршрутизации не попадает.
- **до P10**: развязать пакетный цикл `service` ⇄ `smartpool.gist` (R4, один из двух способов);
  решить R1 (писать `LAST_UPDATE` только при успехе `syncQuickTileGists`); обновить `docs/HANDOFF.md`
  (R7) и зафиксировать в нём расхождение нумерации режимов 1/2 с `master` (R6); полный прогон
  `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, `:app:lintFdroidDebug`,
  `:app:assembleFdroidDebug`; отдельно — **device-валидация** плиточной механики (п. 3 §3), без которой
  `service/AGENTS.md` не позволяет называть сервисное изменение проверенным в рантайме.

Гигиена приёмки: рабочий журнал `E:\v2rayNG\tmp-agents\worklog-11.md` и опустевшая папка `tmp-agents`
удалены после написания отчёта; диагностических меток не создавалось (`DIAG` по файлам P5 → 0); правок
кода, коммитов и перезапусков чужих сборок не было (прогон `bg_77` шёл один, после завершения прежнего).

