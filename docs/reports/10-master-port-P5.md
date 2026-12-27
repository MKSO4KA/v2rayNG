# 10. Этап 2 (реализация), кусок P5 — Quick Tile: сервисная часть (режимы 3/4 + авто-обновление)

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.2, §6 пункт **P5**, §7), `docs/reports/06-master-port-P3.md`, `07-master-port-P3-acceptance.md`,
`08-master-port-P4.md`, `09-master-port-P4-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6),
`docs/HANDOFF.md` и **`V2rayNG/app/src/main/java/com/v2ray/ang/service/AGENTS.md`** (шаг трогает
`QSTileService` и `SubscriptionUpdater`). Эталон поведения — `master`:
`handler/QuickTileManager.kt`, `handler/SubscriptionUpdater.kt` (`syncQsTile` + ветка worker
`QS_TILE_RESERVED_ID`), `handler/GistRuleProvider.kt` (`syncQuickTileGists`),
`ui/QsTileConfigActivity.kt` (только семантика режимов 0…4; XML-экран не переносился).

## 0. Что сделано — сводка

| Пункт задания | Статус | Файл |
|---|---|---|
| 1. Чистый резолвер режимов 0…4 (без MMKV, снапшот параметрами) | сделано | новый `service/QuickTileResolver.kt` (6834 Б, 150 строк) |
| 2. `QSTileService`: вызов резолвера + ветки 3/4, инварианты `service/AGENTS.md` | сделано | `service/QSTileService.kt` (+34/−25) |
| 3. `syncQsTile` + ветка worker `QS_TILE_RESERVED_ID` + чистая политика планирования | сделано | `handler/SubscriptionUpdater.kt` (+64/−0), новый `service/QuickTileAutoUpdatePolicy.kt` (2388 Б, 63 строки) |
| 4. `syncQuickTileGists` (без `POLICYGROUP`, адаптация к clean-core) | сделано | `smartpool/gist/GistAutoRuleProvider.kt` (12393 Б → 16654 Б) |
| 5. `arrays.xml` +2 значения режимов; строки | сделано (только `arrays.xml`, новых строк не понадобилось) | `res/values/arrays.xml` (+4/−0) |
| 6. Тесты резолвера и политики планирования | сделано, 21 новый кейс | `QuickTileResolverTest` (14), `QuickTileAutoUpdatePolicyTest` (7), +1 кейс в `GistAutoRuleProviderTest` (16 → 17) |

Запреты заказчика соблюдены: `POLICYGROUP`/`policyGroup` не вводились (0 совпадений грепом по всем
своим файлам), `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеры, `V2RayVpnService`,
`V2rayConfigManager`, `V2RayServiceManager`, легаси-`MmkvManager`-API не возвращались; UI не трогался
(это P6), Compose-экранов не добавлял. Сети вне параметра `fetch` нет, секретов в логах нет.

## 1. Правки по файлам

### 1.1 `V2rayNG/app/src/main/java/com/v2ray/ang/service/QuickTileResolver.kt` — новый

Чистый объект без Android-зависимостей (проверено: `^import android.` → 0 строк), по образцу
`GistAutoRuleProvider` (P3): значения приходят параметрами, поэтому все ветки покрываются JVM-тестом.

```kotlin
object QuickTileResolver {
    const val MODE_LAST_SELECTED = "0"; const val MODE_SMART_POOL = "1"; const val MODE_BEST_PING = "2"
    const val MODE_REGEX = "3"; const val MODE_GIST = "4"
    const val GLOBAL_TARGET_REMARKS = "Global QS Target"
    const val DEFAULT_INTERVAL = "3m"; const val DEFAULT_TOLERANCE = 50.0

    data class Snapshot(
        mode: String, value: String, targetGuid: String,
        selectedGuid: String?, bestPingGuid: String?,
        interval: String, toleranceText: String,
        smartPoolGuids: List<String>, profiles: List<Pair<String, ProfileItem>>
    )

    fun resolveTarget(snapshot: Snapshot): String?          // guid или null = «не менять выбор»
    fun planGlobalPool(snapshot: Snapshot): Pair<String, ProfileItem>?   // что записать в пул
    fun withProfile(snapshot: Snapshot, written: Pair<String, ProfileItem>): Snapshot
    fun normalizedInterval(raw: String?): String
    fun normalizedTolerance(raw: String?): Double
}
```

Семантика режимов (0/1/2 — как было в clean-core, 3/4 — из master):

| Режим | `resolveTarget` |
|---|---|
| `0` Last Selected | `null` — выбор не меняется (это и есть «последний выбранный»; в master ветка `else` возвращала `getSelectServer() ?: bestPing`, что для вызывающего то же бездействие) |
| `1` Smart Pool | `targetGuid`, если профиль с таким guid существует и он `SMART_POOL`; иначе первый guid из `smartPoolGuids` (группа `SMART_POOL_GROUP_ID`); иначе первый профиль `SMART_POOL` в `profiles`; иначе `null` (как в текущем clean-core: `chosenGuid?.let { setSelectServer }`) |
| `2` Best Ping | `bestPingGuid`, если не пуст, иначе `null` |
| `3` Regex / `4` Gist | guid глобального пула (`SMART_POOL` с `remarks == "Global QS Target"`), если `value` (regex) не пуст; иначе `bestPingGuid`; иначе `null` (master-фолбэк на лучший пинг сохранён) |

