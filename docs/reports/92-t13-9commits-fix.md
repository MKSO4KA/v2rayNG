# 92 — T13, этап 2: реализация догона 9 коммитов upstream до `2.4.10`

Ветка: `clean-core-upstream-20261230` @ `cb79637d` (T13-1 уже сделана оркестратором: указатель сабмодуля `AndroidLibXrayLite` `00e805b` → `3cb2f5d` закоммичен, ветка запушена).
Ничего не коммитилось и не пушилось; устройство `ca8fcf7` не трогалось.

---

## §1 Что сделано (по коммитам)

Основание: отчёт 91 (`docs/reports/91-t13-9commits-recon.md`), план §5 (T13-1…T13-10), решения оркестратора В-1…В-6.

### 1.1 `0570fc0a` — Update native core and delay measurement calls — **взят с адаптацией**

Ядро обновлено оркестратором (T13-1: сабмодуль `3cb2f5d` = `v26.12.31`, xray-core `b1ed35bdafa1`). В Kotlin перенесены все call-site'ы новых сигнатур (`MeasureDelay(url, timeoutSec int64)` / `MeasureOutboundDelay(config, url, timeoutSec int64)`):

| файл | что сделано |
|------|-------------|
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreNativeManager.kt` | `measureOutboundDelay(config, testUrl, timeoutSec: Long = SettingsManager.getRealPingTimeout())` → `Libv2ray.measureOutboundDelay(config, testUrl, timeoutSec)`; добавлен `import com.v2ray.ang.handler.SettingsManager`. Дефолтный параметр сохраняет вызовы `core/RealPingWorkerService.kt` без правок. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreDelayTester.kt` | два вызова (строки 47, 56) → `coreController.measureDelay(<url>, SettingsManager.getRealPingTimeout())`. У нас это место живёт здесь, а не в `CoreServiceManager.kt` (как у апстрима). SmartPool-фолбэк `measureViaSmartPoolDispatcher` (Java `HttpURLConnection` через SOCKS, 6 с) не менялся. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/crash/SmartPoolDryRunValidator.kt` | наш собственный вызов `testOutboundsSyntax`: третий аргумент **`0`** (В-2) — валидатор синтаксиса не зависит от пользовательской настройки, дефолт ядра 12 с; комментарий в коде. |

Поведенческое изменение ядра `5b5a1dd` (`continue` → `break` в `measureInstDelay`, одна попытка при ошибке) — берём как есть (В-4), Kotlin-кода не касается, отмечено в §5 (риски).

### 1.2 `8897c1dd` — Configurable real-delay test timeout (#6712) — **взят с адаптацией**

| файл | что сделано |
|------|-------------|
| `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt` | `const val PREF_REAL_PING_TIMEOUT = "pref_real_ping_timeout"` рядом с `PREF_REAL_PING_CONCURRENCY`. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/handler/SettingsManager.kt` | `fun getRealPingTimeout(): Long` — `MmkvManager.decodeSettingsString(PREF_REAL_PING_TIMEOUT)?.toLongOrNull() ?: 0L`, затем `coerceAtLeast(0L)`; вставлено сразу после `getRealPingConcurrency()` (текст и KDoc как у апстрима). |
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreNativeManager.kt` | параметр `timeoutSec: Long = SettingsManager.getRealPingTimeout()` (см. 1.1). |
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreDelayTester.kt` | оба `measureDelay` получают `SettingsManager.getRealPingTimeout()` (у апстрима это `CoreServiceManager.kt`). |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsCoreAdvancedGroups.kt` | в `AdvancedSettingsGroup`: `var realPingTimeout by rememberMmkvString(AppConfig.PREF_REAL_PING_TIMEOUT, "0")` и `SettingsEditItem(stringResource(R.string.title_pref_real_ping_timeout), value = realPingTimeout, keyboardNumber = true, onValueChanged = { realPingTimeout = it })` **сразу под** полем `title_pref_delay_test_url`. Апстримовый `real_ping_concurrency` в нашем UI не выведен (В-3), поэтому «после concurrency» у нас = «после delay test url». |
| `V2rayNG/app/src/main/res/values/strings.xml` | `<string name="title_pref_real_ping_timeout">Real-delay test timeout (seconds, default: 12)</string>` — после `title_pref_real_ping_concurrency`. |
| `V2rayNG/app/src/main/res/values-ru/strings.xml` | `<string name="title_pref_real_ping_timeout">Время ожидания теста реальной задержки (секунды, по умолчанию: 12)</string>` — там же. |

Остальные 11 локалей апстрима (ar/az/bn/bqi-rIR/fa/ps/pt-rBR/pt-rPT/vi/zh-rCN/zh-rTW) **не трогались** (В-5 / Q-7).

### 1.3 `e20a08af` — up 2.4.10 — **взят**

`V2rayNG/app/build.gradle.kts:16-17`: `versionCode = 769 → 770`, `versionName = "2.4.9" → "2.4.10"`. Тулчейн-блок не менялся. Имён `2.4.9` в `res/`/коде нет (версия берётся из `BuildConfig`), см. §3.

### 1.4 `686dfd87` — Register file picker handlers when creating each activity (#6690) — **частично**

| файл | что сделано |
|------|-------------|
| `V2rayNG/app/src/main/java/com/v2ray/ang/helper/FileChooserHelper.kt` | переписан по апстриму: обработчики — параметры конструктора, лаунчер регистрируется в инициализаторе поля (при создании активности), колбэк-полей нет, `launch()` без аргументов. **MIME — параметр конструктора** `mimeType: String = "*/*"` (наш `ScannerActivity` остаётся с `image/*`). `createDocument`/`CreateDocument`-контракт **не тащились** (В-1, вызовов нет). |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/base/HelperBaseComponentActivity.kt` | удалены мёртвые `fileChooser`, `launchFileChooser`, `launchCreateDocument`, импорты `Uri`/`FileChooserHelper`; остались `permissionRequester` и `qrCodeScanner` (+ `checkAndRequestPermission`, `launchQRCodeScanner`). Базовый класс и имя не менялись. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/ScannerActivity.kt` | поле `private val files = FileChooserHelper(this, "image/*", onFileSelected = { uri -> decodeQRCodeFromImage(uri) })`; `showFileChooser()` → `files.launch()`; декодирование вынесено в `decodeQRCodeFromImage(uri: Uri)` (тело прежнее). MIME `image/*` сохранён. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainActivity.kt` | поле `private val files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })` (объявлено сразу после `mainViewModel`); `importConfigLocal()` → `files.launch()`; чтение потока на главном потоке удалено. |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainViewModel.kt` | новый `fun importConfigFile(uri: Uri)`: чтение файла в `viewModelScope.launch(ioDispatcher)` (`app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }`), ошибка чтения/пустой файл → `toastError(R.string.toast_failure)`, затем `launchLoading { actionHandler.importBatch(text, uiState.value.selectedGroupId, { setupGroupTab(true) }, { toastError(R.string.toast_failure) }) }`. Адаптация вместо апстримовой перегрузки `importBatch(readText: () -> String?)`: у нас `MainActionHandler.importBatch` уже `suspend` и работает внутри `withContext(ioDispatcher)`, поэтому чтение осталось в ViewModel и вне главного потока. |

Ничего из `ui/mobile/**`, `ui/tv/**`, `vm/**`, `BackupActivity`, `UserAssetActivity`, `TvUserAssetActivity`, `LogcatActivity`, `AppNotification` не переносилось (В-1; этих файлов у нас нет).

### 1.5 Не применимо (н/п)

- `2d45c0ef` (Update AndroidLibXrayLite) — поглощён T13-1 (выехали сразу на `3cb2f5d`).
- `2ac2e7eb` (TV drawer mouse, #6702) — нет `ui/tv/**`.
- `181e88b4` (Logcat untagged frames, #6708) — нет `LogcatActivity`/`ui/logcat/**`.
- `4d82dc9a` (Persian, #6715) — Q-7 (локали-переводы не берём).
- `0daa48a8` (AppNotification, #6711) — нет `AppNotification`; наш `ui/compose/SnackBar.kt` комбинации `Surface + shadowElevation>0 + Modifier.clickable` не содержит.

### 1.6 Итог по файлам рабочего дерева (все — в рабочем дереве, не закоммичено)

```
 M V2rayNG/app/build.gradle.kts
 M V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreDelayTester.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreNativeManager.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/handler/SettingsManager.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/helper/FileChooserHelper.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/crash/SmartPoolDryRunValidator.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/ScannerActivity.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/base/HelperBaseComponentActivity.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainActivity.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainViewModel.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsCoreAdvancedGroups.kt
 M V2rayNG/app/src/main/res/values-ru/strings.xml
 M V2rayNG/app/src/main/res/values/strings.xml
```
(14 файлов, `+96/-123`; плюс артефакты `libv2ray.aar`/`libv2ray.aar.commit` после `make core`/`make deploy`, см. §2.)

---

## §2 `make core` / `make deploy`

**Исходное состояние (перед сборкой):** сабмодуль `AndroidLibXrayLite` — `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75` (`git describe --tags` = **`v26.12.31`**), указатель в `HEAD` (`cb79637d`) — тот же (`git -C AndroidLibXrayLite status --short` пуст). `hev-socks5-tunnel` — `74a76b9e` (2.21.0), не пересобирался (`make tunnel` не запускался). Старый AAR: `V2rayNG/app/libs/libv2ray.aar` 55 085 098 Б, штамп `libv2ray.aar.commit` = `00e805b705cbdb1bd935450e62bdf56558241e3c`.

**`make core`** (`C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make core"`, в фоне):

- результат: **успех**, `exit 0`, время **8m18s** (оценка была 14–17 мин; в этот раз гомобиль-часть уже была в кэше модулей);
- вывод: `[1/4] Preparing Go Core assets...` → `[3/4] Compiling Go Core (Xray Lite) -> AAR (In-flight Isolated Build)...` → гомобиль собрал `libgojni` под `arm/arm64/386/amd64` + `classes.jar` (в списке классов — `libv2ray/CoreController.class`, `libv2ray/Libv2ray.class`) → `=== [FINALLY] Restoring original submodule state ===` → **`-> [OK] AAR built from submodule commit 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`**;
- артефакт: `AndroidLibXrayLite/libv2ray.aar` **55 420 178 Б** (было 55 085 098 Б);
- сеть: прокси не использовался, GitHub/GOPROXY доступны напрямую — `go install gomobile`/`go mod tidy` прошли без ошибок;
- `git -C AndroidLibXrayLite status --short` после сборки — **пусто** (trap вернул `go.mod`/`go.sum`/`gen_assets.sh`; `buildtools` и временные файлы убраны).

**`make deploy`** (`make deploy: guard_aar`):

```
=== [GUARD] AAR <-> AndroidLibXrayLite submodule ===
  submodule HEAD:   3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
  recorded pointer: 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
  [OK] libv2ray.aar was built from 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75.
[4/4] Deploying artifacts to V2rayNG project...
DONE! Artifacts deployed to /e/v2rayNG/V2rayNG/app/libs
```

- `guard_aar` прошёл **без FATAL/WARN** (указатель в HEAD = сабмодуль = штамп AAR = `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`);
- `V2rayNG/app/libs/libv2ray.aar` **55 420 178 Б** (+335 080 Б к T12), `V2rayNG/app/libs/libv2ray.aar.commit` = **`3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`**;
- оба файла под `.gitignore` (`V2rayNG/app/libs`), в `git status` не появляются; попутно `deploy` скопировал hev-бинарники из `libs/` (без изменений по содержимому — `make tunnel` не запускался);
- версия xray-core в новом AAR (по `go.mod` сабмодуля `3cb2f5d`): **`v1.260327.1-0.20261231044821-b1ed35bdafa1`** (xray-core `b1ed35bdafa1`, дата 2026-12-31), `libVersion` в `libv2ray_main.go` = **41**, `git -C AndroidLibXrayLite describe --tags` = **`v26.12.31`**.

---

## §3 Проверки

Все прогоны — после `make core`/`make deploy` (AAR `3cb2f5d…`, 55 420 178 Б) и после правки KDoc в `ScannerActivity.kt` (§4). Два Gradle одновременно не запускались.

### 3.1 UNIT (полный прогон)

Команда (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`, каталог `app\build\test-results\testFdroidDebugUnitTest` удалён перед прогоном):

```
.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain
```

- `BUILD SUCCESSFUL in 3m 58s` (28 actionable tasks: 28 executed);
- XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (посчитано с диска, метка 31.12.2026 16:55:48): **143 набора / 883 теста / 0 failures / 0 errors / 1 skipped** — совпадает с baseline T12 (не хуже).

### 3.2 Линт

```
.\gradlew.bat :app:lintFdroidDebug --console=plain
```

- `BUILD SUCCESSFUL in 5m 1s`;
- `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (31.12.2026 17:18:13): **`0 errors, 287 warnings, 2 hints`** — цель `0 errors / ≤287 warnings` выполнена (baseline T12 сохранён, новых предупреждений нет);
- поиск по отчёту по нашим изменённым файлам и по новой строке `real_ping_timeout` — **0 совпадений** (`UnusedResources` на `title_pref_real_ping_timeout` не появился: строка используется в `SettingsCoreAdvancedGroups.kt`).

### 3.3 APK (fdroid + tv)

```
.\gradlew.bat :app:assembleFdroidDebug :app:assembleTvDebug --console=plain
```

- `BUILD SUCCESSFUL in 3m 32s` (82 actionable tasks: 35 executed, 47 up-to-date);
- имена/размеры/время (`V2rayNG\app\build\outputs\apk\…`):

| флейвор | файл | размер, Б | время | versionCode (`output-metadata.json`) |
|---------|------|-----------|-------|--------------------------------------|
| fdroid | `fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk` | **33 377 454** | 17:29:15 | **5077001** |
| fdroid | `fdroid\debug\v2rayNG_2.4.10-fdroid_universal.apk` | 79 069 323 | 17:29:16 | 5077000 |
| fdroid | `fdroid\debug\v2rayNG_2.4.10-fdroid_armeabi-v7a.apk` | 34 154 782 | 17:29:10 | 5077002 |
| fdroid | `fdroid\debug\v2rayNG_2.4.10-fdroid_x86_64.apk` | 34 681 516 | 17:29:18 | 5077003 |
| fdroid | `fdroid\debug\v2rayNG_2.4.10-fdroid_x86.apk` | 35 161 114 | 17:29:19 | 5077004 |
| tv | `tv\debug\v2rayNG_2.4.10_arm64-v8a.apk` | **33 377 382** | 17:31:19 | **4000770** |
| tv | `tv\debug\v2rayNG_2.4.10_universal.apk` | 79 069 251 | 17:31:18 | 4000770 |
| tv | `tv\debug\v2rayNG_2.4.10_armeabi-v7a.apk` | 34 154 714 | 17:31:17 | 4000770 |
| tv | `tv\debug\v2rayNG_2.4.10_x86_64.apk` | 34 681 448 | 17:31:16 | 4000770 |
| tv | `tv\debug\v2rayNG_2.4.10_x86.apk` | 35 161 046 | 17:31:16 | 4000770 |

- имя `2.4.10` и versionCode **5077001** (fdroid arm64-v8a) / **4000770** (tv) — ровно как ожидалось в §7 отчёта 91; `versionName = "2.4.10"` в обоих `output-metadata.json`;
- для сравнения с T12 (`v2rayNG_2.4.9-fdroid_arm64-v8a.apk` 34 215 968 Б, `v2rayNG_2.4.9_arm64-v8a.apk` 34 215 868 Б): fdroid arm64 стал меньше на ~838 КБ, tv — на ~838 КБ (новый AAR/`x/mobile` + снятый код file picker'а); universal ~79,07 МБ.

### 3.4 Грепы 7 запретов clean-core (по добавленным строкам изменённых файлов)

`git diff -U0 -- V2rayNG`, только строки `+` (без `+++`): добавлено **97 строк**; шаблон `POLICYGROUP|policyGroup|res/layout|Binding|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|VpnService\.protect|println\(` → **0 совпадений**.

Дополнительно:
- `launchFileChooser|launchCreateDocument|createDocument` в `V2rayNG/app/src/main` → **0**;
- `2\.4\.9` в `V2rayNG/app/src/main` → **0** (версия только из `BuildConfig`/gradle);
- все вызовы `measureDelay`/`measureOutboundDelay`: `CoreDelayTester.kt:47,56` (2 аргумента), `CoreNativeManager.kt:79` (3-й параметр с дефолтом), `RealPingWorkerService.kt:132,138,145` (2 аргумента → дефолт), `SmartPoolDryRunValidator.kt:73` (3 аргумента, `0`) — старых одно-/двухаргументных вызовов ядра нет;
- последовательности `/*` внутри блочных комментариев в добавленных строках нет (только чистые `/**` начала KDoc) — ошибка первого прогона (§4) не повторяется.

### 3.5 Обвязка `scripts/ui`

```
C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"
```

- **`Ran 103 tests in 8.648s` — OK** (прогон после всех правок; первичный прогон до правки KDoc — тоже 103 OK).

### 3.6 Сабмодуль / AAR (контрольные значения)

- `git -C AndroidLibXrayLite describe --tags` = **`v26.12.31`**; `git -C AndroidLibXrayLite status --short` — пусто;
- `hev-socks5-tunnel` — `74a76b9e` (2.21.0), не менялся, `make tunnel` не запускался;
- `V2rayNG/app/libs/libv2ray.aar` = **55 420 178 Б**, `libv2ray.aar.commit` = **`3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`**; версия xray-core в `go.mod` сабмодуля = `v1.260327.1-0.20261231044821-b1ed35bdafa1` (`b1ed35bdafa1`).

---

## §4 Отклонения и решения

- **В-1:** `createDocument`/`CreateDocument`-контракт в `FileChooserHelper` не тащился (нет вызовов); `launchCreateDocument` удалена из `HelperBaseComponentActivity`.
- **В-2:** `SmartPoolDryRunValidator.kt` → третий аргумент `0` (дефолт ядра 12 с).
- **В-3:** `title_pref_real_ping_concurrency` в UI не выводился (долг вне T13) — новая настройка таймаута встала под `title_pref_delay_test_url`.
- **В-4:** поведение `5b5a1dd` (`continue` → `break`) принято как есть; Kotlin-кода не касается.
- **В-5:** строки только `values/` + `values-ru/`; 11 прочих локалей не трогались.
- **В-6:** всё оставлено в рабочем дереве одним куском; оркестратор разложит на батч A (ядро/таймаут/версия/AAR) и батч B (file picker).
- **Адаптация `CoreDelayTester` вместо `CoreServiceManager`:** у нас `measureDelay` живёт в `core/CoreDelayTester.kt`, `CoreServiceManager.kt` его не содержит — правка сделана по нашим call-site'ам (§1.1).
- **Адаптация `importConfigFile`:** вместо апстримовой перегрузки `importBatch(readText: () -> String?)` чтение файла вынесено в `MainViewModel.importConfigFile(uri)` на `ioDispatcher`; `MainActionHandler` не менялся (менее инвазивно, тот же эффект — файловый I/O вне главного потока).
- **Компиляционная ошибка при первом прогоне (исправлена):** в `ScannerActivity.kt` KDoc со строкой `image/*` внутри `/** … */` открывал **вложенный** комментарий (Kotlin поддерживает вложенность блочных комментариев) → `Syntax error: Unclosed comment` и `ABSTRACT_CLASS_MEMBER_NOT_IMPLEMENTED` (`ScreenContent`). Переписал на строчные `//`-комментарии без `/*`. Проверено грепом по добавленным строкам: последовательности `/*` внутри блочных комментариев больше нет. Урок для будущих портов: `*/*` и `image/*` нельзя писать внутри `/** … */`.

