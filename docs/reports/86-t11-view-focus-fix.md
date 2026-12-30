# Отчёт 86 — этап 2 T11-п: мини-фикс №7 (D2-ост `viewFocused=false`, Н4, строка `[HomeFocus]` у успеха)

Дата: 2026-12-30 (UTC), хост `E:\v2rayNG`, ветка `clean-core`, HEAD `cd7b0790`, дерево до правок чистое.
Делал: агент 2 (этап 2, мини-фикс №7). Устройство `ca8fcf7` не трогал, коммитов и пушей нет.

## §1. Что изменено

**Причина `viewFocused=false` (по байткоду compose-ui 1.13 и нашим файлам).** `viewFocused` в `startFocusLogLine`
(`HomeGate.kt`) — это `LocalView.current.hasFocus()`, то есть `AndroidComposeView.hasFocus()` (внутри
`setContent { ScreenContent() }` `LocalView` — это `AndroidComposeView`, обёртка `ComposeView` в `android.R.id.content`).
Разбор байткода (`javap -p -c` по `ui-android` 1.13, `tmp-agents/uiaar/classes.jar`, разбор удалён в уборке):

- `AndroidComposeView.<init>`: `setFocusable(true)` + `Api26Impl.focusable(...)` + `setFocusableInTouchMode(true)` — то есть
  вид **уже** focusable и focusable-in-touch-mode; `isFocusable`/`isFocusableInTouchMode` не являются причиной отказа.
- `ComposeUiFlags`: `isBypassUnfocusableComposeViewEnabled = true`, `isViewFocusFixEnabled = false` (статические значения по
  умолчанию). Поэтому `AndroidComposeView.requestFocus(int, Rect)` (то, куда попадает `view.requestFocus()` из мини-фикса №5)
  идёт в `requestFocusBypassUnfocusableComposeView`: он **не забирает Android-фокус вида**, а только делает
  compose-`focusSearch(FocusDirection.Enter)` из корня и возвращает `false`, если в композиции нет активной цели фокуса.
  Отсюда: `view.requestFocus()` не меняет `view.hasFocus()` — ровно то, что видел отчёт 85.
- `FocusRequester.requestFocus(Enter)` → `FocusTransactionsKt.performRequestFocus` → при `activeFocusTarget == null` первым
  делом `requestOwnerFocus(node, null, null)` → `FocusOwnerImpl.requestOwnerFocus` → `PlatformFocusOwner` =
  `AndroidComposeView.requestOwnerFocus`: `if (isFocused()) true else super.requestFocus(FOCUS_DOWN, rect)`
  (`ViewGroup.requestFocus(int, Rect)`). Пока вид без Android-фокуса, каждый запрос упирается в этот шаг — в `/log`
  это `requestAccepted=0`.
- `FocusOwnerImpl.moveFocus(Enter|Next)` при отсутствии активной цели фокуса возвращает `false` **не спрашивая владельца
  вообще** — отсюда `moveFallbacks=0`.
- `AndroidComposeView.onFocusChanged(gainFocus=false)` → `focusOwner.releaseFocus()`; `AndroidComposeView.clearOwnerFocus()`
  (вызывается из `FocusOwnerImpl.clearOwnerFocus()` при `focusManager.clearFocus(...)`) делает
  `ViewGroup.clearFocus()` — то есть **гасит тот самый Android-фокус вида**, который мы печатаем как `viewFocused`.
  В HomeScreen сторожа начинались с `focusManager.clearFocus(force = true)` (мини-фикс №5) — и в сценах 1/3/тап-возврата
  (где к этому моменту композиция уже без фокуса) этот вызов добивал остаток Android-фокуса вида; вернуть его
  `view.requestFocus()` в 1.13 не может (см. выше). В сц. 2 сторож вообще не доходит до `clearFocus`: композиция
  успевает получить фокус раньше, `focusedItems` не пуст, `startFocusWanted(0)` = false → `return@LaunchedEffect`,
  поэтому сц. 2 и работала.

**Правки (минимальные):**