`bestPingGuid` считает вызывающий (`QSTileService.findBestPingGuid`), потому что он зависит от
измеренных задержек — резолвер остаётся чистым.

`planGlobalPool(snapshot)` — решение «что писать в глобальный пул» (чистое): для режимов 3/4 и
непустого regex возвращает пару `guid to ProfileItem`; `null`, если режим не 3/4, regex пуст или
сохранённый пул уже в точности такой, как нужно (`samePoolSettings`). Новый пул идёт с пустым guid
(его присвоит `encodeServerConfig`), существующий — со своим guid, при этом поля, не относящиеся к
настройкам пула (`smartPoolPortLimit`, `smartPoolValidationMethod`, `description`), сохраняются.
Профиль собирается через **`GistAutoRuleProvider.buildPoolProfile`** (P3) — второй копии маппинга
полей `SMART_POOL` нет; правило-заготовка: `remarks = "Global QS Target"`, `type = TYPE_LEAST_PING`
(в master глобальная группа создавалась с `policyGroupType = "0"` → та же наименьшая задержка),
`interval`/`tolerance` из настроек с нормализацией (`""`/`"  "`/нечисло → дефолты `3m`/`50.0`).

### 1.2 `V2rayNG/app/src/main/java/com/v2ray/ang/service/QSTileService.kt` — +34/−25

`resolveTargetAndStart()` переписан на резолвер:

```kotlin
private fun resolveTargetAndStart() {
    val snapshot = readSnapshot()
    val target = QuickTileResolver.resolveTarget(applyGlobalPool(snapshot))
    if (target != null && target != snapshot.selectedGuid) MmkvManager.setSelectServer(target)
    LauncherManager.startServiceFromToggle(this)
}
```

- `readSnapshot()` — единственное место чтения хранилища: режим (`PREF_QS_TILE_MODE`), `PREF_QS_TILE_VAL`,
  `PREF_QS_TILE_TARGET_GUID`, `PREF_QS_TILE_INTERVAL`, `PREF_QS_TILE_TOLERANCE`, выбранный сервер
  (`MmkvManager.getSelectServer()`), лучший пинг (`findBestPingGuid()`, без изменений), состав группы
  Smart Pool, все профили (`decodeAllServerList` → `decodeServerConfig`).
- `applyGlobalPool()` — для режимов 3/4 материализует/обновляет глобальный пул из настроек до выбора
  цели: `planGlobalPool` → `MmkvManager.encodeServerConfig(guid, profile)` (возвращает фактический
  guid) → `withProfile`, чтобы второй проход увидел новый пул.
- `findSmartPoolGuid()` удалён (его логика уехала в `resolveSmartPool` резолвера) — второго источника
  правды о выборе Smart Pool нет.

Инварианты `service/AGENTS.md`:
- `QSTileService` — `TileService`, не одна из `CoreVpnService`/`CoreProxyOnlyService`/`CoreRootService`/
  `CoreTestService`/`SubscriptionUpdateService`: `onStartCommand` и `startForeground` в нём отсутствуют,
  правило `ensureForeground()` к нему не применимо, и я его не добавлял; ветки `onStartListening`/
  `onStopListening`/`onClick`/`setState` не менялись.
- Запуск по-прежнему идёт только через `LauncherManager.startServiceFromToggle(this)`; `MessageHelper`
  и `CoreServiceManager` не обходятся.
- Идемпотентность клика: `setSelectServer` вызывается только при реальном изменении
  (`target != snapshot.selectedGuid`), запись профиля — только когда `planGlobalPool` вернул план
  (совпадающий пул → `null`, лишней записи нет). Повторный клик при неактивной плитке даёт тот же
  набор данных, второй профиль не создаётся (поиск существующего пула идёт по `remarks`).
- Корутин, `GlobalScope`, анонимных scope, файловых/сокетных операций и root-команд в обработчиках
  жизненного цикла не добавлено (их в классе нет вовсе); в логах — ничего секретного.

### 1.3 `V2rayNG/app/src/main/java/com/v2ray/ang/service/QuickTileAutoUpdatePolicy.kt` — новый (чистая политика)

```kotlin
object QuickTileAutoUpdatePolicy {
    const val DEFAULT_INTERVAL_MINUTES = 1440L
    data class Plan(shouldRun: Boolean, intervalMinutes: Long, initialDelayMillis: Long)

    fun plan(autoUpdate: Boolean, intervalMinutes: Long, lastUpdateMillis: Long,
             nowMillis: Long, forceReplace: Boolean,
             minIntervalMinutes: Long = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES): Plan
}
```

