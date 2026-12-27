# 17. Приёмка P8

Этап 3 (независимая приёмка) куска **P8** переноса `master` → `clean-core`: Nearby — Compose-экран и
точка входа. Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Код не правился: только чтение,
`git show/diff/status/numstat`, `Select-String`, разбор JUnit XML и один независимый прогон тестов.
Основание: `docs/reports/01-master-port-recon.md` (§4, §6 P8, §7), `docs/reports/16-master-port-P8.md`
(заявленное), `docs/reports/14-master-port-P7.md` + `15-master-port-P7-acceptance.md`,
`docs/reports/13-master-port-P6-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§5–§6),
`docs/HANDOFF.md`, `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** (по десяти пунктам чек-листа §1).
Блокирующих дефектов нет; 7 замечаний (4 — книжные неточности в отчёте 16, 3 — техдолг/покрытие) в §2.
Восемь аспектов, непроверяемых на JVM и без устройства (транспорт Nearby с GMS, разрешения, рендер QR,
реальная запись импорта, Compose-рантайм, полный прогон, assemble/lint, HANDOFF), — в §3.
Независимый прогон тестов повторён: `exit 0`, `BUILD SUCCESSFUL in 44s`, суммы совпали (§1 п.9).
Заявленное в отчёте 16 в целом достоверно; отклонения §2 отчёта 16 согласуются с планом 01 и
запретами заказчика.

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы и объёмы по отчёту | **ПОДТВЕРЖДЕНО** | Размеры (байт) совпали: `NearbySharingState.kt` 4911 (05:43:56), `NearbySharingViewModel.kt` 10586 (05:46:33), `NearbySharingScreen.kt` 8522 (05:46:55), `NearbySharingActivity.kt` 8426 (05:47:27) — все `??` в `git status`; тесты `NearbySharingStateTest.kt` 5010, `NearbySharingViewModelTest.kt` 10358. `@Test` в исходниках: 8 и 17. `git diff --numstat`: `MainContract.kt` 1/0, `MainImportMenu.kt` 2/1, `MainActivity.kt` 5/0, `AndroidManifest.xml` 19/0 (из них +3 строки — `<activity>` P8, +16 — Nearby-разрешения из P1), `values/strings.xml` 62/0, `values-ru/strings.xml` 64/0. `<string name=`: EN 367→428 (+61 = 26 из P6 + 35 P8), RU 336→399 (+63). Заявленные 16 «393→428 / 364→399» — это база «после P6» (367+26, 336+28); итоговые числа верны. |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|Binding\|DIAG'` по 12 файлам (6 новых P8 + 6 изменённых) → **0 совпадений**. `Test-Path V2rayNG\app\src\main\res\layout` → `False`. Новых XML-экранов нет (в диффе манифеста только `<activity>` без `res/layout`). P7 не тронут: `git diff --numstat -- '*NearbyPackageCodec*' '*NearbyPackageImportPlan*' '*NearbyPackageImporter*'` → пусто; mtime `NearbyPackageCodec.kt` 05:13:39 (4732 Б), `NearbyPackageImporter.kt` 05:13:04 (4633 Б), `NearbyPackageImportPlan.kt` 05:15:54 (7158 Б) — окно P7, размеры как в приёмке P7. |
| 3 | Правила `ui/AGENTS.md` | **ПОДТВЕРЖДЕНО** | `NearbySharingActivity.kt:44 class NearbySharingActivity : HelperBaseComponentActivity()`; `:68 override fun ScreenContent()` (абстракт `BaseComponentActivity.kt:25`). Состояние: `NearbySharingViewModel.kt:36-37` `MutableStateFlow` → `asStateFlow()`; `NearbySharingScreen.kt:49 val state by viewModel.state.collectAsStateWithLifecycle()`. Composable без IO/MMKV/кодека: грепа `MmkvManager\|NearbyPackageCodec\|Dispatchers` по `NearbySharingScreen.kt` → 0. Тексты: 40 вызовов `stringResource(...)` в экране, raw-строк нет; тост `Activity:57 toast(R.string.nearby_permission_denied)`. `contentDescription`: `Screen:83 contentDescription = null` у QR-`Image`, других иконок в экране нет. `rememberSaveable` по всем файлам P8 → 0 совпадений (transient-состояния нет; единственное Compose-локальное — `rememberScrollState()`). Инсеты: `Screen:55-56 Scaffold(contentWindowInsets = WindowInsets(0))` + `:121 NavigationBarsSpacer()` — та же конвенция, что `AboutActivity:67-68/111` и `SettingsActivity:116-117/136`; правило `consumeWindowInsets`/`imePadding` относится к формам с полями ввода — полей в экране нет. |
| 4 | Рекомендации приёмки P7 | **ПОДТВЕРЖДЕНО** | Вне UI-потока: `VM:53 prepareOutgoing`, `VM:152 onPayloadReceived`, `VM:183 confirmImport` — `suspend` + `withContext(Dispatchers.IO)`; QR — `VM:91-92 withContext(Dispatchers.Default)`. `runCatching`: `VM:62` (`collect()`+`encode()`), `VM:92` (QR), `VM:153` (`decode()`), `VM:187` (`import()`), `VM:226` (`plan()`+`localSnapshot`). Байты только через `NearbyPackageCodec`: `VM:73 encode`, `VM:153 decode` — своего gzip/JSON в экране/VM нет. Лимит BYTES-payload: `NearbySharingState.kt:19 BYTES_PAYLOAD_MAX = 32 * 1024`, `:22 fitsPayload(sizeBytes) = sizeBytes in 1..BYTES_PAYLOAD_MAX`, отсечка `VM:82` → `NearbyFailure.PayloadTooLarge(bytes.size)`; тест `aPayloadFitsUpToTheNearbyByteLimitAndNeverWhenEmpty` (1/32768 — да, 0/32769 — нет). R1 (`null` в секции) закрыт тестами `aPackageWithANullFieldInAProfileIsReportedInsteadOfCrashing` и `aPackageWithANullEntryIsReportedInsteadOfCrashingTheImport`. |
| 5 | Точка входа | **ПОДТВЕРЖДЕНО** | `MainContract.kt:53 data object OpenNearbyShare : MainAction` (рядом с `ImportQRcode/ImportClipboard/ImportConfigLocal`). `MainImportMenu.kt:26 Nearby(R.string.title_nearby_share, MainAction.OpenNearbyShare)` — добавлен **последним**; существующие 12 пунктов `ImportMenuAction` не тронуты, изменение ровно `+2/−1` (запятая у `SmartPool`); `MainMoreMenuAction`/`ServerMenuAction` не менялись. `MainImportMenuTest` — 4 tests / 0 failures / 0 errors / 0 skipped из XML. `MainActivity.kt:109 MainAction.OpenNearbyShare -> openNearbyShare()`, `:238-240` — запуск через `settingsActivityLauncher` (`:80-89`: после возврата `refreshUiSettings()` + `consumeRestartService()`/`RefreshGroups`). Манифест `:136 <activity android:name=".ui.main.NearbySharingActivity" android:exported="false" />`; иных ссылок на класс, кроме `MainActivity:239` и самого файла, нет. |
| 6 | Локализация | **ПОДТВЕРЖДЕНО** | Добавлено ровно **35** ключей `title_nearby_share` + `nearby_*` в обе локали; скрипт: у каждого `ru = 1` и `R.string.<key>` в `app/src/main/java` ≥ 1 (`title_nearby_share` — 2: меню и `AppTopBar`), неиспользуемых/лишних нет; в моём прогоне грепа `uses` 0 не встретилось ни у одного ключа. Дублей ключей в EN и RU нет (`Group-Object` → пусто). Парность сохранена: все 35 есть и в `values/`, и в `values-ru/` (разноязычные одиночки в базе — 7 только-RU и 36 только-EN — не из P8). Кнопка «Отмена» переиспользует существующий `action_cancel` (`Screen:158`). |
| 7 | Сверка с `master` | **ПОДТВЕРЖДЕНО** | `master:.../ui/NearbySharingActivity.kt:105 UUID.randomUUID().toString().substring(0, 6).uppercase()` ↔ `NearbySharingState.kt:121 fromUuid = uuid.toString().take(LENGTH).uppercase()`, `LENGTH = 6` (`:119`), `generate()` (`:123`). `master:45 serviceId = "com.v2ray.ang.NEARBY_SYNC"` ↔ `State.kt:16` — идентично. `Strategy.P2P_STAR` (master:44/111/135 ↔ `Activity:129/144`); `info.endpointName == targetToken` (master:143 ↔ `Activity:176`); `requestConnection(Build.MODEL, …)` (master:145 ↔ `Activity:178`); `acceptConnection(endpointId, payloadCallback)` (master:154 ↔ `Activity:187`); `Payload.fromBytes` (master:238 ↔ `Activity:159`). `strings_nearby.xml` в master — 4 ключа (`title_nearby_share` EN + 3 по-русски в `values/`); в clean-core те же имена, но EN-значения в `values/` и русские в `values-ru/`. Отклонения §2 отчёта 16 подтверждаются кодом и запретами: 2.1 XML→Compose, 2.2 без `strings_nearby.xml`, 2.4 лимит 32 КБ (`State:19/22`), 2.6 `NEARBY_WIFI_DEVICES` только с `TIRAMISU` (`Activity:122`), 2.7 завершение по `PayloadTransferUpdate.Status.SUCCESS` (`Activity:212`) вместо `master:241 delay(3000)`. |
| 8 | Тесты (XML) | **ПОДТВЕРЖДЕНО** | Каталог `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/`: **14 файлов**, сумма **tests=116, failures=0, errors=0, skipped=0**. Ключевые: `ui.main.NearbySharingStateTest` **8/0/0/0**; `ui.main.NearbySharingViewModelTest` **17/0/0/0**; `ui.main.MainImportMenuTest` **4/0/0/0**. Состав: `handler.NearbyPackageCodecTest` 17, `handler.NearbyPackageImportPlanTest` 19, `handler.OrphanProfileCleanerTest` 8, `handler.ProfileReplacementTest` 8, `handler.SubscriptionIndexTest` 6, `ui.main.MainServerOperationsTest` 2, `ui.main.MainTestRequestsTest` 4, `ui.main.ServerDeleteTargetTest` 2, `ui.ScannerActivityTest` 1, `ui.settings.QuickTileSettingsPlanTest` 15, `ui.settings.SettingsViewModelTest` 5. Числа до моего прогона (mtime 05:55:29) и после (06:11:55) совпали. |
| 9 | Перепроверка прогона | **ПОДТВЕРЖДЕНО** | Из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`: `.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.*" --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain` → **`BUILD SUCCESSFUL in 44s`**, `28 actionable tasks: 28 executed`, `exit 0` (фоновая задача, 45 с). XML перезаписаны `12/26/2026 06:11:55`; пересчёт: 14 файлов / 116 / 0 / 0 / 0 — как заявлено. |
| 10 | Чистота | **ПОДТВЕРЖДЕНО** | `Test-Path E:\v2rayNG\tmp-agents` до моего журнала → `False`. `docs/reports/` содержит 16 файлов 01–16 (`01-master-port-recon.md` … `16-master-port-P8.md`). Меток `DIAG` в файлах P8 → 0 (п.2). Рабочий журнал этапа и опустевшая папка `tmp-agents` удалены после написания отчёта. |