1. `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeGate.kt`
   - `StartFocusStats` + поле `viewFocusAsks: Int = 0` (с default — старые вызовы не ломаются) и `StartFocusStats.plusViewFocusAsk()`.
   - `shouldAskViewFocus(viewHasFocus: Boolean, windowFocused: Boolean)` — чистый предикат «пора просить Android-фокус вида»:
     окно в фокусе, а вид его потерял.
   - `startFocusLogLine(...)`: к прежним полям добавлены `viewFocusAsks=…`, `viewSelfFocused=…` (`view.isFocused()`) и
     `focusOwner=…` (`view.rootView.findFocus()` — кто держит Android-фокус в окне). Прежние поля и порядок сохранены,
     `probes/requestAccepted/moveFallbacks/focused/windowFocused/viewFocused` на месте.
   - `startFocusOkLogLine(...)`: отдельная строка `[HomeFocus] start focus ok: …` для **успешного** старта (наблюдение O1
     отчёта 85) — с теми же полями и `N ms`; нужна этапу 3, чтобы по `/log` видеть успех, а не только 81-пробный отказ.
2. `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeScreen.kt`
   - Убран `focusManager.clearFocus(force = true)` на старте сторожа (он гасил Android-фокус вида через `clearOwnerFocus()`;
     при пустой карте `focusedItems` он всё равно ничего не чистил в композиции).
   - В каждой пробе сторожа: `if (shouldAskViewFocus(view.hasFocus(), windowInfo.isWindowFocused))` → счётчик
     `viewFocusAsks` и просьба Android-фокуса виду: `isFocusable`/`isFocusableInTouchMode` (если вдруг сняты),
     `view.requestFocus()`, и если не помогло — `view.requestFocusFromTouch()` (этот вызов ещё и выводит окно из
     touch-режима — `ViewRootImpl.ensureTouchMode(false)`), после чего уже идут стратегии `probeStartFocus`.
   - Строка `[HomeFocus]` пишется теперь **всегда**: при успехе — `startFocusOkLogLine(...)`, при 81-пробном отказе —
     прежняя `startFocusLogLine(...)`.
3. `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainActivity.kt`
   - `onWindowFocusChanged(hasFocus)`: при `true` — `post`-нудж виду контента (`android.R.id.content`), если в окне никто
     не держит Android-фокус (`!hasFocus()` у content): `requestFocus()` и, если не помогло, `requestFocusFromTouch()`.
     Это тот же момент, в который фреймворк сам выдаёт фокус первому focusable-виду окна (первый traversal), но повторённый
     на каждом возврате окна — сц. 1, сц. 3, тап-возврат. Фокус у пользователя не отбирается: нудж только при
     `!content.hasFocus()`.
4. `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainBottomBar.kt` (Н4)
   - В цикле `retryFocus` FAB та же просьба Android-фокуса виду (`LocalView.current`), что и в HomeScreen: `retryFocus`
     возвращал `false` по той же причине (`requestOwnerFocus` при виде без Android-фокуса), поэтому FAB после
     `install -r` / `force-stop` на fdroid оставался без рамки.
5. `V2rayNG/app/src/test/java/com/v2ray/ang/ui/main/HomeLayoutFocusTest.kt` — новые JVM-кейсы на `shouldAskViewFocus`,
   `viewFocusAsks`, `startFocusOkLogLine` и на новые поля `startFocusLogLine`.

Строк/Drawable/зависимостей не добавлял, `res/layout`, `*Binding`, `BaseActivity`-паттернов не вводил.

## §2. Поведение до / после (что проверять на переприёмке №6, отчёт 87)