Решения: `autoUpdate == false` → `shouldRun = false`, задержка `0`; интервал `<= 0` (не настроен) →
`DEFAULT_INTERVAL_MINUTES` (1440, мастер-дефолт); положительный меньше минимума → поднимается до
`SUBSCRIPTION_MIN_INTERVAL_MINUTES` (15) — как `scheduleOne` делает для подписки; `initialDelayMillis`
= `0` при «никогда не обновлялось», иначе `max(0, lastUpdate + interval - now)`; при `forceReplace`
действует тот же 5-секундный пол, что у `scheduleOne` (задача, только что отработавшая, не ставится
на немедленный запуск). Числа и флаги — только параметры, Android и WorkManager не нужны.

### 1.4 `V2rayNG/app/src/main/java/com/v2ray/ang/handler/SubscriptionUpdater.kt` — +64/−0

- `sync()` после цикла подписок вызывает `syncQsTile(context, existingWorkPolicy)`.
- Новый публичный **`syncQsTile(context, existingWorkPolicy = REPLACE)`**: читает
  `PREF_QS_TILE_AUTO_UPDATE`, `PREF_QS_TILE_AUTO_UPDATE_INTERVAL`, `PREF_QS_TILE_LAST_UPDATE`,
  спрашивает `QuickTileAutoUpdatePolicy.plan(...)`, при `shouldRun = false` отменяет
  `cancelOne(context, AppConfig.QS_TILE_RESERVED_ID)`, иначе ставит `PeriodicWorkRequestBuilder<UpdateTask>`
  с `NetworkType.CONNECTED`, тегом `SUBSCRIPTION_UPDATE_TASK_NAME`, input
  `KEY_SUB_ID to AppConfig.QS_TILE_RESERVED_ID`, `initialDelay` из плана и уникальным именем
  `taskName(QS_TILE_RESERVED_ID)`.
- `scheduleOne` не трогал: она читает подписку из MMKV, а у плитки подписки нет — поэтому у QS отдельный
  enqueue с тем же паттерном WorkManager (тот же тег/имена/ограничения).
- `UpdateTask.doWork()`: ветка `subId == AppConfig.QS_TILE_RESERVED_ID` стоит **до**
  `updateLastUpdatedAndReschedule` и до `MSG_SUB_UPDATE_START` в `SubscriptionUpdateService` (иначе
  сервис подписок получил бы сообщение с несуществующим id): вызывает
  `GistAutoRuleProvider.syncQuickTileGists()`, пишет `PREF_QS_TILE_LAST_UPDATE = now`, логирует и
  возвращает `Result.success()`. Работа идёт в `CoroutineWorker` (не в `onStartCommand`), своих scope
  не создаётся.

### 1.5 `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProvider.kt` — дописано

- `fun quickTileRegexFor(rules: List<AutoGroupRule>, savedRemarks: String?): String?` — чистая: правило
  с `remarks == savedRemarks` (trim с обеих сторон) и непустым `regex`, иначе `null`.
- `fun syncQuickTileGists(fetch: (String) -> String? = ::fetchGistContent): Boolean` — перенос
  мастер-метода:
  1. без инициализированного хранилища → `false` (JVM-безопасно);
  2. режим `4` и непустой `PREF_QS_TILE_GIST_URL` → `fetchAndParseRules`, `quickTileRegexFor(...,
     PREF_QS_TILE_RULE_REMARKS)`; новая regex пишется в `PREF_QS_TILE_VAL`, только если отличается;
  3. непустой `PREF_QS_TILE_BLOCKLIST_URL` → `fetchBlocklistContent`; payload пишется в
     `PREF_QS_TILE_BLOCKLIST_JSON`, только если отличается (валидация схемы — та же
     `fetchBlocklistContent`/`GistBlacklistItem`, что в P3);
  4. если что-то изменилось — `refreshQuickTileGlobalPool()` (читает настройки, спрашивает
     `QuickTileResolver.planGlobalPool` и пишет профиль через `encodeServerConfig`);
  5. `LauncherManager.restartService(AngApplication.application)` — просьба перезапустить ядро, чтобы
     новый фильтр применился без ручного действия (в master было
     `MessageUtil.sendMsg2Service(MSG_STATE_RESTART)` под `V2RayServiceManager.isRunning()`).
- `refreshQuickTileGlobalPool()` — приватный, единственное место записи глобального пула из Gist-пути
  (общая логика с `applyGlobalPool` в `QSTileService` — один и тот же `planGlobalPool`).
- Импорты добавлены: `AngApplication`, `core.LauncherManager`, `service.QuickTileResolver`.
- Чего нет: `POLICYGROUP`, `policyGroup*`-полей, `MessageUtil`, уведомлений, тел/заголовков в логах.

### 1.6 `V2rayNG/app/src/main/res/values/arrays.xml` — +4/−0