## 2. Дефекты и замечания (по приоритету)

**Блокирующих дефектов нет.** Ниже — замечания; ни одно не требует правки кода P8 для закрытия этапа.

### P3 — книжные неточности в отчёте 16 (документ, не код)

1. **Разбивка ключей в §1.6.** Заявлено «`nearby_failure_*` (9)» — фактически **10** (девятый плюс
   `nearby_failure_unknown`); сумма частей блока 3+10+9+1+1+5+1+4 = 34 ≠ заявленным 35. Фактическое
   число ключей **35** в обеих локалях — подтверждено (§1 п.6), ошибка только в перечислении.
2. **База счётчиков строк.** Заявлено «393→428» и «364→399»; в `HEAD` — 367 и 336, т.е. 393/364 —
   это состояние **после P6** (367+26, 336+28). Итоговые 428/399 верны, база в отчёте не совпадает с
   `HEAD`; для P10 нужна ссылка на одну методику подсчёта.
3. **«`AndroidManifest.xml` (+3)» (§0).** В `git diff --numstat` файл даёт **+19**: +3 строки — это
   `<activity>` P8 (`:134-136`), +16 — блок Nearby-разрешений из P1. В §5 отчёта 16 это оговорено
   верно («разрешения уже лежали… не добавлялись»), в §0 — нет.

