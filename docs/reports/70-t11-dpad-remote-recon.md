# Отчёт 70 — T11, этап 1: разведка и план (управление с пульта D-pad)

Репозиторий: `E:\v2rayNG` (git-корень), Android-проект — подпапка `E:\v2rayNG\V2rayNG`.
Ветка `clean-core`, HEAD `f1ef9275`, дерево чистое. Код не правился, `gradle`/`make`/`adb` не запускались,
устройство `ca8fcf7` не трогалось, коммитов/пушей нет. `docs/sub.md` не читался. Trace: `tmp-agents/trace-70.md`.

## §1 Постановка

Поручение владельца (дословно):

> «1. Это нужно реализовать какое-никакое управление с пульта. И второе. Мы отстаём на 214 коммитов, хотелось бы,
> чтобы после реализации пульта, мы сделали от этой ветки еще ветку и попытались там нагнать все 214 коммитов, и еще
> и xray полностью обновить. И если багов не будет, то оставить на моё усмотрение что делать дальше. Типа по поводу
> пульта, это типа те самые вниз, вверх и т.д. вправо влево, ок. Четыре кнопки + кнопка назад. У меня на пульте
> всего пять кнопок. Соответственно хорошо бы было если с пульта будут доступны все буквально кнопки, но типа даже
> если не все, то надо уметь настраивать подписку, для этого там вроде уже есть nearby и чёт ещё там по мелочи. Ну в
> общем нужно прям полностью и в группы моя зайти и включить сам впн. Не отрицаю, что возможно придётся создать новый
> типа экран, где будет просто треугольник на главном экране и селектор смартпулов. Типа вообще при старте. Чёт
> такое. В общей цветовой гамме и оформлении, но треугольник большой и типа с анимацией. Как тот, что сейчас
> включает vpn, но типа больше и красивее и на новом экране. При этом я понимаю, что прям всё реализовать для тв это
> бред, так что мы отступим, ибо у меня есть мышка и клава, я их тоже могу подключить, но включить выключить впн и
> открыть нёрби хотелось бы уметь всё таки с пульта.»

Расшифровка обязательного минимума:

| # | Требование | Приоритет |
|---|---|---|
| 1 | 5 кнопок пульта: `KEYCODE_DPAD_UP/DOWN/LEFT/RIGHT`, `KEYCODE_DPAD_CENTER` (OK), `KEYCODE_BACK` | P0 |
| 2 | Включить/выключить VPN с пульта (OK на «треугольнике») | P0 |
| 3 | Открыть Nearby с пульта | P0 |
| 4 | Зайти в группы («Моя») и настроить подписку | P0 |
| 5 | По возможности — все кнопки/экраны; полная TV-поддержка не нужна (есть мышь и клава) | P1 |
| 6 | Возможен новый стартовый экран: большой анимированный треугольник + селектор SmartPool, в общей гамме | P1 (решение — §5, T11-8) |

T11 **не касается** T12 (догнать 214 коммитов + обновить xray), но в §5/§6/§9 учтено, что в апстриме уже есть
свой TV UI (§2.6).

## §2 Что сейчас есть в UI и чего нет

