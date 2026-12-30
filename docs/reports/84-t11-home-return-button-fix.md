# Отчёт 84 — этап 2 T11-о: мини-фикс №6 (кнопка возврата на HomeScreen)

Ветка `clean-core`, HEAD `94428ff4`, дерево до правок чистое. Устройство `ca8fcf7` не трогалось,
коммитов и пушей нет. Правки: `HomeGate.kt`, `MainDrawer.kt`, `MainScreen.kt`, `MainActivity.kt`,
`res/values/strings.xml`, `res/values-ru/strings.xml` и два теста (`HomeGateTest.kt`, `DrawerFocusTest.kt`).

Поручение владельца: нужна кнопка возврата с обычного (не-TV) интерфейса на «удобный экран» (HomeScreen),
доступная пультом; сейчас есть только обратная кнопка HomeScreen → MainScreen («Открыть приложение»),
а с MainScreen на HomeScreen можно вернуться только скрытым Back на корне (`BackContext.canReturnHome` →
`BackAction.ReturnHome`).

## §1. Что изменено

### 1.1. Пункт дровера «Стартовый экран для пульта» (последний в `MainDrawer`)

- `MainDrawer.kt` — `MainDrawerContent(...)` получил два параметра с дефолтами:
  `showHomeReturn: Boolean = false`, `onReturnHome: () -> Unit = {}`.
  Новый `NavigationDrawerItem` рисуется **после** «Синхронизация через Nearby» и только при
  `showHomeReturn == true`. Иконка — существующая `R.drawable.ic_home_cloud_24dp` (новых drawable нет),
  `onClick = onReturnHome`, `dpadFocusRing()`, `onFocusChanged { onItemFocusChanged("home-return", …) }`
  (имя в `[DrawerFocus] focused=[…]`), `focusProperties { canFocus = drawerOpen; up/down по границе }`.
- Число фокусируемых записей дровера: `drawerEntryCount = drawerItems.size + 1 + if (showHomeReturn) 1 else 0`
  (4 пункта навигации + Nearby + новый пункт). Индекс нового пункта — `drawerItems.size + 1`, граница —
  `drawerItemBoundary(drawerItems.size + 1, drawerEntryCount)`, то есть у него `down = FocusRequester.Cancel`,
  а у Nearby `down` больше не гасится; у первого пункта («Группы») остаётся `up = Cancel` и
  `firstItemFocusRequester` — стартовый фокус открытия дровера не сдвинулся (отчёт 82, D4).
- `MainScreen.kt` — `MainScreen(...)` получил `showHomeReturn: Boolean = false`, `onReturnHome: () -> Unit = {}`
  и прокидывает их в `MainDrawerContent`.
- `MainActivity.kt` — в вызов `MainScreen(...)` добавлено:
  `showHomeReturn = shouldOfferHomeScreenReturn(tvBuild = BuildConfig.TV_BUILD, homeScreenEnabled = homeScreenEnabled)`
  и `onReturnHome = { openMainList = false }` — тот же возврат, что делает `dpadBack.onReturnHome`
  (`DpadBackController`), то есть `openMainList = false` → `shouldShowHome(...) == true` → `HomeScreen`.
  `dpadBack.canReturnHome`/Back-политика не менялись.

### 1.2. Чистый предикат видимости

- `HomeGate.kt`: `fun shouldOfferHomeScreenReturn(tvBuild: Boolean, homeScreenEnabled: Boolean): Boolean = tvBuild || homeScreenEnabled`.
  Пункт виден ровно тогда, когда HomeScreen вообще может быть показан: TV-билд — всегда (HomeScreen там
  главный), fdroid — только при флаге «Стартовый экран для пульта» (`AppConfig.PREF_HOME_SCREEN_ENABLED`).
  В fdroid с флагом **выкл** пункт скрыт (возвращаться некуда).

### 1.3. Строки (только новые)

- `res/values/strings.xml`: `<string name="menu_home_screen">Start screen for the remote</string>`
- `res/values-ru/strings.xml`: `<string name="menu_home_screen">Стартовый экран для пульта</string>`

Формулировка совпадает с заголовком настройки `title_pref_home_screen` («Стартовый экран для пульта» /
"Start screen for the remote"), чтобы владелец узнал пункт, который возвращает к тому, что включает эта
настройка. В `ui_dump` пункт ищется по `text="Стартовый экран для пульта"` (ru) / `"Start screen for the remote"` (en).

