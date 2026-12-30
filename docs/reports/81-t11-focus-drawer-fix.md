# Отчёт 81 — этап 2 T11-к: мини-фикс №4 (D2 сц. 1/3, D4 дровер)

Дата: 2026-12-30 (UTC). Ветка `clean-core`, HEAD `66b8e5a1`, дерево на входе чистое.
Устройство `ca8fcf7` **не трогалось**. Коммитов и пушей нет. Лимит 1 ч.

Вход: отчёт 80 (переприёмка №3, вердикт FAIL) — дефекты **D2** (стартовый фокус HomeScreen TV в сценариях 1
и 3) и **D4** (пункты дровера `MainScreen` не получают фокус с пульта); отчёт 79 (мини-фикс №3: окно
`30 × 100 мс`, `shouldRequestStartFocus`, счётчик `focusedItems`); отчёт 78 §3.2.

## §1. Что изменено

Изменены только разрешённые clean-core файлы (Compose, без `res/layout`, `*Binding`, `BaseActivity`,
RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`; новых зависимостей нет;
строки/drawable/manifest/`core/**`/`smartpool/**`/`scripts/**`/`build.gradle.kts` — не менялись):

1. **Корень обоих дефектов — одна строка в `requestFocus()` (подтверждено байткодом compose-ui 1.13.0).**
   `javap -p -classpath classes.jar androidx.compose.ui.focus.FocusRequester` (AAR
   `androidx.compose.ui:ui-android:1.13.0` из Gradle-кэша) даёт:
   - `public final boolean requestFocus-3ESFkO8(int)` — настоящий `requestFocus(FocusDirection = Enter): Boolean`;
   - `public final void requestFocus()` — синтетический мост, который вызывает булев вариант и **выбрасывает
     результат** (`pop`), а сам метод **не бросает** исключения: при неприкреплённом узле он печатает в stdout
     `FocusRelatedWarning: FocusRequester is not initialized…` и возвращает `false`.
   Следствие: выражение `runCatching { requester.requestFocus() }.isSuccess` в коде отчётов 76–79 **всегда
   истинно**, поэтому окно ретраев останавливалось после **первой** же попытки (а не после 30-й), и никакого
   окна 2.9 с на устройстве фактически не было. В `HomeScreen` и `MainDrawer` теперь читается сам результат:
   `runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)`.

2. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeGate.kt`** — чистые (JVM-тестируемые) помощники
   рядом с прежними `homeLayout`/`retryFocus`/`shouldRequestStartFocus` (прежние имена и сигнатуры
   сохранены):
   - `HomeStartFocusWatchdogMillis = 20_000L`, `HomeStartFocusWatchdogStepMillis = 250L` — окно и шаг
     «сторожа» стартового фокуса;
   - `shouldProbeStartFocus(isWindowFocused, hasAnyFocus, elapsedMillis, watchdogMillis = 20_000L): Boolean =
     isWindowFocused && !hasAnyFocus && elapsedMillis <= watchdogMillis` — решение одной пробы сторожа;
   - `suspend fun watchStartFocus(watchdogMillis, stepMillis, shouldProbe: (elapsedMillis) -> Boolean,
     focus: () -> Boolean): Int` — сторож: пробует `focus()` каждые `stepMillis`, пока `shouldProbe` говорит
     «ещё нужно» (окно в фокусе, на экране никто не в фокусе, окно сторожа не истекло), и возвращает число
     сделанных проб (для лога). Сам сторож **не** объявляет успех: он прекращает работу, когда фокус реально
     появился (`hasAnyFocus`), когда пользователь ушёл на другой элемент, когда окно потеряло фокус или когда
     истекло его окно;
   - `DrawerStartFocusAttempts = 20`, `DrawerStartFocusRetryMillis = 100L`,
     `shouldRequestDrawerFocus(isOpen, hasAnyFocus) = isOpen && !hasAnyFocus`,
     `shouldReturnFocusAfterDrawerClose(wasOpen, isOpen) = wasOpen && !isOpen`;
   - KDoc `retryFocus` исправлен: раньше он обещал, что `requestFocus()` «бросает», — теперь он фиксирует
     факт (`Boolean`, без исключения) и требует от вызывающего передавать `getOrDefault(false)`;
     сигнатура и поведение `retryFocus` (maxAttempts/delayMillis/shouldRetry/focus) не менялись.

3. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeScreen.kt`** (D2):
   - **триггеры** (что теперь запускает запрос фокуса): сигнал перезапуска `startFocusTicket` растёт по
     **каждому переходу** `LocalWindowInfo.current.isWindowFocused` (`WindowInfoImpl.isWindowFocused`
     — `MutableState`, обновляется в `AndroidComposeView.onWindowFocusChanged`; читается через
     `snapshotFlow { windowInfo.isWindowFocused }.distinctUntilChanged()`) **и** по `ON_START`, **и** по
     `ON_RESUME` (`LifecycleEventEffect` — оба события, `ON_START` добавлен). `LaunchedEffect(startFocusTicket)`
     перезапускает сторож с нуля на каждом сигнале (первый состав экрана — это тоже сигнал: тикет 0), поэтому
     холодный старт после `install -r`, возврат из MainScreen (`openMainList = false` — экран собирается
     заново) и возврат из сворачивания равноправны;
   - **сторож вместо разового окна**: `watchStartFocus(shouldProbe = ::startFocusWanted) { … }` — проба
     каждые 250 мс до 20 с, пока окно в фокусе и на экране никого нет в фокусе; выход — на первом же
     реальном фокусе (`focusedItems.isNotEmpty()`), при уходе пользователя, при потере фокуса окна, по
     истечении 20 с (`--rerun`/повторные входы на экран перезапускают окно);
   - **результат запроса**: `runCatching { toggleFocusRequester.requestFocus(FocusDirection.Enter) }
     .getOrDefault(false)` — «не бросило» больше не считается успехом;
   - **гвард «не красть фокус»**: `focusedItems` теперь `mutableStateMapOf<String, Boolean>()` с ключами
     `"toggle"`, `guid` пула, `"open-app"`, `"minimize-app"` (вместо целочисленного счётчика отчёта 79 —
     карта не «плывёт», если сфокусированный элемент ушёл из состава); `hasAnyFocus = focusedItems.isNotEmpty()`;
     `shouldRequestStartFocus`/`shouldProbeStartFocus` не дают просить фокус, пока пользователь на любом
     элементе экрана; `dpadBack.isFocusOnToggle`, `dpadBack.onFocusToggle`, разметка, `dpadToggleKey`,
     тач/мышь — без изменений;
   - **лог-строка** (одна INFO на каждый запуск сторожа, тег `SmartPool`, чтобы этап 3 видел тайминг в `/log`):
     `LogUtil.i(SmartPoolConstants.TAG, "[HomeFocus] start focus: probes=$probes, focused=…,
     windowFocused=…, N ms since the request started")`.

4. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainDrawer.kt`** (D4):
   - разовый `LaunchedEffect(Unit) { runCatching { firstItemFocusRequester.requestFocus() } }` (он стрелял
     на первом составе, когда дровер закрыт, и молча возвращал `false`) заменён на запрос **на переход
     дровера в открытое состояние**: `snapshotFlow { drawerState.targetValue == DrawerValue.Open }
     .distinctUntilChanged().collectLatest { open -> if (!open) return@collectLatest; retryFocus(…) }`;
   - повтор `retryFocus(maxAttempts = 20, delayMillis = 100L)` с гвардом
     `shouldRequestDrawerFocus(drawerState.targetValue == DrawerValue.Open, focusedItems.isNotEmpty())` и с
     проверкой результата `requestFocus(FocusDirection.Enter)`; `collectLatest` отменяет повтор, если дровер
     закрыли;
   - фокус пунктов считается картой `focusedItems` (`onFocusChanged` на каждом `NavigationDrawerItem` и на
     «Синхронизация через Nearby») — пока пользователь ходит по пунктам, запрос не повторяется;
   - запрос фокуса при закрытом дровере больше не делается вовсе, поэтому состав дровера не перехватывает
     фокус у FAB на старте;
   - лог: `[DrawerFocus] drawer opened: focus accepted=…, focused=…, N ms` (тег `SmartPool`, INFO).

5. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainScreen.kt`** (D4, возврат фокуса):
   `LaunchedEffect(drawerState)` следит за `drawerState.targetValue == DrawerValue.Open`; при переходе
   «было открыто → закрыто» (`shouldReturnFocusAfterDrawerClose`) фокус возвращается на FAB
   (`fabFocusRequester.requestFocus(FocusDirection.Enter)` через `retryFocus` с гвардом «дровер всё ещё
   закрыт»). На первом составе дровер уже закрыт и возврата нет — стартовый фокус FAB остаётся за
   `MainBottomBar`.

6. **Тесты** (`V2rayNG/app/src/test/java/com/v2ray/ang/ui/main/`): `HomeLayoutFocusTest.kt` — 18 прежних
   кейсов без изменений + 7 новых (сторож и результат `requestFocus`); новый `DrawerFocusTest.kt` — 7 кейсов
   (гварды и повтор фокуса дровера, возврат фокуса на FAB). Подробности §3.

## §2. Поведение до/после

### D2 — стартовый фокус HomeScreen в TV-билде (сценарии 1–3 отчёта 80)

Механика до (отчёт 79): `LaunchedEffect(isWindowFocused)` → `retryFocus(30 × 100 мс)` →
`runCatching { requestFocus() }.isSuccess`. Так как `requestFocus()` не бросает (см. §1.1), цикл делал
**одну** попытку. Если в этот момент узел ещё не прикреплён (сц. 1: первый запуск после `install -r`) или
окно/владелец фокуса ещё не готовы принять фокус (сц. 3: возврат из сворачивания), попытка молча терялась,
`isWindowFocused` больше не менялся — и рамка не появлялась.

| Сценарий 80 | До (факт отчёта 80) | После (ожидание переприёмки, отчёт 82) |
|---|---|---|
| сц. 1: `install -r` + `focus --wake` | рамка **0 px**, `dpad_center` VPN не переключил (`VPN выключен`, `/status` 000) | рамка `#f97910` вне бокса иконки **5888–6060 px**, bbox `[313,133,767,587]`; `dpad_center` → `desc "VPN включён"`, `/status` 200. Сторож пробует каждые 250 мс до 20 с, пока окно в фокусе и на экране никого нет в фокусе → фокус встаёт на первом же кадре, где узел прикреплён; в `/log` строка `[HomeFocus] start focus: probes=N, focused=true, windowFocused=true, T ms` |
| сц. 2: `am force-stop` + `focus --wake` | рамка 6060 px, `dpad_center` → 200 — ОК | без изменений: тот же путь, первая же проба удачна (в логе `probes=1`) |
| сц. 3: сворачивание + `focus --wake` | через 1.5 с рамки нет (940 px = свечение щита), `dpad_center` не переключил (`/status` 200); рамка появилась сама только к 8-й с (7880 px) | `ON_START`/`ON_RESUME` и переход `isWindowFocused` → `true` перезапускают сторожа; он держит запрос, пока окно не в фокусе и/или узел не готов, и ставит фокус на кнопку VPN сразу же, как только окно получило фокус (ожидание: рамка видна на скриншоте не позже 1.5 с после `focus --wake`; `dpad_center` переключает VPN) |

Как убедиться: `shot` через ~1.2–1.5 с после `focus --wake` — оранжевая рамка `#f97910` вокруг иконки
(bbox `[313,133,767,587]`), в `ui_dump` у кнопки `desc "VPN выключен"/"VPN включён"` и `focused=true`
(в дампе обвязки — узел в фокусе), `key dpad_center` меняет `desc` и `/status`; в `/log` — строка
`[HomeFocus]` с числом проб и временем. «Фокус не крадётся»: `dpad_down` на пул (рамка на строке пула
10 798 px) — сторож видит `hasAnyFocus == true` и больше не пробует; после сворачивания/возврата Compose
сбрасывает фокус (отчёт 79 §5) → `hasAnyFocus == false` → фокус снова встаёт на кнопку VPN.

### D4 — пункты дровера `MainScreen` с пульта

| Что | До (факт отчёта 80) | После (ожидание переприёмки) |
|---|---|---|
| открытие дровера `dpad_center` на гамбургере | дровер открыт (14 узлов), **0 px** рамки на пунктах | первый пункт («Подписки» / «Группы» — `drawerItems[0]` = `MainDestination.Subscriptions`) в фокусе: рамка `#f97910` вокруг пункта (bbox пункта, ~1688–3xxx px), в `ui_dump` узел `focused=true`; в `/log` — `[DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], N ms` |
| `dpad_up`/`dpad_down` в дровере | без эффекта (диф — только статус-бар и FAB под затемнением) | фокус ходит по пунктам: «Подписки» → «Настройки» → «Предложения» → «О приложении» → «Синхронизация через Nearby», рамка переезжает на каждый |
| `dpad_center` на пункте | ничего, дровер оставался | «Подписки» → `SubSettingActivity`; «Синхронизация через Nearby» → `NearbySharingActivity`; «Настройки» → `SettingsActivity`; «О приложении» → `AboutActivity` |
| `key back` в дровере | дровер закрылся (52 узла), фокус потерян | `CloseDrawer` закрывает дровер, `MainScreen` возвращает фокус на FAB (рамка `[914,2208,1029,2323]` / bbox FAB, 1556 px) |
| старт `MainScreen` (дровер закрыт) | фокус на FAB (1556 px) — но это было случайностью: разовый запрос дровера падал с `false` | фокус на FAB; запрос фокуса дровера при закрытом дровере не делается вовсе |

Как убедиться: `ui_dump` после открытия дровера — пункт с `focused="true"` (и в скриншоте оранжевая
рамка вокруг пункта, а не 0 px); после `dpad_down` ×N bbox рамки смещается на следующий пункт; после
`dpad_center` foreground меняется на целевую Activity; после `key back` — закрытый дровер и рамка на FAB.

## §3. Тесты

JVM-кейсы (без Compose/Android):

- **`HomeLayoutFocusTest.kt`** (+7, всего 25): `a request that returns false without throwing is not a
  success`; `the watchdog stops as soon as the focus lands`; `the watchdog keeps probing a slow cold start
  until the window of the watchdog ends`; `the watchdog window is bounded`; `the watchdog makes no probe
  while the user holds the focus or the window is not focused`; `a watchdog probe needs a focused window, no
  focus on the screen and a fresh window`; `the watchdog gives up at its window and reports every probe it
  made`.
- **`DrawerFocusTest.kt`** (новый, 7): `the drawer asks for the focus of its first item only while it is
  open`; `the drawer focus request stops on the first accepted request`; `a request that returns false
  without throwing keeps the drawer retrying`; `the drawer focus request stops when the drawer closes`; `the
  drawer focus request stops as soon as the user takes the focus himself`; `the retry window of the drawer
  focus is short but not empty`; `the FAB gets the focus back only after the drawer has closed`.

Прогоны (числа — только из XML; линт — из txt-отчёта):

- **UNIT fdroid** (`$env:ANDROID_HOME='E:\Android\Sdk'`; каталог
  `V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён перед запуском; `.\gradlew.bat
  :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` → `BUILD SUCCESSFUL in
  6m 59s`): **126 наборов / 769 тестов / 0 failures / 0 errors / 1 skipped** (baseline 125 / 755 / 0 / 0 / 1;
  +1 набор `DrawerFocusTest`, +14 тестов = +7 в `HomeLayoutFocusTest` (25) и +7 в `DrawerFocusTest` (7)).
  Время наборов: `HomeLayoutFocusTest` 3.103 с, `DrawerFocusTest` 0.31 с.
- **Линт** (`.\gradlew.bat :app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 13m 12s`): отчёт
  `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` — **0 errors / 287 warnings** (baseline 0 / 287).
  Runtime-критичных находок нет.

## §4. Clean-core и сборка

### 4.1. Грепы и diff-ы

По изменённым и новым файлам (`HomeScreen.kt`, `HomeGate.kt`, `MainDrawer.kt`, `MainScreen.kt`,
`HomeLayoutFocusTest.kt`, `DrawerFocusTest.kt`):

| Греп | Результат |
|---|---|
| `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` | **0** |
| `\.protect\(` | **0** |
| `println\(` | **0** |
| `git diff --stat -- V2rayNG/gradle/libs.versions.toml V2rayNG/app/src/main/AndroidManifest.xml V2rayNG/app/src/main/java/com/v2ray/ang/core V2rayNG/app/src/main/java/com/v2ray/ang/smartpool V2rayNG/app/build.gradle.kts scripts` | пусто |

Новых зависимостей нет, `ui/tv/**` и `Tv*` не создавались, строки/drawable не менялись.
`git status --short`: `M` у четырёх файлов `ui/main` + `M HomeLayoutFocusTest.kt`, `?? DrawerFocusTest.kt`,
`?? docs/reports/81-t11-focus-drawer-fix.md` (и `tmp-agents/trace-81.md` — каталог не в индексе).

### 4.2. Числа прогонов и APK

- **UNIT fdroid:** XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` → **126 наборов /
  769 тестов / 0 failures / 0 errors / 1 skipped** (baseline 125/755; `HomeLayoutFocusTest` 25,
  `DrawerFocusTest` 7); `BUILD SUCCESSFUL in 6m 59s`.
- **Линт:** `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (12:18:19 local) → **0 errors /
  287 warnings** (baseline 0 / 287).
- **APK** (`:app:assembleFdroidDebug :app:assembleTvDebug`; оба новее исходников — последние правки
  `MainScreen.kt` 11:49:12, `HomeLayoutFocusTest.kt` 11:50:17, `DrawerFocusTest.kt` 11:50:33 local):
  - fdroid: `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` — 12:24:09 local, **34 589 498 Б**;
  - tv: `v2rayNG_2.3.10_arm64-v8a.apk` — 12:43:53 local, **34 298 892 Б**.
- Сборка завершилась уже после остановки агента по лимиту 1 ч; числа сняты оркестратором с диска и
  сверены с исходниками (APK новее).

## §5. Отклонения и решения

### 5.1. Причина D2 (сц. 1 и 3): окна ретраев фактически не было

Проверка гипотез задачи по коду и байткоду (не на веру):

- **Гипотеза (а) «окно 2.9 с истекло» — неверна по факту, но близка по смыслу.** Окно 2.9 с существовало
  только в константах: `retryFocus` в `HomeScreen` получал `focus = { runCatching {
  toggleFocusRequester.requestFocus() }.isSuccess }`, а `FocusRequester.requestFocus()` в compose-ui 1.13
  (`classes.jar` из `ui-android:1.13.0`) **не бросает**: булев вариант `requestFocus-3ESFkO8` возвращает
  `false` и печатает `FocusRelatedWarning: FocusRequester is not initialized…` в stdout, а синтетический
  `void requestFocus()` просто выбрасывает результат. `isSuccess` поэтому всегда `true` → цикл делал
  **одну** попытку и выходил «успехом». На холодном старте после `install -r` эта единственная попытка
  приходится на момент, когда узел кнопки ещё не прикреплён, — фокус терялся без следа (сц. 1: рамка
  0 px).
- **Гипотеза (б) «`LaunchedEffect(isWindowFocused)` не перезапускается» — не подтвердилась.**
  `WindowInfoImpl.isWindowFocused` — `MutableState` (поле `isWindowFocused$delegate`), обновляется в
  `onWindowFocusChanged`, значит эффект на переход `false → true` перезапускался. Но он делал ту же
  **одну** попытку: при возврате из сворачивания в этот момент окно/владелец фокуса ещё не готовы принять
  фокус → `false` → «успех» → выход. `ON_RESUME` приходил ещё раньше возврата фокуса окна (отчёт 79 §5) и
  делал ту же единственную попытку. Отсюда сц. 3: через 1.5 с рамки нет, первое нажатие потеряно.
  Появление рамки «само к 8-й с» в отчёте 80 — это уже **другой**, поздний переход `isWindowFocused` в
  `true` (или восстановление фокуса системой), когда единственная попытка наконец прошла; к этому моменту
  `dpad_center` уже ушёл в никуда.
- **Гипотеза (в) «`focusedItems` считает ложные элементы» — как причина не подтвердилась** (в сц. 1 и 3
  рамки не было ни на одном элементе экрана, т.е. счётчик, скорее всего, был 0). Тем не менее счётчик
  заменён картой `mutableStateMapOf<String, Boolean>()` по id элементов: карта не «плывёт», если
  сфокусированный элемент ушёл из состава (счётчик отчёта 79 в этом случае остался бы > 0 навсегда и
  навсегда запретил бы стартовый фокус).
- **Выбранное направление (минимально надёжное):** (1) проверять **результат**
  `requestFocus(FocusDirection.Enter)` (`Boolean`) вместо «не бросило»; (2) перезапускать запрос по каждому
  переходу `isWindowFocused` (через `snapshotFlow`), по `ON_START` и `ON_RESUME`; (3) «сторож» вместо
  разового окна — проба каждые 250 мс до 20 с, пока окно в фокусе и на экране никто не в фокусе; выход на
  первом реальном фокусе, при уходе пользователя, при потере фокуса окна или по истечении 20 с; (4)
  гварды «не красть фокус» сохранены (`shouldProbeStartFocus` требует `!hasAnyFocus`). Сторож не крутит
  нагрузку: максимум 80 проб по 1 вызову `requestFocus` + `delay(250)`, и он выходит на первом же успехе.
- **Лог для этапа 3:** добавлена INFO-строка под тегом `SmartPool` (`LogUtil.i(SmartPoolConstants.TAG,
  "[HomeFocus] …")`) — единственный тег, который кольцо `GET /log` пишет на уровне INFO
  (`SmartPoolLogRing.accepts`). В `/log` будет видно `probes`, `focused`, `windowFocused` и время с момента
  старта запроса — по ним этап 3 отличит «фокус пришёл поздно» от «запрос не принимался».

### 5.2. Причина D4 (дровер)

- `MainDrawer.kt` до правки: `LaunchedEffect(Unit) { runCatching { firstItemFocusRequester.requestFocus() } }`.
  `ModalNavigationDrawer` держит `drawerContent` в составе с самого запуска, поэтому эффект стрелял **один
  раз на первом составе**, когда дровер закрыт: `requestFocus()` возвращал `false` (узел не прикреплён ещё
  и/или дровер закрыт) **без исключения** → `runCatching` считал это успехом, и больше запрос не делался
  никогда. Плюс сам запрос при закрытом дровере — это ровно то, что могло бы отбирать фокус у FAB; теперь
  его нет.
- Почему в открытом дровере не было и «случайного» фокуса: на старте фокус получил FAB, при открытии
  модального дровера элементы под затемнением фокус не держат (либо фокус остаётся на FAB под затемнением,
  и `dpad_down` с FAB никуда не ведёт) — в отчёте 80 диф между скриншотами — только статус-бар и анимация
  FAB под затемнением, а `dpad_center` не сработал (значит фокуса не было ни на одном пункте дровера).
  Наш фикс ставит фокус на первый пункт **в момент открытия** (`snapshotFlow { drawerState.targetValue ==
  DrawerValue.Open }`), с повтором 20 × 100 мс и гвардом «дровер открыт и в нём никто не в фокусе».
- Возврат фокуса после закрытия сделан в `MainScreen` (а не в `DpadBackPolicy`): закрытие дровера бывает
  трёх видов (BACK, выбор пункта, тап по затемнению), а переход `targetValue` ловит все три и не зависит
  от того, кто закрыл. На первом составе возврата нет (`shouldReturnFocusAfterDrawerClose(false, false) =
  false`) — стартовый фокус FAB остаётся за `MainBottomBar`.
- Отклонение от подсказки «обернуть пункты в `dpadFocusable`»: не понадобилось — `NavigationDrawerItem`
  уже фокусируемый (`clickable`), `dpadFocusRing()` уже даёт рамку, `dpad_center` активирует его штатным
  `clickable` (как табы и строки в B2 отчёта 80). Менялся только **момент** запроса фокуса + проверка
  результата + гвард + возврат фокуса.

### 5.3. Уточнение `packs=1` (наблюдение B5 отчёта 80 — не дефект)

`SmartPoolRoutingPlan.applySelection`
(`V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolRoutingPlan.kt`) логирует строку
`SmartPool: routing packs applied: packs=…` **только после** выхода из
`if (packs.isEmpty()) return BalancerRoutingMapper.map(emptyList())` — то есть строка физически не может
напечатать `packs=0`: при пустом выборе строки нет вовсе. Поэтому `packs=1` в `/log` означает ровно «у
активного профиля `Overseas Auto` выбран один pack (`rp_87e13a667b10aa06`), он применён: added=2,
dropped=1, capped=0». Ожидание «`packs = 0`» в чек-листе было ошибочным; в чек-лист §7 и в state внесена
формулировка: для профиля **без** выбранных pack-ов строки `routing packs applied` в `/log` быть **не
должно** (и `/status` даёт `packs=0, rules=0`), для профиля с одним pack-ом — `packs=1` и `added ≥ 0`.
`core/**` и `smartpool/**` не менялись.

## §6. Риски и остатки

- **Устройство не трогалось** — D2 и D4 подтверждаются пока только разбором кода/байткода, JVM-тестами и
  сборкой. Фактический замер — отчёт 82.
- **Сторож 20 с / 250 мс** — максимум 81 проба; на экране без фокуса окна (экран выключен) проб нет вовсе
  (`shouldProbeStartFocus` требует `isWindowFocused`). Перезапуск экрана/возврат фокуса окна сбрасывает
  окно сторожа.
- **Два источника сигнала** (`snapshotFlow` по фокусу окна и `ON_START`/`ON_RESUME`) поднимают один и тот
  же `startFocusTicket`; `LaunchedEffect(startFocusTicket)` отменяет предыдущий сторож и запускает новый —
  параллельных сторожей нет (в отличие от отчёта 79, где их могло быть два).
- **`MainBottomBar.kt:71-73`** (вне разрешённого списка правок) по-прежнему использует
  `runCatching { focusRequester.requestFocus() }` на первом составе — на устройстве это работает (в отчёте
  80 рамка на FAB есть), но если первая попытка когда-нибудь не пройдёт, повтора нет. Кандидат в
  следующий мини-фикс (1 строка: `getOrDefault(false)` + пара повторов) — в этом отчёте не трогал.
- **`Dpad.kt` `rememberDpadFocusRequester`** — тот же паттерн `runCatching { requestFocus() }`; попапы
  работают (проверено в 78/80), не менялся.
- **Пункты дровера при закрытом дровере** остаются в составе и фокусируемыми (как и раньше); запрос фокуса
  при закрытом дровере не делается, и в отчёте 80 навигация D-pad по главному экрану в дровер не уводила.
  Если на переприёмке `dpad_left` с пула уедет в закрытый дровер — это отдельный дефект
  (`focusProperties { canFocus = isOpen }`), в этот мини-фикс не входит.
- **D3** (socks 10807) не трогался; `core/**`, `smartpool/**`, `scripts/**` не менялись.

## §7. Чек-лист этапа 3 (переприёмка №4, отчёт 82)

Свежие APK — обязательно `adb install -r` (fdroid:
`V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, tv:
`V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk`); все действия в приложении — только
через обвязку (`app_ui.py --target …`, T10); долгие команды — в фон и `background_wait`. Рамка ищется по
`#f97910` (RGB 249,121,16), площадь — **вне** бокса иконки `[380,200,700,520]`.

**D2 ×3 (TV, `com.v2ray.ang.tv`), не позже 1.5 с после появления окна:**

1. `install -r` + `focus --wake` → `shot` через ~1.2–1.5 с: рамка `#f97910` 5888–6060 px, bbox
   `[313,133,767,587]`; `ui_dump` — узел кнопки VPN в фокусе (`desc "VPN выключен"`); `key dpad_center` →
   `desc "VPN включён"`, `/status` 200. В `/log` — строка `[HomeFocus] start focus: probes=…, focused=true,
   windowFocused=true, … ms`.
2. `am force-stop com.v2ray.ang.tv` + `focus --wake` → тот же результат (в `/log` ожидается `probes=1`).
3. Сворачивание (`tap --text "Свернуть приложение"` → foreground fdroid) + `focus --wake` → `shot` **не
   позже 1.5 с** (ожидание: рамка уже есть) и повторный `shot` через 2–3 с; `key dpad_center` переключает
   VPN (`/status` 000 ↔ 200). Раньше рамка появлялась только к 8-й с — это и есть критерий регрессии.

**D4 (fdroid, `com.v2ray.ang.fdroid`):**

4. `dpad` до гамбургера → `dpad_center`: дровер открыт, рамка на первом пункте («Подписки»/«Группы»), в
   `/log` — `[DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], … ms`.
5. `dpad_down` ×5: рамка последовательно на «Настройки» → «Предложения» → «О приложении» →
   «Синхронизация через Nearby» (в `ui_dump` `focused=true` переезжает).
6. `dpad_center` на «Синхронизация через Nearby» → `NearbySharingActivity`; `key back`; открыть дровер
   снова, `dpad_center` на «Подписки» → `SubSettingActivity`; `key back`; «Настройки» → `SettingsActivity`.
7. `key back` в открытом дровере → дровер закрыт, фокус вернулся на FAB (рамка в `[880,2140,1080,2400]`).

**Непройденное из отчёта 80 §5:**

8. **B3** — HomeScreen по флагу «Стартовый экран для пульта» на телефоне: включить флаг → иконка-облако,
   `desc "VPN выключен"`, пулы, O1 (кнопки «Открыть приложение»/«Свернуть приложение» в пределах окна),
   стартовый фокус на кнопке VPN, `dpad_center` → щит, тап «Свернуть приложение» → сворачивание, `key back`
   на HomeScreen → сворачивание задачи, «Открыть приложение» → `MainScreen`, `key back` с `MainScreen` →
   HomeScreen, затем выключить флаг.
9. **Двухступенчатый Back с VPN выкл**: фокус не на FAB (например, на строке пула) → `key back` → фокус на
   FAB; второй `key back` → сворачивание (проверять при VPN **выкл**, чтобы рамка FAB не сливалась с
   оранжевым контейнером).
10. **Переключатель Gist с пульта** (B4): `dpad` до «Передавать конфиги Gist» в `NearbySharingActivity`,
    `dpad_center` → диф области переключателя.
11. **«Фокус не крадётся» в TV**: на HomeScreen `dpad_down` на строку пула → фокус остаётся на пуле (рамка
    на строке, не на кнопке VPN); подождать 3–5 с — фокус не возвращается на кнопку; в `/log` нет новых
    строк `[HomeFocus]` после этого.
12. **`packs`** (уточнение §5.3): для активного профиля с выбранным pack-ом — `packs=1` (это не дефект);
    для профиля **без** pack-ов строки `routing packs applied` в `/log` быть не должно, а `/status` должен
    давать `packs=0, rules=0`.

## §8. Состояние для следующего агента

- **Готово (этап 2, мини-фикс №4):** D2 (проверка результата `requestFocus`, сторож 20 с / 250 мс,
  перезапуск по фокусу окна и `ON_START`/`ON_RESUME`, гварды, карта фокуса, лог `[HomeFocus]`) и D4 (запрос
  фокуса на открытие дровера + повтор + гвард + возврат фокуса на FAB при закрытии + лог `[DrawerFocus]`).
  Файлы: `HomeGate.kt`, `HomeScreen.kt`, `MainDrawer.kt`, `MainScreen.kt`, `HomeLayoutFocusTest.kt`,
  `DrawerFocusTest.kt`; отчёт — `docs/reports/81-t11-focus-drawer-fix.md`, trace — `tmp-agents/trace-81.md`,
  state — `docs/state/t11.md` (`## Этап 2 (отчёт 81)`).
- **Числа прогонов** — в §3–§4 этого отчёта (UNIT из XML, линт, `BUILD SUCCESSFUL`, имена/время/размер
  APK). APK пересобраны для переприёмки.
- **Следующий номер отчёта — 82** (этап 3, переприёмка №4 по чек-листу §7).
- **Напоминания:** свежие APK ставить `install -r`; в приложении — только обвязка `app_ui.py --target …`
  (T10); долгие команды — в фон и `background_wait`; числа UNIT — только из XML; `-Encoding UTF8`, без
  `2>&1`; устройство `ca8fcf7` — не коммитить, не пушить; `docs/sub.md` не читать.