| сцена | до (отчёт 85) | после (ожидание) |
|---|---|---|
| D2 сц. 1, TV: `install -r` → `focus --wake` → `shot` | рамка `#f97910` 0 px; `/log` `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20295 ms` | рамка 5888–6060 px, bbox `[313,133,767,587]` не позже ~1.5–2 с; `dpad_center` → «VPN включён», `/status` 200 |
| D2 сц. 3, TV: «Свернуть приложение» → `focus --wake` → `shot` | 0 px / свечение 1244 и 952 px; `/log` те же нули (20242 / 20354 ms); `dpad_center` ничего не делает | рамка 5888–6060 px `[313,133,767,587]` ≤ ~1.5–2 с; `dpad_center` переключает VPN; `/status` 200 |
| D2 сц. 2, TV: `am force-stop` → `focus --wake` | работает (6124 px), но строки `[HomeFocus]` в `/log` нет | работает; в `/log` появляется `[HomeFocus] start focus ok: …` |
| D2-тап, TV: тап по пункту дровера «Стартовый экран для пульта» | HomeScreen без рамки (1388 px), `/log` те же нули (20297 ms) | HomeScreen, рамка на кнопке VPN 5888–6060 px `[313,133,767,587]` |
| D2-тап, fdroid: флаг «Стартовый экран для пульта» вкл → `key back` в главный | HomeScreen без рамки (`ui-85-fd-home.png`, 952 px) | HomeScreen, рамка на кнопке VPN |
| Н4, fdroid: FAB после `install -r` и после `am force-stop` | 0 px `#f97910` в `[900,2190,1079,2340]` | FAB в фокусе — рамка 1556 px |

**Как убедиться на устройстве.** `shot` (снимок) — площадь `#f97910` вне бокса иконки `[380,200,700,520]` и bbox; на
рамке кнопки VPN ожидается 5888–6060 px, bbox `[313,133,767,587]`; на FAB — 1556 px в `[900,2190,1079,2340]`.
`ui_dump` — у кнопки VPN `contentDescription` меняется с «VPN выключен» на «VPN включён» после `dpad_center`.
`/log` (`curl --noproxy '*' http://127.0.0.1:29998/log` через `adb forward tcp:29998 tcp:29998`) — строка
`[HomeFocus] start focus …` **на каждый** показ HomeScreen: `probes` (сколько проб успел сторож до успеха/окна),
`requestAccepted`, `moveFallbacks`, `viewFocusAsks` (сколько раз просили Android-фокус вида), `focused=[…]`,
`windowFocused`, `viewFocused` (`view.hasFocus()`), `viewSelfFocused` (`view.isFocused()`), `focusOwner` (класс вида с
Android-фокусом в окне, `null` — никто) и `N ms`. Успех — строка с `ok`; отказ — прежняя, с `probes=81`.

## §3. Тесты

Команда (UNIT fdroid, полный прогон, числа только из XML): `$env:ANDROID_HOME='E:\Android\Sdk'`; каталог
`V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён; из `E:\v2rayNG\V2rayNG`
` .\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`.

- Прогон 1: `126 наборов / 788 тестов / 1 fail / 0 errors / 1 skipped` — падал мой новый кейс
  (`the focus owner name tells the compose view from no owner and from a foreign view`: `javaClass.simpleName` у `Any()`
  это `Object`, а не имя класса теста) — кейс поправлен.
- Прогон 2 (после правки кейса), XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:
  **126 наборов / 788 тестов / 0 failures / 0 errors / 1 skipped** (baseline отчёта 84: 126 / 783 / 0 / 0 / 1 → +5 новых
  кейсов, ни один старый не сломан).

Новые JVM-кейсы в `V2rayNG\app\src\test\java\com\v2ray\ang\ui\main\HomeLayoutFocusTest.kt` (набор 33 → 38):

1. `the view focus is asked for only while the window is focused and the view lost it` — таблица истинности
   `shouldAskViewFocus` (4 комбинации);
2. `the counters of the watchdog count the requests of the Android view focus` — `StartFocusStats.viewFocusAsks`,
   `plusViewFocusAsk()` рядом с `plus(outcome)`;
3. `the HomeFocus line names the view focus requests, the self focus and the focus owner` — новые поля `startFocusLogLine`
   (`viewFocusAsks`, `viewSelfFocused`, `focusOwner`), прежние на месте;
4. `a start focus that landed has its own ok line with the same fields` — `startFocusOkLogLine`, префикс
   `[HomeFocus] start focus ok: `, те же поля и `N ms`;
5. `the focus owner name tells the compose view from no owner and from a foreign view` — `focusOwnerName`
   (`composeView` / `none` / простое имя класса).

Не тронуты и проходят: `HomeLayoutFocusTest`, `DrawerFocusTest` (11), `HomeGateTest` (19), `DpadBackPolicyTest` (17),
`HomeVpnIconTest` (3), `DpadKeyMapperTest`.

Линт: `.\gradlew.bat :app:lintFdroidDebug --console=plain` → `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`:
**`0 errors, 287 warnings`** (baseline 0 / 287).

## §4. Clean-core и сборка

- **Грепы** по изменённым и новому файлам (`HomeGate.kt`, `HomeScreen.kt`, `MainActivity.kt`, `MainBottomBar.kt`,
  `HomeLayoutFocusTest.kt`): `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0**; `\.protect\(` → **0**; `println\(` → **0**.
