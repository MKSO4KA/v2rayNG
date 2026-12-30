# Отчёт 77 — этап 2 T11-е: мини-фикс D1-остатка (раскладка TV), D2 (стартовый фокус), разбор D3 (socks 10807)

- **Ветка:** `clean-core`, HEAD `b8c88756`, дерево на входе чистое. Проект: `E:\v2rayNG\V2rayNG`.
- **Что делал:** этап 2 (мини-фикс №2) по отчёту 76: дефект **D1** (в TV-билде кнопка «Свернуть приложение»
  ниже окна, `tap --text` даёт `[0,0]`), дефект **D2** (гонка стартового фокуса на кнопке VPN, 1 из 3
  запусков), наблюдение **D3** (SOCKS 10807 → 000) — разбор по коду без правок.
  Устройство `ca8fcf7` **не трогалось** (adb/logcat/curl не запускались), коммитов/пушей нет,
  `docs/sub.md` не читался.
- **Trace:** `tmp-agents/trace-77.md`. Worklog не создавался.

## §1. Что изменено

Изменены только разрешённые clean-core файлы (Compose, без `res/layout`, `*Binding`, `BaseActivity`,
RecyclerView, `V2RayVpnService`, `V2RayConfigManager`, `V2RayServiceManager`, новых зависимостей нет,
строки не добавлялись/не менялись; `core/**` и `smartpool/**` только читаны):

1. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeGate.kt`** — чистые (JVM-тестируемые) помощники
   стартового экрана, рядом с уже живущими там `homeVpnIcon`/`shouldShowHome`/`smartPoolOptions`:
   - константы раскладки: `HomeToggleMaxSize = 220.dp`, `HomeToggleMinSize = 140.dp`,
     `HomeToggleHeightFraction = 0.22f`, `HomeToggleIconFraction = 150f / 220f`,
     `HomeBottomSafeInset = 64.dp`;
   - `data class HomeLayout(toggleSize: Dp, bottomInset: Dp)` и чистая функция
     `fun homeLayout(availableHeight: Dp, reportedBottomInset: Dp): HomeLayout`:
     - `toggleSize = (availableHeight * 0.22f).coerceIn(140.dp, 220.dp)` — на окне телефона (1160 dp)
       остаётся прежний полный размер 220 dp, на низком окне кнопка уменьшается, а не выдавливает
       нижние кнопки из окна;
     - `bottomInset = maxOf(reportedBottomInset, 64.dp)` — нижний резерв **никогда** не меньше 64 dp,
       даже если платформа отчиталась нулевым инсетом навбара (см. §5, разбор D1);
   - стартовый фокус: `HomeStartFocusAttempts = 6`, `HomeStartFocusRetryMillis = 50L` и
     `suspend fun retryFocus(maxAttempts, delayMillis, focus: () -> Boolean): Boolean` — повторяет
     попытку, пока `focus()` не вернёт `true`, с паузой между попытками (окно ожидания 5×50 = 250 мс);
     `maxAttempts <= 0` → `false` без вызовов.

2. **`V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeScreen.kt`**:
   - **D1, раскладка.** `Surface` → `BoxWithConstraints(Modifier.fillMaxSize())`; внутри
     `val layout = homeLayout(availableHeight = maxHeight, reportedBottomInset = WindowInsets.navigationBars
     .asPaddingValues().calculateBottomPadding())`. `Column`:
     `fillMaxSize() → statusBarsPadding() → padding(horizontal = 16.dp, vertical = 12.dp) →
     padding(bottom = layout.bottomInset)`; `.navigationBarsPadding()` с `Column` **снят** — он заменён
     явным резервом (тот же инсет, но с полом 64 dp). Список пулов остался `LazyColumn(weight(1f))`,
     поэтому нижние кнопки по-прежнему прижаты к низу **безопасной** области; в ветке «нет пулов»
     добавлен `Spacer(Modifier.weight(1f))`, чтобы кнопки и там стояли внизу.
   - **D1, размер кнопки.** `HomeVpnButton` получил параметр `diameter: Dp` (было жёстко 220 dp):
     `Box(Modifier.size(diameter))`, `Canvas(Modifier.size(diameter))`,
     `Icon(Modifier.size(diameter * HomeToggleIconFraction))` — иконка облака/щита остаётся 150 dp при
     220 dp и масштабируется вместе с кнопкой. Пульс — `Modifier.scale(1f..1.06f)`, это **draw-only**
     трансформация (`graphicsLayer`), размер узла и `bounds` в `ui_dump` она не меняет: кнопка как была
     `220 dp` (455 px при плотности 2.0685), так и остаётся. Свечение — `drawCircle(style = Stroke)` внутри
     того же `Canvas`, размеров не добавляет.
   - **D2, стартовый фокус.** Одиночный
     `LaunchedEffect(Unit) { runCatching { toggleFocusRequester.requestFocus() } }` заменён на
     `LaunchedEffect(Unit) { retryFocus { runCatching { toggleFocusRequester.requestFocus() }.isSuccess } }`;
     добавлен повтор при возврате в окно:
     `val focusScope = rememberCoroutineScope(); LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { focusScope.launch { retryFocus { ... } } }`.
     Возврат из MainScreen (`openMainList = false`) пересоздаёт `HomeScreen` → срабатывает
     `LaunchedEffect(Unit)`; возврат из свёрнутого состояния (приложение вернули на передний план) ловит
     `ON_RESUME`. `dpadBack.onFocusToggle` (политика BACK → фокус на кнопку) не менялся.
   - **Порядок фокуса** не менялся: кнопка VPN → строки пулов → «Открыть приложение» → «Свернуть приложение».

3. **`V2rayNG/app/src/test/java/com/v2ray/ang/ui/main/HomeLayoutFocusTest.kt`** — новый JVM-тест (11 кейсов,
   подробности §3).

Строки (`values/strings.xml`, `values-ru/strings.xml`), drawable, `Dpad.kt`, `DpadBackPolicy.kt`,
`MainActivity.kt`, `AndroidManifest.xml`, `build.gradle.kts`, `gradle/libs.versions.toml`, `scripts/ui/**`,
`core/**`, `smartpool/**` — **не менялись**.

## §2. Поведение до/после и что проверять в `ui_dump`

### 2.1. D1 — нижние кнопки и окно

**До (отчёт 76 §3.1/§3.6, TV-билд, окно 1080×2400, плотность 2.0685):** `Column` занимал всё окно
0..2400, потому что `WindowInsets.navigationBars` в TV-прогоне пришёл **нулевым** (арифметика дампа
сходится до пикселя: кнопка VPN `25..480`, статус `497..535`, строки `558..863`, «Открыть приложение»
`2160..2259`, «Свернуть приложение» `2276..2374`, нижний паддинг 25 px → 2400). Системная полоса
занимает 2292..2400 (108 px = 52 dp), поэтому кнопка «Свернуть приложение» и её текст оказывались в
зоне системной панели: `ui_dump` обрезал контейнер до `[33,2276,1047,2292]`, узел-текст отдавался как
`[0,0,0,0]`, `tap --text "Свернуть приложение"` → `tap: [0,0]`.

**После (та же геометрия):** `bottomInset = max(0, 64 dp) = 64 dp`, плюс прежние 12 dp паддинга → от
нижнего края окна отступает 76 dp = 157 px. При длинном списке пулов (список забирает `weight(1f)`) низ
кнопки «Свернуть приложение» = `2400 − 157 = 2243 px`, то есть **на 49 px (24 dp) выше** границы 2292.
При трёх пулах (данные прогона 76) список не растягивается на всё окно: суммарная высота блока
(кнопка 455 + статус ~40 + список ~305 + две кнопки ~215 + отступы ~70) ≈ 1090 px, кнопки уходят
вверх (≈ 990..1090 px) и остаются в кадре. Если платформа сообщает навбар 52 dp, резерв всё равно 64 dp.
На низком окне (≤ 636 dp) кнопка VPN сжимается (до 140 dp), а не выносит кнопки за границу.

**Что смотреть в `ui_dump` на переприёмке (отчёт 78, TV-билд):**
- у «Свернуть приложение» должен быть **ненулевой** узел-текст и контейнер `View` с `y2 <= 2292`
  (ожидаемо `y2 ≈ 2243` при длинном списке или заметно выше при 3 пулах), с запасом ≥ 8 dp до 2292;
  то же у «Открыть приложение»;
- `tap --text "Свернуть приложение"` → координаты **внутри** кнопки (не `[0,0]`), приложение уходит
  в фон (`foreground_after=com.v2ray.ang.fdroid` или лаунчер, `focus` возвращает TV);
- кнопка VPN: `desc` «VPN выключен» / «VPN включён», `bounds` по-прежнему ~455×455 px (220 dp) на
  окне 2400 px, `[313,25,768,480]` (верх не сдвинулся: `statusBarsPadding()` в TV-прогоне даёт 0);
- при включённом VPN статус «Подключено…» (2 строки) и щит **не** ломают раскладку: `bounds` кнопок
  всё те же, `y2 <= 2292`;
- на телефоне с флагом «Стартовый экран для пульта» (B3): кнопка «Свернуть приложение» выше навбара,
  нажимается тапом; сверху добавлен `statusBarsPadding()`, так что кнопка VPN больше не заезжает под
  статус-бар.

### 2.2. D2 — стартовый фокус

**До:** один `requestFocus()` в `LaunchedEffect(Unit)`, ошибка «FocusRequester is not initialized» на
первом кадре свежесозданного окна глоталась `runCatching`, фокус терялся (отчёт 76: после
`install -r` + `focus` — 0 px `#f97910`, `key dpad_center` не переключал VPN; после `force-stop` —
6082 px и всё работало).

**После:** до 6 попыток с шагом 50 мс (окно 250 мс) в `LaunchedEffect(Unit)`, плюс тот же цикл на
`Lifecycle.Event.ON_RESUME` (возврат в окно). Фокус останавливает цикл на первом же успехе, поэтому
лишних `requestFocus()` нет и фокус не «дёргается».

**Что смотреть:** после `adb install -r` + `focus` (первый запуск) — рамка `#f97910` на кнопке
(≈ 6082 px, bbox ≈ `[313,25,767,479]`) и `key dpad_center` переключает VPN (`desc` меняется на
«VPN включён»/«VPN выключен»); повторить 3 запуска, в том числе `am force-stop` + `focus`;
после возврата из MainScreen (`key back`) и после сворачивания + `focus` рамка снова на кнопке.

## §3. Тесты

- **Новый тест** `V2rayNG/app/src/test/java/com/v2ray/ang/ui/main/HomeLayoutFocusTest.kt` — 11 кейсов,
  чистый JVM (Compose runtime/Android не поднимаются):
  - `homeLayout` на окне отчёта 76 (1160 dp, инсет 0) → кнопка 220 dp, резерв = `HomeBottomSafeInset`,
    и резерв ≥ 52.2 + 8 dp (закрывает наблюдаемую системную полосу с запасом);
  - сообщённый инсет 52 dp не уменьшает резерв; сообщённый инсет 96 dp побеждает резерв;
  - низкое окно 400 dp → кнопка ужата до минимума 140 dp (а не 88 dp), не больше максимума;
  - среднее окно 720 dp → кнопка = 720 × 0.22 = 158.4 dp, резерв = 64 dp;
  - доля иконки: 220 dp × `HomeToggleIconFraction` = 150 dp (как было до фикса);
  - `retryFocus`: успех с первой попытки (1 вызов), успех с третьей (3 вызова — сценарий
    «not initialized»), отказ после `maxAttempts` (ровно `maxAttempts` вызовов, `false`),
    `maxAttempts = 0` → `false` без вызовов;
  - константы: попыток ≥ 3, шаг 1..200 мс, окно повтора ≥ 200 мс.
- **UNIT fdroid (XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`), baseline 124 набора /
  737 тестов / 0 failures / 0 errors / 1 skipped:**
  **125 наборов / 748 тестов / 0 failures / 0 errors / 1 skipped**, `BUILD SUCCESSFUL in 4m 7s`
  (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`, каталог результатов
  удалён перед прогоном, `ANDROID_HOME=E:\Android\Sdk`). Прирост +1 набор / +11 тестов = новый
  `HomeLayoutFocusTest`. По XML: `ui.main.HomeLayoutFocusTest` — 11 тестов, 0 падений;
  `ui.main.HomeGateTest` — 17, 0 падений; `ui.compose.DpadBackPolicyTest` — 17, 0 падений;
  `ui.main.HomeVpnIconTest` — 3, 0 падений.
  (Первый прогон упал на компиляции за 3 мин: `retryFocus` вызывался из не-suspend блока
  `LifecycleEventEffect` — исправлено `rememberCoroutineScope()` + `launch`; параметр `size: Dp` в
  `HomeVpnButton` затенил `DrawScope.size` в `size.minDimension` — переименован в `diameter`.)
- **Линт** `:app:lintFdroidDebug` → `V2rayNG/app/build/reports/lint-results-fdroidDebug.txt`
  (baseline 0 errors / 287 warnings): **`0 errors, 287 warnings`** (`lint-results-fdroidDebug.txt`, mtime
  04:30:03 local = 01:30:03Z; упоминаний `HomeScreen`/`HomeGate`/`HomeLayoutFocusTest` в отчёте линта — **0**).

## §4. Clean-core и сборка

- **Грепы по изменённым/новым файлам** (`HomeScreen.kt`, `HomeGate.kt`, `HomeLayoutFocusTest.kt`):
  - `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
    → **0 совпадений** (`git grep`, exit 1);
  - `\.protect\(` → **0**; `println\(` → **0** (`git grep` по тем же трём файлам, exit 1).
- **`git diff --stat`** по `V2rayNG/gradle/libs.versions.toml`, `AndroidManifest.xml`, `core`, `smartpool`,
  `app/build.gradle.kts`, `scripts` → **пусто** (новых зависимостей нет, `core/**`/`smartpool/**` не
  тронуты); `git status --short` — только `HomeGate.kt`, `HomeScreen.kt`, новый `HomeLayoutFocusTest.kt`
  и сам отчёт.
- **APK** (пересборка обоих флейворов для переприёмки, `ANDROID_HOME=E:\Android\Sdk`):
  - сверка mtime: последние правки исходников — `HomeScreen.kt` 03:55:37 local (00:55:37Z),
    `HomeLayoutFocusTest.kt` 03:46:01 local; **APK новее исходников**;
  - fdroid (`V2rayNG\app\build\outputs\apk\fdroid\debug\`): `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` —
    04:22:48 local (01:22:48Z), **34 580 135 Б**; `…-fdroid_universal.apk` — 04:21:51, 80 007 920 Б;
    `…-fdroid_armeabi-v7a.apk` — 04:21:36, 35 352 375 Б; `…-fdroid_x86.apk` — 04:22:48, 36 351 471 Б;
    `…-fdroid_x86_64.apk` — 04:21:36, 35 881 249 Б;
  - tv (`V2rayNG\app\build\outputs\apk\tv\debug\`, имена без `-tv`): `v2rayNG_2.3.10_arm64-v8a.apk` —
    04:15:16 local (01:15:16Z), **34 289 388 Б**; `v2rayNG_2.3.10_universal.apk` — 04:15:05, 79 717 173 Б;
    `v2rayNG_2.3.10_armeabi-v7a.apk` — 04:15:11, 35 061 628 Б; `v2rayNG_2.3.10_x86.apk` — 04:15:12,
    36 060 724 Б; `v2rayNG_2.3.10_x86_64.apk` — 04:15:02, 35 590 502 Б;
  - оба APK собраны фоновым прогоном `:app:lintFdroidDebug :app:assembleTvDebug :app:assembleFdroidDebug`
    (запущен 00:55Z, завершён уже после остановки агента по лимиту 1 ч; числа сняты оркестратором с диска).

## §5. Отклонения и решения

### 5.1. D1: почему `navigationBarsPadding()` не сработал — арифметика дампа 76

`enableEdgeToEdge()` вызывается один раз для всех активити (`ui/base/BaseComponentActivity.kt:16`),
манифест и тема у флейворов общие (`tv` отличается только `BuildConfig.TV_BUILD`, `app/build.gradle.kts`),
`HomeScreen` рисуется прямо в `setContent`. Тем не менее дамп отчёта 76 §3.1 сходится только с одной
раскладкой: `Column` занимал **всё окно 2400 px** (кнопка VPN `25..480`, статус `497..535`, список
`558..863`, «Открыть приложение» `2160..2259`, «Свернуть приложение» `2276..2374`, нижний паддинг 25 px;
если бы инсет 108 px применился, кнопки стояли бы на `2053..2151` и `2168..2266` — дамп этого не
показывает). Значит, в TV-прогоне `WindowInsets.navigationBars` пришёл **нулевым** (даже при том, что
системная полоса занимает 2292..2400 и accessibility режет по ней узлы — отсюда `[33,2276,1047,2292]`
у контейнера и `[0,0,0,0]` у текста). Тот же `enableEdgeToEdge` в fdroid-прогоне инсеты отдаёт
(FAB `[947,2241,997,2291]` в §3.8 отчёта 76 — выше 2292), то есть это особенность состояния окна
именно TV-запуска, которую по коду однозначно не воспроизвести (устройство трогать было нельзя).

**Решение:** не полагаться на отчёт платформы. `homeLayout()` задаёт **пол** нижнего резерва 64 dp
(`HomeBottomSafeInset`) — он больше наблюдаемой в отчёте 76 системной полосы (52.2 dp) и оставляет ≥ 8 dp
запаса; если платформа сообщает инсет больше, побеждает он. Дополнительно (страховка от низкого окна)
размер кнопки VPN стал параметром (220 dp → до 140 dp по доле 0.22 высоты окна). Прокрутку
(`verticalScroll`) **не** добавлял: она не решает тап по невидимой кнопке (её всё равно надо уместить),
а в сочетании с `LazyColumn(weight)` несовместима (бесконечные ограничения высоты); расчёт показывает,
что при резерве 64 dp и минимальной кнопке 140 dp нижние кнопки выходят за окно только на окнах ниже
~380 dp, чего у телефона/ТВ нет.

### 5.2. D2: почему одной попытки мало и почему добавлен `ON_RESUME`

`FocusRequester.requestFocus()` до привязки узла бросает `IllegalStateException` («FocusRequester is not
initialized»); в отчёте 76 это случилось на первом показе окна после `install -r`. `retryFocus()`
повторяет попытку до 6 раз с шагом 50 мс (окно 250 мс — заведомо больше пары кадров) и выходит на первом
успехе. Повторный запрос на `ON_RESUME` добавлен потому, что возврат из свёрнутого состояния не
пересоздаёт композицию (`LaunchedEffect(Unit)` не срабатывает), а возврат из MainScreen пересоздаёт —
его по-прежнему закрывает `LaunchedEffect(Unit)`. `LifecycleEventEffect(ON_RESUME)` не срабатывает, если
жизненный цикл уже `RESUMED` в момент входа в композицию, поэтому оба эффекта нужны и не конфликтуют
(цикл останавливается на первом успехе). `dpadToggleKey`, `dpadBack.onFocusToggle`, порядок фокуса и
`rememberDpadFocusRequester` в `Dpad.kt` не менялись.

### 5.3. D3: разбор SOCKS 10807 по коду (код **не** менялся)

Прочитано: `core/CoreDirectSocks.kt`, `core/CoreConfigInboundBuilder.kt`,
`smartpool/SmartPoolConfigBuilder.kt` (`addDirectSocksExit`), тест `core/DirectSocksInboundTest.kt`.

- **Что поднимается:** inbound `socks-10807` (`AppConfig.TAG_SOCKS_DIRECT`), порт 10807, `protocol=socks`,
  `auth=noauth`, `listen = lanListenHost()` (127.0.0.1 при выключенном LAN-шаринге — в §6 отчёта 76
  тумблер LAN выкл), `udp = PREF_SOCKS_ENABLE_UDP`, sniffing `enabled = PREF_SNIFFING_ENABLED`
  (`destOverride = [http, tls, quic]`, `routeOnly = PREF_ROUTE_ONLY_ENABLED`); outbound `direct-original`
  = `freedom` c `sockopt.domainStrategy = AsIs`; правило `field, inboundTag=[socks-10807] →
  direct-original` вставляется `prependRule` в **позицию 0**.
- **Оба пути:** A — `CoreConfigInboundBuilder.configureInbounds()` (обычный профиль; предикат
  `CoreDirectSocks.shouldEnable(vpn, enableLocalProxy, socksPort, httpPort)`), B —
  `SmartPoolConfigBuilder.addDirectSocksExit()` (пул; тот же предикат, та же пара
  `addInboundAndOutbound` + `prependRule`). Тесты `testPathAPrependsRuleAbovePrivateIp` и
  `testPathBAddsDirectSocksInbound` фиксируют: inbound на 10807 последний, правило — первое, private-IP
  правило ниже.
- **Идемпотентность/гонки:** `addInboundAndOutbound` не дублирует ни outbound (по тегу), ни inbound
  (по тегу), и **не** добавляет inbound, если порт 10807 уже занят другим inbound'ом (warn в лог);
  `prependRule` не дублирует правило и не вставляет его без inbound'а. Конфиг каждый раз собирается
  заново (новый `V2rayConfig`) при `ToggleService`/смене пула — состояния «inbound есть, правила нет»
  или наоборот в коде нет.
- **Что реально может дать 000/таймаут:** `direct-original` резолвит имя средствами устройства
  (`AsIs`), а при поднятом VPN DNS устройства идёт в TUN → ядро → диспетчер пула; пока пул выбирает
  лидера (сразу после старта сервиса и при смене пула), резолв/коннект подвисают → curl ждёт 20 с →
  `000`. Это тот же сценарий, что в отчёте 76 для 10808 («000 с первого раза, 204 со второго, в этот
  момент пул переключал лидера»).
- **Чего код объяснить не может:** «10807 **http** → 204». На 10807 стоит SOCKS-inbound; HTTP-прокси
  запрос (`curl -x http://…`) не SOCKS5-приветствие, xray закрывает соединение → curl отдал бы 000.
  HTTP-inbound в конфиге один (`SettingsManager.getHttpPort()`), и по отчёту 76 §3.8 порта 10809 в
  LISTEN нет. Значит, пара «10807 http → 204 / 10807 socks → 000» из §3.2 отчёта 76 — почти наверняка
  артефакт замера (перепутаны/переиспользованы пробы). `302` в отчёте 73 — ответ captive-portal-перехвата
  (у `generate_204` 302 не бывает), то есть запрос тогда реально ушёл «в оригинал» через сеть устройства
  и `direct-original` работал.
- **Вывод:** явного дефекта в коде не найдено, правок в `core/**`/`smartpool/**` нет. На переприёмке:
  после `adb forward tcp:10807 tcp:10807` — `curl --noproxy '*' --socks5-hostname 127.0.0.1:10807
  http://cp.cloudflare.com/generate_204` 3 раза с паузой ~2 с и запасом 10–15 с после включения VPN
  (лидер уже выбран), затем для контраста `10808`; при `000` — `/status` (`leader`, `pool.available`,
  `pool.inCooldown`) и время с момента переключения пула.

## §6. Риски и остатки

- **Проверка только статикой:** устройство `ca8fcf7` по условию не трогалось, поэтому D1/D2 подтверждаются
  только расчётом, тестами и сборкой APK; фактический `ui_dump` — на этапе 3 (отчёт 78).
- **Зазор 64 dp** — константа под наблюдаемую системную полосу 52.2 dp (телефон владельца). На
  устройстве с более высоким навбаром (планшет/жестовая полоса + вырез) резерв берётся из
  `WindowInsets.navigationBars`, если платформа его отдаёт; если не отдаёт — остаётся 64 dp.
  `displayCutout` в резерв не добавлен: вырез снизу на целевом устройстве отсутствует, а при
  `enableEdgeToEdge` на API 30+ нижний вырез входит в `navigationBars`.
- **`statusBarsPadding()`** в TV-прогоне нулевой (верх не сдвинется, `[313,25,768,480]` сохранится),
  на телефоне с флагом — уберёт заезд кнопки под статус-бар. Если на TV-устройстве статус-бар
  начнёт отдавать инсет, контент просто сдвинется вниз на его высоту.
- **Иконка/пульс:** `Modifier.scale` — draw-only, `bounds` кнопки не меняются; `Canvas` свечения рисует
  внутри `size(diameter)`.
- **D3** остаётся наблюдением: если на переприёмке `10807` socks снова даст `000` при живом `10808`,
  это уже повод копать `direct-original`/DNS (например, `domainStrategy`), но по текущему коду
  дефекта нет.
- Прочее: `rememberCoroutineScope()` + `launch` в `ON_RESUME` — корутина живёт в композиции
  `HomeScreen`, при уходе с экрана отменяется (это безопасно: цикл короткий).

## §7. Чек-лист этапа 3 (переприёмка №2, отчёт 78)

Сначала — исправления этого отчёта (свежие APK ставить `adb install -r`):

1. **D1-тап в TV:** `dump` HomeScreen — у «Свернуть приложение» и «Открыть приложение» ненулевые bounds,
   `y2 <= 2292` с запасом ≥ 8 dp; `tap --text "Свернуть приложение"` → координаты внутри кнопки
   (не `[0,0]`), приложение свернулось (`foreground_after` ≠ `com.v2ray.ang.tv`), `focus` возвращает;
   то же для `tap --text "Открыть приложение"` → MainScreen; в состоянии VPN вкл (щит, статус
   «Подключено…») — те же bounds и те же тапы.
2. **D2-фокус (TV):** после `adb install -r` + `focus` — рамка `#f97910` на кнопке VPN (≈ 6082 px,
   bbox ≈ `[313,25,767,479]`), `key dpad_center` переключает VPN; **3 запуска подряд**, в том числе
   `am force-stop com.v2ray.ang.tv` + `focus`; после `key back` из MainScreen и после сворачивания +
   `focus` — рамка снова на кнопке.
3. **D3:** `10807` socks → **204** в TV и в fdroid, **3 повтора** (после `adb forward tcp:10807
   tcp:10807`, `--noproxy '*'`, пауза 10–15 с после включения VPN); `10808` socks → 204; при `000` —
   зафиксировать `/status` и время с момента переключения пула.

Затем — **непройденные пункты отчёта 76 §5** (идти с них, не тратя час на уже подтверждённое):

4. **A7 Nearby в TV (7.2.10):** дровер → Nearby Share Sync → «Отправить», «Получить (сканировать QR)»,
   переключатель «Передавать конфиги Gist» → вкл → «Отправить» → QR/токен/`payloadBytes`, `key back`.
5. **A8 негатив guard'а (7.2.11):** `am start -a android.settings.SETTINGS` → `key dpad_center` с
   `--target com.v2ray.ang.tv` → `ok:false` (guard не пускает в чужой пакет).
6. **A5 перечитывание списка пулов при возврате:** сменить пул на MainScreen (или через профиль) →
   `key back` на HomeScreen → дамп: `✓` на новом пуле, список перечитан.
7. **B1 T10-негативы:** `key home`, `key recents`, `key power` → `key_not_allowed`; `tap 500 500` →
   `bad_args`; `key dpad_center` → `ok:true`, `keycode 23`.
8. **B2 D-pad на главном fdroid:** стартовый фокус, VPN вкл/выкл с пульта, Nearby из дровера,
   Подписки → `SubEditActivity`, двухступенчатый Back (фокус на FAB → сворачивание).
9. **B3 HomeScreen по флагу на телефоне:** включить «Стартовый экран для пульта» → иконки облако/щит
   на телефоне, кнопка «Свернуть» выше навбара и нажимается тапом (это же — проверка D1 на телефоне),
   `statusBarsPadding()` не даёт кнопке VPN заехать под статус-бар.
10. **B4 Nearby-переключатель в fdroid** (тот же экран Nearby, что в A7).
11. **B5, часть:** `logcat -d | grep 'built multi-inbound config'` → `rules = cand + 3` при `packs=0`
    (снять сразу после включения VPN, пока буфер не прокрутился), `EMPTY pool` → 0,
    `invalid filter regex` → 0, `FATAL EXCEPTION` → 0 (crash + main).
12. **Реальный приём Nearby** сканом со второго устройства — если недоступно, честное «НЕ ПРОВЕРЕНО».

## §8. Состояние для следующего агента

- **Готово (отчёт 77):** D1 — раскладка `HomeScreen` больше не зависит от того, отдаёт ли платформа
  инсет навбара: нижний резерв 64 dp + адаптивный размер кнопки VPN (220 → до 140 dp) + `statusBarsPadding()`;
  D2 — стартовый фокус запрашивается до 6 раз с шагом 50 мс и повторно на `ON_RESUME`; D3 — разобран по
  коду, дефекта нет, `core/**`/`smartpool/**` не менялись.
- **Изменённые/новые файлы:** `HomeScreen.kt`, `HomeGate.kt`, новый `HomeLayoutFocusTest.kt`.
- **Числа:** UNIT fdroid — **125 наборов / 748 тестов / 0 failures / 0 errors / 1 skipped** (XML
  `test-results\testFdroidDebugUnitTest`, `HomeLayoutFocusTest` 11); линт — **0 errors / 287 warnings**
  (04:30:03 local = 01:30:03Z, упоминаний изменённых файлов 0); APK fdroid arm64 04:22:48 local
  (01:22:48Z) / 34 580 135 Б, tv arm64 04:15:16 local (01:15:16Z) / 34 289 388 Б (новее исходников).
- **Следующий номер отчёта — 78** (этап 3, переприёмка №2, чек-лист §7); затем **T12 — отчёты 79–81**.
- **Напоминания:** свежие APK ставить `adb install -r` (имена/время — §4); правило безопасных тапов T10
  (все тапы/свайпы/клавиши только через обвязку `app_ui.py --target …`, меню ⋮ не открывать, `ok:false` —
  остановиться и записать причину); долгие команды (install, тесты, curl с таймаутом 20 с) — в фон и
  забирать через `background_wait`/`background_output`; перед TV-прогоном выключать VPN в fdroid и
  наоборот; в конце прогона: TV VPN выкл, fdroid на переднем плане с VPN вкл и пулом `Overseas Auto`,
  `adb forward/reverse` сняты.