Все пути — относительно `E:\v2rayNG\V2rayNG\app\src\main\java\com\v2ray\ang\`. Размеры файлов — по
`Measure-Object -Line` (на 1 меньше, чем строк в файле). Пометка «~N» — номер строки по грепу/структуре.

### 2.1 Манифест (`E:\v2rayNG\V2rayNG\app\src\main\AndroidManifest.xml`)

- `tools:ignore="MissingLeanbackLauncher"` (~5); `supports-screens` — все пять флагов `true` (~7-13).
- `uses-feature`: `camera`/`camera.autofocus` `required=false`; `android.software.leanback` `required=false`;
  `android.hardware.touchscreen` `required=false` (~16-27). `android.hardware.gamepad` **не объявлен** (не обязателен).
- `application android:banner="@mipmap/ic_banner"` (~70) — баннер для ТВ-лончера уже есть.
- `MainActivity`: `exported="true"`, `launchMode="singleTask"`, intent-filter `MAIN` + `LAUNCHER` +
  `LEANBACK_LAUNCHER` (~80-90), плюс второй фильтр `QS_TILE_PREFERENCES`.
- Отдельных активити под ТВ/пульт нет. `NearbySharingActivity`, `SettingsActivity`, `SubSettingActivity`,
  `SubEditActivity`, `AutoGroupRulesActivity`, `ServerSmartPoolActivity` — все `exported="false"`, обычные.
- `configChanges` нигде не задан; ориентация не ограничена → поворот/ТВ-ландшафт система обрабатывает
  пересозданием активити (Compose-состояние поднимается через `rememberSaveable`/ViewModel).

**Вывод:** для запуска на ТВ-боксе и управления пультом манифест менять почти не нужно (пункты P2).

### 2.2 База Compose (`ui/base/`)

- `BaseComponentActivity.kt` (22): `AppCompatActivity`, `onCreate` → `AppLocaleManager.onActivityCreated(this)`,
  `enableEdgeToEdge()`, `setContent { AppTheme { ScreenContent() } }`. Никаких обёрток фокуса/клавиш.
- `HelperBaseComponentActivity.kt` (81): + `checkAndRequestPermission`, `launchFileChooser`,
  `launchCreateDocument`, `launchQRCodeScanner` (через `helper/{PermissionHelper,FileChooserHelper,QRCodeScannerHelper}`).
- `BaseViewModel.kt` (111), `ViewModelEvent.kt` (11) — к UI-фокусу отношения не имеют.

### 2.3 Главный экран (`ui/main/`)

| Файл | Строк | Что важно для D-pad |
|---|---|---|
| `MainActivity.kt` | ~255 | `ScreenContent()`: `BackHandler { moveTaskToBack(false) }` (~99) → `MainScreen(...)`. Раздача `MainAction` (~100-118): `ToggleService`→`handleFabAction()`, `TestCurrentServer`→`handleLayoutTestClick()`, `OpenNearbyShare`→`openNearbyShare()`, `RestartService`→`LauncherManager.restartServiceOrStart(this, ::requestServiceStart)`, `SelectServer`→`setSelectServer(guid)`, `EditServer`, `Import*`, `Share*`, иначе `mainViewModel.onAction`. `navigateTo(MainDestination)`: `Subscriptions`→`SubSettingActivity`, `Settings`→`SettingsActivity`, `About`→`AboutActivity`, `Promotion`→`Utils.openUri` (всё через `settingsActivityLauncher`). `onKeyDown`: **только** `KEYCODE_BUTTON_B` → `moveTaskToBack(false)` (~250). D-pad/OK не обрабатываются вообще. |
| `MainScreen.kt` | ~244 | `ModalNavigationDrawer(drawerState, drawerContent = MainDrawerContent)` → `Scaffold(topBar = MainTopBar, bottomBar = MainBottomBar, floatingActionButton = {})` → `Column { GroupTabBar (если groups.size>1); HorizontalPager(GroupPagerPage) }`. Ни одного `focus*`-модификатора. `LaunchedEffect(pagerState)` → `MainAction.SelectGroup`. |
| `MainTopBar.kt` | ~115 | `AppTopBar` c `navigationIcon` = `IconButton(меню/закрыть поиск)`, `actions` = `IconButton(поиск)` + `IconButton(+)` + `DropdownMenu(ImportMenuContent)` + `IconButton(⋮)` + `DropdownMenu(MoreMenuContent)`. Меню — **попапы** (PopupWindow), см. §2.5 и D-1 в T10. |
| `MainBottomBar.kt` | ~116 | Столбец статуса: `.clickable { onAction(TestCurrentServer) }` (~60) + `FloatingActionButton(onClick = { …; onAction(MainAction.ToggleService) })` (~80-95) с `Animatable rotationAnim` (0→720°, `tween(3000)`), `graphicsLayer { rotationZ = rotationAnim.value }` на `ic_play_24dp`, `containerColor = colorFabActive / colorFabInactiveDark / colorFabInactiveLight`. **Это и есть «треугольник»** — Material FAB с иконкой play/stop, без собственного `focusRequester`/подсветки фокуса. |
| `MainDrawer.kt` | ~104 | `ModalDrawerSheet(fillMaxWidth(0.75f))`, `Column.verticalScroll`, шапка `Surface(180.dp)` + `NavigationDrawerItem` для `MainDestination.Subscriptions` и `.Settings`, разделитель, `.Promotion`, `.About`. Пункты кликабельны (`NavigationDrawerItem` → focusable), но при открытии дровера фокус в него не ставится. |
| `MainGroupTab.kt` | ~85 | `ScrollableTabRow` + `Tab(selected, onClick)` на каждую группу `GroupMapItem` (это **группы-подписки**: `GroupMapItem(guid, remarks)`), текст «Заметка (N)». `Tab` focusable. |
| `MainGroupManager.kt` | ~128 | `getSubscriptions()` = `dataSource.getSubscriptions()` → источник групп; `loadGroup`, кэш, `resolveSelectedGroup`, радиальная предзагрузка. |
| `MainViewModel.kt` | ~214 | `MainUiState` → `onAction`: `SelectGroup`→`subscriptionIdChanged`, `SelectServer`→`updateSelectedGuid`, `Search`, `ImportBatchConfig`, `UpdateSubscriptions`, `Remove*`, `Sort*`…; `ToggleService` в VM не обрабатывается (`else -> {}`). |
| `MainServerPager.kt` | ~114 | `LazyColumn` / `LazyVerticalGrid(2)` с `ReorderableItem` (`sh.calvin.reorderable`) + `verticalScrollbar`. |
| `MainServerItemRow.kt` | ~128 | `Row.clickable { actions.select(row.guid) }` + `IconButton` (share/edit/delete, 36.dp) или одна `IconButton(⋮)` в двухколоночном режиме. `IconButton` focusable. |
| `MainImportMenu.kt` | ~95 | `ImportMenuAction` (13 пунктов, **среди них `Nearby(R.string.title_nearby_share, MainAction.OpenNearbyShare)`**) и `MainMoreMenuAction` (10 пунктов) → `AppDropdownMenuItems` → `DropdownMenuItem`. `ShareMethodDialog` → `SelectListDialog`. |
| `MainDialogs.kt` | ~62 | 4 × `DeleteConfirmDialog` (→ `ConfirmDialog`). |
| `MainContract.kt` | ~63 | `MainStatus`, `MainUiState`, `MainAction` (в т.ч. `ToggleService`, `OpenNearbyShare`, `SelectServer(guid)`, `EditServer(guid, profile)`). |

### 2.4 Общие Compose-компоненты (`ui/compose/`)

- `Components.kt` (~237): `AppTopBar` (`TopAppBar` + `navigationIcon` по умолчанию `IconButton(back)` +
  `actions` + `AnimatedVisibility(LinearProgressIndicator)`); `SearchInputField` — **единственное место в
  проекте с `FocusRequester` + `LaunchedEffect(Unit) { requestFocus() }`** (~120-130); `ItemDivider`,
  `AppDivider`, `NavigationBarsSpacer`, `VersionInfoBlock`, `Reorderable*Item`.
- `Dialog.kt` (~252): `ConfirmDialog` — `AlertDialog` с `confirmFocusRequester`/`dismissFocusRequester`,
  `LaunchedEffect(dismissText) { dismissFocusRequester.requestFocus() }` (~55-62) → **фокус по умолчанию на
  «Отмена»**. `InputDialog` (поля + 2 `TextButton`) — **без** `FocusRequester`. `QRCodeDialog` (Image +
  «Закрыть») — без. `SelectListDialog`: `AlertDialog` + `LazyColumn` `Row.clickable`/`selectable` +
  `TextButton(Отмена)` — без `FocusRequester` (фокус-индикации и стартового фокуса нет).
- `Menu.kt` (~18): `AppDropdownMenuItems` → `DropdownMenuItem(items.forEach)`.
- `SettingsItem.kt` (~255): `SettingsItemRow` (Row + `.clickable(enabled)`, если `onClick != null`),
  `CollapsiblePreferenceGroupHeader` (Row.clickable + `ic_expand_more` rotate), `SettingsEditItem`,
  `SettingsListItem` (→ `SelectListDialog(showRadio=true)`), `SettingsMenuItem`, `SettingsSwitchItem`
  (`Switch` внутри кликабельной строки, `scale(0.8f)`).
- `Scrollbar.kt` (~193), `SnackBar.kt` (~200), `FormFields.kt` (~150), `MultiSelectField.kt` (~131),
  `Theme.kt` (~191).
- `Theme.kt`: цвета — `primary` чёрный/белый, `secondary = 0xFFf97910` (оранжевый),
  `colorFabActive = 0xFFf97910`, `colorFabInactiveLight = 0xFF9C9C9C`, `colorFabInactiveDark = 0xFF646464`,
  `colorPing = 0xFF009966`, `dividerColor*`; `LocalDarkTheme`, `AppTheme` (dynamic color опционально),
  `ThemeManager` (MMKV `PREF_UI_MODE_NIGHT`, `PREF_DYNAMIC_COLOR`), `AppSnackbarHost` в `Box` поверх контента.

### 2.5 Прочие экраны

- `ui/settings/SettingsActivity.kt` (~131): `Scaffold + AppTopBar` → `Column.verticalScroll` из
  `UiSettingsGroup` / `VpnSettingsGroup` / `CoreSettingsGroup` / `AdvancedSettingsGroup` / `GistSettingsGroup` /
  `ModeSettingsGroup` (`SettingsUiGroups.kt`, `SettingsGistGroup.kt`, `SettingsCoreAdvancedGroups.kt`) —
  всё на `SettingsItemRow` (кликабельные строки + `SelectListDialog`/`InputDialog`/`Switch`).
- `ui/subscription/SubSettingActivity.kt` (~200): `Scaffold + AppTopBar(actions = + , обновить)` →
  `LazyColumn` строк подписок: `ReorderableItem` + `Row` с `IconButton` (поделиться/изменить/удалить) и
  `Switch(enabled)`; диалоги `SelectListDialog`, `QRCodeDialog`, `DeleteConfirmDialog`,
  `UpdateSubscriptionDialog` (`SubSettingDialogs.kt`).
- `ui/subscription/SubEditActivity.kt` (~343) + `SubMimicrySection.kt` (~336): редактирование подписки
  (поля, `FormDropdownField`, `AppTopBar` с `IconButton` сохранения/ещё).
- `ui/subscription/AutoGroupRulesActivity.kt` (~42) + `AutoGroupRulesScreen.kt` (~326).
- `ui/server/ServerSmartPoolActivity.kt` (~145) + `SmartPoolUiState.kt` (~102) + `ServerEditorScaffold.kt` (~77) +
  `SmartPoolMatchedList.kt` (~92): форма пула (`FormTextField`, `FormDropdownField`, `FormMultiSelectField`),
  сохранение через `ServerEditorScaffold` (`ProfileEditorResult.finishSaved`). Пул создаётся/правится здесь.
- `ui/server/BaseServerActivity.kt` (~85), `ServerEditorScaffold.kt` — общая обёртка редакторов
  (`Scaffold` с `AppTopBar` + кнопки сохранить/удалить).
- `ui/AboutActivity.kt` (~130), `ui/ScannerActivity.kt` (~160), `ui/UrlSchemeActivity.kt` (~81).

### 2.6 Чего нет и что есть в апстриме (важно для T12)

- **Нет** ни одного `onKeyEvent`/`onPreviewKeyEvent`/`Key.Direction*`/`Modifier.dpadFocusable`/`focusable(`;
  `FocusRequester` есть только в `Components.SearchInputField` и `Dialog.ConfirmDialog` (§2.4).
  `KEYCODE_DPAD*` в `src/main` не встречается; `KEYCODE_BUTTON_B` — только `MainActivity.onKeyDown`.
- **Нет** `androidx.compose.ui:ui-test`, **нет** `app/src/androidTest`; тесты — только JVM
  (`app/src/test/**`, JUnit5 + Mockito; образцы: `service/QuickTileResolverTest.kt`,
  `smartpool/SmartPoolRoutingPlanTest.kt`). Зависимостей `leanback`/`compose-ui-test` в
  `gradle/libs.versions.toml` нет (`androidx-compose-foundation` есть).
- **В `upstream/master` (214 коммитов) уже есть полноценный Compose-TV-UI**: каталог
  `V2rayNG/app/src/main/java/com/v2ray/ang/ui/tv/**` — `main/TvMainActivity.kt`, `main/TvMainScreen.kt`,
  `main/TvMainDrawer.kt`, `main/TvGroupTab.kt`, `main/TvMainTopBar.kt`, `main/TvMainStatusBar.kt`,
  `compose/DpadFocus.kt`, `compose/TvControls.kt`, `compose/TvMainDialogs.kt`, `compose/DpadReorder.kt`,
  `settings/TvSettingsActivity.kt`, `subscription/TvSubscriptionList.kt`, `routing/*`, `assets/*`, `backup/*`,
  `logcat/*`, `apppicker/*` и т.д.; коммиты «TV UI Batch 1…8» (#6573, #6588, #6593, #6626, #6639, #6643, #6653),
  «Separate the TV tab indicator from the focus outline» (#6572), «Ignore long D-pad activation on the TV All tab»
  (#6570). В апстриме `res/layout` — **1 файл** (то есть TV-UI там тоже Compose, а не XML).
  => T11 не должен: (а) занимать пакет `ui/tv`, (б) копировать имена `Tv*`/`DpadFocus`, (в) массово
  переписывать `MainScreen`/`MainBottomBar` — иначе T12 получит конфликт слияния и дубль функциональности.

## §3 Точные пути взаимодействия (VPN / Nearby / группы и подписка)

### 3.1 Включить/выключить VPN

`MainBottomBar` FAB (`onClick`) → `MainAction.ToggleService` → `MainActivity.ScreenContent()` →
`handleFabAction()`: `if (uiState.value.isRunning) LauncherManager.stopService(this)` иначе `requestServiceStart()`.
`requestServiceStart()`: если `!SettingsManager.isVpnMode()` → сразу `startV2Ray()`; иначе
`VpnService.prepare(this)`: `null` → `startV2Ray()`, иначе `requestVpnPermission.launch(intent)`
(системный диалог согласия VPN; по `RESULT_OK` → `startV2Ray()`).
`startV2Ray()`: защита от пустого `selectedGuid` (тост `R.string.title_file_chooser`), на Android
«CinnamonBun» — `ACCESS_LOCAL_NETWORK`, затем `LauncherManager.startService(this)` →
`CoreVpnService`/`CoreProxyOnlyService` через `startForegroundService` (в `:daemon`).
`LauncherManager.stopService` → `MSG_STATE_STOP`; `restartService` → `MSG_STATE_RESTART`;
`restartServiceOrStart` — «перезапустить, иначе запустить» (используется `MainAction.RestartService`).
`isRunning` приходит в `MainViewModel` из `MainServiceEvent.StateRunning/StateNotRunning/StateStartSuccess/…`.
Выбор сервера: `ServerListItem.clickable` → `MainAction.SelectServer(guid)` → `setSelectServer(guid)`:
если guid другой → `mainViewModel.updateSelectedGuid(guid)` (+`dataSource.setSelectServer`)
и `LauncherManager.restartService(this)`.

**Точка для пульта:** FAB уже `onClick`, но `IconButton`/`FloatingActionButton` в Compose фокусируемы и
активируются `Enter`/`DPAD_CENTER` средствами `Modifier.clickable` — это надо **проверить на устройстве**;
в плане (T11-2/3) добавляем явный `onPreviewKeyEvent`-маппер и стартовый фокус, чтобы не зависеть от версии.

**Системный диалог VPN-разрешения:** на текущем устройстве уже выдан (VPN работает), поэтому с пульта сценарий
проходит. При первом запуске появится системный диалог — обвязка в него не пойдёт (правило T10), с пульта
он в принципе навигируется D-pad'ом (системные диалоги Android это умеют), но T11 это не решает и не проверяет.
То же — рантайм-разрешения (`POST_NOTIFICATIONS` при `MainActivity.onCreate`, Nearby-разрешения).

### 3.2 Nearby

Вход: `MainImportMenu.ImportMenuAction.Nearby` (`R.string.title_nearby_share`) → `MainAction.OpenNearbyShare` →
`MainActivity.openNearbyShare()` → `settingsActivityLauncher.launch(Intent(this, NearbySharingActivity::class.java))`
(результат возвращается в `settingsActivityLauncher`, где читаются `SettingsChangeManager`-флаги и
`mainViewModel.refreshUiSettings()`).
`NearbySharingActivity` (~196): `HelperBaseComponentActivity`, `BackHandler { finish() }`, `NearbySharingScreen`
с колбэками `onSendClick = ::startSending`, `onReceiveClick = ::startReceiving`,
`onConfirmImport`, `onCancelReceive`. `startSending()` → `withNearbyPermissions { viewModel.prepareOutgoing(); advertise() }`;
`startReceiving()` → `withNearbyPermissions { launchQRCodeScanner { … discover() } }`. Транспорт — Google Play
Services `Nearby.getConnectionsClient` (лениво, при первом тапе), `Strategy.P2P_STAR`, один BYTES-payload
(`NearbyPackageCodec`). `NearbySharingScreen` (~188): `Scaffold + AppTopBar(title_nearby_share, onBackClick)`,
`Column.verticalScroll`: статус-текст, токен + QR, `Button(nearby_send)`, `Button(nearby_receive)`,
блок превью (`Button(nearby_action_import)` + `TextButton(action_cancel)`), отчёт.

**Что нужно для минимума «открыть Nearby с пульта»:** только фокус на `+`/пункт меню и на `AppTopBar.back`.
**Чего не сделать с пульта:** приём требует **сканирования QR камерой** (`launchQRCodeScanner`) и
рантайм-разрешений Bluetooth/локации/Nearby Wi-Fi — без телефона/мыши это не пройти; отправка тоже требует
рантайм-разрешений (системные диалоги). В §9 это фиксируется как ограничение, а не как дефект T11.

### 3.3 «Группы Моя» и настройка подписки

«Группы» в этом приложении — это **папки-подписки**: `MainGroupManager.getSubscriptions()` →
`GroupMapItem(guid, remarks)`; на главном они рисуются `MainGroupTab.GroupTabBar` (`ScrollableTabRow`,
переключение → `HorizontalPager` → `MainAction.SelectGroup`) и строкой в `SubSettingActivity`.
Пустой guid — локальная папка («Default»), `SMART_POOL_GROUP_ID` — группа «⚡ Smart Pool» (см. отчёт 69:
`Default (0)`, `import sub (0)`, `⚡ Smart Pool (0)` в `ui_dump`).

Два пути «зайти в группы и настроить подписку»:
1. **Главный экран → табы групп:** `DPAD_LEFT/RIGHT` по `Tab` в `ScrollableTabRow` (Tab фокусируем и
   переключается `DPAD_CENTER`; `ScrollableTabRow` сам скроллится) → внутри `HorizontalPager` `LazyColumn`
   серверов (`ServerListItem.clickable` — выбор сервера, `IconButton` — поделиться/править/удалить).
2. **Дровер → «Подписки»** (`MainDestination.Subscriptions` → `SubSettingActivity`): список подписок
   (`Row` + `IconButton` поделиться/изменить/удалить + `Switch` вкл/выкл), `+` → `SubEditActivity`
   (правка/добавление подписки), кнопка «обновить» → `UpdateSubscriptionDialog` → `SubscriptionsViewModel.updateSubscriptions()`.
   Из `SubSettingActivity` же: `SelectListDialog` (поделиться QR/буфер) и `DeleteConfirmDialog`.
   `MainDestination.Settings` → `SettingsActivity` (группы настроек на `SettingsItemRow`).

То есть «настроить подписку» = `MainScreen → дровер → Подписки → (строка/«+»/«изменить») → SubEditActivity`
(и `Nearby`/буфер/QR/файл — как источники конфигов из `+` на главном и `ImportMenuAction`).
Всё это уже кликабельно; не хватает **фокуса, подсветки и стартового фокуса** в дровере/диалогах/списках.

## §4 Технический подход к D-pad в Compose (без новых зависимостей)

Опора — штатные API `androidx.compose.ui.focus` и `androidx.compose.ui.input.key` (уже в
`implementation(libs.androidx.compose.ui)`), `androidx.compose.foundation.focusable`, `LazyColumn/LazyRow`
(D-pad-скролл встроен), `HorizontalPager`/`ScrollableTabRow` (стрелки работают), `BackHandler` (уже есть).
Leanback **не нужен**; `res/layout` не нужен; новых зависимостей не добавляем.

Новые файлы (префикс `Dpad`/`Home`, **не** `Tv*` — чтобы не конфликтовать с `ui/tv/**` из T12):

1. `ui/compose/Dpad.kt` — примитивы:
   - `data class DpadFocusStyle` / `Modifier.dpadFocusable(interactionSource?, onClick, onLongClick?)` =
     `focusable()` + `onFocusChanged { … }` (хранить `isFocused` в `LocalDpadFocus`-совместимом состоянии) +
     `onPreviewKeyEvent { Key.DirectionCenter/Key.Enter/Key.NumPadEnter (KeyEventType.KeyUp) → onClick(); true }`
     + `border(2.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(...))` при фокусе;
   - `rememberDpadFocusRequester(key)`: `FocusRequester` + `LaunchedEffect(key) { runCatching { fr.requestFocus() } }`
     (защита от «не attached» при первом кадре);
   - `Modifier.dpadInitialFocus(fr)`.
   - чистая (без android-зависимостей) функция `dpadKeyToIntent(keyCode: Int?): DpadIntent` и
     `DpadIntent { Toggle, Up, Down, Left, Right, Ok, Back, None }` — тестируемая в JVM.
2. `ui/compose/DpadBackPolicy.kt` — чистая функция `resolveBack(BackContext): BackAction`
   (`BackAction { CloseOverlay(диалог/поиск/меню), CloseDrawer, FocusToggle, MoveTaskToBack }`) +
   тесты (JVM). `MainActivity` остаётся владельцем `moveTaskToBack`.
3. `ui/main/MainDpadNavigation.kt` (или расширение `MainScreen.kt`) — карта «главный экран»:
   `focusRequester` на FAB (`MainBottomBar`), на кнопку `⋮`/`+`/меню в `MainTopBar`, на `GroupTabBar` и на
   первую строку `LazyColumn`; `LaunchedEffect(Unit)` → стартовый фокус на FAB; `onPreviewKeyEvent` для Back
   (через `BackHandler(enabled = …)` из `MainActivity`, где уже есть `BackHandler`).
4. `ui/main/HomeGate.kt` + `ui/main/HomeScreen.kt` — см. T11-8 (опциональный стартовый экран).
5. `ui/compose/Dialog.kt` — добавить `FocusRequester` на первый элемент (`SelectListDialog`, `InputDialog`,
   `QRCodeDialog`: фокус на «Отмена»/первое поле) — по образцу `ConfirmDialog`.
6. `ui/compose/SettingsItem.kt`, `ui/main/MainServerItemRow.kt`, `ui/main/MainDrawer.kt`,
   `ui/main/MainGroupTab.kt`, `ui/subscription/SubSettingActivity.kt`, `ui/server/ServerEditorScaffold.kt` —
   заменить `Modifier.clickable { … }` на `Modifier.dpadFocusable { … }` (или добавить подсветку фокуса),
   `IconButton` оставить (они focusable), но задать `FocusRequester` первому элементу списка/панели.

Что **не** делаем: не трогаем `V2RayVpnService`/`V2rayConfigManager`/`V2RayServiceManager`-подобные слои,
не заводим `layout-xml`/`*Binding`/`BaseActivity`/RecyclerView-адаптеры, не вводим `DIAG`, не пишем `println(`,
не вводим `POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, не меняем порядок правил/порты.

Ограничения, которые надо принять как есть:
- `DropdownMenu` (меню `+` и `⋮`) — **отдельное окно-попап**: D-pad внутри него навигируется (пункты —
  `DropdownMenuItem`), но начальный фокус надо ставить явно (`FocusRequester` на первом пункте), а обвязка
  T10 в этот момент даёт `focus_pkg=None` (D-1 в отчёте 69) → проверка «открыть Nearby с пульта» на устройстве
  должна идти по `ui_dump`/`app_status`, без последующих тапов обвязкой по попапу. Альтернатива — пункт
  Nearby в дровере (T11-4), где попапа нет.
- `MainBottomBar` целиком кликабелен (`TestCurrentServer`) — при D-pad он становится лишней остановкой фокуса;
  в T11-3 либо снять с него фокус (`focusProperties { canFocus = false }`), либо оставить как есть (решение
  владельца, §9 Q-6).
- `BackHandler { moveTaskToBack(false) }` на главном: с пульта `KEYCODE_BACK` **свернёт приложение**. Нужна
  двухступенчатая политика (T11-6, §9 Q-1).
- `onKeyDown(KEYCODE_BUTTON_B)` в `MainActivity` надо свести к той же политике (одна точка правды).

## §5 План этапа 2 — `T11-1 … T11-12`

Пометка P0 — обязательный минимум владельца, P1 — желательно, P2 — за пределами задачи.

### P0 (минимум: VPN с пульта + Nearby + группы/подписка)

**T11-1 (P0). Расширить обвязку T10 пятью DPAD-клавишами.**
Файлы: `scripts/ui/app_ui.py` (`ALLOW_KEYS`, `DENY_KEYS`), `scripts/ui/app_ui_mcp.py` (описание инструмента
`key`, enum подтягивается из `ALLOW_KEYS`), `scripts/ui/test_app_ui.py`.
Суть: перенести `dpad_up/dpad_down/dpad_left/dpad_right/dpad_center` из `DENY_KEYS` в `ALLOW_KEYS` с кодами
19/20/21/22/23; `DENY_KEYS` (home/recents/power/sleep/volume/media/…) не трогать; существующие проверки
`_precheck` (foreground==`com.v2ray.ang.fdroid`, Awake, без keyguard) и запись в `tmp-agents/ui-harness.log`
сохраняются; в `key()` предупреждение о смене foreground печатается как раньше; CLI `key dpad_center`.
Тесты: `key("dpad_center")` → `ok:true`, `keycode:23`, ввод отправлен, строка в журнале; `key("home")` →
`key_not_allowed: KEYCODE_HOME`; `dpad_*` отсутствуют в `DENY_KEYS`; CLI `key dpad_up` код 0; guard-отказ
для `dpad_center` на чужом foreground.
Обоснование безопасности: это не тап по координатам и не выход из приложения; запрет T10 касался
`input tap/swipe/text` и `HOME/RECENTS/POWER`.

**T11-2 (P0). Примитивы фокуса `ui/compose/Dpad.kt` (+ `DpadBackPolicy.kt`).**
Файлы: новые `ui/compose/Dpad.kt`, `ui/compose/DpadBackPolicy.kt`.
Суть: `Modifier.dpadFocusable(onClick)`, подсветка фокуса в цветах темы (`secondary`/`colorFabActive`),
`rememberDpadFocusRequester`, чистые `dpadKeyToIntent`/`resolveBack`.
Тест: JVM `ui/compose/DpadKeyMapperTest.kt` (коды 19-23/66/4 → интенты), `DpadBackPolicyTest.kt`.

**T11-3 (P0). «Треугольник» (FAB) — фокус, стартовый фокус, OK, подсветка.**
Файлы: `ui/main/MainBottomBar.kt`, `ui/main/MainScreen.kt`, `ui/main/MainActivity.kt`.
Суть: `focusRequester` на FAB + `onPreviewKeyEvent` → `MainAction.ToggleService`; рамка фокуса
(`border`, `colorFabActive` при `isRunning`); `LaunchedEffect(Unit)` → стартовый фокус на FAB (когда нет
открытых диалогов/дровера); сохранить `Animatable rotationAnim`; снять фокус с кликабельного столбца статуса
(или оставить осознанно — §9 Q-6).
Тест: JVM-тест маппера + устройство (этап 3, пункты 5-7 §8).

**T11-4 (P0). Nearby с пульта.**
Файлы: `ui/main/MainTopBar.kt` (`FocusRequester` на `IconButton(+)` и на первом `DropdownMenuItem`),
`ui/main/MainImportMenu.kt` (первый пункт/`Nearby` — `FocusRequester`), `ui/main/MainDrawer.kt`
(+ пункт «Nearby» в дровер — без попапа, как надёжный путь).
Суть: с главного `DPAD_UP/RIGHT` → «+» → OK → в попапе `DPAD_DOWN` до «Nearby» → OK →
`MainAction.OpenNearbyShare` → `NearbySharingActivity`; Back внутри — существующий `BackHandler { finish() }`.
Тест: устройство (§8 п.8), JVM не требуется.

**T11-5 (P0). Группы «Моя» и подписка с пульта.**
Файлы: `ui/main/MainDrawer.kt` (стартовый фокус при открытии → первый пункт «Подписки»),
`ui/main/MainGroupTab.kt` (фокус на `Tab`, подсветка), `ui/main/MainServerItemRow.kt` (подсветка фокуса
у `Row`), `ui/subscription/SubSettingActivity.kt` (фокус на первой строке, `IconButton` и `Switch`
остаются focusable), `ui/compose/SettingsItem.kt` (подсветка фокуса строк), `ui/subscription/SubEditActivity.kt`
(стартовый фокус на первом поле/сохранить).
Суть: `DPAD_CENTER` на «Открыть меню навигации» → дровер → `DPAD_DOWN` до «Подписки» → OK →
`SubSettingActivity` (Tab: `MainDestination.Subscriptions`); там — строка подписки, «Изменить» → `SubEditActivity`.
Тест: устройство (§8 п.9-10); JVM — на `resolveBack`/маппер.

### P1 (фокус по всему UI, Back-логика, новый стартовый экран)

**T11-6 (P1). Политика `Back` на главном + сведение `onKeyDown(KEYCODE_BUTTON_B)`.**
Файлы: `ui/main/MainActivity.kt` (`BackHandler(enabled = …)` по `DpadBackPolicy`), `ui/compose/DpadBackPolicy.kt`.
Суть: приоритет — 1) открытый диалог/поиск/меню → закрыть (это делает Compose сам); 2) дровер → закрыть;
3) фокус не на треугольнике → вернуть фокус на треугольник; 4) `moveTaskToBack(false)` (как сейчас) — то есть
«назад» с главного с пульта сначала возвращает к треугольнику, и только повторный Back сворачивает приложение;
`onKeyDown(KEYCODE_BUTTON_B)` вызывает ту же функцию.
Тест: JVM `DpadBackPolicyTest` (все 4 перехода + вложенность), устройство (§8 п.11).

**T11-7 (P1). Фокус/подсветка по всем экранам и диалогам.**
Файлы: `ui/compose/Dialog.kt` (`SelectListDialog`, `InputDialog`, `QRCodeDialog` — стартовый `FocusRequester`),
`ui/compose/SettingsItem.kt`, `ui/settings/SettingsActivity.kt`, `ui/subscription/SubSettingActivity.kt`
(+`SubSettingDialogs.kt`), `ui/server/ServerEditorScaffold.kt`, `ui/server/ServerSmartPoolActivity.kt`,
`ui/main/MainServerItemRow.kt`, `ui/AboutActivity.kt`.
Суть: тот же `Modifier.dpadFocusable`, `FocusRequester` первого элемента, `focusProperties { canFocus = false }`
там, где элемент не должен ловить фокус (заголовки/подписи).
Тест: устройство (обход 4-5 экранов), скриншоты фокуса; JVM — не требуется.

**T11-8 (P1). Опциональный стартовый экран: большой анимированный треугольник + селектор SmartPool.**
Решение — **вариант (б): экран внутри `MainActivity`**, не новая активити. Обоснование:
- (а) отдельная `Activity` с `LEANBACK_LAUNCHER` даст второй значок в ТВ-лончере и потребует дублировать
  навигацию/`settingsActivityLauncher`/`profileEditorLauncher` (они объявлены в `MainActivity`), плюс
  `launchMode="singleTask"` у `MainActivity` и чужие интенты; `MainActivity` уже ТВ-точка входа;
- (б) внутри `MainActivity`: `ui/main/HomeGate.kt` — флаг из MMKV (например `AppConfig.PREF_…` + `MmkvManager`,
  значение по умолчанию — выкл; на ТВ включается в настройках или по флагу `uiMode`/`UiModeManager`),
  при включённом флаге `ScreenContent()` сначала рисует `HomeScreen`: большой `Canvas`/`Box`-треугольник
  (play/stop, `Animatable` rotation/scale, цвета `colorFabActive`/`colorScheme.secondary`/`surface`),
  `dpadFocusable` + стартовый фокус, под ним — список профилей `EConfigType.SMART_POOL`
  (`MmkvManager.decodeServerList(SmartPoolConstants.SMART_POOL_GROUP_ID)`, `remember`, без чтения MMKV в
  композабле — через ViewModel/`remember{}`-инициализацию как в `ServerSmartPoolActivity`), выбор =
  `MainAction.SelectServer(guid)` → `setSelectServer`; `DPAD_DOWN` — к селектору, `DPAD_CENTER` — вкл/выкл VPN,
  кнопка/пункт «Открыть приложение» → `MainScreen`. Работает и мышью/тачем (обычные `clickable`).
  Тест: JVM `HomeGateTest` (чистая функция «флаг+состояние → какой экран»), устройство — по выбору владельца.
- (в) ничего нового — только фокус: минимальный объём, но владелец просил «треугольник большой и красивее»
  и «селектор смартпулов», поэтому (в) — только как откат, если (б) не понравится на устройстве.

### P2

**T11-9 (P2).** Полная TV-поддержка (роутинг, бэкап, логкат, редакторы «как для ТВ») — **не делать**:
у апстрима это уже есть (`ui/tv/**`), T12 принесёт; T11 ограничивается фокусом.
**T11-10 (P2).** Дополнительные клавиши пульта/геймпада (`KEYCODE_BUTTON_A/B`, `KEYCODE_MEDIA_PLAY_PAUSE`) —
только по решению владельца (§9 Q-4).
**T11-11 (P2).** Документация: `docs/WORKFLOW.md` (раздел про пульт/D-pad и правило «dpad — только через
обвязку»), `AGENTS.md`, `docs/HANDOFF.md`.
**T11-12 (P2).** Если владелец попросит «новый экран» в варианте (а) — переделать T11-8 под отдельную
`Activity` + манифест; сейчас не планируется.

## §6 Риски и инварианты (что нельзя ломать)

| # | Инвариант | Как проверять |
|---|---|---|
| R1 | **Порядок правил маршрутизации**: `socks-10807` (индекс 0) → Gist-блэклист → `in-3000X → out-3000X` → T3-паки → `PRIVATE_IP_LIST` | T11 не трогает `core/CoreConfig*Builder`, `smartpool/**`; `git diff` по этим файлам пуст |
| R2 | **Порты**: 10807 (socks-in), 10808 (socks-out), 29998/30001+ и прочие — не менять | `git diff` по `AppConfig.kt`, `SettingsManager.kt`, `smartpool/SmartPoolConstants.kt` пуст; на приёмке `/status` пула и 10808 → 204 |
| R3 | **SmartPool-логика** (`SmartPoolManager`, `SmartPoolConfigBuilder`, `SmartPoolDispatcher`, `SmartPoolStatusServer`, «⚡ Smart Pool» группа) не меняется | T11 только читает список профилей для селектора (UI-слой) |
| R4 | **Никаких правил-имён**: `POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL` не появляется | греп изменённых файлов |
| R5 | **Clean-core**: нет `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеров, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `DIAG` (даже в комментариях/логах), `VpnService.protect()`, `println(` в новом Kotlin; UI только Compose | греп по изменённым файлам (команды — §7) |
| R6 | **Новых зависимостей нет**: `leanback`, `compose-ui-test`, `appcompat`-дополнения, `ConstraintLayout` не добавляются (`gradle/libs.versions.toml`, `app/build.gradle.kts` не меняются) | `git diff -- gradle app/build.gradle.kts` пуст |
| R7 | **Правило T10 «тапы только через обвязку»**: `input tap/swipe/text`, `input keyevent HOME/RECENTS/POWER`, `am start` чужих пакетов — запрещены; `dpad_*` — не тап по координатам, но и они идут **только** через `v2rayng_ui__key`/`app_ui.py key` с guard'ом | журнал `tmp-agents/ui-harness.log`, отсутствие сырого `adb shell input` в отчётах |
| R8 | **Guard обвязки** (`foreground == com.v2ray.ang.fdroid`, `Awake`, без keyguard/шторки) не ослабляем; `DENY_KEYS` сохраняет home/recents/power/sleep/volume/media/search/call/endcall | тесты `test_app_ui.py` (регресс); `git diff scripts/ui/app_ui.py` — только 5 кодов |
| R9 | **Тач-UI и мышь не деградируют**: `Modifier.dpadFocusable` = `focusable()` + `clickable`-семантика; нельзя заменять `clickable` на `focusable` без `onClick` (иначе пропадут тапы/ripple) | ручной тап обвязкой по тем же элементам на приёмке; Compose-индикация |
| R10 | **`Back`**: `BackHandler { moveTaskToBack(false) }` остаётся последним шагом политики; выход из приложения только явным Back на корне; `KEYCODE_BUTTON_B` (`onKeyDown`) ведёт себя так же | §8 п.11; JVM `DpadBackPolicyTest` |
| R11 | **`isRunning` / выбранный сервер / перезапуск службы**: с пульта `ToggleService` идёт тем же путём `handleFabAction()` → `requestServiceStart()` → `VpnService.prepare`; `SelectServer` — через `setSelectServer` → `LauncherManager.restartService` | §8 п.6-7; `/status` пула, 10808 |
| R12 | **Попап-меню (D-1 из T10)**: при открытом `DropdownMenu` обвязка видит `focus_pkg=None` и отказывает (`focus_mismatch`). Не «лечить» ослаблением guard'а в T11 — Nearby дублируется в дровере (T11-4) | §9 Q-6; журнал |
| R13 | **Конфликт с T12**: апстрим уже содержит `ui/tv/**` (Compose-TV, `DpadFocus.kt`, `TvMainActivity`, …). T11 не создаёт файлов `ui/tv/**`, `Tv*`, `DpadFocus*`, не переписывает `MainScreen` целиком | `git diff --stat` T11 не пересекается с `ui/tv/**`; при T12 эти файлы будут новыми из апстрима |
| R14 | **Никаких `configChanges`/`supports-screens`/`gamepad`-правок** без нужды; манифест в T11 не трогаем (кроме варианта (а) T11-8, который отклонён) | `git diff -- AndroidManifest.xml` пуст |
| R15 | **`SmartPool`-селектор** (T11-8) читает MMKV не в композабле: список профилей берётся в активити/`remember{}`-инициализации (как в `ServerSmartPoolActivity`), иначе рекомпозиция будет читать диск | код-ревью; `SmartPool`-тесты не затронуты |
| R16 | **Производительность фокуса в `LazyColumn`+`ReorderableItem`**: не добавлять `focusRequester` на каждый элемент списка (только на первый/выбранный) | код-ревью |

## §7 План проверки

### 7.1 JVM-тесты (новые наборы; JUnit5, `app/src/test/java/com/v2ray/ang/…`)

- `ui/compose/DpadKeyMapperTest.kt` — `dpadKeyToIntent`: 19→Up, 20→Down, 21→Left, 22→Right, 23→Ok,
  66 (Enter)→Ok, 4 (Back)→Back, прочие/null→None (≥6 кейсов).
- `ui/compose/DpadBackPolicyTest.kt` — `resolveBack(BackContext)`: диалог/поиск открыт → закрыть;
  дровер открыт → закрыть; фокус не на треугольнике → `FocusToggle`; корень → `MoveTaskToBack`;
  вложенность (дровер+фокус) и порядок (≥6 кейсов).
- `ui/main/HomeGateTest.kt` (если T11-8 берётся) — `shouldShowHome(flag, hasOverlay, isRunning)` и
  `smartPoolOptions(profiles)` (фильтр `configType == SMART_POOL`, пустой список → «нет пулов») (≥5 кейсов).
- Пробег: `.\gradlew.bat :app:testFdroidDebugUnitTest` (или общая команда из `AGENTS.md` — этап 2 возьмёт
  точную из `docs/WORKFLOW.md`); все существующие наборы (`QuickTileResolverTest`, `SmartPoolRoutingPlanTest`
  и прочие ~80 файлов) должны остаться зелёными.

Compose UI-тестов **не будет**: `app/src/androidTest` отсутствует, `androidx.compose.ui:ui-test-junit4` не
подключён, а добавлять зависимость запрещено (Q-7).

### 7.2 Обвязка (`scripts/ui/`) — расширение на 5 клавиш

- `app_ui.py`: `ALLOW_KEYS = {"back":4, "enter":66, "del":67, "tab":61, "end":123, "dpad_up":19,
  "dpad_down":20, "dpad_left":21, "dpad_right":22, "dpad_center":23}`; из `DENY_KEYS` убрать только эти
  пять имён (остальные — home/recents/app_switch/power/sleep/wakeup/menu/volume_*/media_*/camera/search/
  call/endcall — остаются); `key()` не меняется (normalize → deny → allow → `_precheck` → `input keyevent` →
  `status()` → `_finish`, журнал JSONL, `warn` при смене foreground); CLI `app_ui.py key dpad_center` работает
  без правок парсера (позиционный `name`).
