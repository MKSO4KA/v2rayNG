# Отчёт 71 — T11, этап 2: управление с пульта (D-pad), реализация

Репозиторий: `E:\v2rayNG` (git-корень), Android-проект — подпапка `E:\v2rayNG\V2rayNG`.
Ветка `clean-core`, HEAD `2faaf555` (этап 1, отчёт 70). Коммитов/пушей **нет**, устройство `ca8fcf7`
не трогалось (`adb`/`logcat`/`curl` к нему не запускались). `docs/sub.md` не читался.
Trace: `tmp-agents/trace-71.md`. Дерево на момент отчёта: 21 изменённый файл + новые
`ui/compose/Dpad.kt`, `ui/compose/DpadBackPolicy.kt`, `ui/main/HomeGate.kt`, `ui/main/HomeScreen.kt`,
3 новых тестовых файла.

## §1 Что изменено

### T11-1 (P0) — обвязка: пять клавиш пульта

| Файл | Суть |
|---|---|
| `scripts/ui/app_ui.py` | `dpad_up/dpad_down/dpad_left/dpad_right/dpad_center` (коды 19/20/21/22/23) перенесены из `DENY_KEYS` в `ALLOW_KEYS` (стало 10 разрешённых имён). `DENY_KEYS` сохраняет home/recents/app_switch/power/sleep/wakeup/menu/volume_*/media_*/camera/search/call/endcall. `_precheck`, guard (`foreground == com.v2ray.ang.fdroid`, Awake, без keyguard/шторки), `input keyevent`, журнал JSONL `tmp-agents/ui-harness.log`, `warn` при смене foreground — **без изменений**. Обновлён help подкоманды `key`. |
| `scripts/ui/app_ui_mcp.py` | Описание инструмента `key`: перечислены `dpad_up|dpad_down|dpad_left|dpad_right|dpad_center` (19–23) и оговорка «это не тап по координатам; координаты никогда не принимаются». `enum` берётся из `ALLOW_KEYS` (уже так было), `_call_key` не менялся. |
| `scripts/ui/test_app_ui.py` | Новый класс `DpadKeyTest` — **10 кейсов**: `dpad_center` ok/keycode 23 + строка журнала (`tool=key`, `args.name=dpad_center`, `foreground_before/after == com.v2ray.ang.fdroid`); все пять клавиш → 19/20/21/22/23; отказ guard'а на чужом foreground (`com.android.settings`, ввод не отправлен, запись `refused`); `dpad_*` нет в `DENY_KEYS` и есть в `ALLOW_KEYS` (10 имён), опасные клавиши по-прежнему в `DENY_KEYS`; `home`/`power`/`recents` по-прежнему `key_not_allowed`; `dpad_up` не делает `input tap`; `warn` при смене foreground; exit code 0; префикс `KEYCODE_DPAD_CENTER`; CLI `main(["key","dpad_up"])` → код 0, одна JSON-строка с `keycode=19`. |

Итог прогона: **93 теста OK** (было 83).

### T11-2 (P0) — примитивы фокуса и политика Back

**Новые файлы:**

- `V2rayNG/app/src/main/java/com/v2ray/ang/ui/compose/Dpad.kt` — чистый `dpadKeyToIntent(keyCode, isToggleSurface)`
  + `enum DpadIntent { Toggle, Up, Down, Left, Right, Ok, Back, None }`; `DpadFocusBorderWidth = 2.dp`,
  `DpadFocusShape`; `Modifier.dpadFocusRing(shape, color, width)` (рамка фокуса для уже фокусируемых
  элементов), `Modifier.dpadFocusable(enabled, shape, color, background, role, onClickLabel, onClick)` =
  `clickable(...)` + `onFocusChanged` + рамка (тач/мышь работают как раньше), `Modifier.dpadToggleKey(enabled,
  onToggle)` и `Modifier.dpadActivateKey(enabled, onActivate)` (`onPreviewKeyEvent`: OK/Enter — один вызов на
  KeyUp, событие потребляется, чтобы `clickable` не сработал второй раз), `rememberDpadFocusRequester(key,
  delayMillis)` (`LaunchedEffect` + `runCatching { requestFocus() }`), `Modifier.dpadFocusRequester`,
  `Modifier.dpadNotFocusable()` (`focusProperties { canFocus = false }`, тап сохраняется).