## §2. Поведение до/после

| Что | До | После |
|---|---|---|
| Возврат на HomeScreen с обычного экрана | только скрытый Back на корне MainScreen (`BackContext.canReturnHome`); кнопки нет | последний пункт дровера «Стартовый экран для пульта»; `dpad_center` или тап → `onReturnHome()` → `openMainList = false` → HomeScreen |
| Видимость пункта | — | TV-билд (`tv` flavor, `BuildConfig.TV_BUILD`) — виден всегда; fdroid при флаге «Стартовый экран для пульта» вкл — виден; fdroid с флагом выкл — пункта в дровере нет (5 записей: 4 + Nearby) |
| Порядок пунктов дровера | «Группы» → «Настройки» → «Предложения» → «О приложении» → «Синхронизация через Nearby» (5 записей) | … → «Синхронизация через Nearby» → «Стартовый экран для пульта» (6 записей, когда пункт виден); первый пункт и его стартовый фокус не изменились |
| Граница Н2 | `down = Cancel` на «Синхронизация через Nearby» | `down = Cancel` на новом последнем пункте; `dpad_up` с него уводит на Nearby и далее вверх; `up = Cancel` на «Группы» |
| Фокус на HomeScreen после возврата | — | экран пересоздаётся (`HomeScreen` входит в композицию заново) → стартовый фокус кнопки VPN работает по существующей логике сторожа (`HomeStartFocusAttempts`/`WatchdogMillis`, `[HomeFocus]` в `/log`), как после нажатия «Открыть приложение» |

Как найти пункт в `ui_dump`: открыть дровер с пульта (фокус на «Группы» / `dpad_left` с FAB или кнопка
гамбургера тапом) → `dpad_down` до конца списка; у пункта `text="Стартовый экран для пульта"` (ru) /
`"Start screen for the remote"` (en), `icon=R.drawable.ic_home_cloud_24dp`, рамка `#f97910`.

Как проверить:
- **TV-билд:** из MainScreen открыть дровер с пульта → `dpad_down` до «Стартовый экран для пульта»
  (рамка) → `dpad_center` → HomeScreen (рамка на кнопке VPN, `desc "VPN включён"/"VPN выключен"`).
- **fdroid, флаг «Стартовый экран для пульта» вкл:** то же самое; пункт есть в дровере.
- **fdroid, флаг выкл:** пункта в дровере нет (в дампе только 4 навигации + Nearby).
- **Тап:** тап по пункту тоже возвращает на HomeScreen.

## §3. Тесты

- `HomeGateTest.kt` (+2): `the start screen entry is offered only when the start screen can be shown`
  (tvBuild × флаг = 4 комбинации), `the offered entry matches the gate of the start screen`
  (сверка `shouldOfferHomeScreenReturn` с `shouldShowHome(hasOverlay=false, openMainList=false)` по всем 4).
- `DrawerFocusTest.kt` (+1): `the start screen entry closes the downward end of the drawer` — на 6 записях
  `drawerItemBoundary(0, 6)` = только `cancelUp`, `(4, 6)` = без границ, `(5, 6)` = только `cancelDown`.

