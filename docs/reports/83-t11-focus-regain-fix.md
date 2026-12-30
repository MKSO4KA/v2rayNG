# Отчёт 83 — этап 2 T11-м: мини-фикс №5 (D2 сц. 3, Н2 дровер, Н3 лог, Н4 FAB)

Ветка `clean-core`, HEAD `494b701d`, дерево до правок чистое. Устройство `ca8fcf7` не трогалось,
коммитов и пушей нет. Правки: `HomeGate.kt`, `HomeScreen.kt`, `MainDrawer.kt`, `MainBottomBar.kt`
и два теста. `MainScreen.kt` не понадобился.

## §1. Что изменено

### 1.1. D2 сц. 3 — стартовый фокус HomeScreen после сворачивания и возврата (TV)

Причина (разбор по байткоду `ui-android:1.13.0`, подробно в §5): цепочка
`FocusRequester.requestFocus(FocusDirection.Enter)` → `FocusTargetNode.requestFocus-3ESFkO8(int)` →
`FocusTransactionsKt.performRequestFocus(node)` имеет **два** ранних выхода с `false`:

1. `FocusTraversalKt.isOccludedByInteractionBarrier(node)` (в этом экране барьеров нет);
2. `activeFocusTargetNode == null` (а это и есть состояние после `AndroidComposeView.onFocusChanged(false)`
   → `FocusOwner.releaseFocus()`, которое и происходит при сворачивании) **и** `requestOwnerFocus(node)`
   вернул `false`; `requestOwnerFocus` → `FocusOwnerImpl.requestOwnerFocus` →
   `AndroidComposeView.requestOwnerFocus-7o62pno` → если `isFocused()`/`hasFocus()` ложны, спрашивает
   фокус **Android-вида** (`ViewGroup.requestFocus(130, null)`), а `AndroidComposeView.requestFocus(int, Rect)`
   идёт в `requestFocusCurrent` → `focusOwner.focusSearch(Enter, null, …)` и возвращает `false`, когда
   Compose-владелец не находит цель (то есть ровно когда он без активного узла).

То есть после сворачивания окно возвращается **без** фокуса Android-вида у `AndroidComposeView`, и каждый
следующий `requestFocus` из `FocusRequester` отбивается на этом же шаге — отсюда 81 отказ за 20 с при
`windowFocused=true` и пустой карте фокуса (отчёт 82 §3.1).

Фикс (минимальный, без новых зависимостей):

- `HomeScreen.kt`:
  - `LocalFocusManager.current` и `LocalView.current` берутся в композиции;
  - на старте окна сторожа — `focusManager.clearFocus(force = true)` (сбрасывает «фантомный»
    активный узел, которого уже нет; при пустом фокусе это no-op — `FocusOwnerImpl.clearFocus` сразу
    возвращает `true`);
  - в каждой пробе сторожа, **до** запроса Compose-фокуса: `if (!view.hasFocus()) view.requestFocus()` —
    возвращает Android-фокус самому `AndroidComposeView` (`View.requestFocus()`, без `focusSearch`), без
    которого `performRequestFocus` отказывает (см. выше);
  - проба идёт по стратегиям через `probeStartFocus` (`HomeGate.kt`): сначала
    `toggleFocusRequester.requestFocus(FocusDirection.Enter)` (проверка результата), при отказе —
    `focusManager.moveFocus(FocusDirection.Enter)`, затем `focusManager.moveFocus(FocusDirection.Next)`.
    `moveFocus` идёт путём событий D-pad, а он в той же сцене работал (отчёт 82 §2 п. 11: `dpad_down`
    ставил рамку на строку пула) — то есть даёт фокус даже тогда, когда реестр `FocusRequester` отбит;
  - сторож тот же (`watchStartFocus`, 20 с / 250 мс), гварды `shouldProbeStartFocus` те же — фокус
    не крадётся ни у пользователя, ни у неактивного окна.
- `HomeGate.kt`: `StartFocusOutcome`, `probeStartFocus`, `StartFocusStats` (+ `plus`), `startFocusLogLine` —
  чистая логика пробы и сборки строки лога (покрыта тестами).

