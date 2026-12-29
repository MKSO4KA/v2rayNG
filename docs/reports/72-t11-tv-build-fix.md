# Отчёт 72 — T11, этап 2-б: отдельный TV-билд, кнопка «Свернуть», селектор всех пулов, переключатель гистов в Nearby, обвязка на `.tv`

Репозиторий: `E:\v2rayNG` (git-корень), Android-проект — подпапка `E:\v2rayNG\V2rayNG`.
Ветка `clean-core`, HEAD `66a09f28` (этап 2а, отчёт 71). Коммитов/пушей **нет**, устройство `ca8fcf7`
не трогалось (`adb`/`logcat`/`curl` не запускались). `docs/sub.md` не читался.
Trace: `tmp-agents/trace-72.md`.
В дереве на момент отчёта: 16 изменённых файлов + 2 новых (`ui/main/NearbyGistFilter.kt`,
`test/.../ui/main/NearbyGistFilterTest.kt`), `git diff --stat` — 615 вставок / 29 удалений.

Основание — ответы владельца (дословно, ТЗ на T11-б): отдельный ТВ-билд, на нём главный экран — новый
(«просто включение впн и выбор смартпула»), `Q-3` да (dpad-клавиши в обвязке), доп. клавиш и клавиши Home
нет → «должна быть кнопка где-то типа свернуть приложение на том же главном экране», «Для меня главное,
чтобы я мог переключать смартпулы из гиста или созданные в общем», «nearby … должен ещё мочь передать
отдельным переключателем конфиги такие как гисты», «Nearby … отсканив, получить список переданный с другого
устройства».

## §1 Что изменено

### 1.1 Отдельный TV-билд (product flavor `tv`)

| Файл | Суть |
|---|---|
| `V2rayNG/app/build.gradle.kts` | Единственная правка gradle: в `productFlavors` (dimension `distribution`) добавлен третий флейвор `tv` с `applicationIdSuffix = ".tv"`, `buildConfigField("String", "DISTRIBUTION", "\"TV\"")`, `buildConfigField("boolean", "TV_BUILD", "true")`; флейворам `fdroid` и `playstore` добавлено `buildConfigField("boolean", "TV_BUILD", "false")`. Больше в gradle ничего не менялось; `libs.versions.toml` и `AndroidManifest.xml` не тронуты. Пакет TV-билда — **`com.v2ray.ang.tv`**. |
| `ui/main/HomeGate.kt` | `shouldShowHome(homeScreenEnabled, hasOverlay, isRunning, tvBuild: Boolean = false)` → `(tvBuild \|\| homeScreenEnabled) && !hasOverlay`. В TV-билде новый экран — главный всегда (флаг MMKV игнорируется), в обычном — как в отчёте 71 (флаг по умолчанию выключен + переключатель в настройках). |
| `ui/main/MainActivity.kt` | В `ScreenContent` вызов gates передаёт `tvBuild = BuildConfig.TV_BUILD` (импорт `com.v2ray.ang.BuildConfig`). |

### 1.2 Главный экран TV и кнопка «Свернуть приложение»

| Файл | Суть |
|---|---|
| `ui/main/HomeGate.kt` | Селектор: источник — **все** профили `MmkvManager.decodeAllServerList()` (список по умолчанию + все группы + все подписки; так покрываются и пулы Gist-группы `SMART_POOL_GROUP_ID`, и созданные вручную в «общем» списке), затем `decodeServerConfig(guid)`. Дедуп по `guid` — `smartPoolOptions(profiles)` пропускает `EConfigType.SMART_POOL` и берёт каждый `guid` один раз (порядок сохранён). Новая чистая `smartPoolLabel(remarks, guid)`: пустые `remarks` → `SmartPool <первые 4 символа guid>`. |
| `ui/main/HomeScreen.kt` | Новая явная кнопка `OutlinedButton` с текстом `R.string.home_minimize` («Свернуть приложение»), `dpadFocusRing()` → колбэк `onMinimize` (в `MainActivity` = `moveTaskToBack(true)`; сам `Activity` в композабл не тянется). У выбранного пула — галочка `✓ ` перед названием (`HomePoolRow`) вдобавок к фону `secondaryContainer`, так что выбор виден и в `ui_dump`. Кнопка «Открыть приложение» (`home_open_app`) осталась — владельцу нужен доступ к настройкам/подпискам. |
| `ui/main/MainActivity.kt` | Профили для селектора больше не читаются в `remember { }`: `private var smartPoolProfiles by mutableStateOf<List<StoredProfile>>(emptyList())`, перечитываются в `onResume` на `Dispatchers.IO` (`lifecycleScope.launch(Dispatchers.IO)`, результат на Main) — список обновляется при возврате с любого экрана (в т.ч. `ServerSmartPoolActivity`, `SubSettingActivity`, `SettingsActivity`) и MMKV не читается в теле композиции. `onMinimize = { moveTaskToBack(true) }`. |
| `ui/main/MainScreen.kt` | `SideEffect`: `dpadBack.isHomeScreen = false` (обычный главный экран сохраняет двухступенчатую политику отчёта 71). |