### P2/P3 — техдолг и покрытие

4. **Дублирование снимка.** `NearbySharingViewModel.localSnapshot` (`NearbySharingViewModel.kt:238-249`)
   повторяет приватный `snapshot()` из `NearbyPackageImporter` (`NearbyPackageImporter.kt:94-101`).
   Сверено поле-в-поле: `profiles`, `subscriptionIds`, `settings`, `mimicryPresetNames` — выражения
   идентичны, у VM добавлен гвард `MmkvManager.isInitialized` (`:239`). Дублирование осознанное
   (ядро P7 трогать было запрещено), но при изменении формата снимка в P9–P10 править нужно **оба**
   места, иначе превью разойдётся с фактической записью.
5. **Меню импорта не покрыто тестом.** `MainImportMenuTest` проверяет только `ServerMenuAction`
   (`serverMenuActions`); `ImportMenuAction` (13 пунктов, включая новый `Nearby`,
   `MainImportMenu.kt:11-27`) не покрыт ни одним JVM-тестом. Состав и порядок меню подтверждены
   диффом и чтением файла, а не тестом: регресс в этом enum тесты не поймают.

### Хвосты — осознанные отклонения (не дефекты)

6. **Пакет > 32 КБ не отправляется.** `fitsPayload` (`NearbySharingState.kt:22`) отсекает до рекламы
   (`NearbySharingViewModel.kt:82`) с понятной ошибкой; разбиения на несколько payload и файлового
   payload нет — риск §7.5 приёмки P7 остаётся (отклонение 2.4 отчёта 16).