---

## §5 Риски

1. **Поведение ядра `5b5a1dd` (`continue` → `break`):** при ошибке соединения/не-200/ошибке чтения вторая попытка `measureInstDelay` не делается → одиночный `-1` в тесте задержки при живом соединении стал вероятнее. Это не регресс, а изменение xray-core v26.12.31 (В-4). В приёмке (п. 6 отчёта 91) отличать по повторному ручному тесту.
2. **Таймаут по умолчанию `0` = 12 с, верхняя граница 60 с** (ядро). Ввод пользователем `999` в поле настройки ядром ограничивается 60 с, `<=0`/пусто → 12 с; `getRealPingTimeout()` возвращает `0L` для старых установок → поведение как раньше.
3. **`RealPingWorkerService`** (3 вызова `CoreNativeManager.measureOutboundDelay(config, url)`) компилируется без правок за счёт дефолтного параметра — если кто-то уберёт дефолт, упадут 3 места.
4. **File picker:** лямбда `MainActivity` захватывает `mainViewModel` (`by viewModels`) — вызов происходит позже, при результате; если обработчик когда-нибудь начнёт вызывать `mainViewModel` в момент создания активности, порядок полей важен (`files` объявлен сразу после `mainViewModel`). `ScannerActivity` сохраняет фильтр `image/*`, но прозрачно для пользователя имена выбора не изменились.
5. **`importConfigFile`** читает файл в `viewModelScope.launch(ioDispatcher)`; `launchLoading` внутри запускает ещё одну корутину в `viewModelScope` (main) — `isLoading` ведёт себя как в остальных импортах. Пустой файл/ошибка чтения → `toast_failure`.
6. **Размер AAR вырос** (55 085 098 → 55 420 178 Б, +335 080 Б) из-за `golang.org/x/mobile`/`x/tools`; ожидаемо. Размеры APK — см. §3.
7. **Неиспользуемые импорты** в `MainActivity.kt` после удаления чтения потока (`LogUtil`/`contentResolver` по-прежнему используются в `importClipboard`/других местах) — линт-варнинги не выросли (см. §3).
8. **`make core` мутирует `go.mod`/`go.sum`** — trap вернул их; `git -C AndroidLibXrayLite status --short` пуст. В этот раз `make core` уложился в 8m18s (не 14–17 мин).
9. **Незакрытые долги:** `title_pref_real_ping_concurrency` в UI (В-3), `core/CoreServiceManager.kt` у нас не содержит `measureDelay` (расхождение с апстримом — не риск, а факт).
10. **Вложенные комментарии Kotlin** — см. §4 (вероятность повторения при копировании апстримовых KDoc с `*/*`).