`qs_tile_mode_entries` дополнен двумя подписями (`Global Regex Match`, `Gist-Based Global Targeting` —
как в master), `qs_tile_mode_values` — значениями `3`, `4`. Оба массива уже используются
`SettingsUiGroups.kt` (`SettingsListItem` по `stringArrayResource`), поэтому режимы 3/4 появляются в
настройках без правки Compose-кода. Новых строк в `strings.xml`/`values-ru/strings.xml` не заводил:
подписи в этом массиве и так литералы (как три существующие), неиспользуемых ключей нет.

## 2. Тесты

### 2.1 `service/QuickTileResolverTest.kt` — новый, 14 кейсов (JUnit 5, 11445 Б)

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `mode0KeepsTheCurrentSelection` | режим 0 → `null` и с выбранным сервером, и с лучшим пингом, и без них |
| 2 | `mode1UsesTheConfiguredSmartPoolTarget` | настроенный `targetGuid` (профиль `SMART_POOL`) побеждает порядок группы |
| 3 | `mode1FallsBackToSmartPoolGroupThenToAnyPoolThenNothing` | чужой тип в `targetGuid` → первый guid группы → первый `SMART_POOL`-профиль → `null` |
| 4 | `mode1IgnoresABlankTargetGuid` | пробельный `targetGuid` игнорируется |
| 5 | `mode2UsesBestPingOrNothing` | лучший пинг; `null`/`"  "` → `null` |
| 6 | `mode3AndMode4TargetTheGlobalPool` | режимы 3 и 4 выбирают профиль `Global QS Target`, а не обычный узел |
| 7 | `mode3AndMode4FallBackToBestPingWithoutPoolOrRegex` | пустой regex → пинг; нет пула → пинг; ничего нет → `null` |
| 8 | `mode3IgnoresAForeignProfileNamedLikeTheGlobalPool` | `VLESS` с тем же `remarks` не считается глобальным пулом |
| 9 | `planGlobalPoolSkipsModesItDoesNotOwnAndBlankRegex` | режимы 0/1/2/неизвестный и пустой/пробельный regex → `null` |
| 10 | `planGlobalPoolCreatesANewPoolFromTheSettingsSnapshot` | новый пул: пустой guid, `SMART_POOL`, `Global QS Target`, группа Smart Pool, `LOOPBACK`:10808, regex с trim, политика `lowest_latency`, дефолты `3m`/`50.0`, `targetSubId = null` |
| 11 | `planGlobalPoolNormalizesIntervalAndTolerance` | `"  "`/нечисло → дефолты; `" 5m "`/`" 25.5 "` → `5m`/`25.5` |
| 12 | `planGlobalPoolWritesNothingWhenTheStoredPoolAlreadyMatches` | совпадающий пул → `null`; смена интервала → тот же guid и новый интервал |
| 13 | `planGlobalPoolRewritesTheStoredPoolKeepingItsGuidAndOtherSettings` | guid сохраняется, `smartPoolPortLimit`/`validationMethod`/`description` не сбрасываются, старый `targetSubId` очищается (пул снова глобальный) |
| 14 | `withProfileMakesANewlyWrittenPoolVisibleToTheResolve` | новый пул виден второму проходу резолвера; повторная запись по тому же guid не плодит записи |

### 2.2 `service/QuickTileAutoUpdatePolicyTest.kt` — новый, 7 кейсов (JUnit 5, 4130 Б)

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `autoUpdateOffCancelsTheTask` | выключено → `shouldRun=false`, задержка 0, интервал сохранён |
| 2 | `taskThatNeverRanFiresWithoutDelayUnlessItIsReplaced` | первый запуск: KEEP → 0 мс, REPLACE → 5000 мс |
| 3 | `rescheduledTaskWaitsForTheRestOfTheInterval` | 10 минут из 60 прошло → задержка 50 минут |
| 4 | `overdueTaskFiresImmediatelyWhenThePolicyKeepsTheExistingWork` | просроченная задача: KEEP → 0, REPLACE → 5000 |
| 5 | `intervalBelowTheSubscriptionMinimumIsClamped` | 5 минут → 15 (`SUBSCRIPTION_MIN_INTERVAL_MINUTES`) |
| 6 | `nonPositiveIntervalFallsBackToTheDailyDefault` | 0 и −1 → 1440 |
| 7 | `disabledTaskHasNoDelayWhateverTheStoredStateIs` | выключено + просрочено + REPLACE → `shouldRun=false`, 0 мс, интервал всё равно клампится |

### 2.3 `smartpool/gist/GistAutoRuleProviderTest.kt` — +2 правки (16 → 17 кейсов)

Дописан `testQuickTileRegexForSelectsTheRuleByRemarks` (выбор правила по `remarks` с trim, неизвестные
`remarks`, `null`, пробелы, пустой список, пробельный regex) и в `testEntryPointsAreSafeWithoutStorage`
добавлена строка `assertFalse(GistAutoRuleProvider.syncQuickTileGists())` — точка входа без
инициализированного хранилища. Остальные 15 кейсов P3 не менялись; файл был единственным местом,
куда логично лечь проверке `quickTileRegexFor` (объект тот же).