- `V2rayNG/app/src/main/java/com/v2ray/ang/ui/compose/DpadBackPolicy.kt` — `data class BackContext(hasOverlay,
  isDrawerOpen, isFocusOnToggle)`, `enum BackAction { CloseOverlay, CloseDrawer, FocusToggle, MoveTaskToBack }`,
  чистая `resolveBack(context)` (порядок: оверлей → дровер → фокус на треугольник → `moveTaskToBack`) и
  Compose-держатель `DpadBackController` (единая точка для BACK и `KEYCODE_BUTTON_B`).
- `V2rayNG/app/src/test/java/com/v2ray/ang/ui/compose/DpadKeyMapperTest.kt` — **8 кейсов** (стрелки,
  «сырые» коды 19–23, центр/Enter/NumpadEnter, Toggle на поверхности треугольника, стрелки на ней же,
  Back в т.ч. `KEYCODE_BUTTON_B`, чужие/пустые коды → None).
- `V2rayNG/app/src/test/java/com/v2ray/ang/ui/compose/DpadBackPolicyTest.kt` — **8 кейсов** (оверлей, оверлей
  важнее дровера/фокуса, дровер, дровер важнее фокуса, lost focus → FocusToggle, корень → MoveTaskToBack,
  дефолтный контекст, проход из трёх нажатий).

### T11-3 (P0) — «треугольник» (FAB): фокус, стартовый фокус, OK, подсветка

| Файл | Суть |
|---|---|
| `ui/main/MainBottomBar.kt` | Новые параметры `focusRequester`, `onToggleFocusChange`, `requestInitialFocus`. `toggleService` вынесен в одну лямбду (тот же `Animatable rotationAnim`, 0→720° `tween(3000)`, `ic_play_24dp`/`ic_stop_24dp`, цвета `colorFabActive`/`colorFabInactive*`). На FAB: `focusRequester(focusRequester)`, `onFocusChanged { onToggleFocusChange(it.isFocused) }`, `dpadToggleKey(onToggle = toggleService)` (OK с пульта → `MainAction.ToggleService`), `dpadFocusRing(shape = CircleShape, color = colorFabActive)`. `LaunchedEffect(Unit)` ставит стартовый фокус на треугольник, если `requestInitialFocus`. Кликабельный столбец статуса (`MainAction.TestCurrentServer`) получил `dpadNotFocusable()` (`canFocus = false`) — тап мышью/пальцем сохранён (Q-6). |
| `ui/main/MainScreen.kt` | Параметр `dpadBack: DpadBackController`; `fabFocusRequester = remember { FocusRequester() }`; `hasOverlay` = поиск/диалоги `MainDialogs`/`shareTarget`/QR; `SideEffect` пишет в `dpadBack` `hasOverlay`, `isDrawerOpen` (`drawerState.targetValue == DrawerValue.Open`), `onCloseDrawer` (`drawerState.close()`), `onFocusToggle` (`fabFocusRequester.requestFocus()`); в `MainBottomBar` переданы `focusRequester`, `onToggleFocusChange`, `requestInitialFocus = !hasOverlay`; в `MainDrawerContent` — `onOpenNearby`. |
| `ui/main/MainActivity.kt` | `private val dpadBack = DpadBackController()`, `onMoveTaskToBack = { moveTaskToBack(false) }` в `onCreate`; `BackHandler { dpadBack.handleBack() }`; `onKeyDown(KEYCODE_BUTTON_B)` → `dpadBack.handleBack()` (одна точка правды вместо прямого `moveTaskToBack`). |

### T11-4 (P0) — Nearby с пульта

| Файл | Суть |
|---|---|
| `ui/main/MainDrawer.kt` | Параметр `onOpenNearby: () -> Unit`; новый `NavigationDrawerItem` «Nearby Share Sync» (`R.string.title_nearby_share`, иконка `ic_share_24dp`) → `MainAction.OpenNearbyShare`. Первый пункт дровера получает `FocusRequester` + `LaunchedEffect(Unit)` → стартовый фокус при открытии дровера. `dpadFocusRing()` на пунктах. |
| `ui/main/MainTopBar.kt` | `FocusRequester` на `IconButton(+)` и на первый пункт обоих `DropdownMenu`; `LaunchedEffect(showImportMenu, showMenu)` возвращает фокус на «+» после закрытия попапа; `dpadFocusRing()` на `IconButton` меню/поиска/«+»/«⋮». |
| `ui/compose/Menu.kt` | `AppDropdownMenuItems(..., firstItemFocusRequester)`: `LaunchedEffect` + `delay(100)` → `requestFocus` на первом пункте (попап — отдельное окно), `dpadFocusRing()` на нём. |
| `ui/main/MainImportMenu.kt` | `ImportMenuContent`/`MoreMenuContent` прокидывают `firstItemFocusRequester` (пункт `Nearby` в меню «+» остался, `MainAction.OpenNearbyShare` не менялся). |