- `app_ui_mcp.py`: описание инструмента `key` (перечислить `dpad_up|down|left|right|center` и оговорку
  «не тап по координатам»), `enum` в схеме уже берётся из `app_ui.ALLOW_KEYS.keys()`; `_call_key` без правок.
- `test_app_ui.py` (+≥8 кейсов): `dpad_center` ok/keycode 23 + строка в журнале; `dpad_up/down/left/right`
  → 19/20/21/22; `_precheck`-отказ для `dpad_center` при чужом foreground (`foreground=com.android.settings`,
  ввод не отправлен — `assert_no_input`); `key("home")` по-прежнему `key_not_allowed: KEYCODE_HOME`;
  CLI `app_ui.main(["key","dpad_up"])` → код 0, одна JSON-строка; CLI `key home` → код 2; `DENY_KEYS` не
  содержит `dpad_*`; `ALLOW_KEYS` содержит 10 имён.
- Пробег: `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"`
  (сейчас 83 теста, ожидается ≥91, 0 failures).

### 7.3 Линт и статика

- `.\gradlew.bat :app:lintFdroidDebug` (в отчётах 62/63: 0 error / 289 warning) — новых ошибок быть не должно.
- Clean-core грепы по изменённым файлам (`git diff --name-only` + новые файлы), без учёта регистра:
  `res/layout`, `Binding`, `BaseActivity`, `RecyclerView`, `V2RayVpnService`, `V2rayConfigManager`,
  `V2RayServiceManager`, `POLICYGROUP|policyGroup`, `DIAG`, `\.protect\(`, `println\(`, `leanback` → 0.