### 1.2. Детализация `[HomeFocus]` в `/log`

Строка стала:
`[HomeFocus] start focus: probes=N, requestAccepted=N, moveFallbacks=N, focused=[…], windowFocused=true|false, viewFocused=true|false, N ms since the request started`.
Этап 3 по ней отличит «`FocusRequester` отбивает» (`requestAccepted=0, moveFallbacks=N`) от «запрос принят,
но фокус не сел» (`requestAccepted≥1`, `focused=[]`) и увидит фокус Android-вида (`viewFocused`).
Формат собирает `startFocusLogLine` (тест на строку и на читаемость пустой карты — там же проверяется,
что в лог больше не попадает `SnapshotMapKeySet`).

### 1.3. Н2 — фокус уходит из открытого дровера

`MainDrawer.kt`:

- `val drawerOpen = drawerState.targetValue == DrawerValue.Open` — на каждом пункте (и на «Синхронизация
  через Nearby») `Modifier.focusProperties { canFocus = drawerOpen }`: при закрытом дровере пункты
  **не фокусируемы** (их лист остаётся в составе, поэтому D-pad с экрана за закрытым дровером в них не
  уедет — риск из отчёта 81 §6);
- границы списка: первый пункт гасит поиск вверх (`up = FocusRequester.Cancel`), последний («Синхронизация
  через Nearby») — вниз (`down = FocusRequester.Cancel`); решение вынесено в чистую `drawerItemBoundary`
  (`HomeGate.kt`), `drawerEntryCount = drawerItems.size + 1`. Теперь 5-й `dpad_down` оставляет фокус на
  последнем пункте, а не «ни на чём».

### 1.4. Н3 — `[DrawerFocus] focused=` печатает объект

`MainDrawer.kt`: `focused=${focusedItems.keys}` → `focused=${focusedItems.keys.toList()}`. У `keySet`
снапшот-карты `toString()` печатал `SnapshotMapKeySet@d206c43`; `toList()` даёт читаемое `[Subscriptions]`.

### 1.5. Н4 — стартовый фокус на FAB после `install -r` (fdroid)

`MainBottomBar.kt`: одиночный `runCatching { focusRequester.requestFocus() }` заменён на
`retryFocus(maxAttempts = FabStartFocusAttempts, delayMillis = FabStartFocusRetryMillis, shouldRetry = { !toggleFocused }) { runCatching { focusRequester.requestFocus(FocusDirection.Enter) }.getOrDefault(false) }`;
`toggleFocused` — состояние из `onFocusChanged` FAB. Тот же паттерн, что у HomeScreen: проверка результата
и повтор. Окно — `FabStartFocusAttempts = 20` × `FabStartFocusRetryMillis = 100` (1.9 с, `HomeGate.kt`).
Политика Back, возврат с HomeScreen и тап по FAB не менялись (`requestInitialFocus`, `onAction`,
`focusRequester` — те же параметры).

## §2. Поведение до/после