- **`git diff --stat`** по `V2rayNG/gradle/libs.versions.toml`, `V2rayNG/app/src/main/AndroidManifest.xml`, `V2rayNG/core`,
  `V2rayNG/smartpool`, `V2rayNG/build.gradle.kts`, `V2rayNG/app/build.gradle.kts`, `scripts` → **пусто**. Ни строк, ни
  drawable, ни зависимостей не добавлял; `ui/tv/**` и `Tv*` не создавал; всё на Compose.
- **Пересборка обоих APK + линт:** `.\gradlew.bat :app:lintFdroidDebug :app:assembleFdroidDebug :app:assembleTvDebug --console=plain`
  → **BUILD SUCCESSFUL** (3m07s).

| билд | файл | размер | mtime local |
|---|---|---|---|
| fdroid | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 625 380 Б | 2026-12-30 19:35:23 |
| tv | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 33 790 169 Б | 2026-12-30 19:35:55 |

  (остальные ABI пересобраны там же: fdroid `armeabi-v7a`/`universal`/`x86`/`x86_64` 19:35:21–19:35:24, tv
  `armeabi-v7a`/`universal`/`x86`/`x86_64` 19:35:53–19:35:55).
- **APK новее исходников:** последний mtime исходников — `HomeLayoutFocusTest.kt` 19:32:55 (`HomeGate.kt` 19:22:16,
  `HomeScreen.kt` 19:23:10, `MainActivity.kt` 19:24:25, `MainBottomBar.kt` 19:24:26); самый ранний из APK — 19:35:21.
- **`git status --short`** в конце: изменены `HomeGate.kt`, `HomeScreen.kt`, `MainActivity.kt`, `MainBottomBar.kt`,
  `HomeLayoutFocusTest.kt`, `docs/state/t11.md`; новый `docs/reports/86-t11-view-focus-fix.md`; `tmp-agents/trace-86.md`
  (не в git). Коммитов и пушей нет.

## §5. Отклонения и решения

**Что именно нашлось по байткоду (и почему это меняет фикс).**

1. `AndroidComposeView` **не** «не focusable»: в конструкторе `setFocusable(true)`, `Api26Impl.focusable(view, 1, false)`
   и `setFocusableInTouchMode(true)`. Направление «поставить `isFocusable`/`isFocusableInTouchMode`» поэтому не корень; в
   коде эти два флага теперь только проверяются и восстанавливаются, если их кто-то снял.
2. `viewFocused` в `startFocusLogLine` — это `view.hasFocus()`, где `view = LocalView.current` = `AndroidComposeView`
   (`setContent` внутри `ComposeView` в `android.R.id.content`). `hasFocus()` у `ViewGroup` истинно, когда фокус держит он
   сам **или любой его потомок**; `view.isFocused()` — только он сам. Поэтому в строку добавлены оба поля (`viewFocused`,
   `viewSelfFocused`) и владелец фокуса окна (`view.rootView.findFocus()`, поле `focusOwner`): по отчёту 85 было не видно,
   потерян фокус окна совсем или его забрал другой вид.
3. В compose-ui 1.13 `ComposeUiFlags.isBypassUnfocusableComposeViewEnabled = true` (и `isViewFocusFixEnabled = false`).
   Из-за этого `AndroidComposeView.requestFocus(int, Rect)` — это `requestFocusBypassUnfocusableComposeView`, который
   **не берёт Android-фокус вида**: он делает compose-`focusSearch(FocusDirection.Enter)` из корня (второй раз — с другим
   приёмником), а если цели фокуса в композиции нет — возвращает `false`. Значит `view.requestFocus()` (мини-фикс №5) в
   принципе не мог поднять `viewFocused` с `false`: это подтверждено байткодом, а не только опытом.