7. **Соединение рвётся при уходе в фон.** `NearbySharingActivity.kt:80-83 onStop` → `stopNearby()` +
   `viewModel.onScreenStopped()`; полученный пакет, ждущий подтверждения, сохраняется (тест
   `leavingTheScreenEndsALiveTransferButKeepsAReceivedPackage`), но транспорт уже остановлен — после
   возврата из фона/сканера потребуется новое сканирование. Поведение задокументировано в KDoc
   (`NearbySharingViewModel.kt:218-221`), но пользователю стоит показать это явнее (кандидат в P10).

**Гигиена приёмки:** серверов и watcher'ов не поднимал, коммитов не делал, правок кода не вносил;
единственное изменение рабочего дерева — этот отчёт. `E:\v2rayNG\tmp-agents\worklog-17.md` и
опустевшая папка `tmp-agents` удалены; метки `DIAG17-1…12` существовали только в журнале и удалены
вместе с ним (в файлах проекта меток `DIAG` нет — §1 п.2).

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Транспорт Nearby Connections (Google Play Services) — НЕ ПРОВЕРЕНО.** В JVM не поднять: ни один
   вызов `Nearby.getConnectionsClient` (`NearbySharingActivity.kt:47`), `startAdvertising` (`:129`),
   `startDiscovery` (`:144`), `requestConnection` (`:178`), `acceptConnection` (`:187`),
   `sendPayload`/`Payload.fromBytes` (`:159`) и колбэки не исполнялся. Нужны **два устройства с GMS**
   (или эмуляторы с Play Services): реклама токена, обнаружение по `endpointName`, подключение,
   передача, `PayloadTransferUpdate.Status.SUCCESS`. Косвенно по коду: клиент создаётся лениво
   (`:47 by lazy`), а `stopNearby()` выходит до обращения к нему, пока `transportStarted == false`
   (`:166-170`), — экран без GMS должен открываться, но это не исполнялось.