- `git diff --stat` : `gradle/`, `app/build.gradle.kts`, `AndroidManifest.xml`, `core/`, `smartpool/` — пусто.
- PowerShell: без `2>&1`; `Get-ChildItem -Recurse -Include *.kt | Select-String -Pattern …`;
  `-Encoding UTF8` при записи файлов; Python — `C:\Python314\python.exe`.

## §8 Чек-лист этапа 3 (устройство `ca8fcf7`; всё — через `v2rayng_ui__*`/CLI обвязки)

Исходное состояние: телефон в VPN-режиме с пулом `Overseas Auto`; **физический пульт к устройству НЕ
подключён** — D-pad эмулируется обвязкой (`input keyevent 19-23`) и потому проверяется только «как клавиатура».

1. `app_status` → `foreground == com.v2ray.ang.fdroid`, `safe_to_tap: true`, экран Awake; `focus_app()`.
2. Регресс T10: `key("home")`/`key("recents")`/`key("power")` → `key_not_allowed: KEYCODE_*`;
   `tap(500,500)` → `bad_args` (сырые координаты по-прежнему запрещены).
3. Новое: `key("dpad_center")` → `ok: true`, `keycode: 23`, в `tmp-agents/ui-harness.log` строка
   `tool=key`, `args.key=dpad_center`, `foreground_before/after == com.v2ray.ang.fdroid`.