4. Единственный путь, которым вид получает Android-фокус, — `FocusOwner.requestOwnerFocus`:
   `FocusRequester.requestFocus(Enter)` → `FocusTransactionsKt.performRequestFocus` (при `activeFocusTarget == null` первым
   шагом `requestOwnerFocus(node, null, null)`) → `FocusOwnerImpl.requestOwnerFocus` →
   `AndroidComposeView.requestOwnerFocus(direction, rect)`: `if (isFocused()) true else super.requestFocus(FOCUS_DOWN, rect)`
   (`ViewGroup.requestFocus(int, Rect)` — фреймворк). Отсюда `requestAccepted=0` отчёта 85: пока вида нет в
   Android-фокусе, весь запрос отбивается на этом шаге. А `FocusOwnerImpl.moveFocus(Enter|Next)` в этом состоянии
   возвращает `false`, **не спрашивая владельца вообще** — поэтому `moveFallbacks=0`, и это не отдельная поломка.
5. `AndroidComposeView.clearOwnerFocus()` (его зовёт `FocusOwnerImpl.clearOwnerFocus()` при
   `focusManager.clearFocus(...)`) делает `ViewGroup.clearFocus()` — то есть гасит ровно тот Android-фокус вида, который
   печатается как `viewFocused`. Сторож HomeScreen (мини-фикс №5) начинался с
   `focusManager.clearFocus(force = true)`; в сц. 2 сторож до этого места не доходит (`focusedItems` уже не пуст →
   `startFocusWanted(0)` = false → `return@LaunchedEffect`), а в сц. 1/3/тап-возврате доходит и сам сбрасывает фокус вида.
   **Этот вызов убран**: при пустой карте `focusedItems` он и в композиции ничего не чистил.
6. Почему фреймворк отказывает `super.requestFocus(FOCUS_DOWN, null)` в сц. 1/3, но не в сц. 2: различие сцен —
   **touch-режим окна**. В сц. 3 пользователь перед этим **тапал** «Свернуть приложение», в сц. 1 после `install -r`
   тоже были тапы обвязки; в сц. 2 окно новое (`am force-stop` + `focus --wake`), touch-режим выключен. Фреймворк в
   touch-режиме отказывает в фокусе (`View.requestFocusNoSearch`), а `View.requestFocusFromTouch()` — штатный выход из
   touch-режима (`ViewRootImpl.ensureTouchMode(false)`) перед запросом фокуса. Поэтому в пробе сторожа и в
   `onWindowFocusChanged` просьба о фокусе вида идёт как `requestFocus()`, а если не помогло — `requestFocusFromTouch()`;
   поля `viewFocused`/`viewSelfFocused`/`focusOwner` в `/log` подтвердят или опровергнут это на переприёмке.

**Почему выбран такой фикс, а не альтернативы.**

- `FocusRequester + restoreFocus после onWindowFocusChanged` — это то же, что уже делает сторож (перезапуск на каждом
  переходе `WindowInfo.isWindowFocused` и на `ON_START`/`ON_RESUME`): без выхода из touch-режима он отбивается на
  `requestOwnerFocus`. Поэтому в `MainActivity.onWindowFocusChanged(true)` добавлен нудж фокуса виду контента
  (`requestFocusFromTouch()` → при неудаче `requestFocus()`), но только когда в окне **никто** не держит фокус
  (`content.hasFocus()` = false) — фокус пользователя не отбирается.
- `window.setDecorFitsSystemWindows` и прочее окно не трогал: к фокусу вида отношения не имеет.
- `window.decorView.requestFocus()` — тот же путь, что `android.R.id.content.requestFocus()`, но `DecorView` не focusable
  и запрос уходит в потомков; взят `android.R.id.content` (в его потомках ровно `ComposeView`).
- `moveFocus(FocusDirection.Enter)` из корня композиции как фолбэк оставлен (`probeStartFocus`), но первым помочь не
  может: `FocusOwnerImpl.moveFocus` без активной цели фокуса возвращает `false`; он начинает работать только после того,
  как `requestOwnerFocus` принят.