### 1.3 Back на `HomeScreen` = «свернуть» с первого нажатия

| Файл | Суть |
|---|---|
| `ui/compose/DpadBackPolicy.kt` | В `BackContext` добавлено поле `isHomeScreen: Boolean = false`; `resolveBack` при `isHomeScreen` (и при отсутствии оверлея/дровера) возвращает `MoveTaskToBack` **сразу**, независимо от `isFocusOnToggle` — у пульта нет Home, Back остаётся единственным выходом. В `DpadBackController` — `var isHomeScreen by mutableStateOf(false)`, прокинуто в `context()`. Обычный `MainScreen` не изменился: оверлей → дровер → фокус на треугольник → `moveTaskToBack`. |
| `ui/main/HomeScreen.kt` | `SideEffect`: `dpadBack.isHomeScreen = true`, `hasOverlay = false`, `isDrawerOpen = false`. |

Клавиши в обвязке: `DENY_KEYS` не тронут (home/recents/power/… по-прежнему запрещены), `dpad_up/down/left/
right/center` разрешены, `BUTTON_A/B` не добавлялись.

### 1.4 Nearby: приём сканом, фокус с пульта, переключатель «Передавать конфиги Gist»

| Файл | Суть |
|---|---|
| `ui/main/NearbyGistFilter.kt` (новый) | Чистый фильтр гистовых настроек пакета. `GIST_SETTING_KEYS` = `AppConfig.PREF_GIST_RULES_URL` (`pref_gist_rules_url`), `PREF_GIST_POOL_URL` (`pref_gist_pool_url`), `PREF_GIST_BLACKLIST_URL` (`pref_gist_blacklist_url`), `PREF_QS_TILE_GIST_URL` (`pref_qs_tile_gist_url`), `PREF_GIST_AUTO_SYNC_ENABLED` (`pref_gist_auto_sync_enabled`). Чистые функции: `isGistKey(key)`, `filterSettings(settings, includeGist)` (выкл → gist-ключи выброшены, вкл → карта без изменений), `outgoingSettings(localSettings, includeGist)` (выкл → `emptyMap()` — ровно как отсылал `master`; вкл → только непустые gist-ключи), `loadLocalGistSettings()` (чтение этих ключей из MMKV, storage-сторона). |
| `ui/main/NearbySharingState.kt` | В `NearbySharingState` добавлено `shareGistConfigs: Boolean = false` — состояние переключателя, переживает рекомпозицию. **Дефолт — выключен**: пакет по умолчанию ровно такой, как в `master` (`NearbyPackageImporter.collect()` отдаёт `settings = emptyMap()`, «списка безопасных ключей нет»), включение — осознанное действие владельца. |
| `ui/main/NearbySharingViewModel.kt` | `fun setShareGistConfigs(enabled: Boolean)` → `_state.update { copy(shareGistConfigs = enabled) }`. В `prepareOutgoing()` значение переключателя запоминается **до** сброса состояния (`_state.value = NearbySharingState(..., shareGistConfigs = includeGist)`), затем `NearbyPackageImporter.collect()?.copy(settings = NearbyGistFilter.outgoingSettings(NearbyGistFilter.loadLocalGistSettings(), includeGist))` → `NearbyPackageCodec.encode(...)`. Больше ничего в упаковке не менялось (профили/подписки/пресеты — как были). |
| `ui/main/NearbySharingScreen.kt` | Новый `NearbyGistToggle` — строка «Передавать конфиги Gist» + подпись + `Switch` (Compose `Switch`, `Modifier.dpadFocusRing()`, `enabled = idle`) → `viewModel.setShareGistConfigs(it)`. Кнопки «Отправить» (`nearby_send`) и «Получить (сканировать QR)» (`nearby_receive`), «Импортировать» и «Отмена» получили `dpadFocusRing()`; у «Отправить» — `FocusRequester` + `LaunchedEffect(Unit)` → стартовый фокус, чтобы пульт сразу попадал на кнопки. Тач/мышь не менялись. |
| `res/values/strings.xml`, `res/values-ru/strings.xml` | По 3 строки: `home_minimize` («Minimize application» / «Свернуть приложение»), `nearby_share_gist` («Share Gist configs» / «Передавать конфиги Gist»), `nearby_share_gist_summary`. Остальные локали не тронуты. |

Путь приёма «Nearby → сканировать QR → получить список с другого устройства» проверен по коду и остался
целым: `nearby_receive` → `NearbySharingActivity.startReceiving()` → `launchQRCodeScanner` →
`viewModel.onReceiveTokenScanned` → `discover()` → `onPayloadReceived` (`NearbyPackageCodec.decode` →
`NearbyImportPreview.of(NearbyPackageImportPlan.plan(...))`) → `confirmImport()` →
`NearbyPackageImporter.import`. `reassignedProfiles` и пулы не теряются: `NearbyPackageImportPlan.planProfiles`
переназначает подписку неизвестного профиля и считает `reassignedProfiles`, превью
(`NearbyImportPreview.reassignedProfiles`) и отчёт (`NearbyPackageImporter.Result.reassignedProfiles`)
берут одно и то же значение; профили SmartPool — обычные `ProfileItem` (`configType = SMART_POOL`), идут в
`profiles` пакета и импортируются наравне с остальными. Реальных дефектов в этом пути не найдено — код
Nearby (кроме фильтра гистов и фокуса) не менялся.