## 3. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0, JDK 17.
Параллельных сборок не запускал, зомби-задачу `bg_44` и чужие процессы не трогал.

### 3.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

```
> Task :app:compileFdroidDebugKotlin
BUILD SUCCESSFUL in 7s
19 actionable tasks: 9 executed, 10 up-to-date
```

Новых предупреждений в моих файлах нет (`w:` в выводе — существовавшие ранее в
`SettingsMigrationHelper`, `DialerNativeService`, `SmartSubFetcher`, `MainGroupTab`, `MainViewModel`,
`ServerCustomConfigActivity`, `SubMimicrySection`, `HttpUtil`, `SmartRadarDialog`, `GistSyncMatrixFetcher`,
`SmartPoolDryRunValidator`).

### 3.2. Точечный прогон тестов

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.service.*" --rerun-tasks --console=plain
```

Первый заход (`bg_73`) упал **на моём тесте**, не на коде: `162 tests completed, 1 failed, 1 skipped`,
`BUILD FAILED in 51s`. Упал `QuickTileResolverTest.planGlobalPoolWritesNothingWhenTheStoredPoolAlreadyMatches`:
фикстура «существующего» пула не содержала `subscriptionId`/`server`/`serverPort`/политики, поэтому
`samePoolSettings` честно считал нужной перезапись. Исправлена **только фикстура** (существующий пул
строится ровно так, как его пишет планировщик) — production-код не менялся.

Финальный прогон (`bg_74`, `bg_75` — уже с добавленным кейсом `quickTileRegexFor`), `exit 0`:

```
GistSyncMatrixFetcherTest > testGistSyncResultEvaluation() PASSED
BUILD SUCCESSFUL in 48s
28 actionable tasks: 28 executed
```

В консоли виден стектрейс `IllegalStateException: Expected BEGIN_ARRAY but was BEGIN_OBJECT` — это
ожидаемый `LogUtil.e` из кейсов P3/P4 на битый JSON, оба набора зелёные.

### 3.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\` (mtime всех XML —
`12/26/2026 04:06:36`, новее последних правок).

| Показатель | База (оба фильтра) | После P5 | Δ |
|---|---|---|---|
| файлов-наборов | 38 | **40** | +2 |
| `tests` | 141 | **163** | +22 |
| `failures` | 0 | **0** | 0 |
| `errors` | 0 | **0** | 0 |
| `skipped` | 1 | **1** | 0 |

База разложена так: `smartpool.*` — 35 наборов / 127 тестов (число из отчёта 09) + сервисные наборы
`service.DialerWebviewServiceTest` 11, `service.RealPingExecutionLimiterTest` 2,
`service.VpnBuilderHelperTest` 1 = 38 наборов / 141 тест. Арифметика после шага:
141 + 14 (`QuickTileResolverTest`) + 7 (`QuickTileAutoUpdatePolicyTest`) + 1 (`GistAutoRuleProviderTest`
16 → 17) = **163**; наборов 38 + 2 = **40**.

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `service.QuickTileResolverTest` (новый) | **14** | 0 | 0 | 0 |
| `service.QuickTileAutoUpdatePolicyTest` (новый) | **7** | 0 | 0 | 0 |
| `smartpool.gist.GistAutoRuleProviderTest` | **17** | 0 | 0 | 0 |
| `smartpool.gist.GistRuleParserTest` | 2 | 0 | 0 | 0 |
| `smartpool.gist.GistBlacklistTest` | 1 | 0 | 0 | 0 |
| `smartpool.gist.GistPoolResolverTest` | 1 | 0 | 0 | 0 |
| `smartpool.gist.GistSyncMatrixFetcherTest` | 3 | 0 | 0 | 0 |
| `service.DialerWebviewServiceTest` | 11 | 0 | 0 | 0 |
| `service.RealPingExecutionLimiterTest` | 2 | 0 | 0 | 0 |
| `service.VpnBuilderHelperTest` | 1 | 0 | 0 | 0 |
| `smartpool.SubscriptionMimicryTest` | 10 | 0 | 0 | 0 |
| `smartpool.SmartSubOnlineIntegrationTest` | 1 | 0 | 0 | **1** |
| остальные 28 наборов `smartpool.*` | 99 | 0 | 0 | 0 |
| **Итого: 40 файлов = 40 наборов** | **163** | **0** | **0** | **1** |

Единственный `skipped` — прежний `SmartSubOnlineIntegrationTest` (живой сетевой тест).
`SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits()` не трогал (`tests=2 failures=0
errors=0`), выводов из него не делаю.

### 3.4. Проверка запретов заказчика

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|Binding|DIAG|V2RayVpnService|V2rayConfigManager|V2RayServiceManager'`
по `QuickTileResolver.kt`, `QuickTileAutoUpdatePolicy.kt`, `QSTileService.kt`, `SubscriptionUpdater.kt`,
`GistAutoRuleProvider.kt`, `QuickTileResolverTest.kt`, `QuickTileAutoUpdatePolicyTest.kt` → **0 строк**.
`Select-String '^import android\.'` по двум чистым хелперам → **0**. Каталога `res/layout/` в дереве нет
и он не создавался; `MmkvManager.kt` в P5 не менялся; `AppConfig.kt` не менялся (константы `PREF_QS_TILE_*`
и `QS_TILE_RESERVED_ID` уже были из P1 и наконец используются).