4. `ui_dump` + `screenshot` сразу после `focus_app()` → стартовый фокус виден на «треугольнике»
   (рамка/подсветка в `colorFabActive`/`secondary`); зафиксировать координаты/подпись кнопки
   (`Запустить службу` / `Остановить службу`).
5. `key("dpad_down")` / `key("dpad_up")` → фокус уходит на топбар/группы и возвращается (2 скриншота,
   свежий `ui_dump` перед каждым шагом).
6. VPN выключение с пульта: `key("dpad_center")` на «треугольнике» (когда `isRunning=true`) →
   `ui_dump`: статус «Нет соединения»; HTTP-проба 10808 → closed; `app_status` наш.
7. VPN включение с пульта: `key("dpad_center")` ещё раз → `ui_dump`: статус «Подключено»;
   `/status` пула HTTP 200, `pool.total > 0`; `CoreVpnService isForeground=true`; 10808 SOCKS → 204;
   10807 → 204 (порты не тронуты).
8. Nearby с пульта: `dpad` до «Добавить профиль» (`+`) → `key("dpad_center")` → попап-меню (учёт D-1:
   `ui_dump` увидит «Всплывающее окно»; `app_status` может дать `focus_pkg=None` — это не FAIL); затем
   `dpad` до пункта «Nearby» → `key("dpad_center")` → `app_status`: `NearbySharingActivity`; `ui_dump`:
   кнопки «Отправить»/«Принять»; `key("back")` → снова `MainActivity`. Альтернативный путь: «Открыть меню
   навигации» → «Nearby» в дровере → `dpad_center`.