### 1.5 Обвязка `scripts/ui`: выбор целевого пакета (fdroid / tv)

| Файл | Суть |
|---|---|
| `scripts/ui/app_ui.py` | Вместо жёсткого `TARGET` — `DEFAULT_TARGET = "com.v2ray.ang.fdroid"`, `TV_TARGET = "com.v2ray.ang.tv"`, `ALLOWED_TARGETS` (allowlist из двух), `FORBIDDEN_PACKAGES = ("com.v2ray.ang",)` (release — запрещён навсегда). Выбор: **переменная окружения `APP_UI_TARGET`** (`APP_UI_TARGET=com.v2ray.ang.tv`) и/или **CLI-флаг `--target`**; по умолчанию — fdroid. `resolve_target(value)` → `(target, error)`: release → `dangerous_package: …`, неизвестный пакет → `bad_args: …`; `set_target(value)` — единственный способ сменить `TARGET`, при ошибке ничего не применяет. `guard()` дополнительно отказывает, если `TARGET` вдруг запрещён или остался `TARGET_BOOT_ERROR` (некорректный `APP_UI_TARGET` при импорте). Все места, знающие пакет, идут через `TARGET`: `guard` (foreground/focus/focused-app), `status()` (`pidof`, `is_target`, новое поле `"target"`), `focus_app` (`am start -n <target>/com.v2ray.ang.ui.main.MainActivity`), `tap`/`swipe`/`input_text`/`key` (повторный guard перед вводом), `ui_dump` (предупреждение «foreground is not <target>»). Журнал `tmp-agents/ui-harness.log`: в JSONL-строку добавлено поле `"target"`. `ok:false`-семантика, guard и коды выхода не ослаблены. CLI при отклонённом `--target` печатает JSON `ok:false` и выходит с кодом 3, не отправив ни одного adb-вызова. |
| `scripts/ui/app_ui_mcp.py` | Описание сервера и `GUARD_NOTE`/`TARGET_NOTE` описывают выбор target (`APP_UI_TARGET` или аргумент `target`). Новый `apply_target(arguments)`: необязательный `target` в аргументах любого инструмента переключает пакет на время вызова; при отказе (`com.v2ray.ang`/неизвестный) возвращается JSON `ok:false`, обработчик не вызывается. Существующие вызовы без `target` работают как раньше; схемы инструментов не менялись. В лог старта добавлен `target=…`. |
| `scripts/ui/test_app_ui.py` | Новый класс `TargetSelectionTest` — **10 кейсов**: дефолт fdroid (`DEFAULT_TARGET`, `TARGET`, `status()["target"]`, `resolve_target(None)`); `APP_UI_TARGET=com.v2ray.ang.tv` → `resolve_target`/`set_target`; target tv принимает foreground `com.v2ray.ang.tv` (`is_target`, `safe_to_tap`) и **отвергает** `com.v2ray.ang.fdroid` (`foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv`, ввода нет); release `com.v2ray.ang` отвергается при любом target (`dangerous_package` в `resolve_target`, отказ `set_target` не меняет `TARGET`, guard отказывает на foreground release при target tv); неизвестный пакет → `bad_args`; `am start` идёт с компонентом `com.v2ray.ang.tv/com.v2ray.ang.ui.main.MainActivity`; строка журнала содержит `"target": "com.v2ray.ang.tv"` и foreground .tv; отказ тоже пишется с `target` и `result=refused`; CLI `--target com.v2ray.ang status` → код 3, JSON `dangerous_package`, ни одного adb-вызова; CLI `--target com.v2ray.ang.tv status` → код 0 и `target` в ответе. |

## §2 Наблюдаемость

- **Личных логов не добавлено:** ни `LogUtil`, ни `Logger`, ни `println`; `DIAG` не вводился. Kotlin-логи
  Nearby прежние (`NearbyPackageImporter` пишет `Nearby import: +N/-M profiles, …` с прежним форматом).
- **UI (видно в `ui_dump`/скриншоте):**
  - `HomeScreen` (в TV-билде — всегда): большой треугольник, строка статуса (`formatStatus`), список пулов
    (у выбранного — текст `✓ <название>` и фон `secondaryContainer`), кнопки «Открыть приложение» и
    **«Свернуть приложение»** (`home_minimize`), плейсхолдер «Профилей SmartPool пока нет» при пустом
    списке. Фокус-рамка `2.dp` цвета `secondary` на фокусируемых элементах, круговая — на треугольнике.
  - `NearbySharingScreen`: строка **«Передавать конфиги Gist»** с `Switch` (состояние видно `ui_dump` как
    `checked`/`clickable`), кнопки «Отправить»/«Получить (сканировать QR)»/«Импортировать»/«Отмена» с
    рамкой фокуса; стартовый фокус — на «Отправить».