### T11-5 (P0) — группы «Моя» и подписка

| Файл | Суть |
|---|---|
| `ui/main/MainGroupTab.kt` | `dpadFocusRing()` на `Tab` (вкладки-подписки). |
| `ui/main/MainServerItemRow.kt` | `clickable { actions.select(guid) }` → `dpadFocusable(onClick = ...)` (рамка фокуса у строки, выбор сервера не изменился). |
| `ui/compose/SettingsItem.kt` | `SettingsItemRow`: `clickable(enabled, onClick)` → `dpadFocusable(enabled, onClick)` (все строки настроек); `CollapsiblePreferenceGroupHeader` — `dpadFocusRing()`. |
| `ui/subscription/SubSettingActivity.kt` | `FocusRequester` на «Изменить» первой подписки + `LaunchedEffect(subscriptions)` → стартовый фокус; `dpadFocusRing()` на «+», «обновить», «Изменить». |
| `ui/subscription/SubEditActivity.kt` | `FocusRequester` на первом поле (Remarks) + `LaunchedEffect(Unit)` → стартовый фокус; сохранить/отмена не менялись. |

### T11-6 (P1) — политика Back

`ui/compose/DpadBackPolicy.kt` (`resolveBack`), `ui/main/MainActivity.kt` (`BackHandler` + `onKeyDown`),
`ui/main/MainScreen.kt`/`HomeScreen.kt` (заполняют контекст). Порядок: 1) открытый оверлей/поиск/диалог →
закрыть (Compose сам для диалогов/попапов, наш `hasOverlay` — для поиска и диалогов главного); 2) дровер
открыт → закрыть; 3) фокус не на треугольнике → вернуть фокус на треугольник; 4) `moveTaskToBack(false)`.
`KEYCODE_BUTTON_B` идёт через ту же `handleBack()`.

### T11-7 (P1) — фокус/подсветка в диалогах и общих элементах (частично)

`ui/compose/Dialog.kt`: `InputDialog` — стартовый фокус на первое поле (`LaunchedEffect` + `delay(100)`),
`QRCodeDialog` — на «Закрыть», `SelectListDialog` — на первую строку (`itemsIndexed` +
`FocusRequester`/`dpadFocusRing`). `ui/compose/Components.kt`: `AppTopBar` — `dpadFocusRing()` на
штатной кнопке «назад/закрыть поиск» (покрывает все экраны разом). **Не сделано** — см. §5.

### T11-8 (P1) — стартовый экран (вариант «б», внутри `MainActivity`)