| Что | До (отчёт 82) | После |
|---|---|---|
| D2 сц. 3 (TV: «Свернуть приложение» → `focus --wake`) | рамки `#f97910` нет ни через 3 с, ни через ~60 с (оранжевое 1052→1212→1356→1188 px = свечение щита); `dpad_center` VPN не переключает; в `/log` `probes=81, focused=false, windowFocused=true, 20225/20239 ms` | проба возвращает Android-фокус виду, затем сбрасывает фокус владельца и спрашивает `FocusRequester`, а при отказе — `moveFocus(Enter)`/`moveFocus(Next)`; ожидание: рамка `#f97910` **5888–6060 px**, bbox `[313,133,767,587]` не позже 1.5–2 с (первая же проба сторожа — 250 мс), `dpad_center` → `desc "VPN включён"`, TV `/status` 200; в `/log` — `[HomeFocus] … focused=[toggle]` и `requestAccepted≥1` и/или `moveFallbacks≥1` |
| D2 сц. 1 и 2 (после `install -r` / `am force-stop`) | работали: 6060 px `[313,133,767,587]`, `dpad_center` → `VPN включён`, `/status` 200 | не должны измениться: сторож тот же, `clearFocus(force=true)` при пустом фокусе — no-op, `view.requestFocus()` — no-op при уже сфокусированном виде |
| Н2 (дровер, `dpad_down` ×5–6) | 5-й `dpad_down` — 0 px оранжевого на пунктах, `dpad_up`/`dpad_center` фокус не возвращают | фокус остаётся на «Синхронизация через Nearby» (рамка **8468 px** `[25,946,784,1061]`), `dpad_up` возвращает по списку вверх; закрытый дровер пункты не держат (`canFocus=false`) |
| Н3 (`/log` после открытия дровера) | `focused=androidx.compose.runtime.snapshots.SnapshotMapKeySet@d206c43` | `focused=[Subscriptions]` (имя пункта; у «Nearby» — `[nearby]`) |
| Н4 (fdroid после `install -r`) | стартового фокуса на FAB нет (0 px в боксе FAB), первое `dpad_up` — гамбургер | FAB получает фокус повтором с проверкой результата: рамка **1556 px** `[914,2208,1029,2323]` |

Как убедиться: `ui_dump` обвязки фокус не показывает (Compose) — ориентир рамка `#f97910` на `shot`
(RGB 249,121,16; площадь **вне** бокса иконки `[380,200,700,520]`) и строки `[HomeFocus]`/`[DrawerFocus]`
в `/log` (видны после подъёма VPN-сервиса, отчёт 82 §4 Н5). Для Н2 дополнительно: после 5-го `dpad_down`
на скриншоте остаётся рамка 8468 px, а `dpad_center` на «Синхронизация через Nearby» уводит в
`NearbySharingActivity`.

## §3. Тесты

Новые кейсы (JVM, без Compose и Android):

- `HomeLayoutFocusTest.kt` (25 → **33**, +8): `probeStartFocus` — успех на `FocusRequester` без вызова
  фолбэков; отказ → `MOVE_ENTER` / `MOVE_NEXT` / `NONE`; счётчики `StartFocusStats.plus` (отказ ≠ принятый
  запрос); формат `startFocusLogLine` (имена и `probes/requestAccepted/moveFallbacks/focused/windowFocused/
  viewFocused`); пустая карта печатается как `focused=[]` и **не** `SnapshotMapKeySet`; окно FAB-повтора
  (≥500 мс); повтор FAB до успеха и остановка, когда треугольник получил фокус.
- `DrawerFocusTest.kt` (7 → **10**, +3): `drawerItemBoundary` — гашение вверх на первом, вниз на последнем;
  единственный пункт гасит оба направления; средние пункты не гасят ничего.

Прогоны:

- **UNIT fdroid:** каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён, затем
  `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` →
  `BUILD SUCCESSFUL in 4m 34s` (28 tasks). XML (`*.xml`, 126 файлов): **126 наборов / 780 тестов /
  0 failures / 0 errors / 1 skipped** (baseline 126 / 769 / 0 / 0 / 1; +11 тестов = +8 в
  `HomeLayoutFocusTest`, +3 в `DrawerFocusTest`).
- **Линт:** `.\gradlew.bat :app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 4m 24s`;
  `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` → **0 errors, 287 warnings** (baseline тот же).

## §4. Clean-core и сборка

### 4.1. Грепы и diff-ы

По 7 файлам (`HomeGate.kt`, `HomeScreen.kt`, `MainDrawer.kt`, `MainScreen.kt`, `MainBottomBar.kt`,
`HomeLayoutFocusTest.kt`, `DrawerFocusTest.kt`):

