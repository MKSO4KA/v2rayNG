# 12. Этап 2 (реализация), кусок P6 — Quick Tile: UI настроек в Compose

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.2, §6 пункт **P6**, §7), `docs/reports/10-master-port-P5.md`,
`docs/reports/11-master-port-P5-acceptance.md` (§4 «Рекомендация»: поля режимов 3/4 и вызов
`planGlobalPool` + `SubscriptionUpdater.syncQsTile(context)` после сохранения), `08-master-port-P4.md`
+ `09-master-port-P4-acceptance.md` (как делали Compose-UI, замечания R1–R2),
`V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6),
`docs/HANDOFF.md`. Эталон поведения — `master`:
`git show master:.../ui/QsTileConfigActivity.kt` и два layout-файла (`activity_qs_tile_config.xml`,
`dialog_qs_tile_config.xml`) — только для набора полей и текстов; XML-экран **не переносился**.

## 0. Что сделано — сводка

| Пункт задания | Статус | Файл |
|---|---|---|
| 1. Чистые правила секции: видимость полей по режиму, план применения, хранимое regex-значение | сделано | новый `ui/settings/QuickTileSettingsPlan.kt` (5069 Б) |
| 2. Поля режимов 3/4 + интервал/допуск + авто-обновление в существующей QS-группе | сделано | `ui/settings/SettingsUiGroups.kt` (+123/−3) |
| 3. Состояние и бизнес-логика в ViewModel; `planGlobalPool` + `syncQsTile(context)` после сохранения | сделано | `ui/settings/SettingsViewModel.kt` (+91/−0) |
| 4. Сбор состояния VM и обратная связь (тосты) в экране | сделано | `ui/settings/SettingsActivity.kt` (+27/−1) |
| 5. Строки EN+RU, подписи режимов из `arrays.xml`, каждый ключ используется | сделано | `res/values/strings.xml` (+26), `res/values-ru/strings.xml` (+28), `res/values/arrays.xml` (+7/−3) |
| 6. Тесты на видимость/маппинг/планирование (JVM) | сделано, +20 кейсов | новый `test/.../ui/settings/QuickTileSettingsPlanTest.kt` (15), `SettingsViewModelTest.kt` (+78, 1 → 5) |

Запреты заказчика соблюдены: `POLICYGROUP`/`policyGroup` не вводились (0 совпадений грепом по всем
своим файлам), `res/layout/*.xml`/`*Binding`/`BaseActivity`/RecyclerView-адаптеры/`V2RayVpnService`/
`V2rayConfigManager`/`V2RayServiceManager`/легаси-`MmkvManager` не возвращались; каталога
`res/layout/` в дереве нет; UI — только Compose, новых XML-экранов нет; `AppConfig.kt` не менялся
(использованы уже существующие `PREF_QS_TILE_*`), новых констант не заводил.

## 1. Правки по файлам

### 1.1 `V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/QuickTileSettingsPlan.kt` — новый, чистый

Без Android-импортов (проверено: `^import android\.` → 0). Импорты: `AppConfig`, `dto.entities.ProfileItem`,
`service.QuickTileAutoUpdatePolicy`, `service.QuickTileResolver`.

```kotlin
object QuickTileSettingsPlan {
    data class Fields(mode, value, targetGuid, interval, tolerance, gistUrl, ruleRemarks,
                      blocklistUrl, autoUpdate, autoUpdateIntervalText)
    data class Visibility(smartPoolTarget, regex, gist, blocklist, intervalTolerance, autoUpdate)
    data class ApplyPlan(valid, autoUpdateIntervalMinutes, pool: Pair<String, ProfileItem>?)

    fun visibility(mode: String): Visibility
    fun plan(fields: Fields, profiles: List<Pair<String, ProfileItem>>): ApplyPlan
    fun storedValue(mode: String, value: String): String
}
```

Семантика видимости (перенесена из `QsTileConfigActivity.updateUIForMode`, с поправкой на нумерацию
clean-core, отклонение 4.2 отчёта 10):

| Режим | Видимые поля |
|---|---|
| `0` Last Selected | — (только выбор режима) |
| `1` Smart Pool | выбор целевого Smart Pool (уже был в QS-группе) |
| `2` Best Ping | — |
| `3` Global Regex | regex, блок-лист, интервал, допуск |
| `4` Gist | Gist URL, имя правила Gist, блок-лист, интервал, допуск, авто-обновление + его интервал |

`plan(fields, profiles)`:
- `valid = false`, если авто-обновление включено, а интервал не число или меньше
  `AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES` (15) — как мастерский `saveConfig`
  (`toast_invalid_update_interval` + `return` без записи);
- `autoUpdateIntervalMinutes` — введённое число, если оно планируемо, иначе
  `QuickTileAutoUpdatePolicy.DEFAULT_INTERVAL_MINUTES` (1440, мастер-дефолт UI);
- `pool` — то, что вернул `QuickTileResolver.planGlobalPool(QuickTileResolver.Snapshot(...))`:
  пустая пара guid + профиль `SMART_POOL` «Global QS Target» для нового пула, существующий guid для
  перезаписи, `null` для режимов 0/1/2, пустого regex и уже совпадающего пула. Второго планировщика
  пула нет — только резолвер из P5.

`storedValue(mode, value)` — в `PREF_QS_TILE_VAL` пишется regex только для режимов 3/4 (trim); для
0/1/2 значение очищается, как в мастерской ветке `else { encodeSettings(PREF_QS_TILE_VAL, "") }`, чтобы
устаревший шаблон не пережил смену режима. В режиме 4 значение приходит из Gist-синхронизации и
переписывается тем же (не теряется).

### 1.2 `V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsViewModel.kt` — +91/−0

```kotlin
enum class QuickTileApplyResult { APPLIED, INVALID_AUTO_UPDATE_INTERVAL }

class SettingsViewModel(application: Application) : BaseViewModel(application) {
    val quickTileAutoUpdateIntervalText: StateFlow<String>      // из PREF_QS_TILE_AUTO_UPDATE_INTERVAL (Long)
    val quickTileApplyResult: StateFlow<QuickTileApplyResult?>  // одноразовый отчёт для экрана

    fun onQuickTileAutoUpdateIntervalChanged(text: String)
    fun consumeQuickTileApplyResult()

    fun planQuickTileSettings(fields: QuickTileSettingsPlan.Fields): QuickTileSettingsPlan.ApplyPlan
    fun applyQuickTileSettings(fields: QuickTileSettingsPlan.Fields): QuickTileApplyResult
    private fun storedQuickTileProfiles(): List<Pair<String, ProfileItem>>
}
```

`applyQuickTileSettings`: `planQuickTileSettings` → при `!plan.valid` результат
`INVALID_AUTO_UPDATE_INTERVAL` и **ничего не пишется**; иначе `MmkvManager.encodeSettings` для режима,
`PREF_QS_TILE_TARGET_GUID`, значения (`QuickTileSettingsPlan.storedValue`), `PREF_QS_TILE_AUTO_UPDATE`,
`PREF_QS_TILE_AUTO_UPDATE_INTERVAL` (Long), интервала/допуска (3/4), блок-листа (3/4; при пустом URL
чистится `PREF_QS_TILE_BLOCKLIST_JSON`), Gist URL и имени правила (4); затем
`plan.pool?.let { (guid, profile) -> MmkvManager.encodeServerConfig(guid, profile) }` и
`SubscriptionUpdater.syncQsTile(getApplication())`. Это ровно тот вызов, которого требовала приёмка P5
(§4 «до P6»).

`storedQuickTileProfiles()` гвардится `MmkvManager.isInitialized` (`decodeAllServerList` не
гвардится) — иначе JVM-тест и экран до `initialize` падали бы на NPE.

### 1.3 `V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsUiGroups.kt` — +123/−3

В существующей `UiSettingsGroup` (QS-блок): `qsTileMode` берёт дефолт `QuickTileResolver.MODE_LAST_SELECTED`,
условие показа выбора Smart Pool теперь `QuickTileSettingsPlan.visibility(qsTileMode).smartPoolTarget`
(вместо литерала `qsTileMode == "1"`), и добавлен вызов `QuickTileModeFields(...)`. Сигнатура
`UiSettingsGroup(expanded, onExpandedChange, quickTileAutoUpdateIntervalText,
onQuickTileAutoUpdateIntervalChange, onApplyQuickTile)` — единственный вызывающий
(`SettingsScreen`) обновлён.

Новый приватный composable `QuickTileModeFields` держит 7 значений через
`rememberMmkvString`/`rememberMmkvBool` (принятый в проекте подход, как в `GistSettingsGroup`) и
рисует только поля видимого режима: `SettingsEditItem` для regex / Gist URL / имени правила /
блок-листа / интервала / допуска / интервала авто-обновления, `SettingsSwitchItem` для авто-обновления
и `Button` «Применить настройки плитки» (`action_qs_tile_apply`), который собирает
`QuickTileSettingsPlan.Fields` и отдаёт наверх. Иконок и иконочных кнопок в новом коде нет; у
`Button` доступное имя — его текст из `stringResource`; все подписи и описания — из ресурсов;
`rememberSaveable` не используется (интервальное поле — состояние VM, остальное — MMKV-состояние).

### 1.4 `V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsActivity.kt` — +27/−1

`SettingsScreen` собирает `viewModel.quickTileAutoUpdateIntervalText` и
`viewModel.quickTileApplyResult` через `collectAsStateWithLifecycle()`, отдаёт в `UiSettingsGroup`
колбэки и в `LaunchedEffect(quickTileApplyResult)` показывает тост (`toast_success` /
`toast_invalid_update_interval` — оба ключа уже были в дереве) и сразу же вызывает
`viewModel.consumeQuickTileApplyResult()`.

### 1.5 Строки и `arrays.xml`

- `res/values/arrays.xml` (`+7/−3`): подписи `qs_tile_mode_entries` переведены с английских литералов
  на `@string/qs_tile_mode_default|smart_pool|best_ping|regex|gist`; английский текст не изменён
  (`Last Selected Profile`, `Smart Pool (Auto Group)`, `Best Ping Server`, `Global Regex Match`,
  `Gist-Based Global Targeting`), `qs_tile_mode_values` не тронут (0…4).
- `res/values/strings.xml` (+26) и `res/values-ru/strings.xml` (+28): по 15 новых ключей в каждом —
  5 подписей режимов (`qs_tile_mode_*`, в том числе `qs_tile_mode_regex`/`qs_tile_mode_gist` из плана),
  `title_pref_qs_tile_regex`, `title_pref_qs_tile_gist_url`, `title_pref_qs_tile_rule_remarks`,
  `title_pref_qs_tile_blocklist_url`, `title_pref_qs_tile_interval`, `title_pref_qs_tile_tolerance`,
  `title_pref_qs_tile_auto_update`, `summary_pref_qs_tile_auto_update`,
  `title_pref_qs_tile_auto_update_interval`, `action_qs_tile_apply`. В RU дополнительно появились
  `title_pref_qs_tile_mode` и `title_pref_qs_tile_target_smartpool` — эти два ключа были только в
  английском файле, а показываются в том же QS-блоке.
- Проверка: каждый из 17 ключей встречается ровно по 1 разу в каждом из двух `strings.xml` и ровно по
  1 использованию (`R.string.<key>` в `ui/settings/*.kt` либо `@string/<key>` в `arrays.xml`); оба
  `strings.xml` и `arrays.xml` разбираются как XML.

## 2. Тесты (+20 кейсов, JUnit 5, без Android-зависимостей)

### 2.1 `app/src/test/java/com/v2ray/ang/ui/settings/QuickTileSettingsPlanTest.kt` — новый, 15 кейсов

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `everyModeShowsOnlyTheFieldsItUses` | режимы 0/1/2: у 0 и 2 не видно ничего, у 1 — только выбор Smart Pool |
| 2 | `regexModeShowsThePatternTheBlocklistAndThePoolSettings` | режим 3: regex + блок-лист + интервал/допуск, без Gist и авто-обновления |
| 3 | `gistModeAddsTheGistSourceAndTheAutoUpdate` | режим 4: Gist + блок-лист + интервал/допуск + авто-обновление, без regex |
| 4 | `unknownModeAndBlankModeShowNoFieldAndAreTrimmed` | `"7"` и `"  "` → ничего; `" 3 "` → как режим 3 |
| 5 | `applyPlanBuildsTheGlobalPoolForTheRegexMode` | новый пул: пустой guid, `SMART_POOL`, `Global QS Target`, regex с trim, `5m`/`25.5`, интервал авто-обновления 60 |
| 6 | `applyPlanBuildsThePoolForTheGistModeToo` | режим 4: пустой интервал и нечисловой допуск → дефолты `3m`/`50.0` |
| 7 | `applyPlanLeavesThePoolAloneForModesThatDoNotOwnIt` | режимы 0/1/2 и неизвестный → `pool = null` |
| 8 | `applyPlanLeavesThePoolAloneWithoutARegex` | пустой и пробельный regex при существующем пуле → `pool = null` |
| 9 | `applyPlanRewritesTheStoredPoolKeepingItsGuid` | существующий пул: guid сохраняется, новый интервал пишется |
| 10 | `applyPlanKeepsTheStoredPoolWhenItAlreadyMatches` | совпадающий пул → `pool = null` (лишней записи нет) |
| 11 | `applyPlanRejectsAnAutoUpdateIntervalTheSchedulerCannotUse` | `""`, `"  "`, `"abc"`, `"0"`, `"-5"`, `"5"`, `"14"` при `autoUpdate=true` → `valid=false`, интервал 1440, пула нет |
| 12 | `applyPlanAcceptsTheMinimumIntervalAndABiggerOne` | `"15"` и `" 60 "` → `valid=true`, 15 и 60 |
| 13 | `applyPlanFallsBackToTheDailyIntervalWhenAutoUpdateIsOff` | при `autoUpdate=false` мусор/`"5"` не блокируют, интервал 1440; `"60"` сохраняется |
| 14 | `storedValueIsKeptOnlyForTheRegexModes` | 3/4 → trim-значение, 0/1/2 → `""` |
| 15 | `defaultFieldsDescribeAnUnconfiguredTile` | дефолты `Fields()` и отсутствие пула |

### 2.2 `app/src/test/java/com/v2ray/ang/ui/settings/SettingsViewModelTest.kt` — 1 → 5 кейсов (+78)

Существующий кейс `vpnSettingsVisibilityFollowsActivityAvailability` не тронут. Добавлены четыре
(на `SettingsViewModel(mock<Application>())`, где `MmkvManager.isInitialized == false`):

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `quickTileAutoUpdateIntervalTextStartsFromTheStoredIntervalAndTracksEdits` | начальное состояние `"1440"` (дефолт при неинициализированном хранилище), затем `"30"` и `""` |
| 2 | `planQuickTileSettingsPlansTheGlobalPoolWithoutAnInitializedStorage` | режим 3 + `" RU | DE "` → пул `SMART_POOL`/`Global QS Target`/regex `RU | DE` (вызов `QuickTileResolver.planGlobalPool` через VM) |
| 3 | `planQuickTileSettingsLeavesThePoolAloneForTheOtherModes` | режимы 0/1/2 и пробельный regex в 4 → `pool = null` |
| 4 | `applyQuickTileSettingsRejectsAnUnschedulableAutoUpdateInterval` | `autoUpdate=true`, интервал `"5"` → `INVALID_AUTO_UPDATE_INTERVAL`, состояние в `quickTileApplyResult`, `consumeQuickTileApplyResult()` его сбрасывает; запись в MMKV/WorkManager в этой ветке не выполняется |

`SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits()` не трогал.

## 3. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0, JDK 17.
Параллельных сборок не запускал; зомби-задачу `bg_44` и чужие процессы не трогал; серверов и
watcher'ов не поднимал. Ошибок `No buffer space available`/`bind` в этом заходе не было.

### 3.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

```
> Task :app:compileFdroidDebugKotlin
BUILD SUCCESSFUL in 15s
19 actionable tasks: 9 executed, 10 up-to-date
```

Предупреждений в моих файлах нет: в выводе `w:` только уже существовавшие (`SmartRadarDialog`,
`MainViewModel`, `ServerCustomConfigActivity`, `SubMimicrySection` — прочие файлы). `warn: removing
resource ... without required default value` от `parseFdroidDebugLocalResources` относится к восьми
прежним строкам, которые есть только в `values-ru` (P4 это уже фиксировал), моих ключей среди них нет —
все 17 ключей есть в обоих файлах.

### 3.2. Точечный прогон тестов

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.settings.*" `
  --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.service.*" --rerun-tasks --console=plain
```

Фоновая задача `bg_79`, `exit 0`, хвост вывода:

```
QuickTileSettingsPlanTest > applyPlanRejectsAnAutoUpdateIntervalTheSchedulerCannotUse() PASSED
SettingsViewModelTest > planQuickTileSettingsLeavesThePoolAloneForTheOtherModes() PASSED
SettingsViewModelTest > planQuickTileSettingsPlansTheGlobalPoolWithoutAnInitializedStorage() PASSED
SettingsViewModelTest > vpnSettingsVisibilityFollowsActivityAvailability() PASSED
SettingsViewModelTest > quickTileAutoUpdateIntervalTextStartsFromTheStoredIntervalAndTracksEdits() PASSED
SettingsViewModelTest > applyQuickTileSettingsRejectsAnUnschedulableAutoUpdateInterval() PASSED
BUILD SUCCESSFUL in 51s
28 actionable tasks: 28 executed
```

В консоли виден стектрейс `IllegalStateException: Expected BEGIN_ARRAY but was BEGIN_OBJECT` — это
ожидаемый `LogUtil.e` из прежних кейсов P3/P4 на битый JSON, оба набора зелёные.

### 3.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`, mtime всех XML —
`12/26/2026 04:36:37` (новый прогон, `--rerun-tasks`).

| Показатель | Только `smartpool.*` + `service.*` | С добавленным `ui.settings.*` | Δ к базе P5 |
|---|---|---|---|
| файлов-наборов | **40** | **42** | +2 (оба из `ui.settings`) |
| `tests` | **163** | **183** | +20 |
| `failures` | **0** | **0** | 0 |
| `errors` | **0** | **0** | 0 |
| `skipped` | **1** | **1** | 0 |

База до меня (отчёт 10/11) — 40 наборов / `tests=163` / 0 / 0 / 1 по фильтрам `smartpool.*` + `service.*`;
мой прогон по тем же двум фильтрам даёт ровно те же 40 / 163 / 0 / 0 / 1 (регресса нет). Фильтр
`ui.settings.*` добавляет два набора: `QuickTileSettingsPlanTest` **15** и `SettingsViewModelTest` **5**
(было 1), то есть 163 + 15 + 5 = **183**, 40 + 2 = **42**.

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `ui.settings.QuickTileSettingsPlanTest` (новый) | **15** | 0 | 0 | 0 |
| `ui.settings.SettingsViewModelTest` (было 1) | **5** | 0 | 0 | 0 |
| `service.QuickTileResolverTest` | 14 | 0 | 0 | 0 |
| `service.QuickTileAutoUpdatePolicyTest` | 7 | 0 | 0 | 0 |
| `smartpool.gist.GistAutoRuleProviderTest` | 17 | 0 | 0 | 0 |
| `smartpool.SubscriptionMimicryTest` | 10 | 0 | 0 | 0 |
| `smartpool.AutoGroupMatcherTest` | 8 | 0 | 0 | 0 |
| `service.DialerWebviewServiceTest` | 11 | 0 | 0 | 0 |
| `service.RealPingExecutionLimiterTest` / `VpnBuilderHelperTest` | 2 / 1 | 0 | 0 | 0 |
| `smartpool.SmartSubOnlineIntegrationTest` | 1 | 0 | 0 | **1** |
| остальные наборы `smartpool.*` | 92 | 0 | 0 | 0 |
| **Итого** | **183** | **0** | **0** | **1** |

Единственный `skipped` — прежний `SmartSubOnlineIntegrationTest` (живой сетевой тест). `@Test` в моих
файлах: `QuickTileSettingsPlanTest` — 15, `SettingsViewModelTest` — 5 (совпадает с XML).

### 3.4. Проверка запретов заказчика

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|Binding|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG'`
по `QuickTileSettingsPlan.kt`, `SettingsViewModel.kt`, `SettingsUiGroups.kt`, `SettingsActivity.kt`,
`QuickTileSettingsPlanTest.kt`, `SettingsViewModelTest.kt` → **0 строк**. `^import android\.` по
`QuickTileSettingsPlan.kt` → **0**. `Test-Path V2rayNG\app\src\main\res\layout` → `False`; новых
XML-файлов не создавалось, XML-экраны master не переносились. `AppConfig.kt` не менялся.

Изменённые/новые файлы P6 (`git diff --numstat` и размеры):
`M ui/settings/SettingsActivity.kt` (+27/−1), `M ui/settings/SettingsUiGroups.kt` (+123/−3),
`M ui/settings/SettingsViewModel.kt` (+91/−0), `M res/values/strings.xml` (+26/−0),
`M res/values-ru/strings.xml` (+28/−0), `M res/values/arrays.xml` (+7/−3),
`M test/.../ui/settings/SettingsViewModelTest.kt` (+78/−0);
`?? ui/settings/QuickTileSettingsPlan.kt` (5069 Б), `?? test/.../ui/settings/QuickTileSettingsPlanTest.kt`
(11069 Б), плюс этот отчёт.

## 4. Отклонения от master и от плана (и почему)

**4.1. Подписи режимов стали локализуемыми через `@string`.** В `arrays.xml` пять подписей были
английскими литералами (в том числе две добавленные в P5), поэтому в русской локали список режимов
оставался английским. Заменил литералы на `@string/qs_tile_mode_*` (текст EN не изменён), добавил
переводы в `values-ru`. Так одновременно появились и используются ключи `qs_tile_mode_regex` /
`qs_tile_mode_gist`, которых требовали §4 приёмки P5 и план P6. `qs_tile_mode_values` (0…4) не тронут.

**4.2. `qs_tile_val_hint` и `qs_tile_config_desc` из плана не заводил.** `SettingsEditItem` не имеет
параметра hint, а у `SettingsListItem`/группы нет строки-описания — эти ключи остались бы
неиспользуемыми, а задание требует «каждый ключ должен использоваться». Вместо них добавлены
реальные подписи полей (`title_pref_qs_tile_*`) и `summary_pref_qs_tile_auto_update`.

**4.3. Нет выбора правила из Gist, кнопки Fetch и превью совпавших прокси.** В master экран тянул
`GistRuleProvider.fetchAndParseRules` / `fetchBlocklistContent` по кнопке и показывал `AutoOutboundBuilder
.getFilteredRoutingProxies` (счётчик + список). В P6 этого нет: экран настроек не ходит в сеть (правило
`ui/AGENTS.md`: сеть — с `Dispatchers.IO` из VM, а сама загрузка уже реализована в P5 —
`GistAutoRuleProvider.syncQuickTileGists`). Пользователь вводит имя правила
(`PREF_QS_TILE_RULE_REMARKS`) и Gist URL, regex материализует ближайшая Gist-синхронизация: кнопка
«Применить» вызывает `SubscriptionUpdater.syncQsTile(context)`, задача ставится с `initialDelay = 0`,
если она ещё не отрабатывала (`QuickTileAutoUpdatePolicy`). Пока `PREF_QS_TILE_VAL` пуст, режим 4 честно
уходит на фолбэк «лучший пинг» (отклонение 4.7 отчёта 10). Кэш блок-листа (`PREF_QS_TILE_BLOCKLIST_JSON`)
по-прежнему без рантайм-потребителя — хвост P3 R5, не P6.

**4.4. Интервал авто-обновления — состояние VM и запись `Long` только по «Применить».**
`SubscriptionUpdater.syncQsTile` читает `PREF_QS_TILE_AUTO_UPDATE_INTERVAL` через `decodeSettingsLong`,
поэтому `rememberMmkvString` для этого ключа записал бы строку и молча сломал интервал (MMKV вернул бы
дефолт 1440). Сделано: `SettingsViewModel.quickTileAutoUpdateIntervalText` (`StateFlow<String>`,
инициализируется из `decodeSettingsLong`), правка — `onQuickTileAutoUpdateIntervalChanged`, а валидация и
запись `Long` — в `applyQuickTileSettings` через `QuickTileSettingsPlan.plan`.

**4.5. «Сохранить» — кнопка внутри QS-блока, а не пункт меню.** В master сохранение было пунктом
тулбара (`save_config`) с `finish()`. В Compose-настройках поля и так пишутся на каждое изменение
(`rememberMmkvString/Bool`), поэтому кнопка «Применить настройки плитки» делает только производную
работу: `QuickTileSettingsPlan.plan` → `QuickTileResolver.planGlobalPool` → запись профиля
`Global QS Target` → `SubscriptionUpdater.syncQsTile(context)`, плюс тост. Экран при этом не
закрывается (master закрывал свой отдельный экран; здесь плитка — часть общих настроек).

**4.6. `rememberMmkvString/Bool` в composable — по прямому требованию задания.** `ui/AGENTS.md`
запрещает composable обращаться к `MmkvManager`; задание P6 требует «подход `rememberMmkvString`/
`rememberMmkvBool`, принятый в этом проекте». Взял существующий подход (как в самом
`SettingsUiGroups.kt` и `GistSettingsGroup.kt`), не переписывая чужие группы. Всё, что относится к
бизнес-логике (план пула, запись настроек, `syncQsTile`, состояние интервала и результата применения),
живёт в `SettingsViewModel`/`QuickTileSettingsPlan`; composable только рисует и зовёт колбэки.
Побочный эффект существующего механизма: правка любого QS-ключа идёт через
`SettingsChangeManager.notifySettingChanged` и поднимает флаг restart-service — так же, как для всех
прочих настроек, новых ключей в `uiOnlyKeys` не добавлял.

**4.7. Пул пишет VM своим снапшотом, а не перечитыванием настроек.** `QSTileService.applyGlobalPool` и
`GistAutoRuleProvider.refreshQuickTileGlobalPool` читают `PREF_QS_TILE_*` из MMKV заново; VM уже держит
поля формы, поэтому передаёт их в `QuickTileResolver.Snapshot` сам, а профили берёт из
`MmkvManager.decodeAllServerList()`. Планировщик один и тот же (`QuickTileResolver.planGlobalPool`),
второго маппинга полей пула нет.

**4.8. Видимость выбора Smart Pool теперь из чистой функции.** Литерал `qsTileMode == "1"` заменён на
`QuickTileSettingsPlan.visibility(qsTileMode).smartPoolTarget` — одна таблица видимости на все режимы,
и она покрыта тестом.

**4.9. Невалидный интервал: VM ничего не пишет.** Как в master (`toast_invalid_update_interval` +
`return`). При этом само поле интервала живёт в состоянии VM, а не в MMKV, поэтому «мусор» в него
попасть не может; уже сохранённые значения не затираются. Тексты тостов — существующие ключи
`toast_success` и `toast_invalid_update_interval`, новые не заводил.

**4.10. `keyboardNumber` не передаю.** У `SettingsEditItem` этот флаг сейчас ни на что не влияет
(`InputField` не имеет `KeyboardOptions`), поэтому числовые поля (допуск, интервал авто-обновления)
оформлены как обычные `SettingsEditItem`.

## 5. НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (наборы вне `ui.settings.*`, `smartpool.*`,
   `service.*`: `util.*`, `dto.*`, `core.*`, `handler.*`) не запускался — гонялся только фильтр по
   заданию; 42 набора / 183 теста — это ровно результат фильтра.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** не запускались (шаг P10). Подтверждены
   только компиляция Kotlin и unit-тесты. Линт на `@string`-ссылки в `arrays.xml`, на новые ключи
   (`UnusedResources`/`ExtraTranslation` отключены, но отчёт не читали) и на Compose-семантику не
   смотрели.
3. **Устройство/эмулятор — не проверялось ничего из `ui/AGENTS.md` §Validation mapping**:
   - Compose-часть: отображение полей по режимам 0…4, ввод regex/Gist URL/имени правила/блок-листа/
     интервала/допуска, переключатель авто-обновления, кнопка «Применить», тосты успеха и ошибки;
   - персистентность: «изменить поле → закрыть и заново открыть экран настроек → значение на месте»,
     переживание перезапуска Activity и приложения, восстановление состояния по доменному ключу (не по
     позиции) — всё это проверено только чтением кода;
   - доступность: семантика, порядок фокуса, TalkBack (озвучка подписей `SettingsEditItem`/
     `SettingsSwitchItem`, кнопки), активация с D-pad/Enter/Space;
   - формы и IME: открыть клавиатуру, пройти от первого поля до кнопки «Применить», не потеряв ввод
     (экран — существующий `Column` + `verticalScroll`, `imePadding()` в нём не применялся и до P6);
   - темы: светлая/тёмная, динамический цвет;
   - русская локаль: подписи режимов из `arrays.xml` и новые ключи в реальном рендере.
   Ни эмулятор, ни телефон в рамках P6 не поднимались.
4. **Успешная ветка `SettingsViewModel.applyQuickTileSettings` на JVM не исполнялась**: она пишет в
   MMKV (`encodeSettings`/`encodeServerConfig` без гварда `isInitialized`) и зовёт
   `SubscriptionUpdater.syncQsTile` (WorkManager), то есть в unit-тесте упала бы по инфраструктуре, а не
   по логике. Тестом закрыта ветка `INVALID_AUTO_UPDATE_INTERVAL` и чистая часть (`plan`); сама запись
   настроек, запись профиля пула, вызов `syncQsTile` и тост проверены только чтением кода.
5. **Живой MMKV-раундтрип QS-ключей и реальное создание профиля `Global QS Target`** из экрана не
   проверялись (в JVM `MmkvManager.isInitialized == false`): проверены чистая функция `plan` и
   `planQuickTileSettings` на пустом списке профилей.
6. **Связка «Применить → WorkManager → Gist-синхронизация → regex в `PREF_QS_TILE_VAL`»** не
   проверялась: сеть в P6 не используется, живой Gist не запрашивался (это же остаётся
   `НЕ ПРОВЕРЕНО` из P5 §5.4).
7. **Регресс вне фильтра** (`handler.*`, `core.*`, `util.*`, `dto.*`) не гонялся; правки затрагивают
   `SettingsViewModel`/`SettingsActivity`/`SettingsUiGroups` и `arrays.xml` — других потребителей
   `qs_tile_mode_entries`, кроме `SettingsUiGroups`, грепом не нашёл, но отдельным тестом это не
   закреплено.
8. **`docs/HANDOFF.md`** не обновлялся (это шаг P10); коммитов не делалось.

## 6. Гигиена этапа

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-12.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; диагностических меток `DIAG12-*` не создавалось (греп `DIAG` по моим файлам → 0);
правок через PowerShell-пайплайны не было (только `edit`/`write`/`apply_patch`); ничего не
коммитилось; фоновых серверов и watcher'ов не оставлял.