| Файл | Суть |
|---|---|
| `AppConfig.kt` | Только новая константа `PREF_HOME_SCREEN_ENABLED = "pref_home_screen_enabled"`. Порты/правила не тронуты. |
| `ui/main/HomeGate.kt` (новый) | `enum HomeGateScreen`, чистая `shouldShowHome(homeScreenEnabled, hasOverlay, isRunning)`, `data class SmartPoolOption(guid, remarks)`, `data class StoredProfile(guid, profile)`, чистая `smartPoolOptions(profiles)` (фильтр `EConfigType.SMART_POOL`, порядок сохранён, адресация по GUID), `isSmartPoolPlaceholderVisible(options)`, `object HomeGate { isHomeScreenEnabled() }` (MMKV, **дефолт false**), `loadSmartPoolProfiles()` — `MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)` + `decodeServerConfig(guid)` (читается из `remember { }`, не в теле композиции). |
| `ui/main/HomeScreen.kt` (новый) | Большой анимированный треугольник: `Canvas` (круг-подложка `secondary.copy(alpha=0.18f)`, треугольник цветом `colorFabActive` при работе / `colorFabInactiveLight|Dark` в покое, пульсирующее кольцо и обводка при `isRunning`; `rememberInfiniteTransition` — `pulse` 1→1.06 и `glow` 0.25→0.75, `Canvas` масштабируется `scale`). Работает тапом/мышью (`dpadFocusable`) и с пульта (`dpadToggleKey` → `onToggleService` → `MainActivity.handleFabAction()`), фокус-рамка `CircleShape` цвета `secondary`, стартовый фокус `LaunchedEffect`. Под треугольником — статус (`formatStatus`), **селектор SmartPool** (`LazyColumn`, строки `dpadFocusable`, выбранный пул подсвечен `secondaryContainer`, выбор → `onSelectServer(guid)` → `MainActivity.setSelectServer`), плейсхолдер «Профилей SmartPool пока нет» при пустом списке, кнопка «Открыть приложение» (`OutlinedButton`, `dpadFocusRing`) → обычный `MainScreen`. `SideEffect` отдаёт `dpadBack` `hasOverlay=false`, `isDrawerOpen=false`, `onFocusToggle`. |
| `ui/main/MainActivity.kt` | `private var homeScreenEnabled by mutableStateOf(false)`; читается в `onCreate` и `onResume` (`HomeGate.isHomeScreenEnabled()`); `ScreenContent()`: `val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()`, `openMainList` (кнопка «Открыть приложение»), ветка `shouldShowHome(homeScreenEnabled && !openMainList, hasOverlay = false, isRunning = uiState.isRunning)` → `HomeScreen(...)`, иначе прежний `MainScreen(...)` (раздача `MainAction` не изменилась). |
| `ui/settings/SettingsUiGroups.kt` | В блок UI-настроек добавлен `SettingsSwitchItem` «Стартовый экран для пульта» на `rememberMmkvBool(AppConfig.PREF_HOME_SCREEN_ENABLED, false)`. |
| `res/values/strings.xml`, `res/values-ru/strings.xml` | По 4 строки: `title_pref_home_screen`, `summary_pref_home_screen`, `home_open_app`, `home_no_smart_pool`. Остальные локали не тронуты. |
| `ui/main/HomeGateTest.kt` (новый, test) | **6 кейсов**: флаг выкл → никогда не показываем; флаг вкл → показываем в обоих состояниях службы; оверлей → обычный экран; `smartPoolOptions` фильтрует только `SMART_POOL` и сохраняет порядок; адресация по GUID (не по индексу); плейсхолдер при пустом/чужом списке. |

## §2 Наблюдаемость

- **Kotlin-логи:** новых логов нет (ни `LogUtil`, ни `Logger`, ни `println`; `DIAG` не вводился). Экран и
  фокус наблюдаются визуально/через `ui_dump` и `screenshot`.
- **Фокус-сигналы в UI:** рамка `2.dp` цвета `MaterialTheme.colorScheme.secondary` (оранжевый `0xFFf97910`)
  вокруг сфокусированного элемента (`dpadFocusRing`/`dpadFocusable`); у треугольника на главном —
  рамка `CircleShape` цвета `colorFabActive`; на `HomeScreen` — рамка `CircleShape` по кругу кнопки и
  подсветка выбранного пула фоном `secondaryContainer`.
- **Поведение Back (наблюдаемое):** фокус не на треугольнике → одно нажатие BACK переводит фокус на
  треугольник, приложение остаётся на месте (`app_status`: foreground наш); повторное нажатие на
  треугольнике → `moveTaskToBack(false)` (приложение уходит, `foreground` меняется). Дровер закрывается
  первым; `KEYCODE_BUTTON_B` ведёт себя так же.
- **Журнал обвязки:** `tmp-agents/ui-harness.log` — JSONL-строки `tool=key`, `args.name=dpad_up|dpad_down|
  dpad_left|dpad_right|dpad_center|back`, `result=ok|refused`, `foreground_before/foreground_after`,
  `error`. Ничего не добавлено к прежнему формату.
- **Строки состояния на `HomeScreen`:** `mainViewModel.formatStatus(uiState.status)` (как в нижней панели
  главного экрана) — по `ui_dump` видно «Подключено»/«Нет соединения».

## §3 Тесты, линт, сборка

### 3.1 JVM-юнит-тесты (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`)