- **Поведение Back:** на `HomeScreen` первое же BACK (или `KEYCODE_BUTTON_B`) → `moveTaskToBack(true)` →
  приложение уходит в фон (`app_status`: foreground меняется); на обычном `MainScreen` — как в отчёте 71
  (оверлей → дровер → фокус на треугольник → сворачивание).
- **Журнал обвязки** `tmp-agents/ui-harness.log`: каждая строка теперь несёт `"target"` — по нему видно,
  под какую сборку шёл вызов (`com.v2ray.ang.fdroid` или `com.v2ray.ang.tv`), вместе с `foreground_before/
  after`, `result` (`ok|refused|error`), `error`. При `APP_UI_TARGET=com.v2ray.ang.tv` `app_status` отдаёт
  `"target": "com.v2ray.ang.tv"` и `is_target/safe_to_tap` уже относительно `.tv`.
- **Сборка:** `BuildConfig.TV_BUILD`/`BuildConfig.DISTRIBUTION`/`BuildConfig.APPLICATION_ID` в TV-варианте —
  `true` / `"TV"` / `"com.v2ray.ang.tv"` (сгенерированный `app/build/generated/source/buildConfig/tv/debug/
  com/v2ray/ang/BuildConfig.java`); `output-metadata.json` TV-варианта — `"applicationId": "com.v2ray.ang.tv"`.

## §3 Тесты, линт, сборка

### 3.1 JVM-юнит-тесты fdroid (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`)

