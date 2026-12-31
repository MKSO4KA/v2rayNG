# 91 — T13, рекон 9 коммитов upstream до `2.4.10` (этап 1)

Ветка: `clean-core-upstream-20261230` @ `845bd607` (T12 закрыт, приёмка отчёт 90).
Только чтение: код, ресурсы и сабмодули не изменялись (кроме `git -C AndroidLibXrayLite fetch origin main --tags`), Gradle/make/устройство не запускались.

---

## §1 Цель и источники

**Цель.** Разобрать 9 новых коммитов upstream (`49a17b3d..e20a08af`, тег `2.4.10`), для каждого дать вердикт «взять / частично / н/п» и адаптацию к нашему `clean-core` (у нас нет `ui/mobile/**`, `ui/tv/**`, `vm/**`, `ui/shortcut/**`, `res/layout`; настройки — Compose `ui/settings/**`, ViewModel — `ui/main/MainViewModel.kt`). Отдельно — сабмодуль `AndroidLibXrayLite` `00e805b` → `3cb2f5d` и оценка пересборки ядра. На выходе — план этапа 2 (T13-1…T13-N) и план приёмки этапа 3 (отчёт 93).

**Решения владельца/оркестратора (в силе):**
- редактор routing-ruleset'ов НЕ возвращать (закрыто окончательно);
- geo-ассеты не возвращать;
- drop-list: `ui/tv/**`, `vm/**`, `ui/mobile/**`, `root/**`, `ui/shortcut/**`, `res/layout`; переводы-локали Q-7 — новые переводы не берём; `AppNotification` / `Logcat` / `UserAsset` мы не брали (Q-5);
- тулчейн не поднимать (agp 9.4.1, kotlin 2.4.20, composeBom 2026.09.00, gradle 9.8.0, compileSdk 37);
- `never merge master wholesale`;
- версия идёт на `2.4.10` / `770`.

**Источники (локально, без сети кроме fetch):**
- `git log --oneline 49a17b3d..e20a08af` — 9 коммитов;
- `git show <sha>` / `git show --stat <sha>` — каждый из 9;
- `git ls-files` + `git grep` по нашему дереву (`V2rayNG/app/src/main`);
- `git -C AndroidLibXrayLite log --oneline 00e805b..3cb2f5d`, `diff --stat`, `diff`, `show 3cb2f5d:go.mod`, `describe --tags` (после `fetch origin main --tags`);
- `Makefile` (цели `core`, `deploy`, `guard_aar`), `V2rayNG/app/libs/libv2ray.aar.commit`, `git submodule status`;
- `git ls-tree upstream/master AndroidLibXrayLite hev-socks5-tunnel` и то же для `HEAD`.

---

## §2 Факты

**Upstream:** `refs/remotes/upstream/master` = `e20a08af60cdf2fe6675421ddc7991f94b23e8e6`, тег `2.4.10` присутствует (`git tag --list "2.4.1*"` → `2.4.1`, `2.4.10`). `2.4.9`-дерево было на `49a17b3d` (наш T12-мерж).

**Девять коммитов `49a17b3d..e20a08af`** (`git show --stat`):