Каталог результатов перед прогоном удалён, полный прогон последним. Числа — из
`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:

| Показатель | Baseline (до T11-2) | После этапа 2 |
|---|---|---|
| suites (файлов XML) | 119 | **122** |
| tests | 685 | **707** |
| failures | 0 | **0** |
| errors | 0 | **0** |
| skipped | 1 | **1** |

Новые наборы:

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `com.v2ray.ang.ui.compose.DpadKeyMapperTest` | 8 | 0 | 0 | 0 |
| `com.v2ray.ang.ui.compose.DpadBackPolicyTest` | 8 | 0 | 0 | 0 |
| `com.v2ray.ang.ui.main.HomeGateTest` | 6 | 0 | 0 | 0 |

`BUILD SUCCESSFUL in 1m 57s`.

### 3.2 Обвязка (`scripts/ui`)

`C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` →
`Ran 93 tests in 11.337s … OK` (было 83; +10 кейсов `DpadKeyTest`).

### 3.3 Линт и сборка

- `:app:lintFdroidDebug` → `BUILD SUCCESSFUL in 16m 42s`; `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`
  хвост: **`0 errors, 287 warnings`** (baseline — 0 errors / 287 warnings; новых предупреждений и ошибок нет).
- `:app:assembleFdroidDebug` → `BUILD SUCCESSFUL in 2m 24s`, 41 задача (5 выполнено, 36 up-to-date).
  Свежий APK: `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_universal.apk`
  (79 497 743 байта; рядом `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) — этап 3 ставит именно его
  (`adb install -r`). Время файла по `LastWriteTimeUtc` — `2026-12-29T11:30:23Z` (часы машины).
- На устройстве **ничего не запускалось** (adb/logcat/curl к `ca8fcf7` не выполнялись).

## §4 Clean-core, линт, сборка — проверки

Грепы по всем 23 изменённым/новым исходникам (`git status --short`, включая `scripts/ui/*.py` и новые
kt/тесты) — без учёта регистра, PowerShell `Select-String`:

| Шаблон | Совпадений |
|---|---|
| `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` | **0** |
| `\.protect\(` | **0** |
| `println\(` | **0** |
| `leanback` | **0** |
| `ui/tv` | **0** |
| `TvMain\|TvSettings\|TvControls\|DpadFocus` | **0** |

`git diff --stat` по запрещённым путям — **пусто** (команда ничего не печатает):
`V2rayNG/gradle`, `V2rayNG/app/build.gradle.kts`, `V2rayNG/app/src/main/AndroidManifest.xml`,
`V2rayNG/app/src/main/java/com/v2ray/ang/core`, `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool`,
а также `V2rayNG/app/src/main/java/com/v2ray/ang/handler/SettingsManager.kt`.

`AppConfig.kt` — единственная правка: добавлена константа `PREF_HOME_SCREEN_ENABLED`; порты (10807/10808/
29998/30001+), порядок правил, `smartpool/**`, `core/**`, `SettingsManager.kt` не тронуты. UI — только
Compose (новых `res/layout/*.xml`, `*Binding`, RecyclerView-адаптеров, `leanback` нет). Линт: `0 errors,
287 warnings` (как в baseline). Сборка: `BUILD SUCCESSFUL` (APK в §3.3). Новых зависимостей нет.

## §5 Отклонения, решения и что НЕ сделано из плана

**Отклонения от отчёта 70 (осознанные, мелкие):**

1. **`HomeGate`: `ProfileItem` не имеет поля `guid`.** В этом коде GUID — ключ хранения, а не поле профиля
   (`MmkvManager.decodeServerConfig(guid)`). Поэтому введён `data class StoredProfile(guid, profile)`, и
   `smartPoolOptions(profiles: List<StoredProfile>)` фильтрует по `profile.configType == SMART_POOL`, а не
   `List<ProfileItem>`, как было в наброске §7.1 отчёта 70. Адресация — по GUID (требование `ui/AGENTS.md`).
2. **`Dpad.kt`: импорт `androidx.compose.ui.input.key.nativeKeyEvent` не нужен** (свойство-член value-class
   `KeyEvent`) — первая компиляция упала на `UNRESOLVED_IMPORT`, импорт убран. `dpadKeyToIntent` при этом
   маппит и `KEYCODE_BUTTON_B` → `Back` (это выявил JVM-тест, изначально в маппере был только
   `KEYCODE_BUTTON_B` в `MainActivity.onKeyDown`). Оба исправления — минимальные, других правок после
   компиляции не было.