9. Дровер/группы: `dpad` до «Открыть меню навигации» → `dpad_center` → `ui_dump`: пункты дровера;
   `dpad_down` до «Подписки» → `dpad_center` → `app_status`: `SubSettingActivity`; `ui_dump`: список подписок.
10. Подписка: в `SubSettingActivity` `dpad` до строки подписки (или «+»/«Изменить») → `dpad_center` →
    `SubEditActivity`; `ui_dump` показывает поля; **ничего не сохранять**; `key("back")` ×2 → главный.
11. Back-политика на главном: при фокусе НЕ на треугольнике `key("back")` → фокус возвращается на
    треугольник, foreground остаётся наш (`app_status`); повторный `key("back")` → `moveTaskToBack`
    (приложение свёрнуто, `foreground` меняется — это ожидаемо); `focus_app()` возвращает.
12. Негатив guard'а с D-pad: открыть чужой пакет (`am start -a android.settings.SETTINGS` — только как
    негатив T10), затем `key("dpad_center")` → `ok:false`, `key_not_allowed`/`focus_mismatch`, ввода нет,
    `mCurrentFocus` до/после один и тот же; `focus_app()` возвращает.
13. Журнал: `tmp-agents/ui-harness.log` содержит ≥10 строк `tool=key` с `dpad_*`; ни одной строки `input tap`/
    сырых координат; ошибок записи журнала нет.