- `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → **0**
- `\.protect\(` → **0**
- `println\(` → **0**
- `git diff --stat` по `V2rayNG/gradle/libs.versions.toml`, `AndroidManifest.xml`, `core`, `smartpool`,
  `build.gradle.kts`, `scripts` → **пусто**
- `git status --short` → только 6 ожидаемых файлов (`M`): `HomeGate.kt`, `HomeScreen.kt`, `MainBottomBar.kt`,
  `MainDrawer.kt`, `DrawerFocusTest.kt`, `HomeLayoutFocusTest.kt` (+ отчёт, state, trace — untracked).

Новых зависимостей нет; `res/layout`, `*Binding`, `BaseActivity`, RecyclerView, `V2RayVpnService`,
`V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `Tv*`/`ui/tv/**` не появлялись; строки и drawable
не менялись. Используются только штатные API Compose: `LocalFocusManager`, `LocalView`, `focusProperties`,
`FocusRequester.Cancel`, `FocusDirection` — всё уже было в зависимостях.

### 4.2. APK

`.\gradlew.bat :app:assembleFdroidDebug :app:assembleTvDebug --console=plain` → `BUILD SUCCESSFUL in 1m 8s`
(82 задачи: 8 выполнено, 74 up-to-date).

| APK | Файл | Время (local) | Размер |
|---|---|---|---|
| fdroid | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 16:44:40 | **34 596 261 Б** |
| tv | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 16:45:08 | **34 305 535 Б** |

Сверка mtime с исходниками (local): `HomeScreen.kt` 16:18:28, `MainBottomBar.kt` 16:22:48,
`HomeLayoutFocusTest.kt` 16:23:51, `HomeGate.kt` 16:24:32, `MainDrawer.kt` 16:25:48, `DrawerFocusTest.kt`
16:27:17 → **оба APK новее** всех изменённых файлов.

## §5. Отклонения и решения

### 5.1. Разбор причины D2 сц. 3 по compose-ui 1.13 (что найдено в байткоде)

Источник: `ui.aar` из gradle-кэша
(`androidx.compose.ui:ui-android:1.13.0`, `classes.jar`), `javap -p -c` по `FocusRequester`,
`FocusRequesterNode`, `FocusRequesterElement`, `FocusTargetNode`, `FocusTransactionsKt`,
`FocusOwnerImpl`, `FocusTraversalKt`, `AndroidComposeView`. Гипотезы задачи проверялись по коду:

- **Гипотеза «`requestFocus` бросает» — нет.** `FocusRequester.requestFocus(FocusDirection)` — это
  `requestFocus-3ESFkO8(int): boolean`; он **не бросает** и возвращает `false` в двух случаях:
  (а) `focusRequesterNodes` пуст (печатает `FocusRelatedWarning: FocusRequester is not initialized…` в
  `System.out` и уходит в `return false`), (б) узел-цель вернул `false`.
- **Гипотеза «модификатор в невалидном состоянии» — частично да.** `FocusRequesterNode.onAttach/onDetach`
  добавляет/убирает себя из `focusRequesterNodes`; `FocusRequesterElement.update` переносит узел из
  старого списка в новый. Пока композиция жива и `remember { FocusRequester() }` тот же, список не пуст —
  значит остаётся путь (б).
- **Путь (б):** `FocusRequester.requestFocus-3ESFkO8` ищет в поддереве `FocusRequesterNode`
  `FocusTargetNode` (NodeKind 1024) и вызывает `FocusTargetNode.requestFocus-3ESFkO8(dir)`; тот при
  `fetchFocusProperties().canFocus == true` идёт в `assignFocus` → `performCustomRequestFocus` (для
  `FocusStateImpl.Active/Captured` — `None`) → **`FocusTransactionsKt.performRequestFocus(node)`**, а при
  `canFocus == false` — в `findChildCorrespondingToFocusEnter` (для узла без фокусируемых детей — `false`).
- **`performRequestFocus` — два ранних `false`:**
  1. `FocusTraversalKt.isOccludedByInteractionBarrier(node)` (новый механизм 1.13: `FocusOwnerImpl`
     держит `activeInteractionBarriers`; в HomeScreen барьеров никто не регистрирует);
  2. `if (activeFocusTargetNode == null && !requestOwnerFocus(node)) return false` (ветка без
     `ComposeUiFlags`), а также симметричная ветка под `isBypassUnfocusableComposeViewEnabled`.
     Дальше метод доходит до конца и возвращает `iconst_1`, то есть `true`.
- **`requestOwnerFocus`** = `FocusOwnerImpl.requestOwnerFocus` → `platformFocusOwner.requestOwnerFocus` =
  `AndroidComposeView.requestOwnerFocus-7o62pno(FocusDirection, Rect)`: если `isFocused()` (или `hasFocus()`)
  — сразу `true`; иначе `ViewGroup.requestFocus(toAndroidFocusDirection(dir) ?: 130, rect)`. А
  `AndroidComposeView.requestFocus(int, Rect)` (переопределён) уходит в `requestFocusCurrent`, который при
  отсутствии активного узла Compose делает
  `Intrinsics.areEqual(focusOwner.focusSearch(Enter, rect, onFound), true)` — и `focusSearch` возвращает
  `null`/`false`, когда владелец без активного узла. Итог: цепочка замыкается в `false`.
- **Что происходит при сворачивании:** `AndroidComposeView.onFocusChanged(false, …)` → если
  `!hasFocus()` → `FocusOwner.releaseFocus()` → `prepareToClearFocus(rootFocusNode, true, true)` +
  `activeFocusTargetNode = null` + рассылка `Active → Inactive`. После возврата окна `windowFocus` снова
  `true` (это и видно в `/log`: `windowFocused=true`), а фокус Android-вида у `AndroidComposeView` не
  восстановлен — ровно состояние, в котором `performRequestFocus` отбивает запрос. `isFocusCaptured` тут ни
  при чём: он блокирует только `clearFocus(force=false)` и выставляется лишь через
  `FocusRequester.captureFocus()`, которого в коде нет. `setFocusableInTouchMode(true)` в `init`
  `AndroidComposeView` — touch-mode отказ `View.requestFocusNoSearch` тоже исключён.
- **Почему D-pad работал в той же сцене (отчёт 82 §2 п. 11):** `dpad_down` идёт путём
  `dispatchKeyEvent` → `moveFocus`/`focusSearch` без `requestOwnerFocus`, поэтому фокус на строку пула
  вставал. Это и подсказало фолбэк `moveFocus` в стратегии пробы.
- **Проверить на устройстве окончательно можно только по новой строке лога:** `requestAccepted=0,
  moveFallbacks≥1` будет означать «`FocusRequester` отбивает, фокус взял `moveFocus`»; `requestAccepted≥1,
  focused=[toggle]` — «запрос принят и сел» (тогда `view.requestFocus()`/`clearFocus` сделали дело).

### 5.2. Отклонения от подсказок задачи

- **Не пересоздавал `FocusRequester`** (подсказка «в») — по байткоду список `focusRequesterNodes`
  обновляется в `onAttach/onDetach/update`, пересоздание `remember { FocusRequester() }` без нужды
  отвязало бы узел от того же модификатора.
- **`focusManager.clearFocus(true)` вызывается один раз на старт окна сторожа, а не в каждой пробе:**
  в каждой пробе он гонял бы рассылку `Active → Inactive` по кругу; при пустом фокусе он и так no-op.
- **Фолбэк `moveFocus` добавлен, хотя задача его не просила:** без него при отказе `FocusRequester`
  остаётся 81 проба в пустоту; `moveFocus` идёт тем путём, который в этой же сцене работал (п. 11 отчёта
  82). Гварды сторожа не дают `moveFocus` увести фокус у пользователя (проба идёт только при пустой карте
  фокуса).
- **Н2 — «остаётся на последнем» (а не «заворачивается на первый»):** выбран вариант без переноса фокуса
  через весь список; заодно погашено `up` на первом пункте, иначе фокус мог уйти вверх из дровера.
- **Н4 — окно повтора FAB 20 × 100 мс (1.9 с), гвард `!toggleFocused`** (а не карта фокуса всего экрана,
  как в HomeScreen): в `MainScreen` нет карты фокуса элементов, а городить её ради Н4 — лишний код.
  Риск: если пользователь за 1.9 с ушёл D-pad-ом на строку пула, а FAB так и не получил фокус, повтор
  может вернуть фокус на FAB (на практике первая же принятая проба заканчивает цикл).

## §6. Риски и остатки

- **Устройство не трогалось:** D2 сц. 3, Н2, Н3 и Н4 подтверждаются пока разбором байткода, JVM-тестами и
  сборкой; фактический замер — отчёт 84.
- **D2 сц. 3:** фикс закрывает три звена (фокус Android-вида, сброс владельца, фолбэк `moveFocus`), но
  первопричина «почему после сворачивания не восстанавливается фокус вида» лежит в платформе; если и
  после фикса рамка не встанет, новая строка `[HomeFocus]` покажет, на каком звене отказ
  (`requestAccepted=0, moveFallbacks=0` при `viewFocused=false` → фокус вида не берётся вовсе).
- **Фолбэк `moveFocus(Enter/Next)`** при пустой карте фокуса ставит фокус на **первый** фокусируемый
  элемент экрана; на HomeScreen это кнопка VPN (первый ребёнок `Column`). Если разметка изменится и первым
  станет другой элемент, фолбэк попадёт на него — сторож при этом не «висит» (выйдет на первом фокусе).
- **Н2:** `canFocus = drawerOpen` зависит от рекомпозиции при смене `drawerState.targetValue`; при
  открытии дровера между сменой состояния и применением свойств есть окно, которое закрывает `retryFocus`
  (20 × 100 мс). Если на переприёмке фокус в дровер не встанет — смотреть `[DrawerFocus] … accepted=`.
- **Закрытый дровер и `dpad_left` с пула** — теперь пункты не фокусируемы, но проверить на устройстве
  (отдельный риск из отчёта 81 §6).
- **Н4:** `MainBottomBar` теперь повторяет запрос фокуса FAB 1.9 с; на возврате с HomeScreen и при
  `requestInitialFocus = false` (открыт оверлей) поведение не менялось.
- **`Dpad.kt` `rememberDpadFocusRequester`** по-прежнему использует `runCatching { requester.requestFocus() }`
  (без проверки результата) — попапы в этот мини-фикс не входили, работают (отчёты 78/80).
- **D3 (socks 10807)** не трогался; `core/**`, `smartpool/**`, `scripts/ui/**`, `build.gradle.kts`,
  `AndroidManifest.xml`, строки и drawable не менялись.
- **Рабочие файлы:** `tmp-agents/ui13/` (распакованный `ui.aar` 1.13.0 и `javap`-дампы для разбора §5.1)
  удалён; `tmp-agents/trace-83.md` оставлен.

## §7. Чек-лист этапа 3 (переприёмка №5, отчёт 84)

Свежие APK — обязательно `adb install -r` (fdroid:
`V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, tv:
`V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk`); все действия в приложении — только
через обвязку (`app_ui.py --target …`, T10); долгие команды — в фон и `background_wait`. Рамка ищется по
`#f97910` (RGB 249,121,16), площадь — **вне** бокса иконки `[380,200,700,520]`.

1. **D2 сц. 3 — СНАЧАЛА (TV, `com.v2ray.ang.tv`):** `tap --text "Свернуть приложение"` → foreground
   `com.v2ray.ang.fdroid` → `focus --wake` → `shot` **не позже ~1.5–2 с** после появления окна: рамка
   `#f97910` **5888–6060 px**, bbox `[313,133,767,587]`; `ui_dump` — `desc "VPN выключен"`;
   `key dpad_center` → `desc "VPN включён"`, TV `/status` **200**. Если рамки нет — повторить `shot` до
   ~60 с (не «одна проба и вывод»). В `/log` TV — строка
   `[HomeFocus] start focus: probes=…, requestAccepted=…, moveFallbacks=…, focused=[toggle],
   windowFocused=true, viewFocused=…, … ms`; зафиксировать числа `requestAccepted`/`moveFallbacks`/
   `viewFocused` (по ним видно, какое звено сработало). Воспроизвести дважды.
2. **D2 сц. 1 (регресс):** `install -r` → `focus --wake` → `shot` через ~1.2–1.5 с: рамка 5888–6060 px
   `[313,133,767,587]`, `dpad_center` → `VPN включён`, `/status` 200; в `/log` — `[HomeFocus]` с
   `focused=[toggle]`.
3. **D2 сц. 2 (регресс):** `am force-stop com.v2ray.ang.tv` → `focus --wake` → та же рамка, `dpad_center`
   → `VPN включён`, `/status` 200.
4. **Н2 (fdroid, дровер с пульта):** открыть дровер (`dpad` до гамбургера → `dpad_center`) → рамка на
   «Группы» 6863 px; `dpad_down` ×4 → рамка переезжает на «Синхронизация через Nearby» (`[25,946,784,1061]`,
   8468 px); **5-й и 6-й `dpad_down`** — рамка **остаётся** на последнем пункте (не 0 px);
   `dpad_up` ×4 возвращает на «Группы», ещё один `dpad_up` — рамка остаётся на первом пункте;
   `dpad_center` на пункте по-прежнему открывает экран. Отдельно: закрыть дровер, встать на строку пула,
   `dpad_left` — фокус **не** уходит в закрытый дровер.
5. **Н3:** в `/log` fdroid после открытия дровера —
   `[DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], N ms` (имена, не
   `SnapshotMapKeySet@…`).
6. **Н4 (fdroid после `install -r`):** на главном экране сразу после установки — рамка **1556 px**
   `[914,2208,1029,2323]` на FAB; `dpad_center` на FAB запускает/останавливает службу; вернуть с HomeScreen
   и проверить, что FAB снова в фокусе.
7. **D4 п. 6:** «Группы» → `SubSettingActivity`, `key back`; «Настройки» → `SettingsActivity` (с пульта,
   без режима поиска).
8. **Непройденное из отчёта 82 §5:** B3 (HomeScreen по флагу «Стартовый экран для пульта» на телефоне:
   включить флаг → HomeScreen, стартовый фокус на кнопке VPN, `dpad_center` → щит, «Открыть приложение» →
   `MainScreen`, `key back` → HomeScreen, выключить флаг); двухступенчатый Back с VPN **выкл** (фокус не на
   FAB → `key back` → FAB; второй `key back` → сворачивание); переключатель Gist с пульта в
   `NearbySharingActivity`; профиль с выбранным pack-ом → `routing packs applied: packs=1`.
9. **Регресс «фокус не крадётся» (TV):** на HomeScreen `dpad_down` на строку пула → рамка остаётся на
   пуле 4–5 с, новых строк `[HomeFocus]` в `/log` нет.

## §8. Состояние для следующего агента

- **Готово:** мини-фикс №5 сделан, тесты и линт зелёные, APK fdroid и tv пересобраны, отчёт и state на
  диске. Коммитов и пушей нет; устройство `ca8fcf7` не трогалось.
- **Числа:** UNIT fdroid — XML **126 наборов / 780 тестов / 0 failures / 0 errors / 1 skipped**
  (baseline 126 / 769 / 0 / 0 / 1; +11); линт — 0 errors / 287 warnings (baseline тот же); тесты по
  файлам: `HomeLayoutFocusTest` 25 → 33, `DrawerFocusTest` 7 → 10.
- **Следующий номер отчёта — 84** (этап 3, переприёмка №5). Сначала — **свежие APK `install -r`**
  (иначе проверяется старый код), затем **D2 сц. 3** (п. 1 §7), потом короткий регресс сц. 1 и сц. 2,
  затем Н2/Н3/Н4 и хвосты (D4 п. 6, B3, Back, Gist, pack).
- **Напоминания:** T10 — все действия в приложении только через обвязку `app_ui.py --target …`; долгие
  прогоны — `background: true` + `background_wait`; числа UNIT — только из XML; в `.ps1` не держать
  кириллицу; `git status --short` на выходе — только ожидаемые файлы.
- **Остатки, которые стоит знать:** `tmp-agents/ui13/` удалён; `tmp-agents/trace-83.md` — не удалять;
  `worklog-83.md` не создавался.