Каталог результатов удалён перед прогоном, полный прогон последним. Числа — только из
`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:

| Показатель | Baseline до T11-б | После T11-б |
|---|---|---|
| suites (файлов XML) | 122 | **123** |
| tests | 707 | **725** |
| failures | 0 | **0** |
| errors | 0 | **0** |
| skipped | 1 | **1** |

Изменённые/новые наборы (из тех же XML):

| Набор | Было | Стало | failures | errors | skipped |
|---|---|---|---|---|---|
| `com.v2ray.ang.ui.compose.DpadBackPolicyTest` | 8 | **12** | 0 | 0 | 0 |
| `com.v2ray.ang.ui.main.HomeGateTest` | 6 | **13** | 0 | 0 | 0 |
| `com.v2ray.ang.ui.main.NearbyGistFilterTest` (новый) | — | **7** | 0 | 0 | 0 |

`BUILD SUCCESSFUL in 6m 5s` (28 задач, все выполнены).

Новые кейсы: `HomeGateTest` — TV-билд показывает стартовый экран без флага (2 состояния службы), оверлей
оставляет обычный экран и в TV-билде, `tvBuild` по умолчанию `false`, пулы Gist-группы и «общего» списка
вместе, дедуп `guid` из двух списков, `smartPoolLabel` для пустых `remarks`, пустой список → плейсхолдер.
`DpadBackPolicyTest` — `HomeScreen` сворачивает с первого Back при фокусе **не** на треугольнике и при
фокусе на нём, оверлей закрывается раньше сворачивания, у обычного главного двухступенчатая политика
сохранена (`isHomeScreen` по умолчанию `false`). `NearbyGistFilterTest` — все пять gist-ключей опознаются,
похожий не-gist ключ и `PREF_LANGUAGE` — нет; выкл → пустая карта; вкл → только gist-ключи; пустые/пробельные
значения не отсылаются; `filterSettings` выкидывает gist-ключи при выкл и сохраняет всё при вкл; локальная
карта без гистов → пустой раздел; `loadLocalGistSettings()` без инициализированного MMKV не бросает и даёт
пустой раздел пакета.

### 3.2 TV-юнит-тесты

**`:app:testTvDebugUnitTest` не прогонялся** — по времени не успел; TV-вариант проверен сборкой
(`:app:compileTvDebugKotlin`, `:app:compileTvDebugJavaWithJavac`, `:app:assembleTvDebug` — все зелёные,
предупреждения компилятора те же, что в fdroid-варианте). Тестовый код один и тот же sourceSet, так что
ожидаемый результат — тот же, но **честно: tv UNIT не запускался**.

### 3.3 Обвязка (`scripts/ui`)

`C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` →
`Ran 103 tests in 8.726s … OK` (было 93; +10 кейсов `TargetSelectionTest`).

### 3.4 Линт

`:app:lintFdroidDebug` → `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`, хвост:
**`0 errors, 287 warnings`** (baseline — 0 errors / 287 warnings; новых ошибок и предупреждений нет).
Свежий прогон после всех правок T11-б (`:app:lintFdroidDebug`, `BUILD SUCCESSFUL in 15m 55s`, 32 задачи):
файл `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` перезаписан `2026-12-29T13:58:21Z`, хвост —
`0 errors, 287 warnings`; ни одного упоминания новых/изменённых файлов T11-б (`NearbyGistFilter`,
`HomeScreen`, `HomeGate`, `DpadBackPolicy`) в отчёте нет.

### 3.5 Сборка APK

| Вариант | Команда | Результат | Каталог | Файлы (размер, UTC-время файла) |
|---|---|---|---|---|
| fdroid debug | `:app:assembleFdroidDebug` | `BUILD SUCCESSFUL` (в составе общего прогона `:app:assembleFdroidDebug :app:assembleTvDebug` — `BUILD SUCCESSFUL in 35m 49s`, 82 задачи) | `V2rayNG\app\build\outputs\apk\fdroid\debug\` | `v2rayNG_2.3.10-fdroid_universal.apk` 75,82 МБ (13:04:25Z), `…-fdroid_arm64-v8a.apk` 32,50 МБ (13:04:22Z), `…-fdroid_armeabi-v7a.apk` 33,24 МБ (13:04:23Z), `…-fdroid_x86.apk` 34,19 МБ (13:04:29Z), `…-fdroid_x86_64.apk` 33,74 МБ (13:04:30Z) |
| tv debug | `:app:assembleTvDebug` | `BUILD SUCCESSFUL` (тот же прогон) | `V2rayNG\app\build\outputs\apk\tv\debug\` | `v2rayNG_2.3.10_arm64-v8a.apk` 31,63 МБ (13:35:59Z), `v2rayNG_2.3.10_armeabi-v7a.apk` 32,37 МБ (13:36:00Z), `v2rayNG_2.3.10_x86.apk` 33,32 МБ (13:35:55Z), `v2rayNG_2.3.10_x86_64.apk` 32,87 МБ (13:36:59Z), `v2rayNG_2.3.10_universal.apk` 74,96 МБ (13:36:05Z) |

**Имена TV-APK — без `-tv`: `v2rayNG_2.3.10_arm64-v8a.apk` и т.д.** Причина: блок `applicationVariants.all`
в `build.gradle.kts` (его по условию задачи не меняли) даёт fdroid-имена только для флейвора `fdroid`, всем
остальным (в т.ч. новому `tv`) — имя `v2rayNG_<version>_<abi>.apk`. Пакет внутри — `com.v2ray.ang.tv`
(подтверждено `output-metadata.json` TV-варианта: `"applicationId": "com.v2ray.ang.tv"` и сгенерированным
`BuildConfig.java`: `APPLICATION_ID = "com.v2ray.ang.tv"`, `TV_BUILD = true`, `DISTRIBUTION = "TV"`).
На устройстве ничего не запускалось.

## §4 Clean-core, линт, сборка — проверки

Грепы по всем 18 изменённым/новым файлам (`git status --short`, без `docs/` и без кэша `V2rayNG/.kotlin/`),
PowerShell `Select-String -Encoding UTF8`:

| Шаблон | Совпадений |
|---|---|
| `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` | **0** |
| `\.protect\(` | **0** |
| `println\(` | **0** |
| `leanback` | **0** |
| `ui/tv` (с учётом регистра) | **0** |
| `TvMain\|TvSettings\|TvControls` (с учётом регистра) | **0** |
| `DpadFocus` (с учётом регистра) | **0** (наши `dpadFocusable`/`dpadFocusRing` — строчная `d` — из `ui/compose/Dpad.kt` этапа 2а, к апстримному `ui/tv/compose/DpadFocus.kt` отношения не имеют) |

`git diff --stat` по запрещённым путям — **пусто**: `V2rayNG/gradle/libs.versions.toml`,
`V2rayNG/app/src/main/AndroidManifest.xml`, `V2rayNG/app/src/main/java/com/v2ray/ang/core`,
`V2rayNG/app/src/main/java/com/v2ray/ang/smartpool`, `V2rayNG/app/src/main/java/com/v2ray/ang/handler/
SettingsManager.kt`. `V2rayNG/app/build.gradle.kts` — только `create("tv")` с тремя полями и по одной строке
`buildConfigField("boolean", "TV_BUILD", …)` в `fdroid`/`playstore` (см. `git diff` — 8 добавленных строк,
0 удалённых). Новых зависимостей нет; Compose-UI-тестов (`androidTest`) не добавлялось — только JVM-тесты
чистых функций. UI — только Compose (`res/layout/*.xml`, `*Binding`, RecyclerView-адаптеров, `leanback` нет).
Порты 10807/10808/29998/30001+, порядок правил, `core/**`, `smartpool/**` не затронуты. Строки — только
`res/values/strings.xml` и `res/values-ru/strings.xml`.

## §5 Отклонения, решения и что НЕ сделано

1. **Имена TV-APK без `-tv`.** Ожидалось `v2rayNG_2.3.10-tv_arm64-v8a.apk`; фактически флейвор `tv` идёт
   по ветке `else` блока `applicationVariants.all` (он не менялся по условию задачи) и получает имя
   `v2rayNG_2.3.10_arm64-v8a.apk` в отдельном каталоге `outputs/apk/tv/debug/`. Каталог и `applicationId`
   различают сборки, имя файла — нет (в одном каталоге с fdroid-сборкой они не пересекаются). Если нужно
   имя с `-tv`, это отдельная правка `applicationVariants.all` (в этом доборе запрещена).
2. **Переключатель гистов по умолчанию выключен.** Владелец просил «мочь передать отдельным переключателем
   конфиги такие как гисты»; `master` отсылал пакет без настроек вообще (`NearbyPackageImporter.collect()`
   → `settings = emptyMap()`, «списка безопасных ключей нет»). Чтобы не менять поведение по умолчанию и не
   ломать совместимость с устройством на `master`, дефолт — выкл (= прежний пакет), включение — явное
   действие на экране Nearby. При включении в пакет попадают **только** пять gist-ключей
   (`pref_gist_rules_url`, `pref_gist_pool_url`, `pref_gist_blacklist_url`, `pref_qs_tile_gist_url`,
   `pref_gist_auto_sync_enabled`) с непустыми значениями; остальные настройки не отсылаются никогда.
   `NearbyPackageImporter.collect()` и формат пакета (`NearbyPackageDto`/`NearbyPackageCodec`) не менялись —
   настройки подставляются в DTO в `prepareOutgoing` через `NearbyPackageCodec.encode`.
3. **`dpadFocus*` и грепы «DpadFocus».** Условие приёмки «`DpadFocus` = 0» проверено с учётом регистра:
   наших `dpadFocusable`/`dpadFocusRing` (строчная `d`, этап 2а) это не касается, апстримных имён
   `ui/tv`, `TvMain*`, `TvSettings*`, `TvControls*`, `DpadFocus*` нет. `leanback` в изменённых файлах — 0.
4. **Личное «свернуть» в `MainActivity` — `moveTaskToBack(true)`** (в Back-политике для Back —
   `moveTaskToBack(false)`, как в отчёте 71). Кнопка вызывает колбэк `onMinimize`, `Activity` в композабл
   не передаётся.
5. **Селектор пулов показывает все `SMART_POOL` профили** (не только группу `SMART_POOL_GROUP_ID`), как
   просил владелец («переключать смартпулы из гиста или созданные в общем»). `EConfigType.SMART_POOL`
   фактически и есть признак: и Gist-пулы (`GistSyncManager`/`GistAutoRuleProvider`), и созданные вручную
   (`ServerSmartPoolActivity`) пишутся в `SMART_POOL_GROUP_ID`, но фильтр по типу профиля покрывает и
   пул из любого другого списка/подписки. Профили перечитываются в `MainActivity.onResume` на IO.
6. **`:app:testTvDebugUnitTest` не прогонялся** (только `:app:assembleTvDebug` + компиляция tv-варианта).
7. **Новых строк в других локалях нет** (кроме `values` и `values-ru`, как требует правило); линт
   `MissingTranslation/ExtraTranslation` отключён в проекте, новых предупреждений нет.
8. **Не сделано из плана отчёта 71 (T11-7) — без изменений:** стартовый фокус в `SettingsActivity`,
   `SubSettingDialogs`, `ServerEditorScaffold`/`ServerSmartPoolActivity`/`AboutActivity`, рамка у
   `IconButton` строк серверов. В этом доборе они не трогались.
9. **На устройстве ничего не проверялось** — ни TV-билд, ни fdroid-билд (этап 3).

## §6 Риски и остатки

- **Linux/CI:** новый флейвор `tv` увеличивает время сборки вариантов (`assembleTvDebug` — ~6 мин после
  прогретой fdroid-сборки); приёмка `:app:testFdroidDebugUnitTest` и `:app:lintFdroidDebug` не затронуты.
- **Порядок фокусa на `HomeScreen`:** стартовый фокус — на треугольнике (`LaunchedEffect(Unit)`), кнопки
  «Открыть приложение»/«Свернуть приложение» — ниже по порядку фокуса. Проверить на устройстве, что
  `dpad_down` с треугольника доходит до строк пулов и кнопок, а `✓` и рамка видны на ТВ-разрешении.
- **Back на `HomeScreen`:** политика теперь одноступенчатая (`isHomeScreen` → `MoveTaskToBack`). Если
  фокус стоит на кнопке «Открыть приложение» и владелец ждёт возврата к треугольнику — Back всё равно
  свернёт приложение (так требовалось). Проверить, что из обычного `MainScreen` (кнопка «Открыть
  приложение») двухступенчатый Back сохранился.
- **Переключатель гистов:** при включении в пакет попадают значения **этого** устройства; на принимающем
  устройстве `NearbyPackageImportPlan.planSettings` импортирует только отсутствующие ключи (существующие
  пропускаются). То есть «передал гист» = у второго устройства появится gist-URL, только если он ещё не
  задан. Проверить на двух устройствах; при необходимости — правка `planSettings` (в этом доборе не
  делалась).
- **`PREF_GIST_AUTO_SYNC_ENABLED` — Bool-настройка**, читается через `MmkvManager.decodeSettingsString`;
  если для Bool-ключа хранилище вернёт `null`, ключ просто не попадёт в пакет (безопасно). Проверить на
  устройстве, что включённый переключатель реально кладёт `pref_gist_rules_url`/`pref_gist_pool_url` в пакет
  (видно по `NearbyImportPreview`/`nearby_result_added` у принимающего).
- **Два пакета на одном устройстве:** `com.v2ray.ang.fdroid` и `com.v2ray.ang.tv` — разные пакеты, ставятся
  рядом; у TV-билда отдельные данные MMKV, свои подписки/пулы. Обвязка по умолчанию guard'ит fdroid;
  переключение — `APP_UI_TARGET=com.v2ray.ang.tv` или `--target com.v2ray.ang.tv`. Release `com.v2ray.ang`
  по-прежнему запрещён при любом target.
- **Пункт «Nearby» в дровере/«+» и попапы (D-1)** — без изменений с этапа 2а.
- **Линт:** 287 предупреждений — те же, что до T11; новых нет (см. §3.4).

## §7 Уточнённый чек-лист этапа 3 (устройство `ca8fcf7`)

Все действия — только через `v2rayng_ui__*` / `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py`;
правило безопасных тапов T10 действует: `ok:false` → остановиться и записать причину; сырой
`adb shell input` и `keyevent HOME|RECENTS|POWER` запрещены; `dpad_*` — только через `key`.

### 7.1 fdroid-билд (регресс отчёта 71 §7)

0. Установить свежий fdroid APK (`V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_universal.apk`),
   `app_status` → `foreground == com.v2ray.ang.fdroid`, `safe_to_tap: true`, `Awake`, `"target":
   "com.v2ray.ang.fdroid"`.
1. **Регресс T10:** `key("home")`/`key("recents")`/`key("power")` → `key_not_allowed`; `tap(500,500)` →
   `bad_args`; `key("dpad_center")` → `ok:true, keycode:23`, строка журнала с `"target":
   "com.v2ray.ang.fdroid"`.
2. Пункты 3–11 и 13–15 отчёта 71 §7 без изменений (стартовый фокус на треугольнике, `dpad` по главному,
   вкл/выкл VPN, Nearby из дровера и из «+», группы/подписка, `SubEditActivity`, двухступенчатый Back,
   негатив guard'а, журнал, уборка/стабильность).
3. **`HomeScreen` в fdroid-билде (флаг):** «Настройки → Интерфейс → Стартовый экран для пульта» → вернуться
   на главный → `ui_dump`: треугольник, список SmartPool, «Открыть приложение», **«Свернуть приложение»**;
   стартовый фокус на треугольнике; `key("dpad_down")` → строки пулов и кнопки; `key("back")` с любого
   места (не на треугольнике) → приложение **сворачивается с первого нажатия** (`app_status`: foreground
   сменился); `focus_app()` возвращает. Кнопка «Свернуть приложение» по `dpad_center` и тапом — то же
   сворачивание. Выключить флаг → стартовый экран исчез, обычный главный вернулся.
4. **Nearby-переключатель (fdroid):** открыть Nearby → `ui_dump`: строка «Передавать конфиги Gist» +
   `Switch` (по умолчанию выкл), фокус на «Отправить»; включить переключатель с пульта (`dpad` + `dpad_center`)
   или тапом → состояние `checked`; «Отправить» — пакет собирается без падения (`payloadBytes > 0`,
   `Advertising`, QR); `key("back")` → главный.

### 7.2 TV-билд (`com.v2ray.ang.tv`)

1. Установить TV-APK: `adb install -r V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk`
   (устройство arm64; при необходимости — `…_universal.apk`). Проверить, что пакет — `com.v2ray.ang.tv`
   (`adb shell pm list packages | grep v2ray`), fdroid-сборка остаётся установленной рядом.
2. Переключить обвязку на TV-пакет: **`APP_UI_TARGET=com.v2ray.ang.tv`** (переменная окружения; то же —
   флагом `--target com.v2ray.ang.tv` в CLI или аргументом `target: "com.v2ray.ang.tv"` в MCP). Для
   `v2rayng_ui__*` в этом чате переменная задаётся в конфиге MCP; проверить `app_status` → `"target":
   "com.v2ray.ang.tv"`. Fdroid-приложение при этом должно **отвергаться** guard'ом
   (`foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv`), release `com.v2ray.ang` — при любом target.
3. `focus_app` → `app_status`: foreground `com.v2ray.ang.tv`, `MainActivity`.
4. **TV-главный экран = `HomeScreen` без включения флага:** `ui_dump`/`screenshot` — треугольник, строка
   статуса, список SmartPool, «Открыть приложение», «Свернуть приложение»; стартовый фокус — на
   треугольнике (рамка). Флаг `PREF_HOME_SCREEN_ENABLED` в TV-билде не нужен.
5. **VPN с пульта:** `key("dpad_center")` на треугольнике → включение (`/status` пула HTTP 200,
   `pool.total > 0`, 10808/10807 → 204, `CoreVpnService isForeground=true`), повторный `dpad_center` →
   выключение (статус «Нет соединения», порт закрыт).
6. **Селектор всех пулов:** `dpad_down` до списка → `ui_dump`: видны пулы **из Gist** (`subscriptionId =
   SMART_POOL_GROUP_ID`) и **созданные вручную** (в «общем» списке); у текущего — `✓` и фон; выбрать
   другой `dpad_center` → `✓` переехал, сервис перезапущен с новым пулом (проверить `/status`), выбор
   сохраняется после `focus_app`/перезапуска экрана. Проверить обновление списка: создать/изменить пул в
   приложении, вернуться на `HomeScreen` — список перечитан (`onResume`).
7. **«Свернуть приложение»:** `dpad_down` до кнопки → `dpad_center` → приложение ушло в фон (`app_status`:
   foreground сменился), `focus_app()` возвращает. То же тапом.
8. **Back = свернуть:** при фокусе на строке пула или на кнопке `key("back")` → приложение **сворачивается
   с первого нажатия** (не возвращает фокус на треугольник).
9. **«Открыть приложение»** → обычный `MainScreen`: дровер, «Подписки», настройки доступны; `key("back")`
   там — двухступенчатый (фокус на треугольник → сворачивание).
10. **Nearby в TV-билде:** дровер → «Nearby Share Sync» → `ui_dump`: «Отправить», «Получить (сканировать
    QR)», переключатель «Передавать конфиги Gist». Включить переключатель → «Отправить» → QR/токен;
    на втором устройстве (fdroid- или tv-билд) «Получить (сканировать QR)» → превью с `addedSettings > 0`
    (если gist-URL на втором устройстве не задан) → «Импортировать» → отчёт. Физической камеры/пульта нет —
    если сканирование недоступно, зафиксировать честно «НЕ ПРОВЕРЕНО» и проверить хотя бы упаковку
    (QR показывается, `payloadBytes` в пределах 32 КБ).
11. **Негатив и уборка:** чужой пакет (`am start -a android.settings.SETTINGS`) → `key("dpad_center")` →
    `ok:false`, ввода нет; журнал `tmp-agents/ui-harness.log` — строки с `"target": "com.v2ray.ang.tv"` и
    без сырых координат; `FATAL EXCEPTION` в logcat — 0; `git status --short` — только ожидаемые файлы.
12. **НЕ ПРОВЕРЕНО (фиксировать честно):** физический пульт/ТВ-бокс и `LEANBACK_LAUNCHER`-лончер (в `tv`
    флейворе манифест не менялся — иконка обычная, как в `master`), системный диалог согласия VPN с пульта,
    рантайм-разрешения Nearby с пульта, приём Nearby без камеры, реальная работа gist-URL после импорта.

## §8 Состояние для следующего агента

- **Готово (в дереве, без коммита, HEAD `66a09f28`):** T11-б целиком по коду — флейвор `tv`
  (`com.v2ray.ang.tv`, `BuildConfig.TV_BUILD`), `shouldShowHome(..., tvBuild)`, селектор **всех**
  SmartPool-профилей (`decodeAllServerList()` + дедуп по `guid` + `smartPoolLabel` + `✓` выбранного,
  перечитывание в `onResume` на IO), кнопка **«Свернуть приложение»** (`home_minimize`,
  `moveTaskToBack(true)`), Back на `HomeScreen` = сворачивание с первого нажатия (`BackContext.isHomeScreen`),
  `NearbyGistFilter` + `NearbySharingState.shareGistConfigs` (дефолт выкл) + `setShareGistConfigs` +
  `prepareOutgoing` + `Switch` на `NearbySharingScreen` + стартовый фокус на «Отправить», строки en+ru,
  обвязка с выбором target (`APP_UI_TARGET` / `--target`, allowlist fdroid+tv, release запрещён, `target` в
  журнале, `am start` с пакетом).
- **Числа:** fdroid UNIT — XML **123 набора / 725 тестов / 0 failures / 0 errors / 1 skipped** (новые:
  `DpadBackPolicyTest` 8→12, `HomeGateTest` 6→13, `NearbyGistFilterTest` 7); обвязка — **103 OK** (было 93);
  линт — **0 errors / 287 warnings**; `:app:assembleFdroidDebug :app:assembleTvDebug` — `BUILD SUCCESSFUL in
  35m 49s`, APK fdroid в `outputs/apk/fdroid/debug/` (13:04Z), APK tv в `outputs/apk/tv/debug/`
  (13:36Z, имена `v2rayNG_2.3.10_<abi>.apk`). **`:app:testTvDebugUnitTest` не прогонялся.**
- **Не готово:** приёмка на устройстве `ca8fcf7` (ни fdroid, ни tv — ничего не запускалось); T11-7 остатки
  (см. §5 п.8); tv UNIT; имя TV-APK без `-tv` (см. §5 п.1).
- **Следующий номер отчёта — 73.** Следующий шаг — **этап 3: приёмка на `ca8fcf7`** по §7 (7.1 fdroid —
  регресс отчёта 71 §7 плюс `HomeScreen`/переключатель гистов; 7.2 tv-билд с `APP_UI_TARGET=com.v2ray.ang.tv`).
  **Без прогона в приложении приёмка не считается**: правило безопасных тапов T10 действует (`ok:false` →
  остановиться и записать причину; сырой `adb shell input` и `keyevent HOME|RECENTS|POWER` запрещены;
  `dpad_*` — только через `key`). Коммит/пуш — по решению оркестратора после приёмки.