Изменённые/новые файлы P5 (`git diff --numstat` и размеры):
`M service/QSTileService.kt` (+34/−25), `M handler/SubscriptionUpdater.kt` (+64/−0),
`M res/values/arrays.xml` (+4/−0), дополнен `smartpool/gist/GistAutoRuleProvider.kt` (12393 → 16654 Б),
дополнен `test/.../smartpool/gist/GistAutoRuleProviderTest.kt` (+1 кейс +1 строка);
`?? service/QuickTileResolver.kt` (6834 Б), `?? service/QuickTileAutoUpdatePolicy.kt` (2388 Б),
`?? test/.../service/QuickTileResolverTest.kt` (11445 Б),
`?? test/.../service/QuickTileAutoUpdatePolicyTest.kt` (4130 Б).

## 4. Отклонения от master и от плана (и почему)

**4.1. Глобальный пул вместо `POLICYGROUP`.** В master режимы 3/4 выбирали профиль
`EConfigType.POLICYGROUP` с `remarks == "Global QS Target"`, а `syncQuickTileGists` правил его
`policyGroupFilter/Interval/Tolerance`. В clean-core `POLICYGROUP` не вводится (запрет заказчика,
роль авто-группы играет `EConfigType.SMART_POOL`), поэтому глобальная цель плитки — профиль
`SMART_POOL` с тем же `remarks`; его `smartPoolFilterRegex`/`smartPoolInterval`/`smartPoolTolerance`
несут то, что в master лежало в `policyGroup*`. Профиль собирается через
`GistAutoRuleProvider.buildPoolProfile` — та же функция, что P3 использует для правил подписки,
поэтому маппинг полей не дублируется. Политика — `lowest_latency` (в master `policyGroupType = "0"`,
Least Ping); `smartPoolTargetSubId` пуст → пул оценивает узлы **всех** подписок (мастер-овский
`policyGroupSubscriptionId = ""`). Значение `"1"` (Least Load) в `policyTypeFor` по-прежнему
отображается на `lowest_latency` — отклонение 4.3 отчёта 06, не новое.

**4.2. Режимы 0/1/2 сохраняют семантику clean-core, а не master.** Задание требует «0/1/2 — как
сейчас в clean-core». Поэтому mode 0 возвращает `null` (выбор не меняется; нынешний
`QSTileService` для `"0"` вообще ничего не делал), mode 1 повторяет нынешнюю цепочку
`PREF_QS_TILE_TARGET_GUID` → первый guid группы Smart Pool → первый `SMART_POOL`, mode 2 — лучший
пинг. Master в этих ветках всегда падал на `getBestPingGuid()`, у нас — только режимы 3/4 (там
фолбэк нужен, потому что глобального пула может не быть).

**4.3. Одно ужесточение в mode 1.** Раньше хватало `decodeServerConfig(targetGuid) != null`; теперь
цель принимается только если это профиль `SMART_POOL`. Через настройки выбрать что-то другое нельзя
(список строится из `SMART_POOL`), а «протухший» guid от удалённого пула теперь корректно ведёт на
фолбэк.

**4.4. Резолвер ничего не читает сам.** `bestPingGuid` вычисляется в `QSTileService` (он зависит от
замеренных задержек) и приходит полем снапшота; `selectedGuid` — тоже параметр. Это прямое
требование задания и `service/AGENTS.md` («deterministic lifecycle decisions into pure helpers + JVM
regression test»).

**4.5. Решение «писать ли пул» тоже чистое.** `planGlobalPool` возвращает `null`, когда сохранённый
пул уже совпадает (сравнение настроек пула), поэтому клик по плитке не переписывает профиль почём зря.
В master профиль писался безусловно из экрана настроек. `samePoolSettings` не сравнивает
`smartPoolPortLimit`/`validationMethod`/`description` — они остаются пользовательскими, и при
перезаписи не сбрасываются (тест 13).

**4.6. Глобальный пул для режима 3 создаётся лениво из сервиса.** В master его создавал
`QsTileConfigActivity.saveConfig()`. Экрана в P5 нет (P6), поэтому `QSTileService.applyGlobalPool()`
материализует/обновляет пул из `PREF_QS_TILE_*` перед выбором цели — иначе ручной regex-режим
не работал бы до появления UI. В P6 тот же `QuickTileResolver.planGlobalPool` следует вызывать из
экрана настроек (и вызвать `SubscriptionUpdater.syncQsTile(context)` после сохранения — метод уже
публичный).