Прогоны (числа — из XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`):

- **UNIT fdroid** (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, каталог результатов
  удалён перед прогоном): `BUILD SUCCESSFUL in 1m 59s`; по XML — **126 наборов / 783 теста / 0 failures /
  0 errors / 1 skipped** (baseline 126 / 780 / 0 / 0 / 1; +3 кейса). `HomeGateTest` — 19 тестов, 0/0/0;
  `DrawerFocusTest` — 11 тестов, 0/0/0.
- **Линт** (`:app:lintFdroidDebug`): `BUILD SUCCESSFUL in 2m 10s`,
  `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` — **0 errors, 287 warnings**
  (baseline 0 / 287 — без изменений).

## §4. Clean-core и сборка

- Грепы по изменённым/новым файлам (`ui/main` + тесты `ui/main`):
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0**; `\.protect\(` → **0**; `println\(` → **0**. Только Compose, новых зависимостей и drawable нет
  (иконка пункта — существующая `ic_home_cloud_24dp`), `ui/tv/**` и `Tv*` не создавались.
- `git diff --stat` по `V2rayNG/gradle/libs.versions.toml`, `V2rayNG/app/src/main/AndroidManifest.xml`,
  `V2rayNG/core`, `V2rayNG/smartpool`, `V2rayNG/build.gradle.kts`, `V2rayNG/app/build.gradle.kts`,
  `scripts` — **пусто**.
- `git diff --stat` всего: 8 файлов, +94 / −3 (`HomeGate.kt` +10, `MainActivity.kt` +5, `MainDrawer.kt`
  +31/−3, `MainScreen.kt` +4, `strings.xml` +1, `values-ru/strings.xml` +1, `DrawerFocusTest.kt` +13,
  `HomeGateTest.kt` +32).
- Пересборка APK (`:app:assembleFdroidDebug :app:assembleTvDebug`, `--console=plain`): **BUILD SUCCESSFUL in 59s**.
  - fdroid: `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` —
    **34 105 073 Б**, `2026-12-30 17:14:01` local;
  - tv: `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` — **33 790 169 Б**,
    `2026-12-30 17:14:36` local.
  - Оба APK новее исходников: `HomeGate.kt` 17:04:58, `MainDrawer.kt` 17:05:27, `MainScreen.kt` 17:05:45,
    `MainActivity.kt` 17:05:46, `strings.xml`/`values-ru/strings.xml` 17:05:47 (local).

## §5. Отклонения и решения

1. **Место — пункт дровера, последний.** Дровер открывается с пульта (D4), его пункты фокусируются
   (`dpadFocusRing`), а `NavigationDrawerItem` уже активируется `dpad_center` и тапом. Отдельной кнопки
   в `MainTopBar` не добавлял: верхняя панель занята поиском/«+»/меню, и пультом до дровера дойти проще.
2. **Порядок — в конец, после «Синхронизация через Nearby».** Первым пунктом новый не поставлен: при
   открытии дровера фокус по умолчанию остаётся на «Группы» (`firstItemFocusRequester` на индексе 0,
   `up = Cancel`), логика D4 не тронута. Границы Н2 пересчитаны через тот же `drawerItemBoundary`:
   `drawerEntryCount` теперь `drawerItems.size + 1 + (showHomeReturn ? 1 : 0)`; при видимом пункте
   `down = Cancel` уезжает с Nearby на новый последний пункт, `up = Cancel` по-прежнему на первом.
3. **Формулировка.** Ключ `menu_home_screen`: en — `Start screen for the remote`, ru — «Стартовый экран
   для пульта». Совпадает с заголовком настройки `title_pref_home_screen` («Стартовый экран для пульта» /
   "Start screen for the remote"): владелец узнаёт пункт, который возвращает к экрану, включаемому этой
   настройкой. Варианты «Remote screen»/«Экран для пульта» отклонены как менее узнаваемые.
4. **Видимость — скрытие, не «включить флаг».** По поручению взят основной вариант:
   `shouldOfferHomeScreenReturn(tvBuild, homeScreenEnabled) = tvBuild || homeScreenEnabled`, в fdroid с
   флагом выкл пункт скрыт. Альтернатива (показывать пункт всегда и включать `PREF_HOME_SCREEN_ENABLED`
   по нажатию) не реализована: она меняет настройки пользователя из дровера и требует ещё и
   согласования `shouldShowHome`.
5. **Иконка** — существующая `R.drawable.ic_home_cloud_24dp` (облако с HomeScreen); новых drawable нет.
6. **Колбэк** — новый параметр `onReturnHome` прокинут `MainActivity` → `MainScreen` → `MainDrawerContent`;
   действие то же, что у `dpadBack.onReturnHome` (`openMainList = false`). Сам `DpadBackController` не
   менялся, Back-политика (`canReturnHome`, `BackAction.ReturnHome`) прежняя.
7. **Параметры с дефолтами** (`showHomeReturn = false`, `onReturnHome = {}`) — чтобы сигнатуры
   `MainScreen`/`MainDrawerContent` не ломали тесты/вызовы; единственный боевой вызов — `MainActivity`.

## §6. Риски и остатки

- **Проверка на устройстве:** новая граница Н2 (на последнем пункте `down` не уводит фокус в пустоту,
  `dpad_up` возвращает), видимость пункта в трёх режимах (TV / fdroid флаг вкл / fdroid флаг выкл),
  возврат по `dpad_center` и тапом, стартовый фокус HomeScreen после возврата (`[HomeFocus]` в `/log`).
- **Дровер после возврата:** `MainScreen` уходит из композиции, поэтому при следующем «Открыть
  приложение» дровер создаётся заново закрытым (`rememberDrawerState(DrawerValue.Closed)`); отдельного
  `drawerState.close()` перед `onReturnHome()` нет намеренно.
- **Флаг, включённый в настройках:** `homeScreenEnabled` перечитывается в `MainActivity.onResume`, так что
  пункт появится после возврата из `SettingsActivity`; в том же кадре, где включили флаг, пункта ещё нет.
- **fdroid с флагом выкл:** вернуться на HomeScreen некуда, пункта нет; если владелец захочет видеть
  пункт всегда и включать им флаг — это отдельное решение (см. §5 п. 4).
- **В TV-билде** пункт виден всегда и просто снимает `openMainList`; `key back`-политика не менялась.

## §7. Чек-лист этапа 3 (переприёмка №5, отчёт 85)

1. Свежие APK из §4 поставить через `adb install -r`: fdroid `…-fdroid_arm64-v8a.apk` на телефон,
   tv `…_arm64-v8a.apk` на ТВ-устройство (устройство `ca8fcf7`).
2. **Сначала D2 сц. 3 (TV):** HomeScreen → «Свернуть приложение» → `focus --wake` → `shot` не позже
   ~1.5–2 с: рамка `#f97910` 5888–6060 px, bbox `[313,133,767,587]`; `dpad_center` → VPN вкл,
   `/status` 200; в `/log` — строка `[HomeFocus]` с `requestAccepted`/`moveFallbacks`/`focused=[…]`/
   `windowFocused`/`viewFocused` — зафиксировать, что именно сработало; при отсутствии рамки — проба до
   ~60 с.
3. Короткий регресс: сц. 1 (после `install -r` рамка на VPN-кнопке) и сц. 2 (`am force-stop` → запуск).
4. **Новый пункт возврата на HomeScreen:**
   - TV: из MainScreen открыть дровер с пульта → `dpad_down` до «Стартовый экран для пульта» (рамка
     `#f97910`) → `dpad_center` → HomeScreen, рамка на кнопке VPN; в `/log` — `[HomeFocus]`.
   - fdroid с флагом «Стартовый экран для пульта» вкл — то же самое.
   - fdroid с флагом выкл — пункта в дровере нет (5 записей: 4 + Nearby).
   - Тап по пункту тоже возвращает; `key back`-политика не сломана (Back в открытом дровере его закрывает,
     Back на корне MainScreen при `canReturnHome` возвращает на HomeScreen).
5. **Н2:** дровер `dpad_down` до конца и ещё раз — фокус остаётся на последнем пункте (не уходит в
   пустоту), `dpad_up` возвращает.
6. **Н3:** `[DrawerFocus] focused=[имена]` — при открытом дровере имя первого пункта (`Subscriptions`),
   при фокусе на новом пункте — `home-return` в `/log`.
7. **Н4:** после `install -r` на fdroid FAB в фокусе, рамка 1556 px.
8. **D4 п. 6:** «Группы» с пульта → `SubSettingActivity`; «Настройки» → `SettingsActivity`.
9. **Непройденное из отчёта 82 §5:** B3 (HomeScreen по флагу на телефоне), двухступенчатый Back с VPN
   выкл, Gist с пульта, профиль с pack (`packs=1`).

## §8. Состояние для следующего агента

- **Готово:** мини-фикс №6 (кнопка возврата на HomeScreen) — код, строки, тесты, прогоны, отчёт 84,
  trace `tmp-agents/trace-84.md`, секция `## Этап 2 (отчёт 84)` в `docs/state/t11.md`. Коммитов и пушей
  нет; устройство `ca8fcf7` не трогалось; `tmp-agents/worklog-84.md` не создавался.
- **Числа:** UNIT fdroid — 126 наборов / 783 теста / 0 failures / 0 errors / 1 skipped (baseline
  126 / 780 / 0 / 0 / 1); линт — 0 errors / 287 warnings; сборка APK — см. §4.
- **Следующий номер отчёта — 85** (этап 3, переприёмка №5; чек-лист в §7).
- **Напоминания:** свежие APK поставить `install -r`; T10 — все действия на устройстве через обвязку
  `app_ui.py --target …`; долгие прогоны — `background_wait`; числа UNIT — только из XML; два Gradle
  одновременно не запускать; `docs/sub.md` не читать.