| # | sha | дата (UTC+8) | тема | файлы (stat) | применимость к clean-core |
|---|-----|--------------|------|--------------|---------------------------|
| 1 | `2d45c0ef` | 12-31 14:22 | Update AndroidLibXrayLite | `AndroidLibXrayLite` 00e805b → bd1e2559 | **поглощён** #7 (едем сразу на 3cb2f5d) |
| 2 | `2ac2e7eb` | 12-31 09:25 | TV drawer mouse (#6702) | `ui/tv/main/TvMainDrawer.kt` (+21/-4), `TvMainScreen.kt` (+1) | **н/п** (нет `ui/tv`) |
| 3 | `686dfd87` | 12-31 00:31 | File picker handlers (#6690) | `helper/FileChooserHelper.kt` (64), `ui/mobile/BackupActivity.kt`, `ui/mobile/UserAssetActivity.kt`, `ui/mobile/base/HelperBaseComponentActivity.kt`, `ui/mobile/main/MainActivity.kt`, `ui/tv/assets/TvUserAssetActivity.kt`, `vm/MainViewModel.kt` (7 файлов, +51/-203) | **частично** (у нас есть `FileChooserHelper` + `MainActivity`/`ScannerActivity`, но нет `ui/mobile`, ассетов и backup) |
| 4 | `181e88b4` | 12-31 09:32 | Logcat untagged frames (#6708) | `ui/mobile/LogcatActivity.kt`, `ui/logcat/LogcatEntryTest.kt` | **н/п** (нет Logcat) |
| 5 | `4d82dc9a` | 12-31 10:08 | Persian (#6715) | `values-fa/strings.xml` (8 строк) | **н/п** (Q-7) |
| 6 | `0daa48a8` | 12-31 14:53 | Bug fix (#6711) | `ui/mobile/compose/AppNotification.kt` (+4/-3) | **н/п** (нет AppNotification) |
| 7 | `0570fc0a` | 12-31 16:16 | Update native core and delay measurement calls | `AndroidLibXrayLite` (указатель), `core/CoreNativeManager.kt`, `core/CoreServiceManager.kt` | **взять с адаптацией** (у нас call-sites в `CoreDelayTester.kt` + наш собственный прямой вызов в `SmartPoolDryRunValidator.kt`) |
| 8 | `8897c1dd` | 12-31 16:39 | Configurable real-delay test timeout (#6712) | `AppConfig.kt`, `core/CoreNativeManager.kt`, `core/CoreServiceManager.kt`, `handler/SettingsManager.kt`, `ui/mobile/SettingsActivity.kt`, `ui/tv/settings/TvSettingsForm.kt`, 13 `strings.xml` (19 файлов, +47/-4) | **взять с адаптацией** (UI → наш Compose `ui/settings/SettingsCoreAdvancedGroups.kt`, строки — только `values/` + `values-ru/`) |
| 9 | `e20a08af` | 12-31 16:42 | up 2.4.10 | `V2rayNG/app/build.gradle.kts`: `versionCode 769→770`, `versionName "2.4.9"→"2.4.10"` | **взять** (наш `app/build.gradle.kts` — строки 16–17, ровно `769`/`2.4.9`) |

**Сабмодули:**
- `AndroidLibXrayLite`: у нас `00e805b705cbdb1bd935450e62bdf56558241e3c` (`v26.11.9-8-g00e805b`, xray-core `cb0b20ee851d`), upstream `2.4.10` → `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75` = тег **`v26.12.31`**.
- `hev-socks5-tunnel`: `74a76b9e…` — **у нас и в upstream совпадает** (изменений нет).
- Между `00e805b` и `3cb2f5d` (по `git log` после fetch) — ровно 3 коммита: `bd1e255` (xray-core → v26.12.31 `b1ed35bdafa1`), `5b5a1dd` (Configure delay probe timeouts and stop on errors), `3cb2f5d` (Bump library version to 41). Промежуточный указатель `2d45c0ef` (`bd1e2559`) в плане T13 отдельно не берём.
- Файлы сабмодуля в `00e805b..3cb2f5d`: `go.mod`, `go.sum`, `libv2ray_main.go`, `libv2ray_utils.go` (4 файла, +27/-22).

**Версия/идентификаторы.** `V2rayNG/app/build.gradle.kts:16-17` у нас `769` / `"2.4.9"`. Формулы `versionCodeOverride` (строки 95–107 fdroid и 113–127 playstore/tv): fdroid — `(100 * variant.versionCode + abiCode) + 5000000`, abiCode(arm64-v8a)=1 → при `770` получается **5077001** (при 769 было 5076901); tv — `(1000000 * abiCode) + variant.versionCode`, abiCode=4 → **4000770** (было 4000769). Имена APK: `v2rayNG_2.4.10-fdroid_<abi>.apk` и `v2rayNG_2.4.10_<abi>.apk` (tv-вариант) — см. §7.

**Наше дерево (сверка путей, `git ls-files`):**
- есть: `core/CoreNativeManager.kt`, `core/CoreServiceManager.kt`, **`core/CoreDelayTester.kt`** (наш файл — в нём живут оба вызова `coreController.measureDelay(...)`), `handler/SettingsManager.kt`, `AppConfig.kt`, `helper/FileChooserHelper.kt`, `ui/base/HelperBaseComponentActivity.kt`, `ui/base/BaseComponentActivity.kt`, `ui/main/MainActivity.kt`, `ui/main/MainViewModel.kt`, `ui/main/MainActionHandler.kt`, `ui/ScannerActivity.kt`, `ui/settings/SettingsActivity.kt`, `ui/settings/SettingsCoreAdvancedGroups.kt`, `ui/settings/SettingsUiGroups.kt`, `ui/settings/SettingsGistGroup.kt`, `ui/settings/SettingsViewModel.kt`, `smartpool/crash/SmartPoolDryRunValidator.kt`, `ui/compose/*`.
- **нет**: `ui/mobile/**`, `ui/tv/**`, `vm/**`, `LogcatActivity.kt`, `LogcatEntryTest.kt`, `AppNotification.kt`, `BackupActivity.kt`, `UserAssetActivity.kt`, `ui/logcat/**`, `TvMainDrawer.kt`.

---

## §3 Разбор по каждому из 9 коммитов

### 3.1 `2d45c0ef` — Update AndroidLibXrayLite (указатель `00e805b` → `bd1e2559`)

**Что меняет:** только gитлинк сабмодуля (`AndroidLibXrayLite` `00e805b7` → `bd1e2559`). Коммит — промежуточный: следующим коммитом (`0570fc0a`) указатель уходит на `3cb2f5d`.

**Применимо:** сам по себе — нет смысла. Итог того же апстрим-дня: `00e805b` → `3cb2f5d` (наш путь = 3 коммита сабмодуля).

**Вердикт: поглощён `0570fc0a`** (в плане T13 фиксируем одно обновление сабмодуля сразу на `3cb2f5d`).

---

### 3.2 `2ac2e7eb` — Make the Android TV drawer menu clickable with a mouse (#6702)

**Что меняет:** в `ui/tv/main/TvMainDrawer.kt` у бургер-кнопки (ветка `else`, когда дровер закрыт) добавляет `.focusProperties { canFocus = false }`, `.clickable(role = Role.Button, onClick = onOpen)` и `semantics { contentDescription = openMenuLabel }`; протягивает новый параметр `onOpen: () -> Unit` через `TvMainNavigationDrawer` → `TvMainDrawerContent`; в `TvMainScreen.kt` передаёт `onOpen = { openDrawer(TvMainFocusTarget.Toolbar) }`. Плюс импорты `clickable`, `Role`, `semantics`.

**Применимо к clean-core:** нет `ui/tv/**` (drop-list). Наш аналог дровера — `ui/main/MainDrawer.kt` (мобильный), где нет `TvMainFocusTarget` и TV-фокуса; баг касается именно TV-иконки, которую нельзя было кликнуть мышью (фокус забирал D-pad-обработчик).

**Вердикт: н/п** (нет `ui/tv`). Отдельно проверять `MainDrawer` на мышиный клик не требуется: жалоба #6702 — про TV-раскладку.

---

### 3.3 `686dfd87` — Register file picker handlers when creating each activity (#6690)

**Что меняет (суть):** результат выбора файла система может вернуть **новому экземпляру** активности (пересоздание при нехватке памяти/смене конфигурации). Старый `FileChooserHelper` хранил колбэки в изменяемых полях `fileChooserCallback` / `documentCreateCallback`, которые заполнялись в момент клика: после пересоздания поле пустое и результат теряется. Коммит:
- `FileChooserHelper` получает обработчики **в конструкторе**: `FileChooserHelper(activity, onFileSelected: (Uri) -> Unit, onDocumentCreated: ((Uri) -> Unit)? = null)`; лаунчеры `registerForActivityResult(...)` создаются в инициализаторе полей (т.е. при создании активности), а не по клику; `documentCreateLauncher` — только если `onDocumentCreated != null`; `launch()` без аргументов (mime-тип жёстко `*/*`), `createDocument(fileName)`; удалены колбэк-поля и вызовы «отмены» (`invoke(null)`) в `catch`.
- `HelperBaseComponentActivity` (upstream: `ui/mobile/base/…`): удалены `fileChooser`, `launchFileChooser`, `launchCreateDocument` — остались только permission + QR.
- `BackupActivity`, `UserAssetActivity`, `TvUserAssetActivity`, `MainActivity` (upstream `ui/mobile/main`): создают `FileChooserHelper` полем класса с лямбдами в конструктор (например `MainActivity`: `private val files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })`), вызывают `files.launch()` / `files.createDocument(name)`.
- `MainViewModel`: новый `internal fun importConfigFile(uri: Uri)` = `importBatchConfig { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }`; `importBatchConfig` принимает лямбду `() -> String?`, а чтение по-прежнему происходит в `withContext(ioDispatcher)` (файловый I/O уходит с главного потока, и пересоздание активности не рвёт импорт; `groupId` фиксируется до запуска корутины).
- Экраны ассетов переведены на существующий `viewModel.importLocalAsset(uri, extDir)` (дублирующий код `showFileChooser/copyFile/getCursorName` удалён).

**Что есть у нас:**
- `V2rayNG/app/src/main/java/com/v2ray/ang/helper/FileChooserHelper.kt` — **точная до-изменение версия апстрима** (текст совпадает: `fileChooserCallback`/`documentCreateCallback`, `launch(mimeType, onResult)`, `createDocument(fileName, onResult)`).
- `V2rayNG/app/src/main/java/com/v2ray/ang/ui/base/HelperBaseComponentActivity.kt` — наш аналог: содержит `fileChooser`, `launchFileChooser`, `launchCreateDocument`, `launchQRCodeScanner`, `checkAndRequestPermission`.
- **Вызовы `launchFileChooser` у нас всего два** (`git grep`):
  - `ui/ScannerActivity.kt:70` — `launchFileChooser("image/*") { … }` (декод QR из картинки);
  - `ui/main/MainActivity.kt:327` — `launchFileChooser { … }` внутри `importConfigLocal()` (читает поток **на главном потоке** и шлёт `MainAction.ImportBatchConfig(reader.readText())`).
- `launchCreateDocument` / `createDocument` — **вызовов нет** (backup-экрана у нас нет): это мёртвый код.
- `BackupActivity`, `UserAssetActivity`, `TvUserAssetActivity`, `vm/MainViewModel` — **отсутствуют** (Q-5), переносить нечего.
- Импорт у нас: `MainViewModel.kt:178` `is MainAction.ImportBatchConfig -> launchLoading { actionHandler.importBatch(action.configText, uiState.value.selectedGroupId, …) }`; `MainActionHandler.importBatch(configText, groupId, onSuccess, onError)` уже `suspend` и работает внутри `withContext(ioDispatcher)`.

**Вердикт: частично (взять ядро фикса).** Берём:
1. новый `FileChooserHelper` с регистрацией лаунчеров при создании активности и обработчиками в конструкторе (без полей-колбэков);
2. удаление мёртвых `launchCreateDocument`/`createDocument`-обёрток из `ui/base/HelperBaseComponentActivity.kt` (сам `createDocument` можно оставить в хелпере — он параметризован `onDocumentCreated?`, но раз вызовов нет, его можно не тащить; см. рекомендацию ниже);
3. `MainViewModel.importConfigFile(uri: Uri)`: чтение файла в IO-диспетчере, а не на главном потоке;
4. `MainActivity.importConfigLocal()` → `files.launch()`, `ScannerActivity.showFileChooser()` → `files.launch()`.

**Как адаптировать (важно — отличие от апстрима):**
- **MIME-тип терять нельзя.** Апстрим жёстко зашил `*/*`, потому что его вызовы (`BackupActivity`, `MainActivity`, `UserAssetActivity`) фильтра не использовали. У нас `ScannerActivity` выбирает `image/*`: с апстримовским `launch()` фильтр пропадёт и пользователь сможет выбрать не-картинку → `BitmapFactory.decodeStream` вернёт `null` → тост «ошибка декодирования». Поэтому в нашем `FileChooserHelper` mime-тип должен быть **параметром конструктора** (или свойством, заданным при создании):
  ```kotlin
  class FileChooserHelper(
      private val activity: ComponentActivity,
      private val mimeType: String = "*/*",
      onFileSelected: (Uri) -> Unit,
      onDocumentCreated: ((Uri) -> Unit)? = null,
  )
  ```
  `launch()` использует `mimeType`; `type = mimeType`.
- `documentCreateLauncher` нам не нужен (нет вызовов). Рекомендация: **не тащить** CreateDocument-контракт и `createDocument()` вовсе (минус мёртвый код) — либо оставить ровно как у апстрима (nullable-обработчик). Решение — за оркестратором (§8, В-1), рекомендация: не тащить.
- `ScannerActivity` создаёт `files = FileChooserHelper(this, "image/*", onFileSelected = { … })` полем класса; обработчик доступен при создании (в `ScannerActivity` он использует `contentResolver`, `toast`, `finished(text)` — всё это доступно без `onCreate`).
- `MainActivity` — уже наследует `HelperBaseComponentActivity`, `mainViewModel` объявлен первым полем (`by viewModels { … }`), поэтому `private val files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })` корректно инициализируется после `mainViewModel` (порядок полей в классе — сверху вниз). Лямбда ленива, так что обращение к `mainViewModel` в момент колбэка безопасно.
- `MainViewModel.importConfigFile(uri: Uri)` у нас: добавить `import android.net.Uri`, взять `app` из `BaseViewModel(application)` (как в апстриме) или `application.contentResolver`; чтобы I/O был вне главного потока, читаем внутри `withContext(ioDispatcher)` — проще всего передать лямбду в `MainActionHandler.importBatch` — но у нас `importBatch(configText: String, …)`, поэтому минимальная адаптация: считать текст в `viewModelScope.launch(ioDispatcher) { val text = runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull() ?: return@launch …; launchLoading { actionHandler.importBatch(text, uiState.value.selectedGroupId, …) } }` — либо (ближе к апстриму) добавить перегрузку `importBatch(readText: () -> String?, …)` в `MainActionHandler` и передавать лямбду. Второй вариант чище: `withContext(ioDispatcher)` уже внутри `importBatch`, `groupId` фиксируется до запуска. Рекомендация — перегрузка в `MainActionHandler`.
- `HelperBaseComponentActivity`: после удаления обёрток остаются `permissionRequester`, `qrCodeScanner`, `checkAndRequestPermission`, `launchQRCodeScanner`; импорт `android.net.Uri` и `FileChooserHelper` уходят. Внимание: `MainActivity`/`ScannerActivity` должны продолжать пользоваться `HelperBaseComponentActivity` (permissions/QR), т.е. базовый класс **не** меняется на `BaseComponentActivity` (у апстрима это следствие их `ui/mobile/base` рефакторинга).
- Ничего из `BackupActivity`/`UserAssetActivity`/`TvUserAssetActivity`/`vm/MainViewModel` не переносим.

---

### 3.4 `181e88b4` — Preserve untagged stack frames in mobile Logcat (#6708)

**Что меняет:** выделяет `internal fun splitLogcatLine(log: String): Pair<String, String>` в `ui/mobile/LogcatActivity.kt` — если в строке нет разделителя `):`, возвращает всю строку как есть (раньше `split("):", limit = 2)` резал строку-без-тега по `(` и терял содержимое stack trace); тег режется до `(` и тримится; добавлены два теста в `ui/logcat/LogcatEntryTest.kt`.

**У нас:** `LogcatActivity`, `ui/logcat/**`, `LogcatEntryTest` отсутствуют (`git ls-files` + `git grep "Logcat"` — совпадений в `main`/`test` нет). Наш лог-путь — `util/LogUtil.kt` (файловый лог сервиса), экрана логката нет (Q-5).

**Вердикт: н/п** (нет экрана Logcat; Q-5). Если когда-нибудь появится свой лог-экран — забрать `splitLogcatLine` с тестами.

---

### 3.5 `4d82dc9a` — Translate the remaining English lines into Persian (#6715)

**Что меняет:** 8 строк в `V2rayNG/app/src/main/res/values-fa/strings.xml` (`server_lab_summary_mux_enabled`, `title_pref_dns_validate_region`, `summary_pref_dns_validate_region`, `title_dns_parallel_query`, `summary_dns_parallel_query`, `title_dns_serve_stale`, `summary_dns_serve_stale`, ещё одна).

**У нас:** `values-fa/strings.xml` в дереве есть (пришёл с upstream при T12), но это чисто перевод-локаль.

**Вердикт: н/п** — Q-7 (новые переводы-локали не берём). Отдельно отмечаем: `8897c1dd` тоже добавляет `title_pref_real_ping_timeout` в 13 локалей — из них берём **только** `values/` (en) и `values-ru/` (ru); остальные локали остаются без ключа и падают на `values/` — это штатное поведение Android и оно согласуется с уже принятым в T12 правилом.

---

### 3.6 `0daa48a8` — Bug fix (#6711)

**Что меняет:** в `ui/mobile/compose/AppNotification.kt` карточка уведомления: `Surface(modifier = … .clickable { onDismiss() }, shadowElevation = 6.dp)` → `Surface(onClick = onDismiss, border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)))`, т.е. клик переносится с `Modifier.clickable` на перегрузку `Surface(onClick = …)`, тень (shadowElevation) заменяется на тонкую рамку.

**У нас:** `AppNotification*` нет (`ui/compose` — `Components.kt`, `Dialog.kt`, `Dpad.kt`, `FormFields.kt`, `Menu.kt`, `MultiSelectField.kt`, `Scrollbar.kt`, `SettingsItem.kt`, `SnackBar.kt`, `Theme.kt`). Наш ближайший аналог уведомлений — `ui/compose/SnackBar.kt`; проверил: `Surface(` на строке 192 с `shadowElevation = 0.dp`, `clickable` в этом файле не используется → той комбинации (Surface + shadowElevation>0 + вложенный `Modifier.clickable`), которую правит апстрим, у нас нет.

**Вердикт: н/п** (нет `AppNotification`; нашего `SnackBar` исправление не касается — `shadowElevation = 0.dp`, клик не через `clickable`).

---

### 3.7 `0570fc0a` — Update native core and delay measurement calls

**Что меняет:**
1. указатель `AndroidLibXrayLite` `bd1e2559` → `3cb2f5d2`. (…см. §4: это новый API с таймаутом.)
2. `core/CoreNativeManager.kt`: `Libv2ray.measureOutboundDelay(config, testUrl)` → `Libv2ray.measureOutboundDelay(config, testUrl, 0)` — новый третий аргумент `timeoutSec: Long` (`0` = дефолт ядра).
3. `core/CoreServiceManager.kt` (2 вызова, строки 329 и 337 апстрима): `coreController.measureDelay(url)` → `coreController.measureDelay(url, 0)`.

**Наши call-sites (`git grep`):**
- `core/CoreNativeManager.kt:77-79` — `fun measureOutboundDelay(config: String, testUrl: String)` → `Libv2ray.measureOutboundDelay(config, testUrl)`. **Меняется.**
- `core/CoreServiceManager.kt` — **`measureDelay` здесь отсутствует** (у нас измерение вынесено в отдельный файл): оба вызова живут в `core/CoreDelayTester.kt`:
  - строка 47: `time = coreController.measureDelay(SettingsManager.getDelayTestUrl())`
  - строка 56: `time = coreController.measureDelay(SettingsManager.getDelayTestUrl(true))`
  Плюс fallback `measureViaSmartPoolDispatcher(url)` — чистый Java `HttpURLConnection` через SOCKS-диспетчер, к сигнатуре ядра отношения не имеет (timeout 6s жёсткий, трогать не нужно).
- **Наш собственный вызов `Libv2ray.measureOutboundDelay`** в `smartpool/crash/SmartPoolDryRunValidator.kt:72` — `Libv2ray.measureOutboundDelay(configJson, "https://www.gstatic.com/generate_204")`. В апстриме такого нет; после бампа сабмодуля **не скомпилируется** без третьего аргумента. Обязательно поправить (передавать `0` или `SettingsManager.getRealPingTimeout()`, рекомендация — `0`, валидатор синтаксиса не должен зависеть от пользовательской настройки; см. §8, В-2).
- `core/RealPingWorkerService.kt:132,138,145` вызывает `CoreNativeManager.measureOutboundDelay(config, url)` — если менять сигнатуру `CoreNativeManager.measureOutboundDelay` с дефолтным параметром (`timeoutSec: Long = SettingsManager.getRealPingTimeout()`), эти три вызова компилируются без правок (см. T13-3).
- Тестов, ссылающихся на `measureDelay`/`measureOutboundDelay`, в `V2rayNG/app/src/test` нет (проверено `git grep`).

**Вердикт: взять с адаптацией** — бамп указателя + три аргумента в двух наших call-site'ах (`CoreDelayTester.kt`, `SmartPoolDryRunValidator.kt`) и в `CoreNativeManager`. Точную форму третьего аргумента см. в §4/§5 (T13-2, T13-3).

---

### 3.8 `8897c1dd` — Add configurable real-delay test timeout (#6712)

**Что меняет (полный diff, 19 файлов, +47/-4):**

- `AppConfig.kt`: `const val PREF_REAL_PING_TIMEOUT = "pref_real_ping_timeout"` (рядом с `PREF_REAL_PING_CONCURRENCY`, строка 90 апстрима).
- `handler/SettingsManager.kt`:
  ```kotlin
  /**
   * Get real ping timeout in seconds.
   * @return The timeout in seconds (0 means default in core).
   */
  fun getRealPingTimeout(): Long {
      val value = MmkvManager.decodeSettingsString(AppConfig.PREF_REAL_PING_TIMEOUT)?.toLongOrNull() ?: 0L
      return value.coerceAtLeast(0L)
  }
  ```
  Дефолт — `0L` (в ядре `resolveDelayTimeout` трактует `<= 0` как 12 секунд, верхняя граница 60 с). Вставлен сразу после `getRealPingConcurrency()`.
- `core/CoreNativeManager.kt`: сигнатура становится
  ```kotlin
  fun measureOutboundDelay(
      config: String,
      testUrl: String,
      timeoutSec: Long = SettingsManager.getRealPingTimeout(),
  ): Long {
      return try {
          Libv2ray.measureOutboundDelay(config, testUrl, timeoutSec)
      } catch (e: Exception) { … -1L }
  }
  ```
  + `import com.v2ray.ang.handler.SettingsManager`.
- `core/CoreServiceManager.kt` (2 места): `coreController.measureDelay(url, SettingsManager.getRealPingTimeout())`.
- `ui/mobile/SettingsActivity.kt`: `var realPingTimeout by rememberMmkvString(AppConfig.PREF_REAL_PING_TIMEOUT, "0")` + `SettingsEditItem(title = stringResource(R.string.title_pref_real_ping_timeout), value = realPingTimeout, keyboardNumber = true, onValueChanged = { realPingTimeout = it })`, **сразу после** элемента `real_ping_concurrency` и **перед** `ip_api_url`.
- `ui/tv/settings/TvSettingsForm.kt`: то же самое для TV (`EditRow`), тоже после `real_ping_concurrency`.
- Строки: `values/strings.xml`:
  `<string name="title_pref_real_ping_timeout">Real-delay test timeout (seconds, default: 12)</string>`
  (вставлена после `title_pref_real_ping_concurrency`), и такая же строка в 12 локалях (`values-ar`, `-az`, `-bn`, `-bqi-rIR`, `-fa`, `-ps`, `-pt-rBR`, `-pt-rPT`, `-ru`, `-vi`, `-zh-rCN`, `-zh-rTW`). Русская (как в апстриме):
  `<string name="title_pref_real_ping_timeout">Время ожидания теста реальной задержки (секунды, по умолчанию: 12)</string>`.

**Что есть у нас (места):**
- `AppConfig.kt:72` — `const val PREF_REAL_PING_CONCURRENCY = "pref_real_ping_concurrency"` (есть, вставляем `PREF_REAL_PING_TIMEOUT` рядом).
- `handler/SettingsManager.kt:108-116` — `getDelayTestUrl(second: Boolean = false)` (108) и `getRealPingConcurrency()` (113–116). Вставляем `getRealPingTimeout()` после строки 116.
- `core/CoreNativeManager.kt:77` — `measureOutboundDelay(config, testUrl)`: добавляем `timeoutSec: Long = SettingsManager.getRealPingTimeout()` и импорт `SettingsManager`.
- **`core/CoreDelayTester.kt:47,56`** — заменяем `coreController.measureDelay(url)` на `coreController.measureDelay(url, SettingsManager.getRealPingTimeout())` в обоих местах (в апстриме это `CoreServiceManager.kt`).
- **UI у нас другой:** `ui/settings/SettingsCoreAdvancedGroups.kt`, группа `AdvancedSettingsGroup` (строки 49–66): `var delayTestUrl by rememberMmkvString(AppConfig.PREF_DELAY_TEST_URL, "")` (строка 53) и `SettingsEditItem(stringResource(R.string.title_pref_delay_test_url), …)` (строка 61). **Место для новой настройки — прямо под строкой 61** (в `AdvancedSettingsGroup`, рядом с URL теста задержки). Никакого `rememberMmkvString`-хука заводить не нужно — он уже есть (`rememberMmkvString` из `ui/compose/SettingsItem.kt` / `FormFields.kt`).
  Замечание: `title_pref_real_ping_concurrency` в нашем UI **не выведен** (строка есть в `values/` и `values-ru/` — 240/241 — а `git grep` по `ui/settings` не находит её использования; в нашей `SettingsCoreAdvancedGroups.kt` строки `real_ping_concurrency` нет). Т.е. «переставить после concurrency» у нас некуда — ставим **после `delay_test_url`** (и это логично: URL теста → таймаут теста). Вопрос про возврат `real_ping_concurrency` в UI вынесен в §8 (В-3), рекомендация — не в этой задаче.
- **Строки:** `values/strings.xml` — после строки 240 (`title_pref_real_ping_concurrency`); `values-ru/strings.xml` — после строки 241. Формулировки — как в апстриме (en: `Real-delay test timeout (seconds, default: 12)`, ru: `Время ожидания теста реальной задержки (секунды, по умолчанию: 12)`). Остальные 11 локалей **не трогаем** (Q-7).
- Наличие ключа проверяем: `git grep title_pref_real_ping_timeout` — отсутствует (новый ключ).

**Вердикт: взять полностью, с адаптацией точек:** `AppConfig`, `SettingsManager`, `CoreNativeManager`, `CoreDelayTester` (не `CoreServiceManager`), UI — `ui/settings/SettingsCoreAdvancedGroups.kt`, строки — en + ru.

---

### 3.9 `e20a08af` — up 2.4.10

**Что меняет:** `V2rayNG/app/build.gradle.kts`: `versionCode = 769` → `770`, `versionName = "2.4.9"` → `"2.4.10"`.

**У нас:** `V2rayNG/app/build.gradle.kts:16-17` — `versionCode = 769`, `versionName = "2.4.9"` (совпадает с апстримом на 2.4.9, T12-приёмка). Меняем ровно две строки. Тулчейн-блок (`compileSdk 37`, `targetSdk 37`, `minSdk 24`, agp/kotlin/composeBom/gradle/coil) не трогаем.

**Вердикт: взять** (2 строки).

---

## §4 Сабмодуль и ядро (`00e805b` → `3cb2f5d`)

### 4.1 Что в диапазоне

`git -C AndroidLibXrayLite log --oneline 00e805b..3cb2f5d` (после `fetch origin main --tags`, `checkout` не делался, HEAD сабмодуля остался `00e805b`):

```
3cb2f5d Bump library version to 41
5b5a1dd Configure delay probe timeouts and stop on errors
bd1e255 Updating xray-core to v26.12.31 b1ed35bdafa1625a8764fe8df95009fc66df0841
```

`git -C AndroidLibXrayLite describe --tags 3cb2f5d` → **`v26.12.31`**. `diff --stat 00e805b..3cb2f5d`: `go.mod` (5), `go.sum` (14), `libv2ray_main.go` (4), `libv2ray_utils.go` (26) — 4 файла, +27/-22.

### 4.2 `go.mod` (версия xray-core)

`git -C AndroidLibXrayLite show 3cb2f5d:go.mod`:
- `github.com/xtls/xray-core` — было `v1.260327.1-0.20261222153708-cb0b20ee851d` (xray-core `cb0b20ee851d`, T12), стало **`v1.260327.1-0.20261231044821-b1ed35bdafa1`** (xray-core `b1ed35bdafa1`, 2026-12-31);
- `golang.org/x/mobile` — `v0.0.0-20261117202452-47699113848a` → `v0.0.0-20261210021432-8278c22f72ca`;
- ушёл indirect `github.com/gorilla/websocket` (из `go.mod` и `go.sum`), `golang.org/x/tools` в `go.sum` обновлён до `v0.54.0`;
- `go 1.27` — без изменений; `quic-go`, `reality`, `utls`, `wireguard`, `x/crypto`, `protobuf`, `grpc` — те же версии.

### 4.3 Изменения публичного API (то, что дергает `0570fc0a`)

`libv2ray_utils.go`:
```go
-func (x *CoreController) MeasureDelay(url string) (int64, error)
+func (x *CoreController) MeasureDelay(url string, timeoutSec int64) (int64, error)
…
-func MeasureOutboundDelay(ConfigureFileContent string, url string) (int64, error)
+func MeasureOutboundDelay(ConfigureFileContent string, url string, timeoutSec int64) (int64, error)
```
Плюс вместо константы `delayProbeTimeout = 12 * time.Second` — функция
```go
func resolveDelayTimeout(timeoutSec int64) time.Duration {
	if timeoutSec <= 0 { return 12 * time.Second }
	if timeoutSec > 60 { return 60 * time.Second }
	return time.Duration(timeoutSec) * time.Second
}
```
**Поведенческое изменение (`5b5a1dd`, «stop on errors»):** в `measureInstDelay` (2 попытки, `attempts = 2`) три ветки `continue` заменены на `break` — при ошибке соединения / не-200-ответе / ошибке чтения тела **вторая попытка не делается**, сразу возвращается `-1` с `lastErr`. Это меняет исход измерения задержки в худшую сторону для «плавающих» сетей: раньше одна неудача при первом запросе могла быть спасена вторым; теперь нет. На наш `clean-core` влияет одинаково (мы просто вызываем `MeasureDelay`/`MeasureOutboundDelay`), учесть в приёмке: единичные `-1` в тесте задержки при живом соединении теперь возможны чаще, повторный ручной тест — штатный обход.

`libv2ray_main.go`: только `libVersion = 40` → `41` и порядок импортов (`corestats` переставлен). Публичных сигнатур не меняет.

**Итог по сигнатурам для Kotlin (`gobind`):** `CoreController.measureDelay(url: String, timeoutSec: Long): Long` (в go — `int64` → в Kotlin `long`), `Libv2ray.measureOutboundDelay(config: String, url: String, timeoutSec: Long): Long`. Старые одно-/двухаргументные перегрузки **исчезнут** → всё, что вызывает их без таймаута, надо поправить (перечень в §3.7: `CoreNativeManager.kt:79`, `CoreDelayTester.kt:47,56`, `SmartPoolDryRunValidator.kt:72`).

### 4.4 Сборка ядра (`make core` / `make deploy`) и guard_aar

**Текущее состояние T12:** `V2rayNG/app/libs/libv2ray.aar` = 55 085 098 Б; рядом `libv2ray.aar.commit` (41 байт) = `00e805b705cbdb1bd935450e62bdf56558241e3c`. `git submodule status`: `AndroidLibXrayLite` — `00e805b…` (`v26.11.9-8-g00e805b`), `hev-socks5-tunnel` — `74a76b9e…` (2.21.0, без изменений, **пересобирать не нужно**).

**Как устроен guard (`Makefile`, цель `guard_aar`, `deploy: guard_aar`; наш T12-13):**
1. `SUBMODULE_CORE_POINTER = git -C <root> ls-tree HEAD AndroidLibXrayLite | awk '{print $3}'` — **указатель из индекса/HEAD** родительского репозитория (т.е. `git ls-tree HEAD`, а не индекс; строка `git add AndroidLibXrayLite` в тексте сообщения — про будущий коммит).
2. `SUBMODULE_CORE_HEAD = git -C AndroidLibXrayLite rev-parse HEAD`.
3. Если оба есть и **не равны** → `[FATAL]` и `exit 1` (deploy не выполнится).
4. Затем: если `.commit`-штампа нет → `[WARN]` (или `FATAL` только при `AAR_GUARD_STRICT=1`); если штамп **не равен** `SUBMODULE_CORE_HEAD` → тоже отказ (см. продолжение цели в Makefile).
5. `make core` после успешной сборки сам пишет `git -C AndroidLibXrayLite rev-parse HEAD > $(APP_LIBS_DIR)/libv2ray.aar.commit` и печатает `AAR built from submodule commit <sha>`; если `libv2ray.aar` не появился — печатает WARN «the AAR <-> submodule guard cannot be satisfied».

**Что это значит для T13 (порядок этапа 2, важно!):**
- В `guard_aar` п.3 сравнивает **HEAD дерева** с **HEAD сабмодуля**. Значит, `make deploy` пройдёт, только если указатель сабмодуля в **HEAD-коммите** нашего репозитория уже смотрит на тот же коммит, что выкачан в сабмодуле. До коммита `git ls-tree HEAD AndroidLibXrayLite` останется `00e805b`, а сабмодуль будет на `3cb2f5d` → guard даст **FATAL**.
  ⟹ **В этапе 2 сначала `git add AndroidLibXrayLite` и коммит (T13-2/T13-6), и только потом `make deploy`.** (Либо `make core` → он сам ставит штамп; но `make deploy` до коммита всё равно упадёт на сверке HEAD↔HEAD сабмодуля.)
- После `git -C AndroidLibXrayLite checkout 3cb2f5d…` старый штамп `00e805b7…` станет неактуален: `make core` перезапишет его на `3cb2f5d29ed0d70e55754941c2e5b4eedf4e8a75` (41 байт). Если попытаться сделать `make deploy` без `make core` (со старым aar) — guard упадёт на несовпадении штампа с HEAD сабмодуля. Итог: **порядок обязателен: checkout сабмодуля → коммит указателя → `make core` → `make deploy` → сборка APK**.
- Время: `make core` ~14–17 мин (NDK/gomobile), плюс `make assets` (цель-предшественник `core: assets` — подготовка ассетов/загрузка, если сеть доступна; в T12 проходило). `make deploy` быстрый. `make tunnel` не нужен (hev не менялся), но `make all` его запустит — **не запускать `make all`**, запускать точечно `make core`, затем `make deploy`.
- `go.sum`/`go.mod` сабмодуля изменятся? Нет: `make core` в `cleanup_and_restore` восстанавливает `go.mod`/`go.sum`/`gen_assets.sh` (`git checkout --`), но в процессе может править `go.mod` (`go mod edit -dropreplace`, `go get gomobile@latest`, `go mod tidy`) — это в самом `make core` и снимается trap'ом. Проверка «чистоты» сабмодуля после `make core`: `git -C AndroidLibXrayLite status --short` (в T12 это отслеживалось; ожидается пусто — кроме, возможно, `data/`/`assets/` артефактов, которые Makefile убирает/возвращает).
- Риск сети: `make core` тянет `go install github.com/sagernet/gomobile/...@latest` (GOPROXY `goproxy.cn, goproxy.io, direct`) и `go mod tidy` — при недоступности модулей сборка упадёт; в T12 сборка проходила.

**Оценка:** обновление ядра — обязательная часть T13 (без него `0570fc0a`/`8897c1dd` не компилируются: старых сигнатур `MeasureDelay/MeasureOutboundDelay` в новом AAR нет). Время этапа 2: `make core` ~14–17 мин + сборка APK (fdroid arm64 + tv) по опыту T12.

---

## §5 План этапа 2: T13-1 … T13-10

Порядок важен: **сначала сабмодуль и коммит указателя**, потом `make core` и `make deploy` (иначе `guard_aar` даст `FATAL` на сверке `HEAD` родителя ↔ `HEAD` сабмодуля, см. §4.4).

| # | Задача | Файлы (наши пути) | Что сделать | Проверка |
|---|--------|--------------------|-------------|----------|
| T13-1 | Сабмодуль `AndroidLibXrayLite` → `3cb2f5d` | гитлинк `AndroidLibXrayLite` | `git -C AndroidLibXrayLite checkout 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`; `git add AndroidLibXrayLite` | `git -C AndroidLibXrayLite describe --tags` = `v26.12.31`; `git submodule status` показывает `3cb2f5d`; `git -C AndroidLibXrayLite status --short` пуст (кроме, возможно, `data/`, `assets/`) |
| T13-2 | `0570fc0a` + `8897c1dd` в core-слое | `core/CoreNativeManager.kt`, `core/CoreDelayTester.kt`, `smartpool/crash/SmartPoolDryRunValidator.kt` | `CoreNativeManager`: `measureOutboundDelay(config, testUrl, timeoutSec: Long = SettingsManager.getRealPingTimeout())` → `Libv2ray.measureOutboundDelay(config, testUrl, timeoutSec)`; импорт `SettingsManager`. `CoreDelayTester.kt:47,56`: `coreController.measureDelay(url, SettingsManager.getRealPingTimeout())`. `SmartPoolDryRunValidator.kt:72`: `Libv2ray.measureOutboundDelay(configJson, url, 0)` (см. §8 В-2) | `git grep -n "measureDelay(\|measureOutboundDelay(" V2rayNG/app/src/main` — все вызовы с 3/2 аргументами; компиляция после T13-7 |
| T13-3 | `AppConfig` + `SettingsManager` | `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt` (после :72), `handler/SettingsManager.kt` (после :116) | `const val PREF_REAL_PING_TIMEOUT = "pref_real_ping_timeout"`; `fun getRealPingTimeout(): Long { val value = MmkvManager.decodeSettingsString(AppConfig.PREF_REAL_PING_TIMEOUT)?.toLongOrNull() ?: 0L; return value.coerceAtLeast(0L) }` | `git grep PREF_REAL_PING_TIMEOUT` — 2–3 вхождения (AppConfig, SettingsManager, SettingsCoreAdvancedGroups); дефолт `0` = 12 с в ядре (старые установки не меняют поведение) |
| T13-4 | UI настройки (Compose) | `ui/settings/SettingsCoreAdvancedGroups.kt` (`AdvancedSettingsGroup`, строки 49–66) | в группе: `var realPingTimeout by rememberMmkvString(AppConfig.PREF_REAL_PING_TIMEOUT, "0")`; сразу **после** `SettingsEditItem(... title_pref_delay_test_url ...)` (строка 61) добавить `SettingsEditItem(stringResource(R.string.title_pref_real_ping_timeout), value = realPingTimeout, keyboardNumber = true, onValueChanged = { realPingTimeout = it })` | Настройки → Дополнительно: поле появилось под «Сервис проверки реальной задержки», ввод сохраняется в MMKV `pref_real_ping_timeout` |
| T13-5 | Строки en + ru | `V2rayNG/app/src/main/res/values/strings.xml` (после :240), `values-ru/strings.xml` (после :241) | `<string name="title_pref_real_ping_timeout">Real-delay test timeout (seconds, default: 12)</string>` / `<string name="title_pref_real_ping_timeout">Время ожидания теста реальной задержки (секунды, по умолчанию: 12)</string>`; остальные 11 локалей **не трогать** (Q-7) | `git grep title_pref_real_ping_timeout` — 2 вхождения; lint не даёт MissingTranslation-ошибок (0 errors baseline) |
| T13-6 | Версия `2.4.10` | `V2rayNG/app/build.gradle.kts:16-17` | `versionCode = 770`, `versionName = "2.4.10"`; тулчейн не трогать | `grep versionName` = 2.4.10; сборка APK даёт `v2rayNG_2.4.10-…`, fdroid arm64 vc `5077001`, tv vc `4000770` |
| T13-7 | `686dfd87` частично — file picker | `helper/FileChooserHelper.kt`, `ui/base/HelperBaseComponentActivity.kt`, `ui/ScannerActivity.kt` (:70), `ui/main/MainActivity.kt` (:327-338 `importConfigLocal`), `ui/main/MainViewModel.kt` (:178), `ui/main/MainActionHandler.kt` (`importBatch`) | `FileChooserHelper(activity, mimeType: String = "*/*", onFileSelected: (Uri) -> Unit, onDocumentCreated: ((Uri) -> Unit)? = null)` — лаунчеры регистрируются в инициализаторе полей (при создании активности), без callback-полей; `launch()` берёт `mimeType`; `createDocument(fileName)` — по решению §8 В-1 (рекомендация: не тащить). `HelperBaseComponentActivity`: удалить `fileChooser`, `launchFileChooser`, `launchCreateDocument`, импорт `Uri`/`FileChooserHelper`; оставить permission + QR. `ScannerActivity`: поле `private val files = FileChooserHelper(this, "image/*", onFileSelected = { … })`, `showFileChooser()` → `files.launch()`; сохранить MIME `image/*`. `MainActivity`: поле `private val files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })` (объявить **после** `mainViewModel`, `by viewModels` — строка 55), `importConfigLocal()` → `files.launch()` (удалить чтение потока на главном потоке). `MainViewModel.importConfigFile(uri: Uri)`: чтение внутри `withContext(ioDispatcher)`; `MainActionHandler.importBatch` перегрузить `importBatch(readText: () -> String?, groupId, onSuccess, onError)` (или читать в лямбде, переданной в существующий `importBatch`) | `git grep launchFileChooser\|launchCreateDocument` — 0 вхождений; компиляция; ручная проверка: импорт конфига из файла + QR из картинки; пересоздание активности с открытым пикером (Developer options → Don't keep activities) — результат применяется |
| T13-8 | Коммит-фиксация указателя и кода | git | Закоммитить батч: сабмодуль (`git add AndroidLibXrayLite`), T13-2…T13-7. До `make deploy` указатель в HEAD обязан быть `3cb2f5d` | `git ls-tree HEAD AndroidLibXrayLite` = `3cb2f5d…` |
| T13-9 | Пересборка ядра и AAR | `make core`, затем `make deploy` | `make core` (~14–17 мин; НЕ `make all`, т.к. `hev-socks5-tunnel` не менялся); Makefile сам запишет `V2rayNG/app/libs/libv2ray.aar.commit`; затем `make deploy` | `make guard_aar` без FATAL; `cat V2rayNG/app/libs/libv2ray.aar.commit` = `3cb2f5d29ed0d70e55754941c2e5b4eedf4e8a75`; новый размер `libv2ray.aar` (было 55 085 098 Б — записать); `git -C AndroidLibXrayLite status --short` пуст после trap-очистки |
| T13-10 | Тесты, линт, APK, отчёт 92 | — | `gradlew test` (XML 143 набора/883 теста/0/0/1 — baseline; новых тестов апстрим не добавлял, кроме Logcat-теста, который н/п), `lint` (0 errors / 287 warnings — не хуже), сборка fdroid arm64 + tv, отчёт `docs/reports/92-…` и `docs/state/t13.md` | Инварианты §6 соблюдены; APK 2.4.10 собраны |

**Рекомендуемая разбивка на коммиты:** 2 батча — (A) T13-1…T13-6 + T13-8/T13-9 (ядро, таймаут, версия, AAR); (B) T13-7 (file picker) — чтобы откат file-picker'а не утаскивал ядро.

---

## §6 Инварианты и риски

**Не ломать (инварианты clean-core):**
- порядок правил smartpool-конфига: **`socks-10807` → blacklist → `in-3000X` → T3-паки → `PRIVATE_IP`** (мы его не трогаем; ни один из 9 коммитов в `smartpool/**` не заходит);
- T12-контуры: `guard_aar` (штамп AAR ↔ сабмодуль), формулы versionCode и имена APK, baseline тестов XML **143 набора / 883 теста / 0 failed / 0 errors / 1 skipped**, линт **0 errors / 287 warnings**, toolchain `agp 9.4.1 / kotlin 2.4.20 / composeBom 2026.09.00 / gradle 9.8.0 / coil 3.6.3 / compileSdk 37 / targetSdk 37 / minSdk 24` — не поднимать;
- решения владельца: редактор routing-ruleset'ов не возвращать, geo-ассеты не возвращать, drop-list (`ui/tv/**`, `vm/**`, `ui/mobile/**`, `root/**`, `ui/shortcut/**`, `res/layout`), `never merge master wholesale`, локаль-переводы (Q-7) не добавлять;
- `ScannerActivity`: MIME-фильтр `image/*` сохраняется (отличие от апстрима — см. §3.3);
- SmartPool-ветка `CoreDelayTester` (`measureViaSmartPoolDispatcher`, таймауты 6 с, SOCKS 127.0.0.1:DISPATCHER_PORT) не меняется — это наш код, апстрим её не знает;
- release `com.v2ray.ang` не трогать.

**Риски:**
1. **Порядок `guard_aar`.** `make deploy` до коммита указателя → `FATAL` (`HEAD` родителя ещё `00e805b`). Если случится — не обходить `AAR_GUARD_STRICT`, а закоммитить `git add AndroidLibXrayLite` и повторить `make deploy`.
2. **Старый штамп AAR.** После checkout сабмодуля `libv2ray.aar.commit` = `00e805b7…` невалиден; `make core` перепишет его на `3cb2f5d…`. Сборка APK со старым AAR и новым кодом даже не скомпилируется (нет 3-аргументных `measureOutboundDelay`/2-аргументного `measureDelay`), так что случайно «проехать» не получится.
3. **Сеть при `make core`.** `go install sagernet/gomobile@latest` + `go mod tidy` через `GOPROXY=goproxy.cn,goproxy.io,direct`; при недоступности — сборка ядра встанет. Окно ~14–17 мин.
4. **Изменение поведения `5b5a1dd`** (`continue` → `break` в `measureInstDelay`, 2 попытки): при нестабильном соединении больше `-1` за один тест. Приёмка должна отличать это от регрессии (повторный ручной тест).
5. **xray-core `cb0b20ee851d` → `b1ed35bdafa1`** (v26.12.31): ядро меняет и `checkVersionX()`/версию — зафиксировать новую строку версии ядра в приёмке (ожидаем «26.12.31»-подобную строку; точное значение прочитать после сборки).
6. **Размер AAR/APK** изменится (x/mobile, tools версии) — записать новые размеры в отчёт 92/93.
7. **`make core` мутирует `go.mod`/`go.sum`** (trap восстанавливает `go.mod`, `go.sum`, `gen_assets.sh`) — после него обязательно `git -C AndroidLibXrayLite status --short`.
8. **File picker:** после удаления `launchFileChooser` все вызовы должны быть переведены (2 места) — иначе ошибки компиляции; `ScannerActivity` без `image/*` даст регресс по выбору картинки.
9. **`importConfigLocal`**: чтение файла обязано уйти с главного потока (иначе на больших подписках — ANR; сейчас так и есть, исправляем).
10. **Совместимость настроек:** старые установки без `pref_real_ping_timeout` → `0L` → 12 с (как было). Ввод пользователем `>60` ядро ограничит 60 с; `<=0` → 12 с.
11. **`SettingsCoreAdvancedGroups.kt`**: наш файл — Compose-группы, не `ui/mobile/SettingsActivity.kt`; не переносить апстримовые `SettingsEditItem` в чужие файлы.

---

## §7 План приёмки этапа 3 (отчёт 93) — на коммите этапа 2 `ca8fcf7`

Окружение: устройство Android 34 arm64 (как в T12), release-`com.v2ray.ang` не трогать, APK — наши сборки. APK'и **нового имени**: `v2rayNG_2.4.10-fdroid_arm64-v8a.apk` (vc **5077001**) и `v2rayNG_2.4.10_arm64-v8a.apk` (tv, vc **4000770**).

**Чек-лист:**
1. [ ] **Артефакты:** оба APK собраны из `ca8fcf7`, имена `v2rayNG_2.4.10…`, `versionCode 770`/`versionName 2.4.10` (`aapt dump badging` — записать размеры, vc fdroid/tv, minSdk 24, targetSdk 37).
2. [ ] **Сабмодуль/AAR:** `git -C AndroidLibXrayLite describe --tags` = `v26.12.31`; `V2rayNG/app/libs/libv2ray.aar.commit` = `3cb2f5d29ed0d70e55754941c2e5b4eedf4e8a75`; `make guard_aar` без FATAL; размер `libv2ray.aar` записан.
3. [ ] **Установка и версия:** установка на Android 34, в UI/настройках версия `2.4.10`; версия ядра (`checkVersionX`/лог) — с xray-core `b1ed35bdafa1` (записать строку).
4. [ ] **VPN / пул:** запуск VPN, SmartPool активен, `socks-10807` слушает, локальный прокси `10808`, входные порты `in-3000X` подняты; порядок правил в сгенерированном конфиге: `socks-10807` → blacklist → `in-3000X` → T3-паки → `PRIVATE_IP`.
5. [ ] **Новая настройка:** Настройки → Дополнительно → «Время ожидания теста реальной задержки (секунды, по умолчанию: 12)» видна под «Сервисом проверки реальной задержки»; пусто/0 → 12 с; ввод `3` → в MMKV `pref_real_ping_timeout=3`; ввод `999` → ядро ограничивает 60 с; после перезапуска значение сохраняется.
6. [ ] **Delay test:** тест задержки текущего соединения (CoreDelayTester → `measureDelay(url, timeout)`) возвращает значение; реальный пинг одного узла и «все узлы» (`CoreNativeManager.measureOutboundDelay(config, url, timeout)`); SmartPool-фолбэк (диспетчер) работает; при `timeout=1` тест ожидаемо чаще даёт `-1`, при `12` — успешен (проверка, что таймаут реально доезжает до ядра).
7. [ ] **File picker (686dfd87):** импорт конфига из файла в `MainActivity` работает (и не блокирует UI); QR из картинки в `ScannerActivity` — фильтр `image/*` сохранён; сценарий пересоздания активности с открытым пикером (Developer options → «Don't keep activities», либо поворот/смена конфигурации) — выбранный файл всё равно применяется (это и есть суть фикса #6690).
8. [ ] **Регрессии коротко:** SP-1 (smartpool), F4 (blacklist/пул), T1–T12 — базовый прогон: подключение, переключение узлов, обновление подписки, импорт из буфера/QR, настройки, quick tile, домашний экран/dpad, TV-пульт (фокус), гео-ассеты не возвращены, routing-ruleset не появился.
9. [ ] **Сборка/качество:** `gradlew test` — XML 143 набора / 883 теста / 0 failed / 0 errors / 1 skipped (не хуже baseline; новые тесты не добавлялись); `lint` — 0 errors / 287 warnings; toolchain не изменён (agp 9.4.1, kotlin 2.4.20, composeBom 2026.09.00, gradle 9.8.0, compileSdk 37).
10. [ ] **Дерево/гит:** `git status` чист (кроме артефактов), `git -C AndroidLibXrayLite status --short` пуст, указатель сабмодуля = `3cb2f5d`, `hev-socks5-tunnel` = `74a76b9e` (без изменений), release `com.v2ray.ang` не тронут.

---

## §8 Вопросы оркестратору

| № | Вопрос | Рекомендация |
|---|--------|--------------|
| В-1 | `686dfd87`: тащить ли `CreateDocument`-контракт и `createDocument()` в `FileChooserHelper`, если у нас нет ни одного вызова (backup-экрана нет)? | **Не тащить** — оставить только `StartActivityForResult` + `launch()` (минус мёртвый код и лишний `onDocumentCreated`). Если хотим 1:1 с апстримом — оставить nullable-параметр, вреда нет. |
| В-2 | `SmartPoolDryRunValidator.kt:72`: третий аргумент `0` (фиксированные 12 с) или `SettingsManager.getRealPingTimeout()`? | **`0`** — валидатор синтаксиса конфига не должен зависеть от пользовательской настройки; таймаут ядра 12 с достаточен. |
| В-3 | `title_pref_real_ping_concurrency` есть в строках (en/ru), `pref_real_ping_concurrency` читается в `RealPingWorkerService`, но в UI clean-core **не выведен**. Возвращать ли строку в `AdvancedSettingsGroup`? | **Не в T13** (вне скоупа 9 коммитов — апстрим её не добавлял). Зафиксировать как известный долг в `docs/state/t13.md`; при желании — отдельная микрозадача `T13-доп`. |
| В-4 | Поведенческое изменение `5b5a1dd` (`continue` → `break`, одна попытка при ошибке): подтвердить, что берём как есть | **Взять как есть** — это часть xray-core v26.12.31, вариантов нет; отразить в приёмке (п. 6). |
| В-5 | Строки: только `values/` + `values-ru/` (Q-7), 11 локалей без ключа → падение на en | **Подтвердить** — согласно Q-7. |
| В-6 | Разбивка коммитов этапа 2: один или два батча? | **Два:** (A) сабмодуль + T13-2…T13-6 + ядро/AAR + версия; (B) T13-7 file picker — независимый откат. |

---

## §9 Состояние для следующего агента

- **Этап 1 (этот отчёт) завершён, чтение только.** Код, ресурсы, сабмодули не изменены; единственная операция в сабмодуле — `git -C AndroidLibXrayLite fetch origin main --tags` (HEAD сабмодуля остался `00e805b705cbdb1bd935450e62bdf56558241e3c`). Дерево репозитория: `git status` — чистое (добавлены только `docs/reports/91-t13-9commits-recon.md`, `docs/state/t13.md`, `tmp-agents/trace-91.md`).
- **Итог по 9 коммитам:** взять — `0570fc0a` (с адаптацией call-site'ов), `8897c1dd` (с пересадкой UI на `ui/settings/SettingsCoreAdvancedGroups.kt`), `e20a08af` (2 строки), `2d45c0ef` (поглощён бампом до `3cb2f5d`); частично — `686dfd87` (ядро фикса file picker: `FileChooserHelper` + `MainActivity`/`ScannerActivity` + чтение файла в IO; без asset/backup-экранов; MIME `image/*` сохранить); н/п — `2ac2e7eb` (нет `ui/tv`), `181e88b4` (нет Logcat), `4d82dc9a` (Q-7), `0daa48a8` (нет AppNotification; наш `SnackBar` не затронут).
- **Сабмодуль:** `00e805b` → `3cb2f5d` (`v26.12.31`) — 3 коммита, xray-core `b1ed35bdafa1`, новые сигнатуры `MeasureDelay(url, timeoutSec)` / `MeasureOutboundDelay(config, url, timeoutSec)`; `hev-socks5-tunnel` без изменений.
- **Критичный порядок этапа 2:** checkout сабмодуля → `git add AndroidLibXrayLite` + коммит (указатель в HEAD!) → `make core` (штамп `libv2ray.aar.commit` = `3cb2f5d…`, ~14–17 мин) → `make deploy` → APK `v2rayNG_2.4.10-…`.
- **Открытые вопросы:** §8 (В-1…В-6); блокеров нет.
- **Следующий артефакт:** отчёт 92 (этап 2, реализация T13-1…T13-10), затем приёмка 93 на коммите `ca8fcf7` по чек-листу §7; `docs/state/t13.md` — актуальное состояние задачи.