**4.7. Режимы 3/4 с пустым regex не используют пул.** Если `PREF_QS_TILE_VAL` пуст, `resolveTarget`
игнорирует существующий профиль `Global QS Target` и уходит на лучший пинг, а `planGlobalPool`
возвращает `null`. В master такой проверки не было (пул появлялся только после сохранения regex),
но при очистке поля старая regex осталась бы в профиле и плитка гоняла бы устаревший фильтр.

**4.8. Политика планирования — в отдельном чистом объекте.** Задание: «если обновление должно решать
„планировать или нет“ — вынеси решение в чистую функцию и покрой тестом». Решение живёт в
`service/QuickTileAutoUpdatePolicy.kt`, а `SubscriptionUpdater.syncQsTile` только читает настройки и
ставит/отменяет WorkManager-задачу. Два расхождения с master:
(а) `interval <= 0` считается «не настроено» и даёт дефолт 1440 минут (в master
`maxOf(15, interval)` превратил бы 0 в 15 минут — 15-минутный опрос Gist без настройки выглядит
ошибкой, а дефолт UI в master как раз 1440); (б) при `forceReplace` сохраняется 5-секундный пол
`scheduleOne` из clean-core (в master его не было) — чтобы задача, только что отработавшая, не
переставлялась на немедленный запуск.

**4.9. `syncQsTile` не идёт через `scheduleOne`.** `scheduleOne` декодирует подписку из MMKV, а у
плитки подписки нет (`QS_TILE_RESERVED_ID` — служебный id). Поэтому у QS свой enqueue с тем же
шаблоном: `PeriodicWorkRequestBuilder<UpdateTask>`, `NetworkType.CONNECTED`, тег
`SUBSCRIPTION_UPDATE_TASK_NAME`, уникальное имя `taskName(QS_TILE_RESERVED_ID)`, input
`KEY_SUB_ID to QS_TILE_RESERVED_ID`. `cancelOne`/`taskName` переиспользованы как есть.

**4.10. Ветка worker стоит до обновления подписки.** В clean-core `UpdateTask.doWork()` сначала зовёт
`updateLastUpdatedAndReschedule` (декодирует подписку — для служебного id вернула бы `null` и
`return`) и отправляет `MSG_SUB_UPDATE_START` в `SubscriptionUpdateService`. Для
`QS_TILE_RESERVED_ID` ветка обрабатывается раньше: `syncQuickTileGists()` → запись
`PREF_QS_TILE_LAST_UPDATE` → `Result.success()`; в сервис подписок ничего не уходит.

**4.11. Уведомление о прогрессе из worker убрано.** Master показывал
`notificationManager.notify(3, "Updating Quick Tile Filters")` с каналом
`SUBSCRIPTION_UPDATE_CHANNEL`; в clean-core `UpdateTask` уведомлений не показывает вовсе (делегирует
`SubscriptionUpdateService`), и я в него уведомления не добавлял — фоновое обновление двух Gist-файлов
не требует видимого прогресса. Если заказчику нужен видимый статус — отдельным решением.

**4.12. Перезапуск ядра — через `LauncherManager`.** Master: `MessageUtil.sendMsg2Service(...,
MSG_STATE_RESTART)` под `V2RayServiceManager.isRunning()`. В clean-core `V2RayServiceManager` нет,
а `service/AGENTS.md` запрещает судить о состоянии демона по кэшу/флагу процесса. Поэтому
`syncQuickTileGists` после изменения настроек зовёт `LauncherManager.restartService(AngApplication.application)`
— это санкционированный путь (`BROADCAST_ACTION_SERVICE` + `package = ANG_PACKAGE`), а без
запущенного сервиса broadcast никем не принимается: приёмник регистрируется в
`CoreServiceManager` (строка 66) только на время жизни сервиса, проверено грепом по
`BROADCAST_ACTION_SERVICE`. То есть «нет демона → no-op», без опроса состояния ядра из процесса
приложения.

**4.13. Пакетная зависимость `service` ⇄ `smartpool.gist`.** `GistAutoRuleProvider` теперь импортирует
`com.v2ray.ang.service.QuickTileResolver` (чтобы переиспользовать планировщик пула), а
`QuickTileResolver` импортирует `GistAutoRuleProvider.buildPoolProfile`. До P5 `smartpool` вообще не
импортировал `com.v2ray.ang.service`. Компилируется и тестами покрыто, но это цикл на уровне пакетов —
на заметку для P10 (при желании `buildPoolProfile`-маппинг можно вынести в `smartpool`, тогда цикл
уйдёт).