3. **`ui/compose/Menu.kt`** (`AppDropdownMenuItems`) не входил в список §5 отчёта 70, но без него нельзя
   поставить первый фокус в попап-меню `+`/`⋮`: добавлен необязательный параметр `firstItemFocusRequester`
   (по умолчанию `null`, прежнее поведение сохранено).
4. **Иконка пункта «Nearby» в дровере** — `ic_share_24dp` (отдельного drawable для Nearby в проекте нет,
   новые ресурсы не заводились); текст — существующий `R.string.title_nearby_share`.
5. **BackHandler остался в `MainActivity`** (как в плане), но состояние и колбэки ему отдают `MainScreen`/
   `HomeScreen` через `DpadBackController` — иначе дровер/фокус были бы недоступны из активити.
6. **`hasOverlay` на главном** = поиск + 4 диалога `MainDialogs` + `shareTarget` + QR-диалог. Попап-меню
   (`+`, `⋮`) в `hasOverlay` не входят: это отдельные окна, их закрывает сам Compose; при этом первый фокус
   в попапе ставится явно, а после закрытия фокус возвращается на «+».

**Что НЕ сделано (T11-7 выполнен частично):**

- `ui/settings/SettingsActivity.kt` — отдельного стартового фокуса нет; строки настроек подсвечиваются
  централизованно через `SettingsItem.kt` (`SettingsItemRow` → `dpadFocusable`), заголовок группы —
  `dpadFocusRing`; кнопка «назад» в `AppTopBar` — `dpadFocusRing` (в `Components.kt`, покрывает все экраны).
- `ui/subscription/SubSettingDialogs.kt` — не трогался (диалоги идут через `compose/Dialog.kt`, где фокус
  добавлен: `SelectListDialog`, `InputDialog`, `QRCodeDialog`, `ConfirmDialog` уже имел его).
- `ui/server/ServerEditorScaffold.kt`, `ui/server/ServerSmartPoolActivity.kt`, `ui/AboutActivity.kt` —
  не трогались: поля/кнопки там наследуют `dpadFocusRing` от `AppTopBar`-ов, но явного стартового фокуса
  и подсветки строк форм нет.
- `ui/main/MainServerItemRow.kt` — рамка фокуса только у строки; у `IconButton` (поделиться/изменить/
  удалить/⋮) отдельной рамки нет (они фокусируемы штатно).
- В `Dpad.kt` остались неиспользуемые пока помощники `dpadActivateKey`, `rememberDpadFocusRequester`,
  `Modifier.dpadFocusRequester`, `DpadFocusBorderWidth` (заготовки для добора T11-7; линт не жалуется);
  в `HomeGate.kt` — `enum HomeGateScreen` (задел на возможный отдельный экран). Функционально не влияют.
- Не проверено на устройстве **ничего** (этап 3): фокус-рамки, стартовый фокус, попапы, дровер,
  `HomeScreen`, Back-политика, `dpad_*` через обвязку.

## §6 Риски и что осталось

- **Требует устройства (этап 3):** работает ли `requestFocus()` на первом кадре в Compose в этой версии
  (`runCatching` глушит отказ — если фокус не встанет, это будет видно по `ui_dump`/скриншоту, а не в
  логах); доходит ли `onPreviewKeyEvent` до FAB/треугольника раньше `clickable` (если нет — `clickable`
  всё равно активирует по OK, двойного срабатывания быть не должно благодаря потреблению события);
  поведение `focusProperties { canFocus = false }` на столбце статуса (тап должен сохраниться).
- **Попап-меню (`+`, `⋮`) — отдельное окно**: обвязка при открытом попапе может видеть `focus_pkg=None`
  (D-1 из отчёта 69/70) и отказать; поэтому Nearby продублирован в дровере. Первый фокус в попапе ставится
  с задержкой 100 мс — на медленном ТВ-боксе может понадобиться больше.
- **`HomeScreen`:** список пулов читается один раз в `remember { }` — после правки/добавления пула в
  другом экране и возврата без пересоздания активити список не обновится (потребуется перезапуск/пересоздание);
  флаг по умолчанию выключен, включается в «Настройки → Интерфейс → Стартовый экран для пульта».