- Н4 (FAB): тот же корень — `retryFocus` в `MainBottomBar` просил `focusRequester.requestFocus(Enter)` при виде без
  Android-фокуса; добавлена та же просьба фокуса виду (`view.requestFocusFromTouch()`) в том же цикле и с тем же
  ограничением «пока пользователь не ушёл с FAB» (`shouldRetry = { !toggleFocused }`).
- O1: строка `[HomeFocus]` пишется теперь и при успехе (`startFocusOkLogLine`, префикс `[HomeFocus] start focus ok: `),
  и при отказе (прежняя `startFocusLogLine`); прежние поля и их порядок сохранены, добавлены `viewFocusAsks`,
  `viewSelfFocused`, `focusOwner`.

**Отклонения от постановки.** Правки не вышли за `HomeScreen.kt`, `HomeGate.kt`, `MainActivity.kt`, `MainBottomBar.kt` и
`HomeLayoutFocusTest.kt`; строк, drawable, зависимостей, `res/layout`, `*Binding`, `BaseActivity` не добавлял.
Единственное место «второго эшелона» — `requestFocusFromTouch()` рядом с `requestFocus()`: байткод показал, что одиночный
`view.requestFocus()` в 1.13 фокус вида не поднимает.

## §6. Риски и остатки

- **Риск 1: причина отказа фреймворка подтверждена косвенно.** Что `requestOwnerFocus` отбивается — доказано байткодом и
  `/log` отчёта 85; что именно touch-режим окна — вывод из различия сцен (тап в сц. 3 и после `install -r` против свежего
  окна в сц. 2). Поля `viewFocusAsks`, `viewSelfFocused`, `focusOwner` в строке `/log` дадут ответ на переприёмке:
  - `viewFocusAsks>0`, `focusOwner=none`, `viewFocused=false` → вида по-прежнему нет в фокусе окна, и
    `requestFocusFromTouch()` не выводит окно из touch-режима (следующий шаг — добавить в строку `view.isInTouchMode` и
    просить фокус вида через `view.post { … }` по кадру);
  - `focusOwner=<другой вид>` → фокус забрал другой вид окна; тогда нудж надо делать по конкретному владельцу.
- **Риск 2:** `requestFocusFromTouch()` выводит окно из touch-режима — на телефоне (fdroid) это может изменить поведение
  первого тапа. Вызывается только когда вид без Android-фокуса и окно в фокусе (старт/возврат, пользователь ещё ничего не
  нажимал); на переприёмке проверить, что тапы по-прежнему срабатывают с первого раза (§7 п. 8).
- **Риск 3:** сторож живёт 20 с с шагом 250 мс и останавливается, как только `focusedItems` не пуст; просьба фокуса виду
  идёт в каждой пробе (до 81 раза), но только при `!view.hasFocus()` и `windowFocused` — фокус у пользователя не
  отбирается.
- **Остаток:** `view.requestFocus()` в пробе оставлен (дёшев; на версиях compose с `isViewFocusFixEnabled = true` он снова
  начнёт брать фокус вида).
- **Остаток (этап 3):** непройденное из отчёта 85 §5 (двухступенчатый Back с VPN выкл, Gist с пульта, профиль с pack
  `packs=1`, «Настройки» с пульта через `dpad_center`, полный B3) — в чек-листе §7.

## §7. Чек-лист этапа 3 (переприёмка №6, отчёт 87)

Порядок важен: **сначала D2 сц. 3** (главная жалоба), потом сц. 1, короткий регресс сц. 2, затем тап-возврат и Н4.

0. **Подготовка.** `adb -s ca8fcf7 install -r` обоих свежих APK (fdroid и tv, см. §4), `adb forward tcp:29998 tcp:29998`
   (для `/status` и `/log`), `curl --noproxy '*'` для локального HTTP, вся работа с UI — только через
   `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py --target com.v2ray.ang.fdroid|com.v2ray.ang.tv …`.
1. **D2 сц. 3 (TV).** HomeScreen TV → тап «Свернуть приложение» → foreground `com.oppo.launcher` → `focus --wake` → `shot`
   не позже ~1.5–2 с: рамка `#f97910` **5888–6060 px**, bbox `[313,133,767,587]`; `dpad_center` → desc «VPN включён»;
   `/status` → 200; в `/log` строка `[HomeFocus] start focus ok: …` с `requestAccepted≥1`, `viewFocused=true`,
   `focusOwner=composeView`, `viewFocusAsks`, `N ms` (ожидается ≤ ~2000). Повторить 2 раза.