14. Стабильность/уборка: `FATAL EXCEPTION` в logcat — 0; служба/VPN живы; 10807/10808 живы;
    `adb forward --remove-all`; clean-core грепы по изменённым файлам — 0; `git status --short` — только
    отчёты/state/trace; устройство оставлено в VPN-режиме с пулом `Overseas Auto`.
15. **НЕ ПРОВЕРЕНО (фиксируется честно):** реальный физический пульт (нет в устройстве) — долгое нажатие,
    автоповтор D-pad, `KEYCODE_BUTTON_B`/`KEYCODE_BUTTON_A` геймпада, поведение на ТВ-боксе/`leanback`-лончере,
    системный диалог согласия VPN и рантайм-разрешения с пульта, приём Nearby без камеры. Если владелец
    подключит пульт — повторить пп. 3-11 вживую; без пульта ограничиваемся эмуляцией и пометкой «НЕ ПРОВЕРЕНО».

## §9 Открытые вопросы (с рекомендациями)

- **Q-1. Поведение `Back` на главном.** Сейчас `BackHandler { moveTaskToBack(false) }` и
  `onKeyDown(KEYCODE_BUTTON_B)` сразу сворачивают приложение. Рекомендация: двухступенчатый Back
  (диалог/дровер → фокус на треугольник → `moveTaskToBack`), см. T11-6. Владельцу подтвердить, что
  «назад с пульта на главном» = сначала возврат к треугольнику.