- **Back при открытом поиске:** `hasOverlay` включает `showSearch`, но закрывает поиск сам Compose/топбар;
  `onCloseOverlay` не назначен — при срабатывании `CloseOverlay` действие пустое (BACK закроет поиск
  штатно через `onSearchClose`/focus). Проверить на устройстве.
- **Линт:** 287 предупреждений — те же, что до T11 (новых нет).
- **Порядок правил/порты/SmartPool-логика:** не затронуты (см. §4); на приёмке всё равно проверить
  `/status` пула, 10807/10808.

## §7 Уточнённый чек-лист этапа 3 (устройство `ca8fcf7`, всё — через `v2rayng_ui__*` / `scripts/ui/app_ui.py`)

Исходно: APK из §3.3 (`adb install -r`), телефон в VPN-режиме с пулом `Overseas Auto`, подписка для
проверки — **`import sub`**. Физического пульта нет — D-pad эмулируется обвязкой (`input keyevent 19–23`).

0. Перед началом: установить свежий APK (`v2rayNG_2.3.10-fdroid_universal.apk`), `app_status` →
   `foreground == com.v2ray.ang.fdroid`, `safe_to_tap: true`, `Awake`.
1. **Регресс T10:** `key("home")`/`key("recents")`/`key("power")` → `key_not_allowed: KEYCODE_*`;
   `tap(500,500)` → `bad_args`.
2. **Новые клавиши:** `key("dpad_center")` → `ok:true, keycode:23`; в `tmp-agents/ui-harness.log` строка
   `tool=key`, `args.name=dpad_center`, `foreground_before/after == com.v2ray.ang.fdroid`.
3. **Стартовый фокус на треугольнике:** после `focus_app()` — `screenshot` + `ui_dump`: рамка фокуса
   (оранжевая `secondary`/`colorFabActive`) на кнопке-треугольнике; зафиксировать подпись
   (`Запустить службу` / `Остановить службу`).
4. **Навигация D-pad по главному:** `key("dpad_up")` → фокус уходит в топбар (меню/поиск/«+»/«⋮»),
   `key("dpad_down")` → возвращается на треугольник; попутно проверить, что столбец статуса фокус **не**
   ловит (одно нажатие вниз с треугольника не должно «залипать» на статусе).
5. **VPN выключение с пульта:** при фокусе на треугольнике `key("dpad_center")` (когда идёт VPN) →
   `ui_dump`: статус «Нет соединения»; порт 10808 закрыт; `app_status` наш.
6. **VPN включение с пульта:** ещё раз `key("dpad_center")` → `ui_dump`: «Подключено»; `/status` пула
   HTTP 200, `pool.total > 0`; `CoreVpnService isForeground=true`; 10808 → 204; 10807 → 204.
7. **Nearby из дровера (основной путь для пульта):** `dpad` до «Открыть меню навигации» → `dpad_center` →
   `ui_dump`: пункты дровера, фокус на первом («Подписки»); `dpad_down` до пункта «Nearby Share Sync» →
   `dpad_center` → `app_status`: `NearbySharingActivity`; `ui_dump`: кнопки «Отправить»/«Принять»;
   `key("back")` → снова `MainActivity`.
8. **Nearby из меню «+» (альтернативный путь):** `dpad` до «+» → `dpad_center` → попап (учесть D-1:
   `focus_pkg` может быть `None` — не FAIL) → `dpad_down` до «Nearby Share Sync» → `dpad_center` →
   `NearbySharingActivity` → `key("back")`.
9. **Группы/подписка:** дровер → «Подписки» → `dpad_center` → `app_status`: `SubSettingActivity`;
   `ui_dump`: список подписок, фокус на «Изменить» первой строки; на главном `dpad_left/right` по табам
   групп (видна рамка фокуса на `Tab`), `dpad_center` переключает группу.
10. **Правка подписки:** в `SubSettingActivity` `dpad` до «Изменить» → `dpad_center` → `SubEditActivity`;
    `ui_dump`: фокус на первом поле (Remarks); **ничего не сохранять**; `key("back")` ×2 → главный.
11. **Back-политика:** при фокусе НЕ на треугольнике `key("back")` → фокус возвращается на треугольник,
    foreground остаётся наш; повторный `key("back")` на треугольнике → `moveTaskToBack` (приложение
    свёрнуто, foreground меняется — ожидаемо); `focus_app()` возвращает. При открытом дровере первый
    `key("back")` закрывает дровер.