2. **Разрешения на устройстве — НЕ ПРОВЕРЕНО.** Диалог `RequestMultiplePermissions` для 6 разрешений
   (`:114-126`), ветка отказа (тост `nearby_permission_denied`, `:57`), выдача `BLUETOOTH_*` на
   Android 12+/14+ и `NEARBY_WIFI_DEVICES` на 13+ (`:122`) проверяются только руками.
3. **QR токена на устройстве — НЕ ПРОВЕРЕНО.** `QRCodeDecoder.createQRCode(token, 512)`
   (`NearbySharingViewModel.kt:91-92`) и `asImageBitmap()` в `Image` (`NearbySharingScreen.kt:81-85`)
   компилируются, но не рендерились; связка «QR → `ScannerActivity` → токен → discovery» вживую не
   проверялась.
4. **Живая запись импорта и `collect()` — НЕ ПРОВЕРЕНО** (как и в P7): в unit-тестах
   `MmkvManager.isInitialized == false`, поэтому проверены исходы отказов (`PackagingFailed`,
   `ImportUnavailable`, `UnusablePackage`), а не запись. Совпадение счётчиков превью и `Result` после
   `import()` на реальном хранилище — только по коду (выражения снимка сверены построчно, §2 п.4).
5. **Реальный пакет > 32 КБ — НЕ ПРОВЕРЕНО.** Лимит проверен чистой функцией `fitsPayload`; ветка
   `PayloadTooLarge` на настоящем большом пакете не воспроизводилась.
6. **Compose-рантайм (`ui/AGENTS.md` §Validation mapping) — НЕ ПРОВЕРЕНО.** Светлая/тёмная тема и
   динамический цвет, семантика и порядок фокуса TalkBack, активация кнопок с D-pad/Enter/Space,
   прокрутка, поведение при пересоздании Activity (VM переживает config change; `reset()` вызывается
   только при `savedInstanceState == null`, `NearbySharingActivity.kt:63-66`).
7. **Русская локаль в рендере — НЕ ПРОВЕРЕНО.** Ключи проверены только по ресурсам обеих локалей.
8. **Полный прогон и релизные проверки — НЕ ПРОВЕРЕНО (шаг P10):** `:app:testFdroidDebugUnitTest` без
   фильтров (каталог `test-results` перезаписан фильтрованным прогоном — 14 XML; наборы `smartpool.*`,
   `service.*`, `core.*`, `dto.*`, `util.*`, `com.v2ray.ang.*` в этих числах не видны),
   `:app:assembleFdroidDebug`, `:app:lintFdroidDebug` (отчёт читать, `abortOnError = false`),
   обновление `docs/HANDOFF.md`.

## 4. Рекомендация

**P8 можно считать закрытым.** Все десять пунктов чек-листа подтверждены доказательствами: файлы и
объёмы совпали, запреты заказчика соблюдены (0 совпадений, `res/layout` отсутствует, ядро P7 не
тронуто), правила `ui/AGENTS.md` выполнены, рекомендации приёмки P7 реализованы, точка входа и
локализация корректны, тесты зелёные — включая **независимо повторённый** прогон (`BUILD SUCCESSFUL
in 44s`, 14 файлов / 116 / 0 / 0 / 0).

Хвосты и кому они адресованы:

- **До P9 (дёшево, по желанию):** тест на состав и порядок `ImportMenuAction` (§2 п.5); помнить о
  парном `localSnapshot`/`snapshot` при любых правках импортёра (§2 п.4).
- **До P10 (по плану 01 §6/§7):** привести книжные числа отчёта 16 к факту (§2 пп.1–3); полный
  `:app:testFdroidDebugUnitTest` без фильтров; `:app:assembleFdroidDebug`; `:app:lintFdroidDebug` с
  чтением отчёта; обновление `docs/HANDOFF.md`.
- **Вне JVM, переносится как `НЕ ПРОВЕРЕНО` P8:** Nearby между двумя устройствами с GMS, разрешения,
  QR-рендер, TalkBack/фокус/темы/динамический цвет, русская локаль на экране (§3 пп.1–3, 6–7).
- **Отдельная задача транспорта (не блокирует P8):** разбиение или файловый payload для пакетов
  больше 32 КБ (§2 п.6).
