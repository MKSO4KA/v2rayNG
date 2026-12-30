# Отчёт 79 — этап 2 T11-з: мини-фикс №3 D2 (стартовый фокус HomeScreen)

- **Ветка:** `clean-core`, HEAD `b3ccd60f`, дерево на входе чистое. Проект: `E:\v2rayNG\V2rayNG`.
- **Что делал:** этап 2 (мини-фикс №3) по отчёту 78 §3.2/§4/§7: дефект **D2** — стартовый фокус
  HomeScreen не берётся (а) при первом запуске после `install -r` и (б) при возврате в приложение после
  сворачивания (`moveTaskToBack` → `focus`). Устройство `ca8fcf7` **не трогалось** (adb/logcat/curl не
  запускались), коммитов/пушей нет, `docs/sub.md` не читался, `scripts/ui/**` не менялся.
- **Trace:** `tmp-agents/trace-79.md`. Worklog не создавался.

## §1. Что изменено

Изменены только разрешённые clean-core файлы (Compose, без `res/layout`, `*Binding`, `BaseActivity`,
RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`; новых зависимостей нет;
строки/drawable не менялись; `core/**`, `smartpool/**`, `scripts/**`, `build.gradle.kts`,
`AndroidManifest.xml`, `Dpad.kt` — не трогались):

1. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeGate.kt`** — чистые (JVM-тестируемые) помощники
   стартового фокуса, рядом с прежними `homeLayout`/`retryFocus`:
   - **окно ретраев увеличено**: `HomeStartFocusAttempts = 30` (было 6), `HomeStartFocusRetryMillis = 100L`
     (было 50L) → окно `(30 − 1) × 100 мс = 2.9 с` (было 250 мс). Холодный первый старт после `install -r`
     (dexopt/инициализация, первый кадр композиции приходит позже 250 мс) теперь укладывается в окно;
     цикл по-прежнему выходит на **первом успехе** `requestFocus()`, поэтому лишних запросов нет;
   - **новая чистая функция** `shouldRequestStartFocus(isWindowFocused: Boolean, hasAnyFocus: Boolean): Boolean
     = isWindowFocused && !hasAnyFocus` — «просить стартовый фокус только когда окно в фокусе и **ни один**
     элемент HomeScreen не в фокусе» (пользователь, ушедший стрелками на строку пула или на кнопку, свой
     фокус сохраняет — кнопка VPN у него не отбирается);
   - **`suspend fun retryFocus(maxAttempts, delayMillis, shouldRetry: () -> Boolean = { true }, focus: () -> Boolean)`** —
     добавлен гвард `shouldRetry`, который проверяется **перед каждой** попыткой: цикл прекращается, как
     только окно потеряло фокус (`isWindowFocused == false`) или фокус взял пользователь
     (`hasAnyFocus == true`). Прежние вызовы `retryFocus { … }` и `retryFocus(maxAttempts = …, delayMillis = …) { … }`
     совместимы (параметр со значением по умолчанию стоит перед хвостовой лямбдой `focus`).

2. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeScreen.kt`** — триггер фокуса теперь **фокус окна**,
   а не только таймер и `ON_RESUME`:
   - `val windowInfo = LocalWindowInfo.current` + `val isWindowFocused = windowInfo.isWindowFocused`
     (`androidx.compose.ui.platform.LocalWindowInfo`, уже есть в compose-ui; состояние читается в
     композиции, поэтому смена фокуса окна перезапускает эффект);
   - **учёт «есть ли фокус на экране»**: `var focusedItems by remember { mutableIntStateOf(0) }` и
     `onItemFocusChanged: (Boolean) -> Unit` (инкремент/декремент с полом 0). Подключено к `onFocusChanged`
     **всех** фокусируемых элементов экрана: кнопка VPN (в существующем `onFocusChanged` рядом с
     `dpadBack.isFocusOnToggle = it.isFocused`), строки пулов (`HomePoolRow` получил параметр
     `onFocusChanged: (Boolean) -> Unit`, модификатор `onFocusChanged { onFocusChanged(it.isFocused) }`
     после `dpadFocusable`), обе нижние кнопки `OutlinedButton` (после `dpadFocusRing()`);
   - **живая проверка для цикла**: `fun startFocusWanted() = shouldRequestStartFocus(windowInfo.isWindowFocused,
     focusedItems > 0)` — читает состояние вне композиции (значение на текущий момент), поэтому цикл видит
     и потерю фокуса окна, и уход пользователя на другой элемент;
   - **триггер №1 (главный):** `LaunchedEffect(isWindowFocused) { if (!startFocusWanted())
     return@LaunchedEffect; retryFocus(shouldRetry = { startFocusWanted() }) { runCatching {
     toggleFocusRequester.requestFocus() }.isSuccess } }` — срабатывает при **первом же** появлении окна в
     фокусе (холодный старт после `install -r`), при **возврате** фокуса окну (сворачивание →
     `focus`/возврат в окно) и при новом входе на экран (возврат из `MainScreen` → `openMainList = false`
     пересоздаёт `HomeScreen` → эффект запускается с текущим `isWindowFocused = true`);
   - **триггер №2 (страховка):** прежний `LifecycleEventEffect(Lifecycle.Event.ON_RESUME)` оставлен, но
     теперь под тем же гвардом: `if (startFocusWanted()) { focusScope.launch { retryFocus(shouldRetry =
     { startFocusWanted() }) { … } } }` — на устройстве, где событие фокуса окна не придёт повторно,
     запрос всё равно случится; при потере фокуса окна (`ON_RESUME` приходит раньше возврата фокуса окна)
     гвард молчит и работу делает `LaunchedEffect(isWindowFocused)`;
   - **порядок фокуса, разметка, `dpadBack.onFocusToggle`, `dpadToggleKey`, тач/мышь** не менялись: новых
     `focusProperties`, `focusGroup` или перехватов клавиш нет, `clickable`-поведение прежнее.

3. **`V2rayNG/app/src/test/java/com/v2ray/ang/ui/main/HomeLayoutFocusTest.kt`** — 11 прежних кейсов
   сохранены без изменений, добавлено **7** новых (подробности §3).

## §2. Поведение до/после по сценариям 1–5 отчёта 78

Рамка фокуса — `#f97910` (RGB 249,121,16), на скриншоте 1080×2400 кнопка VPN `[313,133,768,588]`,
площадь рамки вне бокса иконки `[380,200,700,520]` — **5888 px**, bbox `[313,133,767,587]` (отчёт 78 §3.2).

| # | Сценарий (отчёт 78 §3.2) | До (отчёт 78) | После (отчёт 79) — что ожидать на переприёмке |
|---|---|---|---|
| 1 | `install -r` → `focus --wake` (первый запуск новой сборки) | **0 px** рамки, `dpad_center` VPN не переключил — FAIL | окно фокуса становится true → `LaunchedEffect(isWindowFocused)` запускает `retryFocus` с окном **2.9 с** (было 250 мс), цикл держится, пока приложение холодно стартует, и выходит на первом успехе `requestFocus()`; ожидается рамка **5888 px, bbox `[313,133,767,587]`** и `dpad_center` → VPN включается (`desc` «VPN включён», `/status` 200) |
| 2 | `am force-stop` → `focus --wake` | 5888 px, фокус есть | без изменений: рамка 5888 px, `dpad_center` переключает VPN |
| 3 | `am force-stop` → `focus --wake` (повтор) | 5888 px, фокус есть | без изменений (то же окно и тот же первый успех) |
| 4 | сворачивание тапом (`moveTaskToBack`) → `focus` | **0 px** вне иконки, `dpad_center` без эффекта, `dpad_down` уводил фокус на строку пула `[33,706,1046,800]` — FAIL | при возврате окна в фокус Compose сбрасывает фокус (`AndroidComposeView.onFocusChanged(false)` → `FocusOwner.releaseFocus()`, §5), `focusedItems == 0`, `isWindowFocused` становится `true` → `LaunchedEffect(isWindowFocused)` заново просит фокус; ожидается рамка **5888 px, bbox `[313,133,767,587]`** и `dpad_center` → VPN переключается; **`dpad_down` больше не «первый тап в пул»**: фокус уже на кнопке, `dpad_down` уводит на первую строку пула **с** кнопки (штатная навигация) |
| 5 | `dpad_up` (с пула на кнопку VPN), VPN вкл | 6220 px вне иконки, bbox `[313,133,767,587]`, `dpad_center` выключил VPN | без изменений: ручной уход на строку пула ставит `focusedItems = 1`, `startFocusWanted() == false`, фокус назад сам не прыгает; возврат `dpad_up` на кнопку — как прежде |

**Не крадём фокус:** любой из пяти фокусируемых элементов (кнопка VPN, строки пулов, «Открыть
приложение», «Свернуть приложение») при получении фокуса поднимает `focusedItems` → `startFocusWanted()`
возвращает `false` → и `LaunchedEffect`, и `retryFocus` молчат. Запрос идёт только когда окно в фокусе и
`focusedItems == 0` (экран только что показан/вернулся в фокус и ни один элемент не в фокусе).

**Что смотреть в `ui_dump`/скриншоте на переприёмке (отчёт 80):**
- в сценариях 1 и 4 — рамка `#f97910` на кнопке VPN (**5888 px**, bbox `[313,133,767,587]`), а не 0 px;
- `key dpad_center` из этого состояния переключает VPN (`desc` «VPN выключен» ⇄ «VPN включён»);
- после `dpad_down` фокус на первой строке пула (рамка `[33,706,1046,800]` ≈ 10798 px) и **обратно сам не
  возвращается** (нет «прыжка»);
- возврат из `MainScreen` (`key back` при `openMainList = false`) — рамка снова на кнопке VPN;
- тач/мышь: `tap --desc "VPN выключен"`/`tap --text "Свернуть приложение"` работают как в отчёте 78 (A1).

## §3. Тесты

- **`HomeLayoutFocusTest`** — было 11 кейсов, стало **18** (11 прежних не менялись, +7 новых):
  - `the start focus is asked for only with a focused window and nothing focused` — таблица
    `shouldRequestStartFocus`: `(true,false) → true`, `(true,true) → false`, `(false,false) → false`,
    `(false,true) → false` (пользователь с фокусом на пуле — не трогаем; вне фокуса окна — не просим);
  - `the retry window covers the slow first start after a fresh install` — окно
    `(HomeStartFocusAttempts − 1) × HomeStartFocusRetryMillis` ∈ `[2000, 6000]` мс (факт: 2.9 с),
    `HomeStartFocusAttempts ≥ 20`;
  - `no attempt is made while the window is not focused` — `shouldRetry = { false }` → 0 вызовов, `false`;
  - `the loop stops as soon as the user takes the focus himself` — `shouldRetry = { !hasAnyFocus }`,
    пользователь ушёл на пул на 2-й попытке → ровно 2 вызова, `false`;
  - `the loop stops on the first success and leaves the rest of the window unused` — `maxAttempts = 30`,
    успех на 4-й → 4 вызова, `true`;
  - `the loop gives up when the window loses its focus in the middle` — окно потеряло фокус на 3-й попытке
    → 3 вызова, `false`;
  - `the defaults of retryFocus are the start focus window` — `retryFocus { … }` без аргументов (как
    вызывается из `HomeScreen`) → 1 вызов, `true`.
- **UNIT fdroid (XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`):** **125 наборов /
  755 тестов / 0 failures / 0 errors / 1 skipped** (`HomeLayoutFocusTest` — 18 тестов, 0 падений; baseline
  отчёта 78 — 125/748/0/0/1, +7 тестов).
- **Линт:** `:app:lintFdroidDebug` → **0 errors / 287 warnings** (`lint-results-fdroidDebug.txt`, 06:40:51 local;
  упоминаний `HomeScreen`/`HomeGate`/`HomeLayoutFocusTest` в отчёте линта — 0).

## §4. Clean-core и сборка

### 4.1. Грепы и diff-ы

| Проверка | Результат |
|---|---|
| `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` по `HomeScreen.kt` / `HomeGate.kt` / `HomeLayoutFocusTest.kt` | **0 / 0 / 0** |
| `\.protect\(` по тем же файлам | **0 / 0 / 0** |
| `println\(` по тем же файлам | **0 / 0 / 0** |
| `git diff --stat` по `V2rayNG/gradle/libs.versions.toml`, `AndroidManifest.xml`, `core`, `smartpool`, `app/build.gradle.kts`, `scripts` | **пусто** |
| `git status --short` в начале работы | чисто, HEAD `b3ccd60f` |

### 4.2. Числа прогонов

- **UNIT fdroid** (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`,
  `ANDROID_HOME=E:\Android\Sdk`, каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён перед
  прогоном), числа **только из XML** `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:
  **125 наборов / 755 тестов / 0 failures / 0 errors / 1 skipped** (baseline отчёта 78 — 125/748/0/0/1; +7 тестов,
  число наборов не изменилось, т.к. `HomeLayoutFocusTest` уже существовал).
  `TEST-com.v2ray.ang.ui.main.HomeLayoutFocusTest.xml` — **18 тестов, 0 падений, 0 ошибок, 0 skipped** (2.095 s).
- **Линт** `:app:lintFdroidDebug --console=plain` → `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`:
  **`0 errors, 287 warnings`** (baseline 0 errors / 287 warnings; упоминаний
  `HomeScreen|HomeGate|HomeLayoutFocusTest` в отчёте — **0**).
- **APK** (`:app:assembleFdroidDebug :app:assembleTvDebug`, оба собраны фоновым прогоном после
  остановки агента по лимиту; числа сняты с диска): источники — последние правки `HomeScreen.kt` 05:57:24
  local, `HomeLayoutFocusTest.kt` 05:58:00 local; **APK новее исходников**.
  - fdroid: `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` — 06:51:35 local (03:51:35Z), **34 583 349 Б**;
    `…-fdroid_universal.apk` — 06:51:26, 80 011 134 Б; `…-fdroid_armeabi-v7a.apk` — 06:51:24,
    35 355 589 Б; `…-fdroid_x86.apk` — 06:51:34, 36 354 685 Б; `…-fdroid_x86_64.apk` — 06:51:24, 35 884 463 Б.
  - tv: `v2rayNG_2.3.10_arm64-v8a.apk` — 06:56:10 local (03:56:10Z), **34 292 669 Б**;
    `v2rayNG_2.3.10_universal.apk` — 06:56:10, 79 720 454 Б; `…_armeabi-v7a.apk` — 06:56:05, 35 064 909 Б;
    `…_x86.apk` — 06:56:05, 36 064 005 Б; `…_x86_64.apk` — 06:56:04, 35 593 783 Б.


## §5. Отклонения и решения: причина D2 по коду и Compose

Устройство не трогалось — разбор по исходникам приложения и байткоду `androidx.compose.ui:ui-android:1.13.0`
(`ui.aar` → `classes.jar`, `javap -p -c androidx.compose.ui.platform.AndroidComposeView`).

1. **Почему после сворачивания фокус не возвращается (сценарий 4).** В `AndroidComposeView` есть
   `protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect)`, и его код
   ровно такой: `super.onFocusChanged(...); if (!gainFocus && !hasFocus()) focusOwner.releaseFocus()`.
   Когда окно уходит в фон (`moveTaskToBack`), View теряет фокус → Compose **сбрасывает** фокус узла
   (`FocusOwner.releaseFocus()`), а при возврате фокуса (`gainFocus == true`, `onWindowFocusChanged(true)`)
   **ничего не восстанавливается**: ни `requestFocus`, ни «последний фокус» Compose сам не возвращает.
   Отсюда наблюдаемое в отчёте 78: рамки нет, `dpad_center` некуда нажать, а `dpad_down` начинает поиск
   фокуса с нуля и попадает в первую строку пула.
2. **Почему `ON_RESUME` отчёта 77 не закрыл этот случай.** `ON_RESUME` приходит в момент возврата
   активности, **до** того как окну вернули фокус и **до** прикрепления узла после холодного старта.
   Запрос, сделанный в этот момент, либо гасится последующим `releaseFocus()`, либо не находит узла и
   истекает за 6 × 50 = 250 мс. Сигнал, который приходит именно тогда, когда просить фокус уже осмысленно, —
   `LocalWindowInfo.current.isWindowFocused` (`LazyWindowInfo`, обновляется в `AndroidComposeView` при
   `onWindowFocusChanged`); он читается в композиции, поэтому `LaunchedEffect(isWindowFocused)` перезапускается
   в момент возврата фокуса окну.
3. **Почему `install -r` + первый запуск не успевал (сценарий 1).** `FocusRequester.requestFocus()` до
   прикрепления узла бросает `IllegalStateException` («FocusRequester is not initialized» — отчёты 76/77);
   у свежеустановленной сборки первый кадр/прикрепление композиции приходят позже 250 мс. Окно увеличено
   до `(30 − 1) × 100 мс = 2.9 с`; цикл не блокирует UI (`delay` — suspend) и выходит на первом же успехе.
4. **Почему гвард «никто не в фокусе» сделан счётчиком.** `Modifier.onFocusChanged` навешан на **сами**
   фокусируемые узлы (в одной цепочке модификаторов с их точкой фокуса), а не на некорневой контейнер:
   у `BoxWithConstraints`/`Column` своего focus target нет, и `onFocusChanged` на них не обязан получать
   события детей. Счётчик `focusedItems` (инкремент на `true`, декремент на `false`, пол 0) не зависит от
   порядка доставки событий «старый false / новый true» при переходе фокуса между элементами.
5. **Наблюдение (не влияет):** в `AndroidComposeView.dispatchTouchEvent` в этой версии compose-ui есть
   `AutoClearFocusBehavior` (`default`/`cursorBased`) — механизм авто-очистки фокуса при тач-вводе. Он
   относится к касаниям, а не к фокусу окна; тач-сценарии (A1 отчёта 78) не затрагиваются — `clickable`
   и `dpadToggleKey` не менялись.
6. **Отклонение от подсказки «можно Dpad.kt»:** `Dpad.kt` не менялся — хватило `HomeGate.kt` + `HomeScreen.kt`
   (триггер по фокусу окна, счётчик фокуса, гвард цикла). `LifecycleEventEffect(ON_RESUME)` оставлен как
   страховка, но под тем же гвардом; `ON_START` не добавлялся: `ON_RESUME` уже покрывает возврат, а
   `LaunchedEffect(isWindowFocused)` — момент фактического возврата фокуса окну.

## §6. Риски и остатки

- **Проверка только статикой и тестами:** устройство `ca8fcf7` по условию не трогалось, поэтому сценарии 1
  и 4 подтверждаются только разбором (§5), JVM-тестами (§3) и сборкой (§4). Фактический замер — отчёт 80.
- **Площадь рамки** на переприёмке может отличаться от 5888 px (отчёт 78: 5888 px при VPN выкл., 6220 px
  вне иконки при VPN вкл. — свечение щита добавляет пиксели `#f97910` рядом с иконкой). Критерий — рамка
  присутствует и bbox `[313,133,767,587]`.
- **Окно 2.9 с:** если фокус не прикрепляется вовсе (узел удалён/экран уже не HomeScreen), цикл делает
  30 дешёвых попыток с `delay(100)` и выходит по `shouldRetry` (экран ушёл из композиции → `LaunchedEffect`
  отменён). Заметной нагрузки нет.
- **Два триггера одновременно** (`ON_RESUME` и смена `isWindowFocused`) могут запустить два цикла на одном
  и том же `FocusRequester`: оба идемпотентны, цель одна (кнопка VPN) и только при `focusedItems == 0`.
- **Учёт фокуса на нижних кнопках** опирается на то, что `onFocusChanged` в цепочке `OutlinedButton`
  наблюдает её focus target (на этом же построен существующий `dpadFocusRing()`). Проверить на переприёмке:
  `dpad_down` до «Открыть приложение» → свернуть/вернуть → фокус **не** прыгает на кнопку VPN.
- **Потеря фокуса пользователя при возврате из фона:** если пользователь ушёл на строку пула, свернул
  приложение и вернулся, Compose фокус сбросил (§5) → `focusedItems == 0` → фокус встанет на кнопку VPN.
  Это ровно то поведение, которое требует задача («возврат фокуса на кнопку VPN — только когда экран только
  что показан/вернулся в фокус и ни один элемент не в фокусе»).
- **D3** (socks 10807) в этом отчёте не трогался — по отчёту 78 не воспроизводится; `core/**`, `smartpool/**`
  не менялись.
- Константы изменились (`6/50` → `30/100`): прежний тест `the start focus keeps trying long enough for the
  first frames` (шаг в `1..200`, окно ≥ 200) остаётся верным.

## §7. Чек-лист этапа 3 (переприёмка №3, отчёт 80)

Свежие APK ставить `adb install -r` (fdroid — `…\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk`,
tv — `…\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk`); всё в приложении — только через обвязку
(`app_ui.py --target …`), T10; долгие команды — в фон и `background_wait`.

**Сначала — непройденные в отчёте 78 пункты B (они не прогонялись, лимит времени):**

1. **B2 — D-pad на главном экране fdroid** (`--target com.v2ray.ang.fdroid`): стартовый фокус на FAB
   (рамка/`ui_dump`), `dpad_up`/`dpad_down` по списку и до FAB, `dpad_center` на FAB включает и выключает VPN
   (`desc` «Запустить службу»/«Остановить службу», `/status` 200 → 000); дровер → «Синхронизация через
   Nearby» → `NearbySharingActivity` → `key back`; «Подписки» → `SubSettingActivity` → `SubEditActivity` →
   `key back` ×2; двухступенчатый BACK на главном (первый — фокус на FAB/выход из вложенного, второй — как
   задумано политикой).
2. **B3 — HomeScreen по флагу «Стартовый экран для пульта» на телефоне (fdroid):** включить флаг, вернуться
   на главный: иконка-облако и её `desc`, список пулов, bounds двух нижних кнопок и кнопки O1 (проверить,
   что «Свернуть приложение» выше навбара и тапается), `dpad_center` на кнопке VPN → щит (VPN вкл),
   тап «Свернуть приложение» сворачивает, `key back` с HomeScreen, затем вернуть флаг в исходное (выкл).
3. **B4 — Nearby-переключатель «Передавать конфиги Gist» в fdroid** (`NearbySharingActivity`): переключатель
   переключается (сравнить скриншоты области переключателя), в состоянии отправки задизейблен.

**Затем — D2 (исправление этого отчёта), 3 сценария:**

4. **D2-1 (`install -r` + `focus --wake`, TV):** свежий TV-APK → сразу `focus --wake` → скриншот: рамка
   `#f97910` на кнопке VPN **есть** (≈ 5888 px, bbox `[313,133,767,587]`, не 0 px); `key dpad_center` →
   VPN включился (`desc` «VPN включён», `/status` 200).
5. **D2-2 (`am force-stop com.v2ray.ang.tv` + `focus --wake`):** рамка 5888 px, `dpad_center` переключает VPN;
   затем `dpad_down` → фокус на первой строке пула (рамка `[33,706,1046,800]`), `dpad_up` → снова на кнопке;
   дополнительно: уйти на пул, свернуть и вернуть — фокус встаёт на кнопку VPN (сброс Compose, §5), а не
   остаётся «нигде».
6. **D2-3 (сворачивание + `focus`):** тап «Свернуть приложение» (или `moveTaskToBack`) → `focus --wake` →
   рамка **5888 px, bbox `[313,133,767,587]`** (в отчёте 78 было 0 px), `key dpad_center` **переключает VPN**
   (в отчёте 78 — без эффекта); `dpad_down` уводит на пул уже **с** кнопки, а не «с пустоты».
7. Возврат из `MainScreen` (`openMainList = false`, `key back` с главного в TV) — рамка снова на кнопке VPN.

**Потом — остатки A/B:**

8. **A1-остаток — сворачивание с пульта в TV:** `dpad_down` до «Свернуть приложение» → `dpad_center` →
   приложение свернулось (`foreground_after` ≠ `com.v2ray.ang.tv`), `focus` возвращает, фокус по п. 6–7.
9. **Лог-строка `built multi-inbound config` → `rules = cand + 3` при `packs = 0`:** читать logcat **сразу**
   после включения VPN (буфер прокручивается), доискать строку `rules = …`.
10. **Смена лидера (переключение пула):** выбрать другой пул в списке SmartPool → `/status`: лидер
    сменился, `pool.total`/`available`/`inCooldown` заполнены.
11. **Число LISTEN-сокетов пула `30001…`:** на устройстве отобрать только строки `LISTEN` (в `netstat -ltn`
    есть и ESTABLISHED/TIME_WAIT) и записать число.
12. **Реальный приём Nearby (сканирование QR вторым устройством):** если второго устройства нет — честное
    **НЕ ПРОВЕРЕНО**.
13. **B6-статика после этого отчёта:** XML ≥ 125/748 (ожидается 125/755), линт 0 errors, грепы clean-core.

## §8. Состояние для следующего агента

- **Готово:** правка D2 сделана (`HomeGate.kt`, `HomeScreen.kt`), тесты добавлены (`HomeLayoutFocusTest.kt`,
  11 → 18 кейсов), отчёт 79 в дереве, состояние — в `docs/state/t11.md` (`## Этап 2 (отчёт 79)`), trace —
  `tmp-agents/trace-79.md`. Коммитов/пушей нет, устройство не трогалось, `docs/sub.md` не читался.
- **Числа:** UNIT fdroid — **125 наборов / 755 тестов / 0 failures / 0 errors / 1 skipped** (XML
  `test-results\testFdroidDebugUnitTest`, `HomeLayoutFocusTest` 18); линт — **0 errors / 287 warnings**
  (06:40:51 local, упоминаний изменённых файлов 0); APK fdroid arm64 06:51:35 local / 34 583 349 Б, tv arm64
  06:56:10 local / 34 292 669 Б (новее исходников — `HomeScreen.kt` 05:57:24, `HomeLayoutFocusTest.kt` 05:58:00).
- **T11 всё ещё не закрыт:** нужна переприёмка №3 (**отчёт 80**, этап 3) по чек-листу §7 — сначала B2/B3/B4
  (не прогонялись в 78), потом D2 ×3, потом остатки A1/B5.
- **Напоминания:** свежие APK ставить `adb install -r`; T10 — все действия в приложении только через
  обвязку `scripts/ui/app_ui.py`, по чужому окну не тапать; `background_wait` для долгих команд; один
  Gradle за раз; `ANDROID_HOME=E:\Android\Sdk`; `docs/sub.md` не читать.