12. **`HomeScreen`:** включить «Настройки → Интерфейс → Стартовый экран для пульта», вернуться на главный
    (или перезапустить приложение) → первый экран: большой анимированный треугольник + список SmartPool +
    «Открыть приложение». Проверить: стартовый фокус на треугольнике, `key("dpad_center")` включает/выключает
    VPN (статус меняется), `key("dpad_down")` уводит на список пулов, выбор пула → `dpad_center` → выбранный
    пул подсвечен и сервис перезапущен с ним (проверить `/status`), «Открыть приложение» → обычный главный
    экран. Затем выключить флаг и убедиться, что стартовый экран исчез (регресс не появился).
13. **Негатив guard'а с D-pad:** открыть чужой пакет (`am start -a android.settings.SETTINGS` — только
    негатив), затем `key("dpad_center")` → `ok:false`, ввода нет, `mCurrentFocus` до/после один и тот же;
    `focus_app()` возвращает.
14. **Журнал:** `tmp-agents/ui-harness.log` содержит строки `tool=key` с `dpad_*`; ни одной строки с
    сырыми координатами `input tap`; ошибок записи журнала нет.
15. **Уборка/стабильность:** `FATAL EXCEPTION` в logcat — 0; служба/VPN живы; 10807/10808 живы;
    `adb forward --remove-all`; `git status --short` — только ожидаемые файлы; устройство оставлено в
    VPN-режиме с пулом `Overseas Auto`.
16. **НЕ ПРОВЕРЕНО (фиксировать честно):** реальный физический пульт (в устройстве отсутствует) — долгое
    нажатие, автопрогон D-pad, `KEYCODE_BUTTON_A/B` геймпада; ТВ-бокс/`leanback`-лончер; системный диалог
    согласия VPN и рантайм-разрешения с пульта; приём Nearby без камеры; `T11-7`-остатки: экраны настроек/
    редакторов/About без явного стартового фокуса.

## §8 Состояние для следующего агента

- **Сделано (в дереве, без коммита):** T11-1 (обвязка: 5 dpad-клавиш, 93 теста обвязки OK), T11-2
  (`Dpad.kt`, `DpadBackPolicy.kt` + 16 JVM-кейсов), T11-3 (треугольник: фокус/стартовый фокус/OK/рамка,
  `canFocus=false` на статусе), T11-4 (Nearby: пункт в дровере + фокус в попапе «+»), T11-5 (табы групп,
  строки серверов, строки настроек, `SubSettingActivity`, `SubEditActivity`), T11-6 (двухступенчатый Back
  и `KEYCODE_BUTTON_B` через `resolveBack`), T11-8 (`HomeGate`/`HomeScreen`, флаг
  `PREF_HOME_SCREEN_ENABLED` по умолчанию выкл, переключатель в настройках, строки en+ru, 6 JVM-кейсов),
  T11-7 **частично** (`Dialog.kt` ×3, `AppTopBar` back).
- **Числа:** XML **122 набора / 707 тестов / 0 failures / 0 errors / 1 skipped** (новые: 8 + 8 + 6);
  обвязка **93 OK**; линт **0 errors / 287 warnings**; `:app:assembleFdroidDebug` — `BUILD SUCCESSFUL`,
  APK `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_universal.apk`.
- **Не сделано:** T11-7 остатки (см. §5); на устройстве не проверялось ничего; коммита/пуша нет.
- **Следующий номер отчёта — 72.** Но **следующий шаг — не приёмка**, а добор по ответам владельца
  (T11-б): отдельный TV-флейвор, кнопка «Свернуть приложение», селектор пулов из Gist/общего списка,
  переключатель гистов в Nearby, обвязка на пакет `com.v2ray.ang.tv`. Приёмка на `ca8fcf7` (по §7 выше) —
  после этого добора либо параллельно ему, по решению оркестратора.
- **Напоминания:** все действия на устройстве — только через `v2rayng_ui__*` или
  `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py`; при `ok:false` — остановиться и записать
  причину; сырой `adb shell input` и `keyevent HOME|RECENTS|POWER` запрещены; `dpad_*` — только через
  `key`; `docs/sub.md` не читать; два Gradle одновременно не запускать; числа тестов брать только из XML.