2. **D2 сц. 1 (TV).** `install -r` tv APK → `focus --wake` → `shot`: та же рамка 5888–6060 px `[313,133,767,587]` ≤ ~2 с,
   `dpad_center` → «VPN включён», `/status` 200, в `/log` строка `ok`.
3. **D2 сц. 2 (TV, короткий регресс).** `am force-stop com.v2ray.ang.tv` → `focus --wake` → `shot`: рамка 5888–6060 px,
   `dpad_center` → VPN вкл, `/status` 200; в `/log` **появилась** строка `[HomeFocus] start focus ok:` (наблюдение O1).
4. **D2-тап (TV).** MainScreen → дровер с пульта → `dpad_down` ×5 до «Стартовый экран для пульта» → **тап** по пункту →
   HomeScreen, рамка на кнопке VPN 5888–6060 px `[313,133,767,587]`; в `/log` строка `ok` (а не 81 проба).
5. **D2-тап (fdroid, флаг вкл).** «Настройки → Стартовый экран для пульта» вкл → `key back` → главный HomeScreen: рамка на
   кнопке VPN (вместо 952 px свечения из `ui-85-fd-home.png`).
6. **Н4 (fdroid).** FAB в фокусе после `install -r` + `focus --wake` и после `am force-stop` + `focus --wake`: рамка
   `#f97910` **1556 px** в области `[900,2190,1079,2340]`.
7. **Остаток отчёта 85 §5:** C10 двухступенчатый Back с VPN выкл (фокус на строке пула → `key back` → FAB → `key back` →
   сворачивание); C11 переключатель Gist с пульта в `NearbySharingActivity`; C12 профиль с routing pack (`packs=1` в
   `/log`); «Настройки» с пульта (`dpad_center` по пункту дровера); B3 полностью (тап «Свернуть приложение» на fdroid,
   `key back` на HomeScreen, `key back` с MainScreen → HomeScreen).
8. **Проверка риска 2:** на fdroid первый тап по кнопке/пункту после старта HomeScreen/MainScreen срабатывает с первого
   раза (выход из touch-режима не съел тап).
9. **Уборка:** forward/reverse снять, VPN TV выключить, флаг «Стартовый экран для пульта» выкл, временные скрипты удалить,
   `git status --short` — только отчёт 87 и `docs/state/t11.md`.

## §8. Состояние для следующего агента

- **Готово (этап 2, отчёт 86):** разбор причины `viewFocused=false` по байткоду compose-ui 1.13 и правки в `HomeGate.kt`,
  `HomeScreen.kt`, `MainActivity.kt`, `MainBottomBar.kt`, тесты в `HomeLayoutFocusTest.kt`.
- **Числа прогонов:** см. §3 и §4 (UNIT fdroid — из XML, линт, оба APK с именами/временем/размером, mtime новее исходников,
  clean-core-грепы и `git diff` по запретным зонам).
- **Следующий номер отчёта — 87** (этап 3, переприёмка №6). T11 **закрывать нельзя**, пока переприёмка != PASS.
- **Напоминания:** свежие APK обязательно `install -r` перед прогоном; T10 — все тапы, свайпы, ввод и клавиши только через
  обвязку `app_ui.py --target …`, меню ⋮ не открывать, `ok:false` — стоп; долгие команды — `background: true` и
  `background_wait`; два Gradle одновременно нельзя; числа UNIT — только из XML; без `2>&1`; в PowerShell-скриптах не
  держать кириллицу; `docs/sub.md` не читать.
- **Что смотреть в `/log` в первую очередь:** строку `[HomeFocus] start focus …` — `requestAccepted`, `moveFallbacks`,
  `viewFocusAsks`, `focused`, `windowFocused`, `viewFocused`, `viewSelfFocused`, `focusOwner`, `N ms`. Если строки `ok` нет
  и снова `probes=81`, эти поля скажут, куда двигаться (см. §6, риск 1).