- **Q-2. Новый стартовый экран: да/нет.** Рекомендация: вариант (б) — экран внутри `MainActivity` за
  флагом MMKV (`HomeGate`), по умолчанию выключен; владелец включает в настройках (или флаг ставится на
  ТВ-устройстве). Плюсы: нет второй точки входа/дубля лаунчеров, тач и мышь работают, навигация и
  лаунчеры `MainActivity` переиспользуются. Минусы: правка `MainActivity`/`MainScreen` (флаг и ветка рендера).
- **Q-3. Расширение обвязки `dpad_*`.** Пять кодов сейчас **явно** в `DENY_KEYS`. Рекомендация: перенести в
  `ALLOW_KEYS` (19/20/21/22/23), guard и журнал без изменений; это осознанное изменение политики T10 —
  нужно «да» владельца. Никаких других клавиш не открываем.
- **Q-4. Нужны ли `KEYCODE_BUTTON_B`/`KEYCODE_BUTTON_A`/`KEYCODE_MEDIA_*`.** Рекомендация: нет;
  `KEYCODE_BUTTON_B` уже обрабатывается в `MainActivity.onKeyDown` и остаётся (одна функция с Back).
- **Q-5. Системный диалог разрешения VPN при первом запуске.** С пульта навигируется системой, но обвязка
  в него не заходит (правило T10), а с T11 он не решается. Рекомендация: не трогать; на `ca8fcf7` разрешение
  уже выдано; в чек-листе §8 п.7 исходим из этого.
- **Q-6. Кликабельный столбец статуса в `MainBottomBar` (`TestCurrentServer`).** С D-pad он становится
  остановкой фокуса. Рекомендация: `focusProperties { canFocus = false }` (тап мышью/пальцем сохраняется).
- **Q-7. Compose UI-тесты.** `androidTest` отсутствует, `compose-ui-test` не подключён. Рекомендация:
  не добавлять зависимость в T11; проверка — JVM-тесты чистых функций + этап 3 на устройстве.
- **Q-8. Nearby: попап-меню или дровер.** Из-за D-1 (попап → `focus_pkg=None`) обвязка не сможет пройти
  попап. Рекомендация: дублировать «Nearby» пунктом в дровере (T11-4) и оставить пункт в меню `+`.
- **Q-9. Конфликт с апстримным TV-UI (T12).** В `upstream/master` уже есть `ui/tv/**` с `DpadFocus.kt` и
  `TvMainActivity`. Рекомендация: T11 держать минимальным и в своём пакете (не `ui/tv`, не `Tv*`); владельцу
  решить, не стоит ли TV-полировку после T11 вообще отложить до T12 и не дублировать.
- **Q-10. Что именно значит «в группы Моя зайти».** В этом UI «Мои группы» = вкладки-подписки `GroupTabBar`
  + экран «Подписки» (`SubSettingActivity`). Рекомендация: считать покрытым оба пути (T11-5); если владелец
  имел в виду другое (например, переименование/создание локальной группы), уточнить на этапе 2.

## §10 Состояние для следующего агента

- **Прочитано (полностью):** `AndroidManifest.xml`; `ui/main/{MainActivity,MainScreen,MainTopBar,MainBottomBar,
  MainDrawer,MainGroupTab,MainGroupManager,MainViewModel,MainActionHandler,MainImportMenu,MainServerItemRow,
  MainServerPager,MainContract,MainDialogs,NearbySharingActivity,NearbySharingScreen}.kt`;
  `ui/compose/{Components,Dialog,Menu,SettingsItem,Theme}.kt`; `ui/base/{BaseComponentActivity,
  HelperBaseComponentActivity}.kt`; `ui/settings/SettingsActivity.kt`; `ui/subscription/SubSettingActivity.kt`;
  `ui/server/{ServerSmartPoolActivity,SmartPoolUiState}.kt`; `core/LauncherManager.kt`;
  `scripts/ui/app_ui.py` (ключевые места: `ALLOW_KEYS`/`DENY_KEYS`/`key()`/CLI), `scripts/ui/app_ui_mcp.py`
  (описание `key`, enum), `test_app_ui.py` (фрагмент про `key home`), `docs/state/t10.md`,
  `docs/reports/` (список 64..69), `gradle/libs.versions.toml` (грепом).
- **Просмотрено грепом:** `KEYCODE_DPAD|onKeyEvent|Key.Direction|focusRequester` по `src/main` — пусто, кроме
  `Components.SearchInputField` и `Dialog.ConfirmDialog`; `upstream/master` — `ui/tv/**` (TV UI Batch 1-8),
  `214` коммитов впереди, `res/layout` в апстриме — 1 файл.
- **Не читалось (не нужно для плана):** `ui/subscription/SubEditActivity.kt` целиком (только грепы),
  `SubMimicrySection.kt`, `AutoGroupRulesScreen.kt`, `SettingsUiGroups.kt`, `ServerEditorScaffold.kt`
  (по имени/структуре), `SmartPoolManager`/`core/**`/`smartpool/**` — не трогаем.
- **Сделано в этапе 1:** только этот отчёт (`docs/reports/70-t11-dpad-remote-recon.md`),
  `tmp-agents/trace-70.md`, `docs/state/t11.md`. Код/манифест/скрипты обвязки **не менялись**,
  `gradle`/`adb` не запускались, устройство не трогалось, коммитов нет.
- **Что осталось (этап 2, отчёт 71):** `T11-1` (обвязка, 5 клавиш + тесты) → `T11-2` (`Dpad.kt`,
  `DpadBackPolicy.kt` + JVM-тесты) → `T11-3` (FAB/треугольник) → `T11-4` (Nearby) → `T11-5` (дровер/группы/
  подписка) → `T11-6` (Back-политика) → `T11-7` (фокус по экранам/диалогам) → `T11-8` (HomeGate + HomeScreen,
  решается по Q-2). Перед этапом 2 владельцу: ответы на Q-1, Q-2, Q-3, Q-8, Q-9.
- **Следующий номер отчёта — 71** (этап 2 T11), затем 72 (приёмка на `ca8fcf7`).
- **Напоминание для этапа 3:** все действия на устройстве — только через `v2rayng_ui__*` или CLI
  `scripts\ui\app_ui.py`; при `ok:false` — остановиться и записать причину; сырой `adb shell input` не
  использовать; `docs/sub.md` не читать.