**4.14. Новых строк локализации не заводил.** `arrays.xml` уже держит подписи режимов литералами
(не `translatable="false"`), поэтому две новые подписи добавлены туда же; `strings.xml` и
`values-ru/strings.xml` не менялись — неиспользуемых ключей нет. Ключи `qs_tile_mode_regex/gist` из
плана §6 P6 при желании заведёт UI-шаг (там же — поля regex/интервал/допуск/gist-URL/блоклист/
авто-обновление). Заодно замечу для P6: `SettingsUiGroups.kt` уже показывает 5 вариантов
(`stringArrayResource(R.array.qs_tile_mode_*))`, но для режимов 3/4 полей ввода пока нет — выбор
запишет `3`/`4` в `PREF_QS_TILE_MODE`, а `PREF_QS_TILE_VAL` останется пустым, и плитка честно уйдёт
на фолбэк «лучший пинг» (отклонение 4.7).

**4.15. `AppConfig.kt` не трогал.** Все нужные константы (`PREF_QS_TILE_*` ×10 и
`QS_TILE_RESERVED_ID`) уже были добавлены в P1 и до этого шага не использовались; теперь
используются `PREF_QS_TILE_MODE/VAL/TARGET_GUID/INTERVAL/TOLERANCE/GIST_URL/RULE_REMARKS/
BLOCKLIST_URL/BLOCKLIST_JSON/AUTO_UPDATE/AUTO_UPDATE_INTERVAL/LAST_UPDATE` и `QS_TILE_RESERVED_ID`.
Константа `PREF_QS_TILE_BLOCKLIST_JSON` читается/пишется в `syncQuickTileGists`; потребителя кэша
блок-листа в рантайме (правила маршрутизации) по-прежнему нет — это остаётся хвостом P3 (R5) до P9/P10.

## 5. НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (наборы вне `smartpool.*` и `service.*`: `util.*`,
   `dto.*`, `ui.*`, `core.*`, `handler.*`) не запускался — гонялся только фильтр по заданию.
   40 наборов / 163 теста — это ровно результат фильтра.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** не запускались (шаг P10): подтверждены
   только компиляция Kotlin и unit-тесты. Линт на `arrays.xml` (новые литералы), на KDoc/импорты новых
   файлов и на `data class Snapshot` с `ProfileItem` не смотрели.
3. **Устройство/эмулятор — не проверялось ничего из `service/AGENTS.md` §validation mapping и
   плиточной механики**: клик по Quick Settings в режимах 0…4 (в том числе первое создание
   глобального пула и повторный клик — идемпотентность), фактическая маршрутизация через SmartPool по
   regex/gist-фильтру, поведение WorkManager (`RemoteWorkManager`: постановка, отмена при
   `autoUpdate=false`, `initialDelay`, тег/уникальное имя), перезапуск ядра после обновления Gist,
   подпись/иконка плитки. Ни эмулятор, ни телефон в рамках P5 не поднимались.
4. **Сеть не проверялась**: живой Gist не запрашивался, `fetchGistContent`
   (`GistSyncManager.fetchUrlContent` → `SmartSubFetcher.fetchRawContentWithCascade`) в тестах не
   исполнялся; все сетевые пути закрыты параметром `fetch`. Реальный формат боевого Gist-файла правил
   и блок-листа и `?nocache=` на GitHub raw не проверялись.
5. **`syncQuickTileGists` и `refreshQuickTileGlobalPool` на JVM не исполнялись**: при
   неинициализированном `MmkvManager` функция возвращает `false` до любых действий (это и проверяет
   строка в `testEntryPointsAreSafeWithoutStorage`). Ветки записи `PREF_QS_TILE_VAL` /
   `PREF_QS_TILE_BLOCKLIST_JSON` / `encodeServerConfig` / `LauncherManager.restartService` проверены
   только чтением кода; чистая часть (`quickTileRegexFor`, `planGlobalPool`) — тестами.
6. **`QSTileService.readSnapshot`/`applyGlobalPool`** на JVM не исполнялись (Android `TileService`,
   MMKV): связка «настройки → снапшот → пул → выбор цели» проверена по частям — резолвер тестами,
   чтение настроек чтением кода по образцу прежнего `resolveTargetAndStart`.
7. **`SubscriptionUpdater.syncQsTile`** на JVM не исполнялся (нужен `Context`/WorkManager): проверена
   чистая политика, а сам enqueue — чтением кода и по образцу `scheduleOne`.
8. **Перезапуск ядра по broadcast**: утверждение «без запущенного сервиса broadcast никем не
   принимается» опирается на греп (`BROADCAST_ACTION_SERVICE` регистрируется только в
   `CoreServiceManager:66`) и чтение `CoreReceiveMessageHandler`; на устройстве не проверялось.
9. **Регресс вне фильтра** (`handler.*`, `core.*`, `util.*`) — не гонялся; правки в
   `SubscriptionUpdater` затрагивают общий `sync()`, его вызовы из `MainActivity`/`BootReceiver` не
   проверялись иначе как компиляцией.
10. **Окружение**: ошибок `No buffer space available`/`bind` не было, сборки шли по очереди; зомби
    `bg_44` и чужие процессы не трогал, серверов и watcher'ов не поднимал.

## 6. Гигиена этапа

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-10.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; диагностических меток `DIAG10-*` не создавалось (греп `DIAG` по файлам P5 → 0);
правок через PowerShell-пайплайны не было (только `edit`/`write`); ничего не коммитилось.