---

## §6 Состояние для следующего агента

- **Сделано (этап 2, эта партия):** код `0570fc0a` + `8897c1dd` + `e20a08af` + частично `686dfd87` — в рабочем дереве (14 изменённых файлов); `make core` (8m18s) и `make deploy` (guard OK); AAR `3cb2f5d…` (55 420 178 Б); штамп `libv2ray.aar.commit` = `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`; `scripts/ui/test_app_ui.py` — 103 OK.
- **Проверки UNIT / линт / APK (все пройдены, подробности §3):** UNIT — XML **143 набора / 883 теста / 0 failures / 0 errors / 1 skipped** (16:55:48, `BUILD SUCCESSFUL in 3m 58s`); линт — **0 errors / 287 warnings / 2 hints** (17:18:13); APK — `v2rayNG_2.4.10-fdroid_arm64-v8a.apk` 33 377 454 Б vc **5077001** (17:29:15) и `v2rayNG_2.4.10_arm64-v8a.apk` (tv) 33 377 382 Б vc **4000770** (17:31:19), universal 79 069 323 / 79 069 251 Б; грепы запретов — 0 на 97 добавленных строках; `scripts/ui` — 103 OK.
- **Ничего не закоммичено и не запушено** (В-6): оркестратор раскладывает на батч A (ядро/таймаут/версия/AAR: `core/*`, `AppConfig.kt`, `handler/SettingsManager.kt`, `ui/settings/SettingsCoreAdvancedGroups.kt`, `values*/strings.xml`, `app/build.gradle.kts`, `smartpool/crash/SmartPoolDryRunValidator.kt`) и батч B (file picker: `helper/FileChooserHelper.kt`, `ui/base/HelperBaseComponentActivity.kt`, `ui/ScannerActivity.kt`, `ui/main/MainActivity.kt`, `ui/main/MainViewModel.kt`).
- **Устройство `ca8fcf7` не трогалось** — приёмка этапа 3 (отчёт 93) по чек-листу §7 отчёта 91 на коммите после батчей.
- **Файлы:** `docs/reports/92-t13-9commits-fix.md` (этот отчёт), `docs/state/t13.md` (секция «Этап 2 (отчёт 92)»), `tmp-agents/trace-92.md`.
- **Незакрытые вопросы:** нет блокеров. Долги: `title_pref_real_ping_concurrency` в UI (В-3); в приёмке ожидать больше одиночных `-1` из-за `5b5a1dd`.

